package io.github.hypernotifyfix.core.adb

import android.content.Context
import android.os.Build
import android.provider.Settings
import io.github.hypernotifyfix.core.shell.CommandResult
import io.github.hypernotifyfix.core.shell.PrivilegedCommand
import io.github.hypernotifyfix.core.shell.PrivilegedCommandExecutor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs privileged commands through this phone's own adbd over Wireless debugging, as the shell
 * user (UID 2000) — what Shizuku does, without a separate app. Needs a one-time pairing
 * ([AdbPairingService]) and Wireless debugging switched on.
 */
class AdbExecutor(context: Context) : PrivilegedCommandExecutor {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("adb_state", Context.MODE_PRIVATE)
    val key: AdbKey by lazy { AdbKey(appContext) }
    private val mutex = Mutex()
    private var connection: AdbConnection? = null
    private var uid: Int? = null
    private var lastFailureAt = 0L

    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    fun paired() = prefs.getBoolean(PAIRED, false)
    fun markPaired() { prefs.edit().putBoolean(PAIRED, true).apply(); lastFailureAt = 0 }
    fun wirelessDebuggingOn() = runCatching { Settings.Global.getInt(appContext.contentResolver, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)
    /** Lets the next call try again right away instead of waiting out the failure back-off. */
    fun retrySoon() { lastFailureAt = 0 }

    suspend fun forget() = mutex.withLock {
        connection?.close(); connection = null; uid = null
        prefs.edit().clear().apply()
    }

    private suspend fun ensure(): AdbConnection? {
        connection?.takeIf { !it.closed }?.let { return it }
        connection = null; uid = null
        if (!supported || !paired() || !wirelessDebuggingOn()) return null
        if (System.currentTimeMillis() - lastFailureAt < 10_000) return null
        val opened = withContext(Dispatchers.IO) {
            val cached = prefs.getInt(PORT, 0).takeIf { AdbMdns.isLocalPort(it) }
            (cached?.let(::open)) ?: discoverPort()?.let(::open)
        }
        if (opened == null) lastFailureAt = System.currentTimeMillis()
        connection = opened
        return opened
    }

    private fun open(port: Int): AdbConnection? = runCatching {
        AdbConnection("127.0.0.1", port, key).also { it.connect(); prefs.edit().putInt(PORT, port).apply() }
    }.getOrNull()

    private suspend fun discoverPort(): Int? {
        val found = CompletableDeferred<Int>()
        val mdns = AdbMdns(appContext, AdbMdns.TLS_CONNECT) { found.complete(it) }
        mdns.start()
        return try { withTimeoutOrNull(4_000) { found.await() } } finally { mdns.stop() }
    }

    override suspend fun isAvailable(): Boolean = mutex.withLock { ensure() != null }

    override suspend fun effectiveUid(): Int? = mutex.withLock {
        uid ?: ensure()?.let { conn -> withContext(Dispatchers.IO) { runCatching { conn.shell("id -u", 5_000) }.getOrNull() }?.stdout?.trim()?.toIntOrNull() }.also { uid = it }
    }

    override suspend fun execute(command: PrivilegedCommand): CommandResult = mutex.withLock {
        val started = System.nanoTime()
        val script = AdbProtocol.shellCommand(command.arguments)
        var result: ShellResult? = null
        for (attempt in 0..1) {
            val conn = ensure() ?: break
            result = withContext(Dispatchers.IO) { runCatching { conn.shell(script, command.timeoutMs) }.getOrNull() }
            if (result != null) break
            // The transport died (Wireless debugging toggled, port changed): reconnect once.
            conn.close(); connection = null; lastFailureAt = 0
        }
        val elapsed = (System.nanoTime() - started) / 1_000_000
        result?.let { CommandResult(command.id, it.exitCode, it.stdout, it.stderr, elapsed, it.timedOut) }
            ?: CommandResult(command.id, 126, "", "Wireless debugging is not connected", elapsed)
    }

    private companion object {
        const val PAIRED = "paired"
        const val PORT = "port"
    }
}
