package io.github.hypernotifyfix.core.shell

import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.VersionedPackage
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Removes a system app for one user, the way `pm uninstall -k --user 0` used to.
 *
 * HyperOS 4 (Android 17) made the `pm` shell command refuse system apps unless the caller is root, but
 * the PackageInstaller binder API underneath still accepts the shell user (it holds DELETE_PACKAGES).
 * This runs as the shell user through `app_process` with the app's own APK on the class path:
 *
 *     app_process -Djava.class.path=<base.apk> /system/bin io.github.hypernotifyfix.core.shell.SystemUninstall <package> [userId]
 *
 * Prints `Success` or `Failure [...]` like `pm`, and exits 0 only on success. Hidden APIs are reached by
 * reflection; app_process is not subject to the hidden API policy.
 */
@android.annotation.SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
object SystemUninstall {
    private const val DELETE_KEEP_DATA = 0x1
    private const val DELETE_SYSTEM_APP = 0x4
    private const val INTENT_SENDER = "android.content.IIntentSender"

    @JvmStatic
    fun main(args: Array<String>) {
        val packageName = args.getOrNull(0)
        if (packageName == null || !packageName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) {
            println("Failure [invalid package]"); exitProcess(2)
        }
        val userId = args.getOrNull(1)?.toIntOrNull() ?: 0
        val code = runCatching { uninstall(packageName, userId) }.getOrElse { error ->
            println("Failure [${error.javaClass.simpleName}: ${error.message ?: error.cause?.message}]"); 1
        }
        exitProcess(code)
    }

    private fun uninstall(packageName: String, userId: Int): Int {
        val service = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "package") as IBinder
        val packageManager = Class.forName("android.content.pm.IPackageManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, service)!!
        val installer = packageManager.javaClass.getMethod("getPackageInstaller").invoke(packageManager)!!

        val done = CountDownLatch(1)
        var status = PackageInstaller.STATUS_FAILURE
        var message: String? = null
        // The system reports back through IIntentSender.send(); a bare Binder stands in for it.
        val receiver = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code == INTERFACE_TRANSACTION) { reply?.writeString(INTENT_SENDER); return true }
                runCatching {
                    data.enforceInterface(INTENT_SENDER)
                    data.readInt() // result code
                    if (data.readInt() != 0) {
                        val intent = Intent.CREATOR.createFromParcel(data)
                        status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                        message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    }
                }
                done.countDown()
                return true
            }
        }
        val iIntentSender = Class.forName("$INTENT_SENDER\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, receiver)
        val senderClass = Class.forName(INTENT_SENDER)
        val statusReceiver = IntentSender::class.java.declaredConstructors
            .first { it.parameterTypes.size == 1 && it.parameterTypes[0] == senderClass }
            .apply { isAccessible = true }
            .newInstance(iIntentSender) as IntentSender

        val uninstall = installer.javaClass.methods.first { it.name == "uninstall" && it.parameterTypes.firstOrNull() == VersionedPackage::class.java }
        val target = VersionedPackage(packageName, PackageManager.VERSION_CODE_HIGHEST)
        val flags = DELETE_KEEP_DATA or DELETE_SYSTEM_APP
        val arguments: Array<Any?> = when (uninstall.parameterTypes.size) {
            // uninstall(VersionedPackage, String callerPackageName, int flags, IntentSender, int userId)
            5 -> arrayOf(target, "com.android.shell", flags, statusReceiver, userId)
            // Some builds add a trailing options argument; leave it empty.
            6 -> arrayOf(target, "com.android.shell", flags, statusReceiver, userId, null)
            else -> { println("Failure [unsupported PackageInstaller.uninstall signature]"); return 1 }
        }
        uninstall.invoke(installer, *arguments)

        if (!done.await(25, TimeUnit.SECONDS)) { println("Failure [no answer from the package installer]"); return 1 }
        return if (status == PackageInstaller.STATUS_SUCCESS) { println("Success"); 0 }
        else { println("Failure [${message ?: "status $status"}]"); 1 }
    }
}
