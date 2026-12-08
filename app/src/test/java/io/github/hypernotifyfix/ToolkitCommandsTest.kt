package io.github.hypernotifyfix

import io.github.hypernotifyfix.toolkit.AdChannels
import io.github.hypernotifyfix.toolkit.AdShortcuts
import io.github.hypernotifyfix.toolkit.DebloatCatalog
import io.github.hypernotifyfix.toolkit.KeepAlivePresets
import io.github.hypernotifyfix.toolkit.Safety
import io.github.hypernotifyfix.toolkit.ToolkitCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolkitCommandsTest {
    @Test fun removeKeepsDataAndOnlyTargetsUserZero() =
        assertEquals(listOf("pm", "uninstall", "-k", "--user", "0", "com.miui.msa.global"), ToolkitCommands.remove("com.miui.msa.global").arguments)

    @Test fun restoreUsesInstallExisting() =
        assertEquals(listOf("cmd", "package", "install-existing", "com.miui.msa.global"), ToolkitCommands.restore("com.miui.msa.global").arguments)

    @Test(expected = IllegalArgumentException::class) fun rejectsShellText() { ToolkitCommands.remove("com.x; reboot") }
    @Test(expected = IllegalArgumentException::class) fun rejectsOtherRoles() { ToolkitCommands.roleHolders("android.app.role.SMS") }

    @Test fun setRoleRemovesOtherHoldersThenAdds() {
        val args = ToolkitCommands.setRole(ToolkitCommands.ROLE_BROWSER, "com.android.chrome", setOf("com.mi.globalbrowser", "com.android.chrome")).map { it.arguments }
        assertEquals(listOf(
            listOf("cmd", "role", "remove-role-holder", ToolkitCommands.ROLE_BROWSER, "com.mi.globalbrowser"),
            listOf("cmd", "role", "add-role-holder", ToolkitCommands.ROLE_BROWSER, "com.android.chrome"),
        ), args)
    }

    @Test fun bankSafeTurnsOffWirelessDebuggingFirst() {
        val script = ToolkitCommands.bankSafe().arguments.last()
        assertTrue(script.indexOf("adb_wifi_enabled") < script.indexOf("development_settings_enabled"))
    }

    @Test fun catalogHasNoDuplicatesAndNoCorePackages() {
        val names = DebloatCatalog.entries.map { it.packageName }
        assertEquals(names.size, names.toSet().size)
        val core = setOf("com.miui.home", "com.android.systemui", "com.android.settings", "com.miui.securitycenter", "com.android.phone",
            "com.google.android.gms", "com.miui.voiceassist", "com.android.contacts", "com.android.mms", "com.miui.powerkeeper", "com.xiaomi.xmsf")
        assertTrue(names.none { it in core })
        assertTrue(DebloatCatalog.entries.filter { it.safety == Safety.CAUTION }.all { it.note != null && it.note.vi.isNotBlank() && it.note.en.isNotBlank() })
    }

    @Test fun presetsHaveValidPackageNames() =
        assertTrue(KeepAlivePresets.all.flatMap { it.packages }.all { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) })

    private val dump = """
        AppSettings: com.android.thememanager (6101)
        mId='mipush|com.android.thememanager|109044', mName=装扮推...
        mImportance=3
        mId='download', mName=Dow...
        mImportance=2
        AppSettings: com.microsoft.office.outlook (10300)
        mId='mipush|com.microsoft.office.outlook|105986', mName=新邮件...
        mImportance=3
        AppSettings: com.instagram.android (10301)
        mId='ig_heads_up_comments', mName=Com...
        mImportance=4
        AppSettings: com.xiaomi.market (10120)
        mId='market_promotion', mName=Pro...
        mImportance=0
        AppSettings: com.google.android.gms (10136)
        mId='Auto lock promo', mName=The...
        mImportance=2
    """.trimIndent()

    @Test fun adChannelsOnlyFromSystemAppsAndKeepImportance() {
        val system = setOf("com.android.thememanager", "com.xiaomi.market", "com.google.android.gms")
        val found = AdChannels.parse(dump) { it in system }
        assertEquals(listOf("mipush|com.android.thememanager|109044" to 3, "market_promotion" to 0), found.map { it.channelId to it.importance })
        assertTrue(found[1].muted && found[0].isPush)
    }

    @Test fun headsUpIsNotAnAd() = assertTrue(!AdChannels.looksLikeAd("ig_heads_up_comments", "Com..."))

    @Test fun scanScriptIsConstant() = assertEquals(listOf("sh", "-c"), AdChannels.scan().arguments.take(2))

    @Test fun shortcutsAreWellFormed() {
        val pkg = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
        assertTrue(AdShortcuts.all.all { s -> s.packageName.matches(pkg) && s.components.all { it.startsWith(s.packageName + "/") } })
    }
}
