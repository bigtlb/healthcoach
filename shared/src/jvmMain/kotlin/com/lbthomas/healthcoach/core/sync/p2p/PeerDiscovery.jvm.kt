package com.lbthomas.healthcoach.core.sync.p2p

import com.lbthomas.healthcoach.core.logging.LoggingConfig
import com.lbthomas.healthcoach.core.utils.currentEpochMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener
import javax.jmdns.impl.JmDNSImpl

actual open class PeerDiscoveryAdvertiser {
    companion object {
        // Re-register the service every 5 minutes to keep the multicast socket alive.
        // This counters sandbox environments (Flatpak, containers) where multicast group
        // membership may be silently dropped after extended idle periods.
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L

        // How long after starting JmDNS to check that it is still running. JmDNS probes and
        // announces in its first seconds; when the network refuses its sends it shuts itself
        // down in that window and only reports it through its own console logging.
        private const val STARTUP_CHECK_DELAY_MS = 15 * 1000L

        /**
         * System mDNS tool processes (avahi-publish, dns-sd) that are running. They are separate
         * processes and outlive the JVM unless stopped, so a shutdown hook stops them when the JVM
         * exits by any route that runs hooks (window close, Cmd-Q, Ctrl-C, SIGTERM). Otherwise
         * the service stays advertised after the app has exited. A force quit (SIGKILL) skips
         * hooks and can still leave one behind.
         */
        private val runningNativeProcesses: MutableSet<Process> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        private val nativeProcessShutdownHook: Unit by lazy {
            Runtime.getRuntime().addShutdownHook(Thread({
                runningNativeProcesses.forEach { it.destroy() }
            }, "HealthCoach-mDNS-tool-cleanup"))
        }

        /**
         * Finds the system mDNS tool for this OS (avahi-publish on Linux, dns-sd on macOS).
         * Returns null when there is none, and JmDNS is used instead.
         */
        private fun detectNativePublisher(): Pair<NativeMdnsPublisher, String>? {
            val osName = System.getProperty("os.name", "")
            val detected = NativeMdnsPublisher.detect(osName) { java.io.File(it).exists() }
            if (detected == null) {
                LoggingConfig.discoveryLogger.d("mDNS advertising: no system mDNS tool found (os.name=$osName), using JmDNS")
            } else {
                LoggingConfig.discoveryLogger.d(
                    "mDNS advertising: ${detected.first.toolName} found at ${detected.second}, " +
                        "will register through the system mDNS service"
                )
            }
            return detected
        }

        /** Describes why [dns] is no longer running, or returns null while it is running. */
        private fun jmdnsDownReason(dns: JmDNS): String? {
            val impl = dns as? JmDNSImpl ?: return null
            return when {
                impl.isClosing || impl.isClosed -> "it was closed"
                impl.isCanceling || impl.isCanceled -> "it shut itself down after its network sends failed"
                else -> null
            }
        }
    }

    private var jmdns: JmDNS? = null
    private var registeredService: ServiceInfo? = null
    private var _isAdvertising = false
    private var heartbeatThread: Thread? = null
    private var nativePublishProcess: Process? = null

    // Stored advertising parameters for heartbeat re-registration
    private var advertisingInstanceId: String = ""
    private var advertisingDeviceName: String = ""
    private var advertisingPort: Int = 0
    private var advertisingHostAddress: InetAddress? = null

    actual open val isAdvertising: Boolean
        get() = _isAdvertising

    actual open fun startAdvertising(instanceId: String, deviceName: String, port: Int): Result<Unit> {
        return try {
            stopAdvertising()

            // Store parameters for heartbeat re-registration
            advertisingInstanceId = instanceId
            advertisingDeviceName = deviceName
            advertisingPort = port

            val serviceName = "${PeerDiscoveryConstants.SERVICE_NAME_PREFIX} - ${instanceId.take(8)}"
            val hostAddress = getLocalNonLoopbackAddress() ?: InetAddress.getLocalHost()
            advertisingHostAddress = hostAddress

            // Prefer the system's mDNS service (avahi-publish on Linux, dns-sd on macOS) over
            // raw multicast from the JVM. See NativeMdnsPublisher for the problems this avoids.
            val nativePublisher = detectNativePublisher()
            if (nativePublisher != null) {
                val (publisher, executable) = nativePublisher
                return startNativeAdvertising(publisher, executable, serviceName, instanceId, deviceName, port, hostAddress)
            } else {
                // No system mDNS tool (Windows, or Linux without Avahi): use JmDNS with raw multicast
                val dns = JmDNS.create(hostAddress, "HealthCoach-${instanceId.take(8)}")
                jmdns = dns

                val properties = mapOf(
                    "instanceId" to instanceId,
                    "deviceName" to deviceName,
                    "interfaceVersion" to PeerDiscoveryConstants.INTERFACE_VERSION,
                    "port" to port.toString()
                )

                val serviceInfo = ServiceInfo.create(
                    PeerDiscoveryConstants.SERVICE_TYPE_JMDNS,
                    serviceName,
                    port,
                    0,
                    0,
                    properties
                )

                dns.registerService(serviceInfo)
                registeredService = serviceInfo
                _isAdvertising = true
                LoggingConfig.discoveryLogger.i(
                    "mDNS advertising registered via JmDNS for '$serviceName' on $hostAddress:$port; " +
                        "checking that it is still running in ${STARTUP_CHECK_DELAY_MS / 1000}s"
                )

                // Start heartbeat thread: confirms JmDNS stayed up, then keeps the multicast socket alive
                startHeartbeat(dns)

                Result.success(Unit)
            }
        } catch (e: Throwable) {
            LoggingConfig.discoveryLogger.e("Failed to start mDNS advertising: ${e.message}", e)
            _isAdvertising = false
            Result.failure(e)
        }
    }

    /**
     * Starts mDNS advertising through the system's mDNS service, using [publisher]'s
     * command-line tool. The tool keeps the service registered until its process is stopped.
     *
     * The tool's output is logged: it confirms the registration once the service is active on
     * the network, and reports errors. If the tool exits while advertising, it is restarted.
     */
    private fun startNativeAdvertising(
        publisher: NativeMdnsPublisher,
        executable: String,
        serviceName: String,
        instanceId: String,
        deviceName: String,
        port: Int,
        hostAddress: InetAddress
    ): Result<Unit> {
        return try {
            // The service type is passed without the ".local." suffix
            val serviceType = PeerDiscoveryConstants.SERVICE_TYPE_JMDNS.removeSuffix(".local.")

            val txtProps = listOf(
                "instanceId=$instanceId",
                "deviceName=$deviceName",
                "interfaceVersion=${PeerDiscoveryConstants.INTERFACE_VERSION}",
                "port=$port"
            )

            val command = publisher.command(executable, serviceName, serviceType, port, txtProps)
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            nativePublishProcess = process
            nativeProcessShutdownHook
            runningNativeProcesses.add(process)
            _isAdvertising = true
            LoggingConfig.discoveryLogger.i(
                "mDNS advertising starting via ${publisher.toolName} for '$serviceName' on $hostAddress:$port"
            )

            // Read the tool's output. Reading also stops a full pipe from blocking the tool.
            val recentOutput = ArrayDeque<String>()
            val outputReader = Thread {
                try {
                    process.inputStream.bufferedReader().forEachLine { line ->
                        synchronized(recentOutput) {
                            recentOutput.addLast(line)
                            if (recentOutput.size > 5) recentOutput.removeFirst()
                        }
                        if (publisher.isRegistrationConfirmed(line)) {
                            LoggingConfig.discoveryLogger.i("mDNS advertising active via ${publisher.toolName} for '$serviceName'")
                        } else {
                            LoggingConfig.discoveryLogger.d("${publisher.toolName}: $line")
                        }
                    }
                } catch (_: java.io.IOException) {
                    // The stream closes when the process is stopped
                }
            }.apply {
                isDaemon = true
                name = "HealthCoach-${publisher.toolName}-output"
                start()
            }

            // Monitor the process in a background thread
            Thread {
                try {
                    val exitCode = process.waitFor()
                    runningNativeProcesses.remove(process)
                    outputReader.join(1000)
                    // Restart only if this is still the current process: after stopAdvertising()
                    // and a new startAdvertising(), the old process's exit must not restart it again.
                    if (_isAdvertising && nativePublishProcess === process) {
                        val lastOutput = synchronized(recentOutput) { recentOutput.joinToString(" | ") }
                        LoggingConfig.discoveryLogger.w(
                            "${publisher.toolName} exited with code $exitCode, restarting after 1s delay. " +
                                "Last output: ${lastOutput.ifEmpty { "(none)" }}"
                        )
                        Thread.sleep(1000)
                        if (_isAdvertising && nativePublishProcess === process) {
                            val result = startNativeAdvertising(
                                publisher, executable, serviceName, instanceId, deviceName, port, hostAddress
                            )
                            if (result.isFailure) {
                                LoggingConfig.discoveryLogger.e("Failed to restart ${publisher.toolName}: ${result.exceptionOrNull()?.message}")
                                _isAdvertising = false
                            }
                        }
                    }
                } catch (e: InterruptedException) {
                    // Expected when we stop advertising
                }
            }.apply {
                isDaemon = true
                name = "HealthCoach-${publisher.toolName}-monitor"
                start()
            }

            Result.success(Unit)
        } catch (e: Throwable) {
            LoggingConfig.discoveryLogger.e("Failed to start ${publisher.toolName} advertising: ${e.message}", e)
            _isAdvertising = false
            Result.failure(e)
        }
    }

    /**
     * Background heartbeat that periodically refreshes the mDNS service registration.
     *
     * In sandboxed environments (Flatpak, containers), the multicast UDP socket may become
     * stale after hours of operation — the socket remains open but multicast group membership
     * is silently dropped by the network stack or sandbox. The heartbeat keeps the socket
     * alive by re-registering the service periodically, ensuring multicast announcements
     * continue to reach the network.
     *
     * Note: we cannot rely on [JmDNS.getServiceInfo] to detect stale sockets, because it
     * checks the local JmDNS registry cache, which always returns the service info for
     * locally-registered services even when the underlying multicast socket is stale.
     * The only reliable fix is to re-register unconditionally at regular intervals.
     *
     * Additionally, the heartbeat detects DHCP IP address changes and restarts advertising
     * on the new address, so the service remains discoverable after lease renewals.
     *
     * JmDNS does not report send failures to the caller: it logs them to the console and shuts
     * itself down. So the first check runs [STARTUP_CHECK_DELAY_MS] after starting and logs
     * whether JmDNS is actually running, and each later heartbeat restarts it if it has stopped.
     */
    private fun startHeartbeat(dns: JmDNS) {
        heartbeatThread = Thread {
            var isStartupCheck = true
            while (_isAdvertising) {
                try {
                    Thread.sleep(if (isStartupCheck) STARTUP_CHECK_DELAY_MS else HEARTBEAT_INTERVAL_MS)
                    if (!_isAdvertising || jmdns == null) break

                    val downReason = jmdnsDownReason(dns)
                    if (isStartupCheck) {
                        isStartupCheck = false
                        if (downReason == null) {
                            LoggingConfig.discoveryLogger.i("mDNS advertising via JmDNS is running on ${advertisingHostAddress?.hostAddress}")
                        } else {
                            // Log now; the next heartbeat restarts it. Restarting here would loop every few seconds.
                            logJmdnsDown(downReason)
                        }
                        continue
                    }

                    if (downReason != null) {
                        logJmdnsDown(downReason)
                        LoggingConfig.discoveryLogger.i("Restarting mDNS advertising because JmDNS stopped")
                        stopAdvertising()
                        val result = startAdvertising(advertisingInstanceId, advertisingDeviceName, advertisingPort)
                        if (result.isFailure) {
                            LoggingConfig.discoveryLogger.e("Failed to restart mDNS advertising: ${result.exceptionOrNull()?.message}")
                            _isAdvertising = false
                            break
                        }
                        continue
                    }

                    val currentAddress = getLocalNonLoopbackAddress() ?: InetAddress.getLocalHost()

                    // Check if the IP address has changed (e.g., DHCP lease renewal)
                    val previousAddress = advertisingHostAddress
                    if (previousAddress != null && !currentAddress.hostAddress.equals(previousAddress.hostAddress, ignoreCase = true)) {
                        LoggingConfig.discoveryLogger.i("mDNS heartbeat: IP changed from ${previousAddress.hostAddress} to ${currentAddress.hostAddress}, restarting advertising")
                        stopAdvertising()
                        val result = startAdvertising(advertisingInstanceId, advertisingDeviceName, advertisingPort)
                        if (result.isFailure) {
                            LoggingConfig.discoveryLogger.e("Failed to restart mDNS advertising after IP change: ${result.exceptionOrNull()?.message}")
                            _isAdvertising = false
                            break
                        }
                        continue
                    }

                    // Unconditionally re-register the service to keep the multicast socket alive.
                    // In sandboxed environments (Flatpak), multicast group membership may be
                    // silently dropped after extended idle periods. Re-registering sends new
                    // multicast DNS-SD announcements that refresh the socket and group membership.
                    // We cannot use getServiceInfo() to check first, because it queries the local
                    // JmDNS registry cache, which always returns the service for locally-registered
                    // services even when the multicast socket is stale.
                    val serviceName = "${PeerDiscoveryConstants.SERVICE_NAME_PREFIX} - ${advertisingInstanceId.take(8)}"
                    LoggingConfig.discoveryLogger.d("mDNS heartbeat: refreshing service registration for '$serviceName' on ${currentAddress.hostAddress}")
                    reRegisterService(dns)
                } catch (e: InterruptedException) {
                    // Thread is being interrupted (likely stopAdvertising)
                    break
                } catch (e: Throwable) {
                    LoggingConfig.discoveryLogger.w("mDNS advertising heartbeat check failed: ${e.message}")
                    // Try to recover by restarting advertising
                    if (_isAdvertising) {
                        LoggingConfig.discoveryLogger.i("Attempting to restart mDNS advertising after heartbeat failure")
                        try {
                            stopAdvertising()
                            val result = startAdvertising(advertisingInstanceId, advertisingDeviceName, advertisingPort)
                            if (result.isFailure) {
                                LoggingConfig.discoveryLogger.e("Failed to restart mDNS advertising: ${result.exceptionOrNull()?.message}")
                                _isAdvertising = false
                                break
                            }
                        } catch (e: Throwable) {
                            LoggingConfig.discoveryLogger.e("Fatal error restarting mDNS advertising: ${e.message}")
                            _isAdvertising = false
                            break
                        }
                    }
                }
            }
        }.apply {
            isDaemon = true
            name = "HealthCoach-mDNS-Heartbeat"
            start()
        }
    }

    private fun logJmdnsDown(reason: String) {
        LoggingConfig.discoveryLogger.e(
            "mDNS advertising via JmDNS is NOT running on ${advertisingHostAddress?.hostAddress}: $reason. " +
                "Other devices cannot discover this one. JmDNS writes the underlying errors to the console; " +
                "NoRouteToHostException there usually means the OS blocked local network access " +
                "(on macOS, the Local Network permission of the app that launched HealthCoach)."
        )
    }

    /**
     * Re-registers the mDNS service with stored advertising parameters.
     */
    private fun reRegisterService(dns: JmDNS) {
        val properties = mapOf(
            "instanceId" to advertisingInstanceId,
            "deviceName" to advertisingDeviceName,
            "interfaceVersion" to PeerDiscoveryConstants.INTERFACE_VERSION,
            "port" to advertisingPort.toString()
        )

        val serviceName = "${PeerDiscoveryConstants.SERVICE_NAME_PREFIX} - ${advertisingInstanceId.take(8)}"
        val serviceInfo = ServiceInfo.create(
            PeerDiscoveryConstants.SERVICE_TYPE_JMDNS,
            serviceName,
            advertisingPort,
            0,
            0,
            properties
        )

        try {
            dns.unregisterService(registeredService ?: serviceInfo)
        } catch (_: Exception) {
            // Service may have already been unregistered; ignore
        }

        dns.registerService(serviceInfo)
        registeredService = serviceInfo
    }

    actual open fun stopAdvertising(): Result<Unit> {
        return try {
            _isAdvertising = false

            // Stop the system mDNS tool (avahi-publish or dns-sd) if running
            nativePublishProcess?.destroy()
            nativePublishProcess = null

            // Stop JmDNS if running
            heartbeatThread?.interrupt()
            heartbeatThread = null
            registeredService?.let {
                jmdns?.unregisterService(it)
                registeredService = null
            }
            jmdns?.close()
            jmdns = null

            advertisingInstanceId = ""
            advertisingDeviceName = ""
            advertisingPort = 0
            advertisingHostAddress = null
            LoggingConfig.discoveryLogger.i("mDNS advertising stopped")
            Result.success(Unit)
        } catch (e: Throwable) {
            LoggingConfig.discoveryLogger.e("Error stopping mDNS advertising: ${e.message}", e)
            Result.failure(e)
        }
    }

    private fun getLocalNonLoopbackAddress(): InetAddress? = LanAddressSelector.findLocalLanAddress()
}

actual open class PeerDiscoveryBrowser {
    private var jmdns: JmDNS? = null
    private var activeListener: ServiceListener? = null
    private var _isBrowsing = false
    private var localInstanceId: String = ""

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    actual open val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    actual open val isBrowsing: Boolean
        get() = _isBrowsing

    actual open fun startBrowsing(localInstanceId: String) {
        if (_isBrowsing) return
        this.localInstanceId = localInstanceId
        try {
            val hostAddress = getLocalNonLoopbackAddress() ?: InetAddress.getLocalHost()
            val dns = JmDNS.create(hostAddress, "HealthCoachBrowser")
            jmdns = dns

            val listener = object : ServiceListener {
                override fun serviceAdded(event: ServiceEvent) {
                    dns.requestServiceInfo(event.type, event.name, 1000)
                }

                override fun serviceRemoved(event: ServiceEvent) {
                    val removedName = event.name
                    _discoveredPeers.update { list ->
                        list.filterNot { peer ->
                            peer.name == removedName ||
                            "${PeerDiscoveryConstants.SERVICE_NAME_PREFIX} - ${peer.instanceId.take(8)}" == removedName ||
                            removedName.contains(peer.instanceId.take(8))
                        }
                    }
                    LoggingConfig.discoveryLogger.d("mDNS service removed: $removedName")
                }

                override fun serviceResolved(event: ServiceEvent) {
                    val info = event.info ?: return
                    handleResolvedService(info)
                }
            }

            activeListener = listener
            dns.addServiceListener(PeerDiscoveryConstants.SERVICE_TYPE_JMDNS, listener)
            _isBrowsing = true
            LoggingConfig.discoveryLogger.i("mDNS service browsing started on $hostAddress")

            Thread {
                try {
                    val existing = dns.list(PeerDiscoveryConstants.SERVICE_TYPE_JMDNS, 2000)
                    for (info in existing) {
                        handleResolvedService(info)
                    }
                } catch (_: Exception) {}
            }.apply {
                isDaemon = true
                name = "HealthCoach-PeerDiscovery-Scanner"
                start()
            }
        } catch (e: Throwable) {
            LoggingConfig.discoveryLogger.e("Failed to start mDNS browsing: ${e.message}", e)
            _isBrowsing = false
        }
    }

    private fun handleResolvedService(info: ServiceInfo) {
        val peerInstanceId = info.getPropertyString("instanceId") ?: ""

        // Filter out local instance
        if (peerInstanceId.isBlank() || peerInstanceId == this@PeerDiscoveryBrowser.localInstanceId) {
            return
        }

        val name = info.getPropertyString("deviceName")?.takeIf { it.isNotBlank() } ?: info.name
        val port = info.port
        val host = info.inet4Addresses.firstOrNull()?.hostAddress
            ?: info.hostAddresses.firstOrNull()
            ?: ""

        if (host.isNotBlank() && port > 0) {
            val peer = DiscoveredPeer(
                instanceId = peerInstanceId,
                name = name,
                host = host,
                port = port,
                interfaceVersion = info.getPropertyString("interfaceVersion") ?: PeerDiscoveryConstants.INTERFACE_VERSION,
                lastSeenTimestamp = currentEpochMillis()
            )

            _discoveredPeers.update { current ->
                val updated = current.filterNot { it.instanceId == peer.instanceId }.toMutableList()
                updated.add(peer)
                updated.sortedBy { it.name }
            }
            LoggingConfig.discoveryLogger.i("Discovered peer: '$name' ($host:$port, id: $peerInstanceId)")
        }
    }

    actual open fun stopBrowsing() {
        try {
            activeListener?.let {
                jmdns?.removeServiceListener(PeerDiscoveryConstants.SERVICE_TYPE_JMDNS, it)
                activeListener = null
            }
            jmdns?.close()
            jmdns = null
            _isBrowsing = false
            LoggingConfig.discoveryLogger.i("mDNS service browsing stopped")
        } catch (e: Throwable) {
            LoggingConfig.discoveryLogger.e("Error stopping mDNS browsing: ${e.message}", e)
        }
    }

    actual open fun clearPeers() {
        _discoveredPeers.value = emptyList()
    }

    actual open suspend fun resolvePeer(targetInstanceId: String, timeoutMillis: Long): DiscoveredPeer? {
        if (targetInstanceId.isBlank()) return null

        val existing = _discoveredPeers.value.firstOrNull { it.instanceId == targetInstanceId }
        if (existing != null) return existing

        val wasBrowsing = _isBrowsing
        if (!wasBrowsing) {
            startBrowsing("")
        }

        return try {
            withTimeoutOrNull(timeoutMillis) {
                _discoveredPeers.filter { list ->
                    list.any { it.instanceId == targetInstanceId }
                }.first().firstOrNull { it.instanceId == targetInstanceId }
            }
        } finally {
            if (!wasBrowsing) {
                stopBrowsing()
            }
        }
    }

    private fun getLocalNonLoopbackAddress(): InetAddress? = LanAddressSelector.findLocalLanAddress()
}
