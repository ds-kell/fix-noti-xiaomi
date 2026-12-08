package io.github.hypernotifyfix.toolkit

import io.github.hypernotifyfix.core.t
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Indigo = Color(0xFF4F46E5)
private val Mint = Color(0xFF10B981)
private val Amber = Color(0xFF9A6700)
private val Rose = Color(0xFFE11D48)

/**
 * "Công cụ" tab: bank-safe mode, debloat, ads, default apps and the power-key assistant ([assistant],
 * which lives with the main view model).
 */
@Composable
fun ToolkitScreen(vm: ToolkitViewModel, assistant: @Composable () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    fun open(intent: Intent) = try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    var confirm by remember { mutableStateOf<Pair<Boolean, List<DebloatItem>>?>(null) }
    var picking by remember { mutableStateOf<DefaultAppRole?>(null) }
    var info by remember { mutableStateOf<DebloatItem?>(null) }
    var askBankSafe by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("Công cụ HyperOS", "HyperOS tools"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(t("Gỡ app rác, tắt quảng cáo, đổi app mặc định. Không cần root, mọi thứ hoàn tác được.", "Remove bloatware, turn off ads, change default apps. No root, and everything can be undone."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!state.shizukuReady && !state.loading) item {
            Note(Icons.Outlined.Info, Indigo, t("Chưa có quyền shell", "No shell access yet"), t("Xem được trạng thái, nhưng muốn gỡ, khôi phục hay đổi mặc định thì cần kết nối quyền shell ở Trang chủ. Làm xong thì bật chế độ an toàn cho app ngân hàng.", "You can see the status, but removing, restoring or changing defaults needs shell access (Home). When done, turn on bank-safe mode."))
        }
        item { BankSafeCard(state, onTurnOff = { askBankSafe = true }, onOpen = { open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }) }

        item { SectionTitle(t("Gỡ app rác", "Remove bloatware")) }
        DebloatGroup.entries.forEach { group ->
            val items = state.debloat.filter { it.entry.group == group }
            if (items.isNotEmpty()) item(key = group.name) {
                DebloatCard(group, items, state.busy,
                    onRemove = { confirm = true to it },
                    onRestore = { confirm = false to it },
                    onInfo = { info = it })
            }
        }
        if (!state.loading && state.debloat.isEmpty()) item {
            Note(Icons.Outlined.CheckCircle, Mint, t("Không thấy app rác nào trong danh sách", "No bloatware from the list found"), t("Máy này không có app nào trong danh mục, hoặc bạn đã gỡ hết.", "This phone has none of the listed apps, or you already removed them all."))
        }

        item { SectionTitle(t("Quảng cáo", "Ads")) }
        item { AdsCard(state, onScan = vm::scanAdChannels,
            onChannel = { item -> try { context.startActivity(vm.channelSettings(item).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { open(vm.appNotificationSettings(item.channel.packageName)) } },
            onShortcut = { open(vm.shortcutIntent(it)) }) }
        item { SectionTitle(t("App mặc định & trợ lý", "Default apps & assistant")) }
        item { DefaultAppsCard(state, onPick = { picking = it }, onSystem = { vm.openDefaultAppsSettings(::open) }) }
        item { assistant() }
        item { Spacer(Modifier.height(24.dp)) }
    }

    confirm?.let { (remove, items) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            icon = { Icon(if (remove) Icons.Outlined.DeleteSweep else Icons.Outlined.Restore, null, tint = if (remove) Rose else Mint) },
            title = { Text(if (remove) t("Gỡ ${items.size} app?", "Remove ${items.size} apps?") else t("Khôi phục ${items.size} app?", "Restore ${items.size} apps?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (remove) t("Gỡ cho người dùng hiện tại, dữ liệu được giữ lại. App hệ thống khôi phục được bằng một nút; app không phải hệ thống thì phải cài lại từ cửa hàng.", "Removed for the current user, data is kept. System apps come back with one tap; other apps must be reinstalled from a store.") else t("Cài lại các app hệ thống đã gỡ từ bản có sẵn trong máy.", "Reinstalls the removed system apps from the copy already on the phone."), style = MaterialTheme.typography.bodySmall)
                    items.take(8).forEach { Text("• ${it.entry.label}", style = MaterialTheme.typography.bodySmall) }
                    if (items.size > 8) Text(t("… và ${items.size - 8} app khác", "… and ${items.size - 8} more"), style = MaterialTheme.typography.bodySmall)
                    items.filter { it.entry.safety == Safety.CAUTION }.forEach { Text("⚠ ${it.entry.label}: ${it.entry.note}", style = MaterialTheme.typography.bodySmall, color = Amber) }
                }
            },
            confirmButton = { Button({ val pk = items.map { it.entry.packageName }; confirm = null; if (remove) vm.remove(pk) else vm.restore(pk) }) { Text(if (remove) t("Gỡ", "Remove") else t("Khôi phục", "Restore")) } },
            dismissButton = { TextButton({ confirm = null }) { Text(t("Hủy", "Cancel")) } },
        )
    }

    info?.let { DebloatInfoDialog(it) { info = null } }

    picking?.let { role ->
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(role.title) },
            text = {
                Column {
                    if (role.role == ToolkitCommands.ROLE_HOME) Text(t("HyperOS có thể tắt cử chỉ vuốt toàn màn hình với launcher bên thứ ba.", "HyperOS may disable full-screen gestures with a third-party launcher."), style = MaterialTheme.typography.bodySmall, color = Amber, modifier = Modifier.padding(bottom = 8.dp))
                    role.choices.forEach { choice ->
                        Row(Modifier.fillMaxWidth().clickable { picking = null; vm.setDefault(role.role, choice.packageName) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = choice.packageName == role.current, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(choice.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ picking = null }) { Text(t("Đóng", "Close")) } },
        )
    }

    if (askBankSafe) AlertDialog(
        onDismissRequest = { askBankSafe = false },
        icon = { Icon(Icons.Outlined.AccountBalance, null, tint = Mint) },
        title = { Text(t("Bật chế độ an toàn cho app ngân hàng?", "Turn on bank-safe mode?")) },
        text = { Text(t("Tắt Gỡ lỗi USB, Gỡ lỗi không dây và Tùy chọn nhà phát triển. Shizuku sẽ dừng, nhưng mọi thứ đã áp dụng (sửa thông báo, app đã gỡ, trợ lý AI, app mặc định) vẫn giữ nguyên. Muốn thay đổi thêm thì bật lại Gỡ lỗi không dây và Shizuku.", "Turns off USB debugging, Wireless debugging and Developer options. Shizuku will stop, but everything already applied (notification fixes, removed apps, AI assistant, default apps) stays. To change more later, turn Wireless debugging and Shizuku back on.")) },
        confirmButton = { Button({ askBankSafe = false; if (!vm.enableBankSafe()) open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }) { Text(t("Tắt ngay", "Turn off now")) } },
        dismissButton = { TextButton({ askBankSafe = false }) { Text(t("Để sau", "Later")) } },
    )

    LaunchedEffect(Unit) { vm.refresh() }
}

@Composable
private fun BankSafeCard(state: ToolkitState, onTurnOff: () -> Unit, onOpen: () -> Unit) {
    val status = state.bankSafe ?: return
    val color = if (status.safe) Mint else Amber
    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = .08f)), border = BorderStroke(1.dp, color.copy(alpha = .3f)), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.AccountBalance, null, tint = color)
                Text(if (status.safe) t("App ngân hàng dùng được", "Banking apps can run") else t("App ngân hàng có thể bị chặn", "Banking apps may be blocked"), fontWeight = FontWeight.Bold)
            }
            if (status.safe) Text(t("Tùy chọn nhà phát triển đang tắt. Máy không root, các thay đổi vẫn giữ nguyên.", "Developer options are off. The phone is not rooted and your changes stay in place."), style = MaterialTheme.typography.bodySmall)
            else {
                Text(t("Nhiều app ngân hàng từ chối mở khi các mục này đang bật:", "Many banking apps refuse to open while these are on:"), style = MaterialTheme.typography.bodySmall)
                listOf(t("Tùy chọn nhà phát triển", "Developer options") to status.developerOptions, t("Gỡ lỗi USB", "USB debugging") to status.usbDebugging, t("Gỡ lỗi không dây (Shizuku)", "Wireless debugging (Shizuku)") to status.wirelessDebugging)
                    .filter { it.second }.forEach { Text(t("• ${it.first}: đang bật", "• ${it.first}: on"), style = MaterialTheme.typography.bodySmall) }
                Text(t("Dùng xong công cụ thì tắt đi. Mọi thiết lập đã áp dụng vẫn được giữ.", "Turn them off when you are done. Everything applied is kept."), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onTurnOff) { Text(t("Tắt ngay", "Turn off now")) }
                    OutlinedButton(onOpen) { Text(t("Mở cài đặt", "Open settings")) }
                }
            }
        }
    }
}

@Composable
private fun DebloatCard(group: DebloatGroup, items: List<DebloatItem>, busy: Boolean, onRemove: (List<DebloatItem>) -> Unit, onRestore: (List<DebloatItem>) -> Unit, onInfo: (DebloatItem) -> Unit) {
    var picked by rememberSaveable(group) { mutableStateOf(setOf<String>()) }
    var expanded by rememberSaveable(group) { mutableStateOf(group == DebloatGroup.ADS) }
    val installed = items.filter { it.installed }
    val removable = installed.filter { !it.blocked }
    val locked = installed.filter { it.blocked }
    val removed = items.filter { !it.installed }
    // A package that got removed or locked since it was ticked must not stay ticked.
    val livePicked = picked.filter { pkg -> removable.any { it.entry.packageName == pkg } }.toSet()
    val icon = when (group) { DebloatGroup.ADS -> Icons.Outlined.Block; DebloatGroup.BLOAT -> Icons.Outlined.CleaningServices; DebloatGroup.CHINA -> Icons.Outlined.Language }
    ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, tint = Indigo)
                Column(Modifier.weight(1f)) {
                    Text(group.title.toString(), fontWeight = FontWeight.Bold)
                    Text(buildList {
                        add(t("${removable.size} gỡ được", "${removable.size} removable"))
                        if (locked.isNotEmpty()) add(t("${locked.size} bị khoá", "${locked.size} locked"))
                        add(t("${removed.size} đã gỡ", "${removed.size} removed"))
                    }.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            Text(group.subtitle.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val safeRemovable = removable.filter { it.entry.safety == Safety.SAFE }
            if (!expanded) {
                if (safeRemovable.isNotEmpty()) FilledTonalButton({ onRemove(safeRemovable) }, enabled = !busy) { Text(t("Gỡ ${safeRemovable.size} mục an toàn", "Remove ${safeRemovable.size} safe items")) }
                return@Column
            }
            if (locked.isNotEmpty()) Surface(color = Amber.copy(alpha = .08f), shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Lock, null, tint = Amber, modifier = Modifier.size(18.dp))
                    Text(t("HyperOS trên máy này chặn gỡ app hệ thống bằng quyền shell, chỉ root mới gỡ được. Với app quảng cáo, dùng mục «Tắt quảng cáo» bên dưới.", "This phone's HyperOS blocks removing system apps with shell access; only root can. For ad apps, use \"Turn off ads\" below."), style = MaterialTheme.typography.labelSmall, color = Amber)
                }
            }
            items.forEach { item ->
                val pkg = item.entry.packageName
                val canPick = item.installed && !item.blocked
                Row(Modifier.fillMaxWidth().clickable(enabled = canPick) { picked = if (pkg in livePicked) livePicked - pkg else livePicked + pkg }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        !item.installed -> Icon(Icons.Outlined.CheckCircle, t("Đã gỡ", "Removed"), tint = Mint, modifier = Modifier.padding(horizontal = 12.dp).size(24.dp))
                        item.blocked -> Icon(Icons.Outlined.Lock, t("Bị HyperOS khoá", "Locked by HyperOS"), tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 12.dp).size(22.dp))
                        else -> Checkbox(checked = pkg in livePicked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.entry.label.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = if (item.blocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        when {
                            !item.installed -> Text(t("Đã gỡ khỏi máy", "Removed from the phone"), style = MaterialTheme.typography.labelSmall, color = Mint)
                            item.blocked -> Text(t("HyperOS không cho gỡ", "HyperOS won't remove it"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            item.entry.safety == Safety.CAUTION -> Text(t("⚠ Đọc kỹ trước khi gỡ", "⚠ Read before removing"), style = MaterialTheme.typography.labelSmall, color = Amber)
                        }
                    }
                    IconButton({ onInfo(item) }) { Icon(Icons.Outlined.Info, t("Đây là app gì?", "What is this app?"), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (!item.installed) TextButton({ onRestore(listOf(item)) }, enabled = !busy) { Text(t("Khôi phục", "Restore")) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (livePicked.isNotEmpty()) Button({ onRemove(removable.filter { it.entry.packageName in livePicked }); picked = emptySet() }, enabled = !busy) { Text(t("Gỡ ${livePicked.size} app", "Remove ${livePicked.size} apps")) }
                else if (safeRemovable.isNotEmpty()) FilledTonalButton({ onRemove(safeRemovable) }, enabled = !busy) { Text(t("Gỡ ${safeRemovable.size} mục an toàn", "Remove ${safeRemovable.size} safe items")) }
                if (removed.size > 1) OutlinedButton({ onRestore(removed) }, enabled = !busy) { Text(t("Khôi phục tất cả", "Restore all")) }
            }
        }
    }
}

@Composable
private fun DebloatInfoDialog(item: DebloatItem, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Outlined.Info, null, tint = Indigo) },
    title = { Text(item.entry.label.toString()) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.entry.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text((DebloatCatalog.about(item.entry.packageName) ?: item.entry.label).toString(), style = MaterialTheme.typography.bodyMedium)
            item.entry.note?.let { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = Amber) }
            Text(when {
                !item.installed -> t("Trạng thái: đã gỡ cho người dùng này. Bấm Khôi phục để cài lại từ bản có sẵn trong máy.", "Status: removed for this user. Tap Restore to reinstall it from the copy on the phone.")
                item.blocked -> t("Trạng thái: HyperOS chặn gỡ app hệ thống này bằng quyền shell. Chỉ máy đã root mới gỡ được.", "Status: HyperOS blocks removing this system app with shell access. Only a rooted phone can remove it.")
                item.system -> t("Trạng thái: app hệ thống, gỡ xong có thể khôi phục bằng một nút.", "Status: a system app; after removing it, one tap brings it back.")
                else -> t("Trạng thái: không phải app hệ thống. Gỡ xong muốn dùng lại phải cài từ cửa hàng.", "Status: not a system app. After removing it, reinstall it from a store to use it again.")
            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(t("Đóng", "Close")) } },
)

@Composable
private fun AdsCard(state: ToolkitState, onScan: () -> Unit, onChannel: (AdChannelItem) -> Unit, onShortcut: (AdShortcut) -> Unit) = ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Campaign, null, tint = Indigo)
            Text(t("Tắt quảng cáo mà không gỡ app", "Turn off ads without removing apps"), fontWeight = FontWeight.Bold)
        }
        Text(t("Tắt riêng các kênh thông báo khuyến mãi và công tắc «đề xuất» ẩn sâu trong app hệ thống. App vẫn chạy và cập nhật bình thường.", "Switch off only the promotional notification channels and the \"recommendations\" switches buried in system apps. The apps keep working and updating."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text(t("Kênh thông báo quảng cáo", "Promotional notification channels"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        val channels = state.adChannels
        when {
            channels == null -> Text(if (state.shizukuReady) t("Đang quét…", "Scanning…") else t("Cần quyền shell để quét kênh thông báo.", "Scanning channels needs shell access."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            channels.isEmpty() -> Text(t("Không thấy kênh quảng cáo nào trong app hệ thống.", "No promotional channels found in system apps."), style = MaterialTheme.typography.bodySmall, color = Mint)
            else -> {
                val open = channels.count { !it.channel.muted }
                Text(if (open == 0) t("Đã tắt hết ${channels.size} kênh.", "All ${channels.size} channels are off.") else t("Gạt công tắc: Android mở trang của kênh đó, tắt nó ở đó rồi quay lại.", "Flip a switch: Android opens that channel's page; turn it off there and come back."), style = MaterialTheme.typography.bodySmall, color = if (open == 0) Mint else MaterialTheme.colorScheme.onSurfaceVariant)
                channels.forEach { item ->
                    // On = the promotional channel still posts. Apps can't change another app's channel, so the switch opens the system page.
                    Row(Modifier.fillMaxWidth().clickable { onChannel(item) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(item.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Switch(checked = !item.channel.muted, onCheckedChange = { onChannel(item) })
                    }
                }
            }
        }
        if (state.shizukuReady && channels != null) TextButton(onScan, enabled = !state.busy) { Text(t("Quét lại", "Scan again")) }

        if (state.adShortcuts.isNotEmpty()) {
            Text(t("Công tắc «đề xuất» ẩn", "Hidden \"recommendations\" switches"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            state.adShortcuts.forEach { shortcut ->
                Row(Modifier.fillMaxWidth().clickable { onShortcut(shortcut) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(shortcut.title.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(shortcut.hint.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.ChevronRight, t("Mở", "Open"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DefaultAppsCard(state: ToolkitState, onPick: (DefaultAppRole) -> Unit, onSystem: () -> Unit) = ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.SwapHoriz, null, tint = Indigo)
            Text(t("App mặc định", "Default apps"), fontWeight = FontWeight.Bold)
        }
        Text(t("Đặt trình duyệt và launcher mặc định, kể cả khi HyperOS khoá lựa chọn.", "Set the default browser and launcher, even when HyperOS locks the choice."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.roles.forEach { role ->
            val current = role.choices.firstOrNull { it.packageName == role.current }?.label ?: t("Chưa chọn", "Not set")
            Row(Modifier.fillMaxWidth().clickable(enabled = role.choices.isNotEmpty() && !state.busy) { onPick(role) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(role.title, fontWeight = FontWeight.Medium)
                    Text(current, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(t("Đổi", "Change"), color = Indigo, fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(onSystem) { Text(t("Mở cài đặt app mặc định của hệ thống", "Open the system default apps settings")) }
    }
}

@Composable
private fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

/** "Undo every change", shown in Settings. [onResetAll] gets whether to turn developer options off afterwards. */
@Composable
fun ResetSection(shellReady: Boolean, busy: Boolean, onResetAll: (turnOffDeveloperOptions: Boolean) -> Unit) {
    var askReset by rememberSaveable { mutableStateOf(false) }
    ResetCard(shellReady, busy) { askReset = true }
    if (askReset) {
        var turnOff by rememberSaveable { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { askReset = false },
            icon = { Icon(Icons.Outlined.SettingsBackupRestore, null, tint = Rose) },
            title = { Text(t("Khôi phục mọi thay đổi?", "Undo every change?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("Đưa máy về như trước khi dùng HyperOS Toolkit:", "Puts the phone back the way it was before HyperOS Toolkit:"), style = MaterialTheme.typography.bodySmall)
                    listOf(
                        t("Mọi app đã tối ưu thông báo về chế độ chạy nền mặc định", "Every app optimised for notifications back to default background rules"),
                        t("Thiết lập hệ thống (chờ ứng dụng, đóng băng app, dữ liệu di động) về mặc định", "System settings (app standby, app freezer, mobile data) back to defaults"),
                        t("Cài lại các app rác đã gỡ", "Reinstall the removed bloatware"),
                        t("Nút nguồn quay về Xiao AI", "Power key back to Xiao AI"),
                        t("Gỡ MILLET helper, tắt các dịch vụ giữ nền của app", "Remove the MILLET helper, stop the app's keep-alive services"),
                        t("Thu hồi quyền sửa cài đặt bảo mật và quyền hiển thị đè của app", "Revoke the app's secure-settings and draw-over-apps permissions"),
                    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    Text(t("Không đổi: trình duyệt/launcher mặc định bạn đã chọn, và các app khác bạn tự cài (Shizuku, auto clicker…). App ngân hàng có thể chặn vì chính các app đó.", "Unchanged: the browser/launcher you picked, and other apps you installed yourself (Shizuku, auto clickers…). Banking apps may block the phone because of those."), style = MaterialTheme.typography.bodySmall, color = Amber)
                    Row(Modifier.fillMaxWidth().clickable { turnOff = !turnOff }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = turnOff, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(t("Xong thì tắt Tùy chọn nhà phát triển (quyền shell sẽ dừng)", "Then turn off Developer options (shell access stops)"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { Button({ askReset = false; onResetAll(turnOff) }, colors = ButtonDefaults.buttonColors(containerColor = Rose)) { Text(t("Khôi phục", "Undo all")) } },
            dismissButton = { TextButton({ askReset = false }) { Text(t("Hủy", "Cancel")) } },
        )
    }

}

@Composable
private fun ResetCard(shizukuReady: Boolean, busy: Boolean, onReset: () -> Unit) = Card(
    colors = CardDefaults.cardColors(containerColor = Rose.copy(alpha = .05f)), border = BorderStroke(1.dp, Rose.copy(alpha = .25f)), shape = RoundedCornerShape(18.dp),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.SettingsBackupRestore, null, tint = Rose)
            Text(t("Khôi phục mọi thay đổi", "Undo every change"), fontWeight = FontWeight.Bold)
        }
        Text(t("Hoàn tác tất cả những gì app đã làm với máy: sửa thông báo, app đã gỡ, trợ lý AI, quyền của app. Dùng khi app ngân hàng báo thiết bị không an toàn.", "Undoes everything the app did to the phone: notification fixes, removed apps, AI assistant, the app's permissions. Use it when a banking app says the device is unsafe."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!shizukuReady) Text(t("Cần quyền shell (Gỡ lỗi không dây hoặc Shizuku).", "Needs shell access (Wireless debugging or Shizuku)."), style = MaterialTheme.typography.labelMedium, color = Amber)
        OutlinedButton(onReset, enabled = shizukuReady && !busy, border = BorderStroke(1.dp, Rose.copy(alpha = .6f))) { Text(t("Khôi phục…", "Undo all…"), color = Rose) }
    }
}

@Composable
private fun Note(icon: ImageVector, color: Color, title: String, text: String) = Surface(color = color.copy(alpha = .08f), shape = RoundedCornerShape(18.dp)) {
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = color)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}
