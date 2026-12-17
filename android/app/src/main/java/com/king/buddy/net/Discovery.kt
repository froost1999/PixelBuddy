package com.king.buddy.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FoundPc(val serviceName: String, val name: String, val host: String, val port: Int, val tls: Boolean)

/** Finds PCs advertising _pixelbuddy._tcp on the Wi-Fi (the companion does this via mDNS). */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val _found = MutableStateFlow<List<FoundPc>>(emptyList())
    val found: StateFlow<List<FoundPc>> = _found.asStateFlow()
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        if (listener != null) return
        _found.value = emptyList()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { listener = null }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType.contains("_pixelbuddy")) enqueue(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                _found.value = _found.value.filterNot { it.serviceName == info.serviceName }
            }
        }
        listener = l
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
        } catch (e: Exception) {
            listener = null
        }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        try { nsd.stopServiceDiscovery(l) } catch (e: Exception) { /* already stopped */ }
        synchronized(queue) { queue.clear(); resolving = false }
    }

    // NsdManager can only resolve one service at a time, so resolve them in turn.
    private fun enqueue(info: NsdServiceInfo) {
        synchronized(queue) {
            queue.addLast(info)
            if (resolving) return
            resolving = true
        }
        resolveNext()
    }

    private fun resolveNext() {
        val next = synchronized(queue) {
            val n = queue.removeFirstOrNull()
            if (n == null) resolving = false
            n
        } ?: return
        @Suppress("DEPRECATION")
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = resolveNext()
            override fun onServiceResolved(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                val host = info.host?.hostAddress
                if (host != null) {
                    val attrs = info.attributes
                    val name = attrs["name"]?.let { String(it, Charsets.UTF_8) } ?: info.serviceName
                    val tls = attrs["tls"]?.let { String(it, Charsets.UTF_8) } == "1"
                    val pc = FoundPc(info.serviceName, name, host, info.port, tls)
                    _found.value = _found.value.filterNot { it.serviceName == pc.serviceName } + pc
                }
                resolveNext()
            }
        })
    }

    companion object {
        const val SERVICE_TYPE = "_pixelbuddy._tcp"
    }
}
