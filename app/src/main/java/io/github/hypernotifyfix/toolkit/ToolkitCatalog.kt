package io.github.hypernotifyfix.toolkit

import io.github.hypernotifyfix.core.Txt
import io.github.hypernotifyfix.core.shell.PrivilegedCommand

enum class DebloatGroup(val title: Txt, val subtitle: Txt) {
    ADS(Txt("Quảng cáo & thu thập dữ liệu", "Ads & data collection"), Txt("Gỡ MSA và các dịch vụ này là tắt phần lớn quảng cáo trong app hệ thống", "Removing MSA and these services turns off most ads in system apps")),
    BLOAT(Txt("App Xiaomi ít dùng", "Rarely used Xiaomi apps"), Txt("App cài sẵn mà nhiều người không dùng tới", "Preinstalled apps many people never use")),
    CHINA(Txt("App Trung Quốc cài sẵn", "Preinstalled Chinese apps"), Txt("Thường có trên máy xách tay bản Trung Quốc", "Usually found on China-ROM phones")),
}

/** SAFE: widely removed by the community without side effects. CAUTION: removable, but read [note] first. */
enum class Safety { SAFE, CAUTION }

data class DebloatEntry(val packageName: String, val label: Txt, val group: DebloatGroup, val safety: Safety = Safety.SAFE, val note: Txt? = null)

/**
 * Curated list for HyperOS / MIUI. Only packages that are present on the device are shown.
 * Never add launchers, Security, Settings, SystemUI, Phone, Contacts, Messages, the input method
 * a user is likely to rely on without a warning, or anything the framework binds to at boot.
 */
object DebloatCatalog {
    private val KEYBOARD = Txt("Là bàn phím: cài và chọn bàn phím khác (ví dụ Gboard) trước khi gỡ", "A keyboard: install and switch to another one (e.g. Gboard) before removing")
    val entries = listOf(
        DebloatEntry("com.miui.msa.global", Txt("MSA – dịch vụ quảng cáo (quốc tế)", "MSA – ad service (global)"), DebloatGroup.ADS),
        DebloatEntry("com.miui.systemAdSolution", Txt("MSA – dịch vụ quảng cáo (Trung Quốc)", "MSA – ad service (China)"), DebloatGroup.ADS),
        DebloatEntry("com.miui.analytics", Txt("Analytics – thu thập dữ liệu sử dụng", "Analytics – usage data collection"), DebloatGroup.ADS),
        DebloatEntry("com.miui.daemon", Txt("MIUI Daemon – gửi thống kê", "MIUI Daemon – sends statistics"), DebloatGroup.ADS, Safety.CAUTION, Txt("Một số máy dùng cho báo cáo hiệu năng; gỡ không ảnh hưởng chức năng chính", "Some phones use it for performance reports; removing it does not affect core features")),
        DebloatEntry("com.xiaomi.mipicks", Txt("GetApps – gợi ý cài app", "GetApps – app install suggestions"), DebloatGroup.ADS),
        DebloatEntry("com.miui.android.fashiongallery", Txt("Hình nền màn khoá tự đổi (có quảng cáo)", "Lock screen wallpaper carousel (shows ads)"), DebloatGroup.ADS),
        DebloatEntry("com.miui.hybrid", Txt("Quick Apps", "Quick Apps"), DebloatGroup.ADS),
        DebloatEntry("com.miui.hybrid.accessory", Txt("Quick Apps – phụ kiện", "Quick Apps – accessory"), DebloatGroup.ADS),
        DebloatEntry("com.miui.newhome", Txt("Bảng tin trên màn hình chính", "Home screen news feed"), DebloatGroup.ADS),
        DebloatEntry("com.facebook.services", Txt("Facebook Services", "Facebook Services"), DebloatGroup.ADS),
        DebloatEntry("com.facebook.system", Txt("Facebook App Installer", "Facebook App Installer"), DebloatGroup.ADS),
        DebloatEntry("com.facebook.appmanager", Txt("Facebook App Manager", "Facebook App Manager"), DebloatGroup.ADS),

        DebloatEntry("com.miui.videoplayer", Txt("Mi Video", "Mi Video"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.player", Txt("Mi Music", "Mi Music"), DebloatGroup.BLOAT),
        DebloatEntry("com.mi.globalbrowser", Txt("Mi Browser", "Mi Browser"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Đặt trình duyệt khác làm mặc định trước", "Set another browser as default first")),
        DebloatEntry("com.android.browser", Txt("Trình duyệt Xiaomi (bản Trung Quốc)", "Xiaomi Browser (China)"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Đặt trình duyệt khác làm mặc định trước", "Set another browser as default first")),
        DebloatEntry("com.miui.yellowpage", Txt("Trang vàng – danh bạ doanh nghiệp", "Yellow Pages – business directory"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.glgm", Txt("Games", "Games"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.gamecenter", Txt("Trung tâm game", "Game Center"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.bugreport", Txt("Góp ý & báo lỗi", "Feedback & bug report"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.compass", Txt("La bàn", "Compass"), DebloatGroup.BLOAT),
        DebloatEntry("com.duokan.phone.remotecontroller", Txt("Mi Remote (điều khiển hồng ngoại)", "Mi Remote (IR remote control)"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.virtualsim", Txt("Mi Mobile / SIM ảo", "Mi Mobile / virtual SIM"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.vipaccount", Txt("Cộng đồng Xiaomi", "Xiaomi Community"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.shop", Txt("Xiaomi Mall", "Xiaomi Mall"), DebloatGroup.BLOAT),
        DebloatEntry("com.mipay.wallet", Txt("Ví Mi Pay", "Mi Pay wallet"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Cần cho thẻ NFC/xe buýt ở Trung Quốc", "Needed for NFC transit cards in China")),
        DebloatEntry("com.mi.android.globalminusscreen", Txt("App Vault (màn hình bên trái)", "App Vault (left screen)"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Mất màn hình tiện ích khi vuốt sang trái", "You lose the widget screen on the left")),
        DebloatEntry("com.miui.personalassistant", Txt("Màn hình tiện ích bên trái", "Left widget screen"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Mất màn hình tiện ích khi vuốt sang trái", "You lose the widget screen on the left")),
        DebloatEntry("com.miui.cleanmaster", Txt("Dọn dẹp (có quảng cáo)", "Cleaner (shows ads)"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Nút Dọn dẹp trong app Bảo mật sẽ không mở được", "The Cleaner button in the Security app will stop working")),
        DebloatEntry("com.xiaomi.market", Txt("Cửa hàng Xiaomi", "Xiaomi App Store"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Bản Trung Quốc dùng nó để cập nhật app hệ thống", "China ROMs use it to update system apps")),
        DebloatEntry("com.netflix.partner.activation", Txt("Netflix kích hoạt sẵn", "Netflix preinstall activation"), DebloatGroup.BLOAT),
        DebloatEntry("com.netflix.mediaclient", Txt("Netflix", "Netflix"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.touchassistant", Txt("Quả cầu nổi (Quick Ball)", "Quick Ball (floating button)"), DebloatGroup.BLOAT),
        DebloatEntry("com.miui.phrase", Txt("Cụm từ nhanh", "Quick phrases"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.mtb", Txt("Công cụ gỡ lỗi modem", "Modem debug tools"), DebloatGroup.BLOAT),
        DebloatEntry("com.xiaomi.aiasst.vision", Txt("Trợ lý AI hình ảnh", "Visual AI assistant"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Mất hộp công cụ AI (trích chữ, dịch màn hình)", "You lose the AI toolbox (text extraction, screen translation)")),
        DebloatEntry("com.xiaomi.aiservice", Txt("Dịch vụ AI Xiaomi", "Xiaomi AI service"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Một số tính năng AI của HyperOS sẽ không chạy", "Some HyperOS AI features will stop working")),
        DebloatEntry("com.xiaomi.joyose", Txt("Joyose – hồ sơ game & nhiệt", "Joyose – game & thermal profiles"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Game có thể chạy khác đi (ít giới hạn hơn nhưng máy nóng hơn)", "Games may behave differently (fewer limits, but the phone runs hotter)")),
        DebloatEntry("com.xiaomi.ugd", Txt("Cập nhật driver GPU", "GPU driver updates"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Không nhận driver GPU mới qua mạng nữa", "You stop getting GPU driver updates over the air")),
        DebloatEntry("com.miui.cotaservice", Txt("Cập nhật cấu hình nhà mạng", "Carrier config updates"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Không nhận cấu hình nhà mạng mới (VoLTE, APN) qua mạng", "You stop getting new carrier settings (VoLTE, APN) over the air")),
        DebloatEntry("com.xiaomi.trustservice", Txt("MiTrustService", "MiTrustService"), DebloatGroup.BLOAT, Safety.CAUTION, Txt("Gỡ xong hãy thử ngay vân tay, mở khoá khuôn mặt và thanh toán; lỗi thì khôi phục", "Test fingerprint, face unlock and payments right after; restore it if anything breaks")),

        DebloatEntry("com.taobao.taobao", Txt("Taobao", "Taobao"), DebloatGroup.CHINA),
        DebloatEntry("com.jingdong.app.mall", Txt("JD.com", "JD.com"), DebloatGroup.CHINA),
        DebloatEntry("com.xunmeng.pinduoduo", Txt("Pinduoduo", "Pinduoduo"), DebloatGroup.CHINA),
        DebloatEntry("com.ss.android.ugc.aweme", Txt("Douyin", "Douyin"), DebloatGroup.CHINA),
        DebloatEntry("com.smile.gifmaker", Txt("Kuaishou", "Kuaishou"), DebloatGroup.CHINA),
        DebloatEntry("com.ss.android.article.news", Txt("Toutiao", "Toutiao"), DebloatGroup.CHINA),
        DebloatEntry("com.baidu.searchbox", Txt("Baidu", "Baidu"), DebloatGroup.CHINA),
        DebloatEntry("com.sina.weibo", Txt("Weibo", "Weibo"), DebloatGroup.CHINA),
        DebloatEntry("com.zhihu.android", Txt("Zhihu", "Zhihu"), DebloatGroup.CHINA),
        DebloatEntry("com.tencent.qqlive", Txt("Tencent Video", "Tencent Video"), DebloatGroup.CHINA),
        DebloatEntry("com.youku.phone", Txt("Youku", "Youku"), DebloatGroup.CHINA),
        DebloatEntry("com.qiyi.video", Txt("iQIYI", "iQIYI"), DebloatGroup.CHINA),
        DebloatEntry("com.dragon.read", Txt("Fanqie Novel", "Fanqie Novel"), DebloatGroup.CHINA),
        DebloatEntry("com.mobiletools.systemhelper", Txt("System Helper – quản lý thiết bị ẩn", "System Helper – hidden device management"), DebloatGroup.CHINA),
        DebloatEntry("com.xiaomi.registration", Txt("Tự đăng ký với nhà mạng Trung Quốc", "Auto-registration with Chinese carriers"), DebloatGroup.CHINA),
        DebloatEntry("com.autonavi.minimap", Txt("Amap (bản đồ)", "Amap (maps)"), DebloatGroup.CHINA),
        DebloatEntry("com.sohu.inputmethod.sogou.xiaomi", Txt("Bàn phím Sogou", "Sogou keyboard"), DebloatGroup.CHINA, Safety.CAUTION, KEYBOARD),
        DebloatEntry("com.iflytek.inputmethod.miui", Txt("Bàn phím iFlytek", "iFlytek keyboard"), DebloatGroup.CHINA, Safety.CAUTION, KEYBOARD),
        DebloatEntry("com.baidu.input_mi", Txt("Bàn phím Baidu", "Baidu keyboard"), DebloatGroup.CHINA, Safety.CAUTION, KEYBOARD),
    )
    val byPackage = entries.associateBy { it.packageName }

    /** What each app does, for the ⓘ button. Falls back to the label for entries without a text. */
    fun about(packageName: String): Txt? = ABOUT[packageName]

    private val ABOUT = mapOf(
        "com.miui.msa.global" to Txt("Dịch vụ quảng cáo của Xiaomi (bản quốc tế). Nó chèn quảng cáo vào app hệ thống như Bảo mật, Quản lý file, Nhạc. Gỡ thì hầu hết quảng cáo biến mất.", "Xiaomi's ad service (global ROM). It injects ads into system apps such as Security, File Manager and Music. Removing it gets rid of most of them."),
        "com.miui.systemAdSolution" to Txt("Dịch vụ quảng cáo của Xiaomi (bản Trung Quốc), làm cùng việc với MSA: hiện quảng cáo và màn hình chờ quảng cáo trong app hệ thống.", "Xiaomi's ad service (China ROM), same job as MSA: ads and splash ads inside system apps."),
        "com.miui.analytics" to Txt("Thu thập thống kê sử dụng và gửi về Xiaomi, cũng dùng để nhắm quảng cáo. Không chức năng nào của máy cần nó.", "Collects usage statistics and sends them to Xiaomi, also used for ad targeting. No phone feature needs it."),
        "com.miui.daemon" to Txt("Tiến trình nền gửi dữ liệu chẩn đoán và hiệu năng về Xiaomi.", "Background process that sends diagnostic and performance data to Xiaomi."),
        "com.xiaomi.mipicks" to Txt("GetApps: cửa hàng app phụ, hay hiện thông báo gợi ý cài app và quảng cáo khi cài APK.", "GetApps: a secondary app store that keeps suggesting apps and shows ads when you install APKs."),
        "com.miui.android.fashiongallery" to Txt("Hình nền màn khoá tự đổi (Glance/Carousel). Kèm tin tức và quảng cáo trên màn khoá.", "Lock screen wallpaper carousel (Glance). Comes with news and ads on the lock screen."),
        "com.miui.hybrid" to Txt("Quick Apps: chạy \"app nhanh\" không cần cài, hay tự mở trang quảng cáo hoặc hiện thông báo khuyến mãi.", "Quick Apps: runs install-free \"instant apps\", often opens promo pages or sends promotional notifications."),
        "com.miui.hybrid.accessory" to Txt("Phần phụ trợ của Quick Apps. Gỡ cùng Quick Apps.", "Helper for Quick Apps. Remove it together with Quick Apps."),
        "com.miui.newhome" to Txt("Bảng tin khi vuốt trên màn hình chính, toàn tin tức và quảng cáo.", "The home screen news feed, mostly news and ads."),
        "com.facebook.services" to Txt("Dịch vụ nền Facebook cài sẵn theo thoả thuận với hãng. App Facebook vẫn chạy bình thường khi gỡ.", "Preinstalled Facebook background service. The Facebook app keeps working without it."),
        "com.facebook.system" to Txt("Trình cài Facebook cài sẵn, dùng để tự cài/cập nhật app Facebook.", "Preinstalled Facebook installer that installs and updates Facebook apps on its own."),
        "com.facebook.appmanager" to Txt("Trình quản lý app Facebook cài sẵn, tự cập nhật app Facebook ngoài Play Store.", "Preinstalled Facebook app manager that updates Facebook apps outside the Play Store."),
        "com.miui.videoplayer" to Txt("Trình xem video của Xiaomi, có nội dung đề xuất và quảng cáo. Có thể dùng VLC hoặc Google Photos thay thế.", "Xiaomi's video player, with suggested content and ads. VLC or Google Photos can replace it."),
        "com.miui.player" to Txt("Trình nghe nhạc của Xiaomi, có quảng cáo. Gỡ nếu bạn nghe nhạc bằng app khác.", "Xiaomi's music player, with ads. Remove it if you use another music app."),
        "com.mi.globalbrowser" to Txt("Trình duyệt Mi bản quốc tế, có bảng tin và quảng cáo.", "Mi Browser (global), with a news feed and ads."),
        "com.android.browser" to Txt("Trình duyệt Xiaomi bản Trung Quốc, có bảng tin và quảng cáo.", "Xiaomi Browser (China), with a news feed and ads."),
        "com.miui.yellowpage" to Txt("Danh bạ doanh nghiệp và nhận diện số lạ, chủ yếu có dữ liệu cho Trung Quốc và Ấn Độ.", "Business directory and caller ID, with data mainly for China and India."),
        "com.xiaomi.glgm" to Txt("Trung tâm game nhỏ (Games), gợi ý game có quảng cáo.", "Small games hub that suggests games and shows ads."),
        "com.xiaomi.gamecenter" to Txt("Trung tâm game của Xiaomi bản Trung Quốc. Không ảnh hưởng tăng tốc game (Game Turbo).", "Xiaomi's China game center. Game Turbo keeps working without it."),
        "com.miui.bugreport" to Txt("App gửi góp ý và báo lỗi cho Xiaomi. Chỉ cần nếu bạn tham gia thử nghiệm ROM.", "Sends feedback and bug reports to Xiaomi. Only needed if you beta-test ROMs."),
        "com.miui.compass" to Txt("App la bàn và thước thuỷ. Gỡ nếu bạn không dùng.", "Compass and level app. Remove it if you do not use it."),
        "com.duokan.phone.remotecontroller" to Txt("Điều khiển TV, điều hoà bằng cổng hồng ngoại. Giữ lại nếu bạn hay dùng điện thoại làm remote.", "Controls TVs and air conditioners over infrared. Keep it if you use the phone as a remote."),
        "com.miui.virtualsim" to Txt("SIM ảo/ Mi Mobile cho dữ liệu khi đi nước ngoài, chủ yếu cho thị trường Trung Quốc.", "Virtual SIM / Mi Mobile for roaming data, mainly for the Chinese market."),
        "com.xiaomi.vipaccount" to Txt("App cộng đồng Xiaomi (diễn đàn).", "Xiaomi Community app (forums)."),
        "com.xiaomi.shop" to Txt("App mua sắm của Xiaomi.", "Xiaomi's shopping app."),
        "com.mipay.wallet" to Txt("Ví Mi Pay: thẻ ngân hàng, thẻ xe buýt NFC ở Trung Quốc.", "Mi Pay wallet: bank cards and NFC transit cards in China."),
        "com.mi.android.globalminusscreen" to Txt("App Vault: màn hình tiện ích khi vuốt sang trái ở màn hình chính.", "App Vault: the widget screen when you swipe left on the home screen."),
        "com.miui.personalassistant" to Txt("Màn hình tiện ích bên trái (bản Trung Quốc).", "The left widget screen (China ROM)."),
        "com.miui.cleanmaster" to Txt("Trình dọn rác của Xiaomi, có quảng cáo. Android tự dọn bộ nhớ đệm nên không cần.", "Xiaomi's junk cleaner, with ads. Android clears caches on its own."),
        "com.xiaomi.market" to Txt("Cửa hàng ứng dụng Xiaomi. Bản quốc tế có Play Store thay thế; bản Trung Quốc dùng để cập nhật app hệ thống.", "Xiaomi App Store. Global ROMs have the Play Store instead; China ROMs use it to update system apps."),
        "com.netflix.partner.activation" to Txt("Mã kích hoạt Netflix cài sẵn theo thoả thuận với hãng.", "Netflix partner activation preinstalled by the vendor."),
        "com.netflix.mediaclient" to Txt("Netflix cài sẵn. Cài lại từ Play Store khi cần.", "Preinstalled Netflix. Reinstall it from the Play Store if needed."),
        "com.miui.touchassistant" to Txt("Quả cầu nổi (Quick Ball) để thao tác nhanh bằng một tay.", "Quick Ball, a floating button for one-handed shortcuts."),
        "com.miui.phrase" to Txt("Gợi ý cụm từ nhanh khi gõ trong một số app Xiaomi.", "Quick phrase suggestions while typing in some Xiaomi apps."),
        "com.xiaomi.mtb" to Txt("Công cụ gỡ lỗi modem dành cho kỹ thuật viên.", "Modem debugging tools for technicians."),
        "com.xiaomi.aiasst.vision" to Txt("Trợ lý AI hình ảnh: trích chữ, dịch màn hình, tìm bằng hình.", "Visual AI assistant: text extraction, screen translation, image search."),
        "com.xiaomi.aiservice" to Txt("Dịch vụ AI dùng chung của HyperOS cho tóm tắt, viết, dịch.", "HyperOS's shared AI service for summarising, writing and translating."),
        "com.xiaomi.joyose" to Txt("Joyose: hồ sơ hiệu năng và nhiệt cho game và app nặng.", "Joyose: performance and thermal profiles for games and heavy apps."),
        "com.xiaomi.ugd" to Txt("Tải driver GPU mới qua mạng.", "Downloads new GPU drivers over the air."),
        "com.miui.cotaservice" to Txt("Tải cấu hình nhà mạng (VoLTE, APN) qua mạng.", "Downloads carrier settings (VoLTE, APN) over the air."),
        "com.xiaomi.trustservice" to Txt("Dịch vụ bảo mật dùng cho thanh toán và xác thực sinh trắc học.", "Security service used for payments and biometric authentication."),
        "com.taobao.taobao" to Txt("App mua sắm Taobao cài sẵn.", "Preinstalled Taobao shopping app."),
        "com.jingdong.app.mall" to Txt("App mua sắm JD.com cài sẵn.", "Preinstalled JD.com shopping app."),
        "com.xunmeng.pinduoduo" to Txt("App mua sắm Pinduoduo cài sẵn.", "Preinstalled Pinduoduo shopping app."),
        "com.ss.android.ugc.aweme" to Txt("Douyin (TikTok Trung Quốc) cài sẵn.", "Preinstalled Douyin (Chinese TikTok)."),
        "com.smile.gifmaker" to Txt("App video ngắn Kuaishou cài sẵn.", "Preinstalled Kuaishou short-video app."),
        "com.ss.android.article.news" to Txt("App tin tức Toutiao cài sẵn.", "Preinstalled Toutiao news app."),
        "com.baidu.searchbox" to Txt("App tìm kiếm Baidu cài sẵn.", "Preinstalled Baidu search app."),
        "com.sina.weibo" to Txt("Mạng xã hội Weibo cài sẵn.", "Preinstalled Weibo social app."),
        "com.zhihu.android" to Txt("App hỏi đáp Zhihu cài sẵn.", "Preinstalled Zhihu Q&A app."),
        "com.tencent.qqlive" to Txt("App xem phim Tencent Video cài sẵn.", "Preinstalled Tencent Video app."),
        "com.youku.phone" to Txt("App xem phim Youku cài sẵn.", "Preinstalled Youku video app."),
        "com.qiyi.video" to Txt("App xem phim iQIYI cài sẵn.", "Preinstalled iQIYI video app."),
        "com.dragon.read" to Txt("App đọc truyện Fanqie cài sẵn.", "Preinstalled Fanqie novel app."),
        "com.mobiletools.systemhelper" to Txt("Dịch vụ quản lý thiết bị ẩn, cài sẵn trên một số máy xách tay.", "Hidden device-management service found on some imported phones."),
        "com.xiaomi.registration" to Txt("Tự gửi thông tin đăng ký máy cho nhà mạng Trung Quốc.", "Sends device registration to Chinese carriers."),
        "com.autonavi.minimap" to Txt("Bản đồ Amap cài sẵn, chủ yếu có dữ liệu Trung Quốc.", "Preinstalled Amap maps, mainly with Chinese data."),
        "com.sohu.inputmethod.sogou.xiaomi" to Txt("Bàn phím Sogou bản Xiaomi.", "Sogou keyboard, Xiaomi edition."),
        "com.iflytek.inputmethod.miui" to Txt("Bàn phím iFlytek bản Xiaomi.", "iFlytek keyboard, Xiaomi edition."),
        "com.baidu.input_mi" to Txt("Bàn phím Baidu bản Xiaomi.", "Baidu keyboard, Xiaomi edition."),
    )
}

/** Apps commonly hit by HyperOS background killing; tapping a preset pre-selects the installed ones. */
data class KeepAlivePreset(val title: Txt, val subtitle: Txt, val packages: List<String>)

object KeepAlivePresets {
    val all = listOf(
        KeepAlivePreset(Txt("Nhắn tin", "Messaging"), Txt("Zalo, Messenger, Telegram, WhatsApp, Viber, Signal", "Zalo, Messenger, Telegram, WhatsApp, Viber, Signal"), listOf(
            "com.zing.zalo", "com.facebook.orca", "com.facebook.katana", "org.telegram.messenger", "com.whatsapp", "com.viber.voip", "org.thoughtcrime.securesms", "com.discord", "com.microsoft.teams", "com.Slack")),
        KeepAlivePreset(Txt("Email & lịch", "Email & calendar"), Txt("Gmail, Outlook, Google Calendar", "Gmail, Outlook, Google Calendar"), listOf(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.google.android.calendar")),
        KeepAlivePreset(Txt("Đồng hồ & vòng tay", "Watches & bands"), Txt("Mi Fitness, Zepp, Garmin, Huawei Health, Samsung Wear", "Mi Fitness, Zepp, Garmin, Huawei Health, Samsung Wear"), listOf(
            "com.xiaomi.wearable", "com.mi.health", "com.xiaomi.hm.health", "com.huami.watch.hmwatchmanager", "com.garmin.android.apps.connectmobile", "com.huawei.health", "com.samsung.android.app.watchmanager", "com.google.android.apps.wear.companion")),
        KeepAlivePreset(Txt("Nghe nhạc", "Music"), Txt("Spotify, YouTube Music, Zing MP3, NhacCuaTui", "Spotify, YouTube Music, Zing MP3, NhacCuaTui"), listOf(
            "com.spotify.music", "com.google.android.apps.youtube.music", "com.zing.mp3", "ht.nct")),
        KeepAlivePreset(Txt("Tài xế", "Drivers"), Txt("Grab Driver; app khác chọn tay ở tab Ứng dụng", "Grab Driver; pick other apps by hand in the Apps tab"), listOf(
            "com.grabtaxi.driver2")),
    )
}

/** Shell steps behind the toolkit. Package names only ever come from the catalog or PackageManager. */
object ToolkitCommands {
    const val ROLE_HOME = "android.app.role.HOME"
    const val ROLE_BROWSER = "android.app.role.BROWSER"
    private val PACKAGE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

    /** `-k` keeps data, `--user 0` leaves the APK on the system partition so it can be restored. */
    fun remove(packageName: String) = PrivilegedCommand("debloat.remove", listOf("pm", "uninstall", "-k", "--user", "0", checked(packageName)), 15_000)
    /**
     * HyperOS 4 (Android 17, China ROM) refuses `pm uninstall --user` and `disable-user` for system apps
     * from the shell user; only root can. Shizuku runs as the same user, so it cannot help either.
     */
    fun isRomRefusal(output: String) = listOf("only root can delete system app", "Cannot disable system packages", "DELETE_FAILED_USER_RESTRICTED", "DELETE_FAILED_INTERNAL_ERROR")
        .any { output.contains(it, ignoreCase = true) }

    /**
     * Fallback when `pm` refuses: the PackageInstaller API with DELETE_SYSTEM_APP, run as the shell user
     * from this app's own APK ([io.github.hypernotifyfix.core.shell.SystemUninstall]).
     */
    fun removeSystem(apkPath: String, packageName: String) = PrivilegedCommand("debloat.remove_system", listOf(
        "app_process", "-Djava.class.path=${checkedApk(apkPath)}", "/system/bin", "io.github.hypernotifyfix.core.shell.SystemUninstall", checked(packageName), "0"), 30_000)

    fun restore(packageName: String) = PrivilegedCommand("debloat.restore", listOf("cmd", "package", "install-existing", checked(packageName)), 15_000)

    fun roleHolders(role: String) = PrivilegedCommand("role.get", listOf("cmd", "role", "get-role-holders", checkedRole(role)))
    fun setRole(role: String, packageName: String, currentHolders: Set<String>): List<PrivilegedCommand> = buildList {
        (currentHolders - packageName).forEach { add(PrivilegedCommand("role.remove", listOf("cmd", "role", "remove-role-holder", checkedRole(role), checked(it)))) }
        add(PrivilegedCommand("role.add", listOf("cmd", "role", "add-role-holder", checkedRole(role), checked(packageName))))
    }

    /**
     * Turns developer options off, wireless debugging first: once adb goes down Shizuku stops, so this
     * must be the last thing the app asks Shizuku to do. Everything already applied stays in place.
     */
    val BANK_SAFE_SETTINGS = listOf("adb_wifi_enabled", "adb_enabled", "development_settings_enabled")
    fun bankSafe() = PrivilegedCommand("banksafe.off", listOf("sh", "-c", BANK_SAFE_SETTINGS.joinToString("; ") { "settings put global $it 0" }), 10_000)

    private fun checkedApk(path: String) = path.also { require(it.startsWith("/") && it.endsWith(".apk") && it.none { c -> c == '\'' || c == '\n' }) { "invalid apk path" } }
    private fun checked(packageName: String) = packageName.also { require(it.matches(PACKAGE)) { "invalid package" } }
    private fun checkedRole(role: String) = role.also { require(it == ROLE_HOME || it == ROLE_BROWSER) { "unsupported role" } }
}
