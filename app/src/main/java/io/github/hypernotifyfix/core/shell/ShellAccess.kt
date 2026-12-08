package io.github.hypernotifyfix.core.shell

import android.content.Context
import io.github.hypernotifyfix.core.adb.AdbExecutor

enum class ShellBackend { BUILT_IN, SHIZUKU }

/**
 * Shell access for the whole app: the built-in Wireless debugging connection when it is paired and
 * up, otherwise Shizuku. Callers keep using [PrivilegedCommandExecutor].
 */
class ShellAccess(context: Context) : PrivilegedCommandExecutor {
    val adb = AdbExecutor(context)
    val shizuku = ShizukuExecutor(context)

    suspend fun backend(): ShellBackend? = when {
        adb.isAvailable() -> ShellBackend.BUILT_IN
        shizuku.isAvailable() -> ShellBackend.SHIZUKU
        else -> null
    }

    fun binderAlive() = shizuku.binderAlive()
    fun permissionGranted() = shizuku.permissionGranted()
    fun requestPermission() = shizuku.requestPermission()

    override suspend fun isAvailable() = backend() != null
    override suspend fun effectiveUid() = when (backend()) {
        ShellBackend.BUILT_IN -> adb.effectiveUid()
        ShellBackend.SHIZUKU -> shizuku.effectiveUid()
        null -> null
    }
    override suspend fun execute(command: PrivilegedCommand): CommandResult =
        if (adb.isAvailable()) adb.execute(command) else shizuku.execute(command)
}
