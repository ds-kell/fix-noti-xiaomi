package io.github.hypernotifyfix.domain

import io.github.hypernotifyfix.core.shell.PrivilegedCommand

/** A global setting the notification fix may change, and the value it writes. */
data class GlobalTweak(val operationId: String, val key: String, val target: String)

/**
 * Shell steps behind "Khôi phục mọi thay đổi": everything the app can change, put back, for when a
 * banking app refuses the phone. Exact backups are rolled back first (by the caller); these cover what
 * has no backup. Package names come from PackageManager or the app's own records only.
 */
object FactoryReset {
    val GLOBAL_TWEAKS = listOf(
        GlobalTweak("global_app_standby_off", "app_standby_enabled", "0"),
        GlobalTweak("global_cached_apps_freezer_off", "cached_apps_freezer", "disabled"),
        GlobalTweak("global_mobile_data_always_on", "mobile_data_always_on", "1"),
        GlobalTweak("global_wifi_never_sleep", "wifi_sleep_policy", "2"),
    )
    private val PACKAGE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
    private fun checked(pkg: String) = pkg.also { require(it.matches(PACKAGE)) { "invalid package" } }

    /** Deleting a key gives the system default back. Only keys still holding the app's value are touched. */
    fun globalDefaults(current: Map<String, String?>, rolledBack: Set<String>): List<PrivilegedCommand> =
        GLOBAL_TWEAKS.filter { it.operationId !in rolledBack && current[it.key] == it.target }
            .map { PrivilegedCommand("reset.global_${it.key}", listOf("settings", "delete", "global", it.key)) }

    fun reinstall(packageName: String) = PrivilegedCommand("reset.reinstall", listOf("cmd", "package", "install-existing", checked(packageName)), 15_000)

    /**
     * After switching back to Xiao AI: the background pop-up ops granted to the previous assistants, and the
     * recogniser when Xiao AI has none of its own (a third-party one, e.g. Claude's, would otherwise stay).
     */
    fun assistantLeftovers(previousHolders: Set<String>, xiaoAiHasRecognizer: Boolean): List<PrivilegedCommand> = buildList {
        (previousHolders - AssistantSwitch.XIAO_AI).forEach { pkg ->
            listOf("10021", "10020").forEach { op -> add(PrivilegedCommand("reset.assistant_popup_$op", listOf("cmd", "appops", "set", checked(pkg), op, "default"))) }
        }
        if (!xiaoAiHasRecognizer) add(PrivilegedCommand("reset.recognizer", listOf("settings", "delete", "secure", "voice_recognition_service")))
    }

    /**
     * The app's own permissions (its whitelist entries are reset with the other packages). Revoking WRITE_SECURE_SETTINGS comes last: it is what lets the app change
     * secure settings without Shizuku.
     */
    fun selfCleanup(selfPackage: String): List<PrivilegedCommand> = buildList {
        val self = checked(selfPackage)
        add(PrivilegedCommand("reset.self_overlay", listOf("cmd", "appops", "set", self, "SYSTEM_ALERT_WINDOW", "default")))
        add(PrivilegedCommand("reset.self_secure_settings", listOf("pm", "revoke", self, "android.permission.WRITE_SECURE_SETTINGS")))
    }
}
