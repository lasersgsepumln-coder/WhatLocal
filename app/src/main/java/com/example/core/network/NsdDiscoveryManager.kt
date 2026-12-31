package com.example.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Real mDNS / DNS-SD local discovery using Android NsdManager.
 * No Internet, cloud servers, or location permissions required.
 */
class NsdDiscoveryManager(private val context: Context) {

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var ownDeviceId: String = ""
    private var registeredServiceName: String = ""

    private val peersMap = ConcurrentHashMap<String, DiscoveredPeer>()
    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _isRegistered = MutableStateFlow(false)
    val isRegistered: StateFlow<Boolean> = _isRegistered.asStateFlow()

    private val _statusMessage = MutableStateFlow("Detección en espera")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    fun registerService(deviceId: String, displayName: String, port: Int, shortFingerprint: String) {
        ownDeviceId = deviceId
        unregisterService()
        val info = NsdServiceInfo().apply {
            serviceName = "WhatLocal-${deviceId.take(6)}"
            serviceType = ProtocolConstants.NSD_SERVICE_TYPE
            setPort(port)
            setAttribute("id", deviceId)
            setAttribute("name", displayName.take(32))
            setAttribute("fp", shortFingerprint.take(16))
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                registeredServiceName = serviceInfo.serviceName
                _isRegistered.value = true
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
                _isRegistered.value = false
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                _isRegistered.value = false
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _isRegistered.value = false
            }
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "Unable to register NSD service", it)
        }
    }

    fun unregisterService() {
        registrationListener?.let { listener ->
            runCatching { nsdManager.unregisterService(listener) }
        }
        registrationListener = null
        _isRegistered.value = false
    }

    fun startDiscovery(ownId: String) {
        ownDeviceId = ownId
        stopDiscovery()
        acquireMulticastLock()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isDiscovering.value = true
                _statusMessage.value = "Buscando dispositivos cercanos en la red local..."
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_whatlocal")) return
                if (service.serviceName == registeredServiceName) return
                resolvePeer(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                peersMap.entries.removeIf { it.value.serviceName == service.serviceName }
                emitPeers()
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
                _statusMessage.value = "Detección detenida"
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
                _statusMessage.value = "No se pudo iniciar mDNS (código $errorCode)"
                stopDiscovery()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }
        }

        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(
                ProtocolConstants.NSD_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        }.onFailure {
            _isDiscovering.value = false
            _statusMessage.value = "Error iniciando búsqueda local: ${it.localizedMessage}"
        }
    }

    private fun resolvePeer(service: NsdServiceInfo) {
        runCatching {
            @Suppress("DEPRECATION")
            nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "Resolve failed for ${serviceInfo.serviceName}: $errorCode")
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val attrs = serviceInfo.attributes
                    val peerId = attrs["id"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                    if (peerId.isNotBlank() && peerId == ownDeviceId) return

                    val ip = resolveHostAddress(serviceInfo) ?: return
                    val name = attrs["name"]?.let { String(it, Charsets.UTF_8) }
                        ?.takeIf { it.isNotBlank() } ?: serviceInfo.serviceName
                    val fp = attrs["fp"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                    val key = peerId.ifBlank { "${serviceInfo.serviceName}_$ip" }

                    peersMap[key] = DiscoveredPeer(
                        serviceName = serviceInfo.serviceName,
                        deviceId = peerId.ifBlank { key },
                        displayName = name,
                        ipAddress = ip,
                        port = serviceInfo.port,
                        shortFingerprint = fp,
                        lastSeen = System.currentTimeMillis()
                    )
                    emitPeers()
                }
            })
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveHostAddress(info: NsdServiceInfo): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses.firstOrNull { !it.isLoopbackAddress && it.address.size == 4 }?.hostAddress
                ?: info.hostAddresses.firstOrNull()?.hostAddress
        } else {
            info.host?.hostAddress
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        _isDiscovering.value = false
        releaseMulticastLock()
    }

    fun clearDiscovered() {
        peersMap.clear()
        emitPeers()
    }

    private fun emitPeers() {
        _discoveredPeers.update {
            peersMap.values.sortedByDescending { it.lastSeen }
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("whatlocal_mdns_lock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) multicastLock?.acquire()
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
    }

    fun shutdown() {
        stopDiscovery()
        unregisterService()
    }

    companion object {
        private const val TAG = "NsdDiscovery"
    }
}
