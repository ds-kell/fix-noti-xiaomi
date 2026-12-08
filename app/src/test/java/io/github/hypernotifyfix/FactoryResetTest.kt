package io.github.hypernotifyfix

import io.github.hypernotifyfix.domain.FactoryReset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FactoryResetTest {
    @Test fun onlyKeysStillHoldingTheAppValueAreDeleted() {
        val current = mapOf("app_standby_enabled" to "0", "cached_apps_freezer" to "enabled", "mobile_data_always_on" to "1", "wifi_sleep_policy" to "2")
        val commands = FactoryReset.globalDefaults(current, rolledBack = setOf("global_wifi_never_sleep")).map { it.arguments }
        assertEquals(listOf(
            listOf("settings", "delete", "global", "app_standby_enabled"),
            listOf("settings", "delete", "global", "mobile_data_always_on"),
        ), commands)
    }

    @Test fun assistantLeftoversSkipXiaoAiAndClearForeignRecognizer() {
        val args = FactoryReset.assistantLeftovers(setOf("com.anthropic.claude", "com.miui.voiceassist"), xiaoAiHasRecognizer = false).map { it.arguments }
        assertTrue(args.none { "com.miui.voiceassist" in it })
        assertEquals(listOf("settings", "delete", "secure", "voice_recognition_service"), args.last())
        assertEquals(2, args.count { "com.anthropic.claude" in it })
    }

    @Test fun selfCleanupRevokesSecureSettingsLast() =
        assertEquals(listOf("pm", "revoke", "io.github.hypernotifyfix", "android.permission.WRITE_SECURE_SETTINGS"), FactoryReset.selfCleanup("io.github.hypernotifyfix").last().arguments)

    @Test(expected = IllegalArgumentException::class) fun rejectsShellText() { FactoryReset.reinstall("a.b; reboot") }
}
