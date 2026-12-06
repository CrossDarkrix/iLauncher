package com.crossdarkrix.ioshome.cast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.net.NetworkInterface

/** NSD (_raop._tcp) で発見した AirPlay 受信機。 */
data class CastReceiver(val name: String, val host: String, val port: Int)

/**
 * 受信機の発見器。AirPlay Cast 単体アプリの MainActivity にあった
 * NSD ロジックを、UI から切り離してコールバック式にしたもの。
 * resolve は直列化し、自機の IPv4 は除外する (単体版と同じ)。
 */
class CastDiscovery(
    context: Context,
    private val onChanged: (List<CastReceiver>) -> Unit,
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var nsdManager: NsdManager? = null
    private var listener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val receivers = ArrayList<CastReceiver>()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun start() {
        if (listener != null) return
        val wm = appContext.getSystemService(WifiManager::class.java)
        multicastLock = wm?.createMulticastLock("ilauncher-cast-nsd")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        nsdManager = appContext.getSystemService(NsdManager::class.java)
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                synchronized(resolveQueue) { resolveQueue.addLast(service) }
                pump()
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                val name = displayName(service.serviceName)
                val changed = synchronized(receivers) { receivers.removeAll { it.name == name } }
                if (changed) postChanged()
            }

            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                LiveCast.log(L10n.t("検索の開始に失敗: $errorCode", "Discovery failed to start: $errorCode"))
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        listener = l
        try {
            nsdManager?.discoverServices("_raop._tcp.", NsdManager.PROTOCOL_DNS_SD, l)
        } catch (e: Exception) {
            LiveCast.log(L10n.t("検索を開始できませんでした: ${e.message}", "Could not start discovery: ${e.message}"))
        }
    }

    fun stop() {
        try {
            listener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (e: Exception) {
        }
        listener = null
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (e: Exception) {
        }
        multicastLock = null
    }

    fun snapshot(): List<CastReceiver> = synchronized(receivers) { ArrayList(receivers) }

    private fun postChanged() {
        val copy = snapshot()
        main.post { onChanged(copy) }
    }

    private fun displayName(serviceName: String): String =
        serviceName.substringAfter('@', serviceName)

    private fun ownIpv4(): Set<String> {
        val out = HashSet<String>()
        try {
            val ifs = NetworkInterface.getNetworkInterfaces()
            while (ifs.hasMoreElements()) {
                val addrs = ifs.nextElement().inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) out.add(a.hostAddress ?: "")
                }
            }
        } catch (e: Exception) {
            // 取れなくても致命的ではない。
        }
        return out
    }

    private fun pump() {
        val next: NsdServiceInfo
        synchronized(resolveQueue) {
            if (resolving || resolveQueue.isEmpty()) return
            next = resolveQueue.removeFirst()
            resolving = true
        }
        @Suppress("DEPRECATION")
        nsdManager?.resolveService(next, object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo) {
                val host = info.host?.hostAddress ?: ""
                val name = displayName(info.serviceName)
                if (host.isNotEmpty() && !ownIpv4().contains(host)) {
                    val added = synchronized(receivers) {
                        if (receivers.none { it.host == host && it.port == info.port }) {
                            receivers.add(CastReceiver(name, host, info.port))
                            true
                        } else {
                            false
                        }
                    }
                    if (added) postChanged()
                }
                synchronized(resolveQueue) { resolving = false }
                pump()
            }

            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                synchronized(resolveQueue) { resolving = false }
                pump()
            }
        })
    }
}
