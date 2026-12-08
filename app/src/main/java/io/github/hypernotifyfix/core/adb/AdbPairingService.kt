package io.github.hypernotifyfix.core.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import io.github.hypernotifyfix.HyperNotifyApplication
import io.github.hypernotifyfix.MainActivity
import io.github.hypernotifyfix.R
import io.github.hypernotifyfix.core.t
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.EOFException
import kotlin.concurrent.thread

enum class PairingPhase { IDLE, SEARCHING, FOUND, PAIRING, PAIRED, FAILED }
data class PairingStatus(val phase: PairingPhase = PairingPhase.IDLE, val message: String? = null)

/**
 * Pairing runs while the user is inside Settings: the "Pair device with pairing code" dialog keeps
 * the pairing port open only while it is on screen. So this foreground service finds the port by
 * mDNS and asks for the 6-digit code through a notification reply field, like Shizuku does.
 */
class AdbPairingService : Service() {
    private var mdns: AdbMdns? = null
    private var port = 0
    private val handler = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { publish(PairingPhase.FAILED, t("Hết thời gian chờ ghép đôi", "Pairing timed out")); stop() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REPLY -> onCode(intent)
            ACTION_STOP -> { publish(PairingPhase.IDLE, null); stop() }
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        channel()
        val notification = searching()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION_ID, notification)
        publish(PairingPhase.SEARCHING, null)
        mdns?.stop()
        mdns = AdbMdns(this, AdbMdns.TLS_PAIRING) { found -> handler.post { onPort(found) } }.also { it.start() }
        handler.removeCallbacks(giveUp); handler.postDelayed(giveUp, 5 * 60_000L)
    }

    private fun onPort(found: Int) {
        if (port == found && status.value.phase == PairingPhase.FOUND) return
        port = found
        publish(PairingPhase.FOUND, null)
        notify(askCode(null))
    }

    private fun onCode(intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()?.filter(Char::isDigit).orEmpty()
        val target = intent.getIntExtra(EXTRA_PORT, port)
        if (code.length != 6 || target == 0) { notify(askCode(t("Mã ghép đôi gồm 6 chữ số", "The pairing code has 6 digits"))); return }
        publish(PairingPhase.PAIRING, null)
        notify(progress(t("Đang ghép đôi…", "Pairing…")))
        val executor = (application as HyperNotifyApplication).container.executor.adb
        thread(name = "adb-pair") {
            val error = runCatching { AdbPairing.pair("127.0.0.1", target, code, executor.key) }.exceptionOrNull()
            handler.post {
                if (error == null) {
                    executor.markPaired()
                    publish(PairingPhase.PAIRED, null)
                    notify(done())
                    stop(keepNotification = true)
                } else {
                    val reason = when (error) {
                        is AdbPairingException, is EOFException -> t("Sai mã hoặc mã đã hết hạn. Thử lại với mã mới.", "Wrong or expired code. Try again with a new code.")
                        else -> t("Không ghép đôi được: ${error.message ?: error.javaClass.simpleName}", "Pairing failed: ${error.message ?: error.javaClass.simpleName}")
                    }
                    publish(PairingPhase.FOUND, reason)
                    notify(askCode(reason))
                }
            }
        }
    }

    private fun stop(keepNotification: Boolean = false) {
        handler.removeCallbacks(giveUp)
        mdns?.stop(); mdns = null
        stopForeground(if (keepNotification) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { mdns?.stop(); handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun channel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, t("Ghép đôi Gỡ lỗi không dây", "Wireless debugging pairing"), NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) }
        )
    }

    private fun notify(notification: Notification) = getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)

    private fun base() = Notification.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.notification_icon_monochrome)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .setOnlyAlertOnce(false)

    private fun stopAction() = Notification.Action.Builder(null, t("Huỷ", "Cancel"),
        PendingIntent.getService(this, 2, Intent(this, AdbPairingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()

    private fun searching() = base()
        .setContentTitle(t("Đang chờ mã ghép đôi", "Waiting for the pairing code"))
        .setContentText(t("Trong Gỡ lỗi không dây, chọn «Ghép nối thiết bị bằng mã ghép nối»", "In Wireless debugging, tap \"Pair device with pairing code\""))
        .setStyle(Notification.BigTextStyle().bigText(t("Trong Gỡ lỗi không dây, chọn «Ghép nối thiết bị bằng mã ghép nối». Khi mã 6 số hiện ra, kéo thông báo này xuống và nhập mã.", "In Wireless debugging, tap \"Pair device with pairing code\". When the 6-digit code appears, pull down this notification and enter it.")))
        .setOngoing(true).addAction(stopAction()).build()

    private fun askCode(error: String?): Notification {
        val reply = PendingIntent.getService(this, 1, Intent(this, AdbPairingService::class.java).setAction(ACTION_REPLY).putExtra(EXTRA_PORT, port),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val input = RemoteInput.Builder(KEY_CODE).setLabel(t("Mã ghép đôi (6 số)", "Pairing code (6 digits)")).build()
        val action = Notification.Action.Builder(null, t("Nhập mã", "Enter code"), reply).addRemoteInput(input).build()
        return base()
            .setContentTitle(error ?: t("Đã thấy dịch vụ ghép đôi", "Pairing service found"))
            .setContentText(t("Nhập mã 6 số đang hiện trong Cài đặt", "Enter the 6-digit code shown in Settings"))
            .setOngoing(true).addAction(action).addAction(stopAction()).build()
    }

    private fun progress(text: String) = base().setContentTitle(text).setOngoing(true).setProgress(0, 0, true).build()

    private fun done() = base()
        .setContentTitle(t("Đã ghép đôi HyperOS Toolkit", "HyperOS Toolkit paired"))
        .setContentText(t("Giữ Gỡ lỗi không dây bật để app có quyền shell, không cần Shizuku.", "Keep Wireless debugging on for shell access without Shizuku."))
        .setAutoCancel(true).build()

    companion object {
        private const val CHANNEL_ID = "adb_pairing"
        private const val NOTIFICATION_ID = 7301
        private const val ACTION_REPLY = "io.github.hypernotifyfix.adb.REPLY"
        private const val ACTION_STOP = "io.github.hypernotifyfix.adb.STOP"
        private const val KEY_CODE = "code"
        private const val EXTRA_PORT = "port"

        private val mutableStatus = MutableStateFlow(PairingStatus())
        val status: StateFlow<PairingStatus> = mutableStatus
        private fun publish(phase: PairingPhase, message: String?) { mutableStatus.value = PairingStatus(phase, message) }

        fun start(context: Context) {
            val intent = Intent(context, AdbPairingService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
        fun cancel(context: Context) { context.startService(Intent(context, AdbPairingService::class.java).setAction(ACTION_STOP)) }
    }
}
