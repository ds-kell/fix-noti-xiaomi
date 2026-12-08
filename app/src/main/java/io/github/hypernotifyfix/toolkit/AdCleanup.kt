package io.github.hypernotifyfix.toolkit

import io.github.hypernotifyfix.core.Txt
import io.github.hypernotifyfix.core.shell.PrivilegedCommand

/** A hidden "recommendations / ads" switch inside a Xiaomi app, opened directly. */
data class AdShortcut(
    val packageName: String,
    val title: Txt,
    /** What to switch off once the screen is open. */
    val hint: Txt,
    /** Tried in order (`package/class`, class may start with '.'); when none opens, the app itself is launched. */
    val components: List<String> = emptyList(),
)

object AdShortcuts {
    private val RECOMMEND = Txt("Tắt «Nhận đề xuất» / «Đề xuất cá nhân hoá»", "Turn off \"Receive recommendations\" / \"Personalised recommendations\"")
    val all = listOf(
        AdShortcut("com.miui.securitycenter", Txt("Bảo mật", "Security"), RECOMMEND,
            listOf("com.miui.securitycenter/com.miui.securityscan.ui.settings.SettingsActivity")),
        AdShortcut("com.miui.cleanmaster", Txt("Dọn dẹp", "Cleaner"), RECOMMEND,
            listOf("com.miui.cleanmaster/com.miui.optimizecenter.settings.SettingsActivity")),
        AdShortcut("com.xiaomi.market", Txt("Cửa hàng Xiaomi", "Xiaomi App Store"), Txt("Tắt đề xuất cá nhân hoá", "Turn off personalised recommendations"),
            listOf("com.xiaomi.market/.business_ui.settings.recommend.RecommendSettingsFragmentActivity")),
        AdShortcut("com.android.thememanager", Txt("Chủ đề", "Themes"), Txt("Tắt «Đề xuất» và quảng cáo trong cài đặt Chủ đề", "Turn off \"Recommendations\" and ads in Themes settings"),
            listOf("com.android.thememanager/.activity.ThemeSettingsActivity")),
        AdShortcut("com.miui.personalassistant", Txt("Màn hình bên trái", "Left screen"), Txt("Tắt gợi ý và nội dung đề xuất", "Turn off suggestions and recommended content"),
            listOf("com.miui.personalassistant/.service.aireco.setting.ui.RecommendationActivity", "com.miui.personalassistant/.settings.PASettingActivity")),
        AdShortcut("com.mi.android.globalFileexplorer", Txt("Quản lý tệp", "File Manager"), Txt("Cài đặt → Giới thiệu → tắt «Đề xuất»", "Settings → About → turn off \"Recommendations\"")),
        AdShortcut("com.miui.player", Txt("Mi Music", "Mi Music"), Txt("Cài đặt → Nâng cao → tắt «Nhận đề xuất»", "Settings → Advanced → turn off \"Receive recommendations\"")),
        AdShortcut("com.miui.videoplayer", Txt("Mi Video", "Mi Video"), Txt("Tài khoản → Cài đặt → tắt «Thông báo đề xuất»", "Account → Settings → turn off \"Recommendations\"")),
        AdShortcut("com.android.providers.downloads.ui", Txt("Tải xuống", "Downloads"), Txt("Menu ⋮ → Cài đặt → tắt «Hiển thị nội dung đề xuất»", "Menu ⋮ → Settings → turn off \"Show recommended content\"")),
        AdShortcut("com.mi.globalbrowser", Txt("Mi Browser", "Mi Browser"), Txt("Cài đặt → Nâng cao → tắt «Đề xuất» và thông báo đẩy", "Settings → Advanced → turn off \"Recommendations\" and push notifications")),
        AdShortcut("com.xiaomi.mipicks", Txt("GetApps", "GetApps"), Txt("Cài đặt → tắt «Đề xuất» và «Thông báo»", "Settings → turn off \"Recommendations\" and \"Notifications\"")),
    )
}

/** A notification channel of a preinstalled app that looks like marketing. */
data class AdChannel(val packageName: String, val channelId: String, val name: String, val importance: Int) {
    val muted get() = importance == 0
    val isPush get() = channelId.startsWith("mipush|")
}

object AdChannels {
    /**
     * `dumpsys notification` is ~1 MB, too big for one binder reply, so it is cut down on the phone to the
     * package headers and each channel's id/name and importance (~90 KB). The script is a constant.
     */
    fun scan() = PrivilegedCommand("ads.channels", listOf("sh", "-c",
        "dumpsys notification | grep -E '^ *(AppSettings: |NotificationChannel[{])' | " +
            "grep -oE \"AppSettings: [^ ]+ [(][0-9]+[)]|mId='[^']*', mName=[^,]*|mImportance=-?[0-9]+\""), 20_000)

    private val KEYWORDS = listOf("promo", "recommend", "marketing", "advert", "ad_push", "operation_push",
        "推荐", "推广", "广告", "营销", "活动")
    private val HEADER = Regex("""AppSettings: (\S+) \((\d+)\)""")
    private val CHANNEL = Regex("""mId='([^']*)', mName=(.*)""")
    private val IMPORTANCE = Regex("""mImportance=(-?\d+)""")

    fun looksLikeAd(channelId: String, name: String): Boolean {
        if (channelId.startsWith("mipush|")) return true
        val text = (channelId + " " + name).lowercase()
        return KEYWORDS.any { it in text }
    }

    /**
     * Ad-looking channels in the filtered dump. [isSystem] limits results to preinstalled apps: third-party
     * apps on China ROMs deliver real messages over `mipush|…` channels too (Outlook's new-mail channel).
     * Google Play services is left out; its "recommended" channels are account-security notices.
     */
    fun parse(output: String, isSystem: (String) -> Boolean): List<AdChannel> {
        val result = mutableListOf<AdChannel>()
        var pkg: String? = null
        var pending: Pair<String, String>? = null
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            val header = HEADER.matchEntire(line)
            if (header != null) { pkg = header.groupValues[1]; pending = null; continue }
            val channel = CHANNEL.matchEntire(line)
            if (channel != null) { pending = channel.groupValues[1] to channel.groupValues[2]; continue }
            val importance = IMPORTANCE.matchEntire(line) ?: continue
            val (id, name) = pending ?: continue
            pending = null
            val owner = pkg ?: continue
            if (owner != "com.google.android.gms" && looksLikeAd(id, name) && isSystem(owner)) result += AdChannel(owner, id, name, importance.groupValues[1].toInt())
        }
        return result.distinctBy { it.packageName to it.channelId }
    }
}
