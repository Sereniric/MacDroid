package com.macdroid.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ext.SdkExtensions
import android.util.Log
import java.net.Inet4Address
import java.net.InetAddress
import java.util.ArrayDeque

class MacDroidNsdDiscovery(
    context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onServicesChanged(services: List<MacDroidService>)
        fun onStatusChanged(status: String)
    }

    private val appContext = context.applicationContext
    private val nsdManager =
        appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val discoveredServices = linkedMapOf<String, NsdServiceInfo>()
    private val resolvedServices = linkedMapOf<String, MacDroidService>()
    private val pendingResolutions = ArrayDeque<String>()
    private val resolveFailures = mutableMapOf<String, Int>()

    private var running = false
    private var networkCallbackRegistered = false
    private var activeNetwork: Network? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var stopRequested = false
    private var retryAttempt = 0
    private var networkGeneration = 0L
    private var activeResolveToken: Long? = null
    private var resolvingServiceName: String? = null
    private var nextResolveToken = 0L
    private var resolveTimeout: Runnable? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val retryRunnable = Runnable {
        if (running && activeNetwork != null && discoveryListener == null) {
            beginDiscovery()
        }
    }

    private val connectivityCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            mainHandler.post {
                if (!running || activeNetwork == network) return@post
                Log.i(TAG, "Default network became available: $network")
                activeNetwork = network
                clearServices()
                restartDiscovery()
            }
        }

        override fun onLost(network: Network) {
            mainHandler.post {
                if (!running || activeNetwork != network) return@post
                Log.i(TAG, "Default network was lost: $network")
                activeNetwork = connectivityManager.activeNetwork?.takeIf { it != network }
                clearServices()
                if (activeNetwork == null) {
                    listener.onStatusChanged(appContext.getString(R.string.waiting_for_network))
                    stopDiscovery()
                } else {
                    restartDiscovery()
                }
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        networkGeneration++
        activeNetwork = connectivityManager.activeNetwork
        acquireMulticastLock()

        try {
            connectivityManager.registerDefaultNetworkCallback(
                connectivityCallback,
                mainHandler,
            )
            networkCallbackRegistered = true
        } catch (exception: SecurityException) {
            Log.e(TAG, "Unable to monitor network changes", exception)
            listener.onStatusChanged(
                appContext.getString(
                    R.string.network_monitor_failed,
                    exception.message.orEmpty(),
                ),
            )
        }

        if (activeNetwork == null) {
            listener.onStatusChanged(appContext.getString(R.string.waiting_for_network))
        } else {
            beginDiscovery()
        }
    }

    fun stop() {
        if (!running && !networkCallbackRegistered) return
        running = false
        activeNetwork = null
        stopRequested = false
        mainHandler.removeCallbacks(retryRunnable)
        clearServices()
        releaseMulticastLock()

        if (networkCallbackRegistered) {
            try {
                connectivityManager.unregisterNetworkCallback(connectivityCallback)
            } catch (exception: IllegalArgumentException) {
                Log.w(TAG, "Network callback was already unregistered", exception)
            } finally {
                networkCallbackRegistered = false
            }
        }

        stopDiscovery()
        listener.onStatusChanged(appContext.getString(R.string.discovery_stopped))
    }

    private fun beginDiscovery() {
        if (!running || activeNetwork == null || discoveryListener != null) return

        val currentListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                mainHandler.post {
                    if (discoveryListener !== this) return@post
                    retryAttempt = 0
                    Log.i(TAG, "Started NSD browsing for $serviceType")
                    listener.onStatusChanged(appContext.getString(R.string.discovery_searching))
                    if (!running || activeNetwork == null || stopRequested) {
                        stopDiscovery()
                    }
                }
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                mainHandler.post {
                    if (discoveryListener !== this || !running) return@post
                    handleServiceFound(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                mainHandler.post {
                    if (discoveryListener !== this) return@post
                    handleServiceLost(serviceInfo)
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                mainHandler.post {
                    if (discoveryListener !== this) return@post
                    discoveryListener = null
                    stopRequested = false
                    if (running && activeNetwork != null) {
                        beginDiscovery()
                    }
                }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                mainHandler.post {
                    if (discoveryListener !== this) return@post
                    discoveryListener = null
                    stopRequested = false
                    reportDiscoveryFailure("start", errorCode)
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                mainHandler.post {
                    if (discoveryListener !== this) return@post
                    discoveryListener = null
                    stopRequested = false
                    reportDiscoveryFailure("stop", errorCode)
                }
            }
        }

        discoveryListener = currentListener
        try {
            nsdManager.discoverServices(
                SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                currentListener,
            )
        } catch (exception: IllegalArgumentException) {
            if (discoveryListener === currentListener) {
                discoveryListener = null
            }
            reportDiscoveryFailure("start", NsdManager.FAILURE_INTERNAL_ERROR, exception)
        } catch (exception: SecurityException) {
            if (discoveryListener === currentListener) {
                discoveryListener = null
            }
            reportDiscoveryFailure("start", NsdManager.FAILURE_INTERNAL_ERROR, exception)
        }
    }

    private fun restartDiscovery() {
        mainHandler.removeCallbacks(retryRunnable)
        if (discoveryListener == null) {
            beginDiscovery()
            return
        }
        stopDiscovery()
    }

    private fun stopDiscovery() {
        val currentListener = discoveryListener ?: return
        if (stopRequested) return
        stopRequested = true
        try {
            nsdManager.stopServiceDiscovery(currentListener)
        } catch (exception: IllegalArgumentException) {
            Log.w(TAG, "Discovery listener was already stopped", exception)
            discoveryListener = null
            stopRequested = false
            if (running && activeNetwork != null) {
                scheduleRetry()
            }
        }
    }

    private fun handleServiceFound(serviceInfo: NsdServiceInfo) {
        val name = serviceInfo.serviceName ?: return
        if (discoveredServices.containsKey(name)) return

        Log.i(TAG, "Discovered MacDroid service: $name")
        discoveredServices[name] = serviceInfo
        if (name !in resolvedServices && name !in pendingResolutions &&
            name != resolvingServiceName
        ) {
            pendingResolutions.addLast(name)
        }
        publishServices()
        resolveNext()
    }

    private fun handleServiceLost(serviceInfo: NsdServiceInfo) {
        val name = serviceInfo.serviceName ?: return
        if (discoveredServices.remove(name) == null) return
        Log.i(TAG, "MacDroid service disappeared: $name")
        resolvedServices.remove(name)
        pendingResolutions.remove(name)
        resolveFailures.remove(name)
        publishServices()
    }

    private fun resolveNext() {
        if (!running || activeResolveToken != null) return

        while (pendingResolutions.isNotEmpty()) {
            val name = pendingResolutions.removeFirst()
            val serviceInfo = discoveredServices[name] ?: continue
            val token = ++nextResolveToken
            val generation = networkGeneration
            activeResolveToken = token
            resolvingServiceName = name

            val timeout = Runnable {
                if (activeResolveToken == token) {
                    completeResolve(
                        token = token,
                        generation = generation,
                        serviceName = name,
                        resolvedInfo = null,
                        error = "Service resolution timed out",
                    )
                }
            }
            resolveTimeout = timeout
            mainHandler.postDelayed(timeout, RESOLVE_TIMEOUT_MILLIS)

            @Suppress("DEPRECATION")
            try {
                nsdManager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(
                            failedServiceInfo: NsdServiceInfo,
                            errorCode: Int,
                        ) {
                            mainHandler.post {
                                completeResolve(
                                    token,
                                    generation,
                                    name,
                                    null,
                                    "Resolve failed with error $errorCode",
                                )
                            }
                        }

                        override fun onServiceResolved(resolvedInfo: NsdServiceInfo) {
                            mainHandler.post {
                                completeResolve(
                                    token,
                                    generation,
                                    name,
                                    resolvedInfo,
                                    null,
                                )
                            }
                        }
                    },
                )
            } catch (exception: IllegalArgumentException) {
                completeResolve(
                    token,
                    generation,
                    name,
                    null,
                    exception.message ?: "Unable to resolve service",
                )
            } catch (exception: SecurityException) {
                completeResolve(
                    token,
                    generation,
                    name,
                    null,
                    exception.message ?: "Service resolution was not permitted",
                )
            }
            return
        }
    }

    private fun completeResolve(
        token: Long,
        generation: Long,
        serviceName: String,
        resolvedInfo: NsdServiceInfo?,
        error: String?,
    ) {
        if (activeResolveToken != token) return
        activeResolveToken = null
        resolvingServiceName = null
        resolveTimeout?.let(mainHandler::removeCallbacks)
        resolveTimeout = null

        if (generation == networkGeneration &&
            discoveredServices.containsKey(serviceName)
        ) {
            val address = resolvedInfo?.let(::getPreferredAddress)
            val ipAddress = address?.hostAddress
            val port = resolvedInfo?.port ?: 0
            if (error == null && address != null && ipAddress != null &&
                port in 1..MAX_PORT
            ) {
                val resolvedService = MacDroidService(
                    instanceName = resolvedInfo.serviceName ?: serviceName,
                    hostName = getResolvedHostname(resolvedInfo, address, serviceName),
                    ipAddress = ipAddress,
                    port = port,
                )
                resolvedServices[serviceName] = resolvedService
                Log.i(
                    TAG,
                    "Resolved $serviceName to ${resolvedService.hostName} " +
                        "(${resolvedService.ipAddress}:${resolvedService.port})",
                )
                resolveFailures.remove(serviceName)
                listener.onStatusChanged(
                    appContext.getString(R.string.found_device, resolvedService.instanceName),
                )
                publishServices()
            } else {
                scheduleResolveRetry(serviceName, error ?: "Resolved service has no address or valid port")
            }
        }
        resolveNext()
    }

    private fun getPreferredAddress(serviceInfo: NsdServiceInfo): InetAddress? {
        val addresses = getResolvedAddresses(serviceInfo)
        return addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
    }

    private fun getResolvedAddresses(serviceInfo: NsdServiceInfo): List<InetAddress> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7
        ) {
            return serviceInfo.hostAddresses
        }
        @Suppress("DEPRECATION")
        return listOfNotNull(serviceInfo.host)
    }

    private fun getResolvedHostname(
        serviceInfo: NsdServiceInfo,
        address: InetAddress,
        fallback: String,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 17
        ) {
            serviceInfo.hostname?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return address.hostName?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun scheduleResolveRetry(serviceName: String, reason: String) {
        val failures = resolveFailures[serviceName] ?: 0
        Log.w(TAG, "Unable to resolve $serviceName: $reason")
        listener.onStatusChanged(appContext.getString(R.string.resolve_retry, serviceName))
        if (failures >= MAX_RESOLVE_RETRIES) return

        resolveFailures[serviceName] = failures + 1
        val generation = networkGeneration
        val delayMillis = 1_000L * (1L shl failures)
        mainHandler.postDelayed({
            if (running && generation == networkGeneration &&
                discoveredServices.containsKey(serviceName) &&
                serviceName !in resolvedServices &&
                serviceName !in pendingResolutions &&
                serviceName != resolvingServiceName
            ) {
                pendingResolutions.addLast(serviceName)
                resolveNext()
            }
        }, delayMillis)
    }

    private fun clearServices() {
        networkGeneration++
        discoveredServices.clear()
        resolvedServices.clear()
        pendingResolutions.clear()
        resolveFailures.clear()
        publishServices()
    }

    private fun acquireMulticastLock() {
        if (!requiresMulticastLock() || multicastLock?.isHeld == true) return
        try {
            multicastLock = wifiManager.createMulticastLock(TAG).apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (exception: SecurityException) {
            Log.e(TAG, "Unable to acquire the Wi-Fi multicast lock", exception)
            listener.onStatusChanged(
                appContext.getString(
                    R.string.multicast_lock_failed,
                    exception.message.orEmpty(),
                ),
            )
        }
    }

    private fun releaseMulticastLock() {
        multicastLock?.let { lock ->
            if (lock.isHeld) lock.release()
        }
        multicastLock = null
    }

    private fun publishServices() {
        listener.onServicesChanged(resolvedServices.values.toList())
    }

    private fun reportDiscoveryFailure(
        operation: String,
        errorCode: Int,
        exception: Exception? = null,
    ) {
        val detail = appContext.getString(R.string.discovery_failed, operation, errorCode)
        if (exception == null) {
            Log.e(TAG, detail)
        } else {
            Log.e(TAG, detail, exception)
        }
        listener.onStatusChanged(detail)
        if (running && activeNetwork != null) {
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (!running || activeNetwork == null) return
        mainHandler.removeCallbacks(retryRunnable)
        val delayMillis = minOf(
            MAX_RETRY_DELAY_MILLIS,
            1_000L * (1L shl retryAttempt.coerceAtMost(MAX_RETRY_SHIFT)),
        )
        retryAttempt++
        mainHandler.postDelayed(retryRunnable, delayMillis)
    }

    companion object {
        private const val TAG = "MacDroidNsd"
        private const val SERVICE_TYPE = "_macdroid._tcp."
        private const val MAX_PORT = 65_535
        private const val MAX_RESOLVE_RETRIES = 3
        private const val RESOLVE_TIMEOUT_MILLIS = 10_000L
        private const val MAX_RETRY_DELAY_MILLIS = 30_000L
        private const val MAX_RETRY_SHIFT = 5

        private fun requiresMulticastLock(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) < 7
    }
}
