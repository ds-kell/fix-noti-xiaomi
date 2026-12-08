package io.github.hypernotifyfix.toolkit

import io.github.hypernotifyfix.core.t
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hypernotifyfix.core.AppContainer
import io.github.hypernotifyfix.domain.AssistantSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One catalog entry as found on this device. [installed] = installed for the current user.
 * [blocked] = this ROM refused to remove it for the shell user (HyperOS 4 / Android 17 China ROMs).
 */
data class DebloatItem(val entry: DebloatEntry, val installed: Boolean, val system: Boolean, val blocked: Boolean = false) {
    /** A non-system app removed for the only user is gone for good and must be reinstalled from a store. */
    val restorable get() = system || !installed
}

data class DefaultAppChoice(val packageName: String, val label: String)
data class DefaultAppRole(val role: String, val title: String, val current: String?, val choices: List<DefaultAppChoice>)

data class BankSafeStatus(val developerOptions: Boolean, val usbDebugging: Boolean, val wirelessDebugging: Boolean) {
    val safe get() = !developerOptions && !usbDebugging && !wirelessDebugging
}

data class AdChannelItem(val channel: AdChannel, val appLabel: String) {
    /** dumpsys cuts channel names to three letters, so the id is the clearer label. */
    val title: String get() = if (channel.isPush) t("Tin đẩy khuyến mãi (MiPush)", "Promotional push (MiPush)") else channel.channelId
}

data class ToolkitState(
    val loading: Boolean = true,
    val shizukuReady: Boolean = false,
    val canWriteSecure: Boolean = false,
    val bankSafe: BankSafeStatus? = null,
    val debloat: List<DebloatItem> = emptyList(),
    val roles: List<DefaultAppRole> = emptyList(),
    /** null until scanned with Shizuku. */
    val adChannels: List<AdChannelItem>? = null,
    val adShortcuts: List<AdShortcut> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
)

class ToolkitViewModel(private val container: AppContainer) : ViewModel() {
    private val context: Context = container.appContext
    private val pm: PackageManager = context.packageManager
    private val prefs = context.getSharedPreferences("debloat", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(ToolkitState())
    val state: StateFlow<ToolkitState> = mutable

    init { refresh() }

    fun clearMessage() = mutable.update { it.copy(message = null) }

    fun refresh() = viewModelScope.launch {
        val ready = container.executor.isAvailable() && container.executor.effectiveUid() == 2000
        val snapshot = withContext(Dispatchers.IO) { Triple(readDebloat(), readRoles(), readBankSafe()) }
        val shortcuts = withContext(Dispatchers.IO) { readAdShortcuts() }
        mutable.update {
            it.copy(loading = false, shizukuReady = ready, canWriteSecure = canWriteSecure(), debloat = snapshot.first, roles = snapshot.second, bankSafe = snapshot.third, adShortcuts = shortcuts)
        }
        if (ready) scanAdChannels()
    }

    /** Re-reads what the user can change in system screens; ad channels only when they were scanned before. */
    fun refreshLocal() {
        mutable.update { it.copy(bankSafe = readBankSafe(), canWriteSecure = canWriteSecure(), roles = readRoles()) }
        if (state.value.shizukuReady && state.value.adChannels != null) scanAdChannels()
    }

    // ---------- Ads: notification channels and hidden switches ----------

    private fun isInstalled(pkg: String, systemOnly: Boolean = false) = runCatching {
        val flags = pm.getApplicationInfo(pkg, 0).flags
        flags and ApplicationInfo.FLAG_INSTALLED != 0 && (!systemOnly || flags and ApplicationInfo.FLAG_SYSTEM != 0)
    }.getOrDefault(false)

    private fun label(pkg: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    private fun readAdShortcuts() = AdShortcuts.all.filter { isInstalled(it.packageName) }

    fun scanAdChannels() = viewModelScope.launch {
        if (!state.value.shizukuReady) return@launch
        val result = runCatching { container.executor.execute(AdChannels.scan()) }.getOrNull()
        if (result?.successful != true) return@launch
        val items = withContext(Dispatchers.Default) {
            AdChannels.parse(result.stdout) { isInstalled(it, systemOnly = true) }.map { AdChannelItem(it, label(it.packageName)) }
                .sortedWith(compareBy({ it.channel.muted }, { it.appLabel.lowercase() }))
        }
        mutable.update { it.copy(adChannels = items) }
    }

    /** The system page of one channel; HyperOS opens it for any app, the user flips the switch. */
    fun channelSettings(item: AdChannelItem): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, item.channel.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, item.channel.channelId)

    fun appNotificationSettings(packageName: String): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

    /** The first exported settings screen of [shortcut], else the app itself, else its notification page. */
    fun shortcutIntent(shortcut: AdShortcut): Intent {
        for (component in shortcut.components) {
            val name = android.content.ComponentName.unflattenFromString(component) ?: continue
            val info = runCatching { pm.getActivityInfo(name, 0) }.getOrNull() ?: continue
            if (info.exported && info.enabled) return Intent().setComponent(name)
        }
        return pm.getLaunchIntentForPackage(shortcut.packageName) ?: appNotificationSettings(shortcut.packageName)
    }

    // ---------- Debloat ----------

    /** Packages the ROM refused to remove, with the ROM build they were refused on (an update may lift it). */
    private fun blocked(): Set<String> {
        if (prefs.getString(BLOCKED_BUILD, null) != android.os.Build.FINGERPRINT) return emptySet()
        return prefs.getStringSet(BLOCKED, emptySet()).orEmpty()
    }

    private fun setBlocked(packages: Set<String>) =
        prefs.edit().putString(BLOCKED_BUILD, android.os.Build.FINGERPRINT).putStringSet(BLOCKED, packages).apply()

    private fun readDebloat(): List<DebloatItem> {
        val blocked = blocked()
        return DebloatCatalog.entries.mapNotNull { entry ->
            val info = runCatching { pm.getApplicationInfo(entry.packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES) }.getOrNull() ?: return@mapNotNull null
            val installed = info.flags and ApplicationInfo.FLAG_INSTALLED != 0
            DebloatItem(entry, installed, info.flags and ApplicationInfo.FLAG_SYSTEM != 0, installed && entry.packageName in blocked)
        }
    }

    fun remove(packages: Collection<String>) = runPackages(packages, remove = true)
    fun restore(packages: Collection<String>) = runPackages(packages, remove = false)

    private fun runPackages(packages: Collection<String>, remove: Boolean) = viewModelScope.launch {
        val targets = packages.filter { it in DebloatCatalog.byPackage }
        if (targets.isEmpty() || !requireShizuku()) return@launch
        mutable.update { it.copy(busy = true) }
        var ok = 0
        val failed = mutableListOf<String>()
        val refused = mutableSetOf<String>()
        var reason: String? = null
        for (pkg in targets) {
            var result = runCatching { container.executor.execute(if (remove) ToolkitCommands.remove(pkg) else ToolkitCommands.restore(pkg)) }.getOrNull()
            // HyperOS 4 / Android 17: `pm` refuses system apps for non-root; go through PackageInstaller instead.
            if (remove && result != null && ToolkitCommands.isRomRefusal("${result.stdout}\n${result.stderr}"))
                result = runCatching { container.executor.execute(ToolkitCommands.removeSystem(context.applicationInfo.sourceDir, pkg)) }.getOrNull() ?: result
            val installedNow = runCatching { pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES).flags and ApplicationInfo.FLAG_INSTALLED != 0 }.getOrDefault(false)
            if (result?.successful == true && installedNow != remove) { ok++; continue }
            failed += DebloatCatalog.byPackage[pkg]?.label?.toString() ?: pkg
            val output = result?.let { "${it.stdout}\n${it.stderr}" }.orEmpty()
            if (remove && result?.commandId == "debloat.remove_system" && output.contains("Failure [")) refused += pkg
            if (reason == null) reason = output.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }
                ?: if (result == null) t("mất kết nối quyền shell", "lost shell access") else null
        }
        if (remove) setBlocked(blocked() + refused) else setBlocked(blocked() - targets.toSet())
        val verb = if (remove) t("Đã gỡ", "Removed") else t("Đã khôi phục", "Restored")
        val message = when {
            failed.isEmpty() -> t("$verb $ok app", "$verb $ok apps")
            refused.size == failed.size -> t(
                "HyperOS từ chối gỡ ${refused.size} app (${reason ?: "?"}). Đã đánh dấu khoá trong danh sách.",
                "HyperOS refused to remove ${refused.size} apps (${reason ?: "?"}). They are now marked as locked.")
            else -> t("$verb $ok app; lỗi: ${failed.joinToString()}", "$verb $ok apps; failed: ${failed.joinToString()}") + (reason?.let { " ($it)" } ?: "")
        }
        mutable.update { it.copy(busy = false, debloat = readDebloat(), message = message) }
    }

    // ---------- Default apps ----------

    private fun readRoles(): List<DefaultAppRole> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        return listOf(
            DefaultAppRole(ToolkitCommands.ROLE_BROWSER, t("Trình duyệt", "Browser"), currentDefault(browser), choices(browser)),
            DefaultAppRole(ToolkitCommands.ROLE_HOME, t("Màn hình chính (launcher)", "Home screen (launcher)"), currentDefault(home), choices(home)),
        )
    }

    private fun currentDefault(intent: Intent): String? =
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }

    private fun choices(intent: Intent): List<DefaultAppChoice> =
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.distinct()
            .filter { it != context.packageName && it != "com.android.settings" }
            .map { DefaultAppChoice(it, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() }.getOrDefault(it)) }
            .sortedBy { it.label.lowercase() }

    fun setDefault(role: String, packageName: String) = viewModelScope.launch {
        val roleInfo = state.value.roles.firstOrNull { it.role == role } ?: return@launch
        if (roleInfo.choices.none { it.packageName == packageName } || !requireShizuku()) return@launch
        mutable.update { it.copy(busy = true) }
        val holders = runCatching { AssistantSwitch.parseHolders(container.executor.execute(ToolkitCommands.roleHolders(role)).stdout) }.getOrDefault(emptySet())
        val results = ToolkitCommands.setRole(role, packageName, holders).map { runCatching { container.executor.execute(it) }.getOrNull() }
        val nowHolders = runCatching { AssistantSwitch.parseHolders(container.executor.execute(ToolkitCommands.roleHolders(role)).stdout) }.getOrDefault(emptySet())
        val ok = results.lastOrNull()?.successful == true && packageName in nowHolders
        val label = roleInfo.choices.first { it.packageName == packageName }.label
        mutable.update {
            it.copy(busy = false, roles = readRoles(), message = if (ok) t("${roleInfo.title}: đã đặt $label", "${roleInfo.title}: set to $label") else t("Không đặt được $label, hãy thử trong Cài đặt hệ thống", "Could not set $label; try in the system Settings"))
        }
    }

    fun openDefaultAppsSettings(launch: (Intent) -> Unit) = launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))

    // ---------- Bank-safe mode ----------

    private fun readBankSafe(): BankSafeStatus {
        val resolver = context.contentResolver
        fun global(name: String) = runCatching { Settings.Global.getInt(resolver, name, 0) == 1 }.getOrDefault(false)
        return BankSafeStatus(global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED), global(Settings.Global.ADB_ENABLED), global("adb_wifi_enabled"))
    }

    private fun canWriteSecure() = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /**
     * Prefers the app's own WRITE_SECURE_SETTINGS (granted with the assistant guard) so it works without
     * Shizuku; otherwise asks Shizuku as its very last command; otherwise the caller opens the system screen.
     * @return false when the user has to switch it off by hand.
     */
    fun enableBankSafe(): Boolean {
        if (canWriteSecure()) {
            val resolver = context.contentResolver
            val done = ToolkitCommands.BANK_SAFE_SETTINGS.all { runCatching { Settings.Global.putInt(resolver, it, 0) }.getOrDefault(false) }
            mutable.update { it.copy(bankSafe = readBankSafe(), message = if (done) t("Đã tắt Tùy chọn nhà phát triển. App ngân hàng có thể mở bình thường", "Developer options are off. Banking apps can open normally") else t("Chưa tắt hết, hãy tắt tay trong Cài đặt", "Not everything was turned off; turn it off by hand in Settings")) }
            return done
        }
        if (!state.value.shizukuReady) return false
        viewModelScope.launch {
            // adb going down takes Shizuku with it, so the command may never report back.
            runCatching { container.executor.execute(ToolkitCommands.bankSafe()) }
            mutable.update { it.copy(shizukuReady = false, bankSafe = readBankSafe(), message = t("Đã tắt Tùy chọn nhà phát triển. Shizuku sẽ dừng, các thiết lập đã áp dụng vẫn giữ nguyên", "Developer options are off. Shizuku will stop; everything applied stays")) }
        }
        return true
    }

    private companion object {
        const val BLOCKED = "blocked_v2"
        const val BLOCKED_BUILD = "blocked_build"
    }

    private fun requireShizuku(): Boolean {
        if (state.value.shizukuReady) return true
        mutable.update { it.copy(message = t("Cần quyền shell: bật Gỡ lỗi không dây (đã ghép đôi) hoặc Shizuku ở Trang chủ", "Needs shell access: turn on Wireless debugging (paired) or Shizuku on Home")) }
        return false
    }
}
