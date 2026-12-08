package io.github.hypernotifyfix.core.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Finds this phone's own wireless-debugging ports via mDNS: `_adb-tls-pairing._tcp` while the
 * "Pair device with pairing code" dialog is open, `_adb-tls-connect._tcp` while Wireless debugging
 * is on. Other phones on the same Wi-Fi advertise too, so a port only counts if it is bound on this
 * device (same check as Shizuku's AdbMdns, Apache License 2.0).
 */
class AdbMdns(context: Context, private val serviceType: String, private val onFound: (Int) -> Unit) {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private val running = AtomicBoolean(false)
    private val queue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolving = AtomicBoolean(false)

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { running.set(false) }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onServiceFound(info: NsdServiceInfo) { queue.add(info); resolveNext() }
        override fun onServiceLost(info: NsdServiceInfo) {}
    }

    // NsdManager resolves one service at a time before Android 14; queue the rest.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (!running.get() || !resolving.compareAndSet(false, true)) return
        val next = queue.poll() ?: run { resolving.set(false); return }
        runCatching {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { resolving.set(false); resolveNext() }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    resolving.set(false)
                    if (running.get() && isLocalPort(info.port)) onFound(info.port)
                    resolveNext()
                }
            })
        }.onFailure { resolving.set(false) }
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        runCatching { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discovery) }.onFailure { running.set(false) }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        queue.clear()
        runCatching { nsd.stopServiceDiscovery(discovery) }
    }

    companion object {
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        const val TLS_CONNECT = "_adb-tls-connect._tcp"

        /** adbd binds the port on all interfaces, so binding it ourselves fails only if it is ours. */
        fun isLocalPort(port: Int): Boolean = port in 1..65535 && runCatching {
            ServerSocket().use { it.bind(InetSocketAddress(port), 1) }
        }.isFailure
    }
}
