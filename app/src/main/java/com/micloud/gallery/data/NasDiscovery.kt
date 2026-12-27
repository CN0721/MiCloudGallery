package com.micloud.gallery.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager

class NasDiscovery(
    context: Context,
    private val onFound: (NasDiscovered) -> Unit,
    private val onFinished: () -> Unit,
) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var active = false

    private val smbListener = Listener(NasProtocol.SMB, "_smb._tcp.")
    private val davListener = Listener(NasProtocol.WEBDAV, "_webdav._tcp.")
    private var pending = 0

    fun start() {
        if (active) return
        active = true
        pending = 0
        runCatching {
            val lock = wifi?.createMulticastLock("micloud-nas-discovery")
            lock?.setReferenceCounted(false)
            lock?.acquire()
            multicastLock = lock
        }
        startListener(smbListener)
        startListener(davListener)
        if (pending == 0) {
            active = false
            onFinished()
        }
    }

    fun stop() {
        active = false
        runCatching { nsd.stopServiceDiscovery(smbListener) }
        runCatching { nsd.stopServiceDiscovery(davListener) }
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    private fun startListener(l: Listener) {
        try {
            nsd.discoverServices(l.type, NsdManager.PROTOCOL_DNS_SD, l)
            pending++
        } catch (_: Throwable) {
        }
    }

    private inner class Listener(
        val proto: NasProtocol,
        val type: String,
    ) : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onServiceFound(service: NsdServiceInfo) {
            runCatching {
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        if (!active) return
                        val host = info.host?.hostAddress ?: return
                        val port = info.port
                        if (port <= 0) return
                        onFound(
                            NasDiscovered(
                                name = info.serviceName.orEmpty().ifBlank { "$host:$port" },
                                protocol = proto,
                                host = host,
                                port = port,
                            )
                        )
                    }
                })
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {}
        override fun onDiscoveryStopped(serviceType: String) {
            if (pending > 0) pending--
            if (pending == 0 && active) onFinished()
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            if (pending > 0) pending--
            if (pending == 0 && active) onFinished()
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
    }
}
