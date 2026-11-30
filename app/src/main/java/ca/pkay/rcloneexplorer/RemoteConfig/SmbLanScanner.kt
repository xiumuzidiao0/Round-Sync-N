package ca.pkay.rcloneexplorer.RemoteConfig

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import ca.pkay.rcloneexplorer.util.FLog
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredSmbHost(
    val ip: String,
    val port: Int = SmbConfigUtils.DEFAULT_SMB_PORT,
    val hostName: String? = null,
    val workgroup: String? = null,
    val viaMdns: Boolean = false,
    val viaTcpScan: Boolean = false
)

class SmbLanScanner(private val context: Context) {

    interface Listener {
        fun onHostDiscovered(host: DiscoveredSmbHost)
        fun onScanFinished(totalFound: Int, noLanDetected: Boolean)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val nsdManager: NsdManager? =
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val isScanning = AtomicBoolean(false)
    private val isFinishedNotified = AtomicBoolean(false)
    private val discoveredMap = ConcurrentHashMap<String, DiscoveredSmbHost>()
    private val activeCallbacksApi34 = CopyOnWriteArrayList<NsdManager.ServiceInfoCallback>()

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var tcpExecutor: ExecutorService? = null
    private var resolveExecutor: ExecutorService? = null
    private var coordinatorExecutor: ExecutorService? = null
    private var currentListener: Listener? = null

    fun startScan(listener: Listener) {
        stopScan()
        currentListener = listener
        discoveredMap.clear()
        isScanning.set(true)
        isFinishedNotified.set(false)

        val tcpPool = Executors.newFixedThreadPool(TCP_THREAD_COUNT)
        val resolvePool = Executors.newSingleThreadExecutor()
        val coordPool = Executors.newSingleThreadExecutor()
        tcpExecutor = tcpPool
        resolveExecutor = resolvePool
        coordinatorExecutor = coordPool

        startMdnsDiscovery(resolvePool)

        val targets = collectSubnetTargets()
        val noLan = targets.isEmpty()

        coordPool.execute {
            try {
                if (targets.isNotEmpty()) {
                    val latch = CountDownLatch(targets.size)
                    for (ip in targets) {
                        if (!isScanning.get()) {
                            latch.countDown()
                            continue
                        }
                        try {
                            tcpPool.execute {
                                try {
                                    if (isScanning.get() && isTcpPortOpen(ip, SmbConfigUtils.DEFAULT_SMB_PORT)) {
                                        emitOrMergeHost(
                                            DiscoveredSmbHost(
                                                ip = ip,
                                                port = SmbConfigUtils.DEFAULT_SMB_PORT,
                                                viaTcpScan = true
                                            )
                                        )
                                        val identity = queryNetBiosOrReverseDns(ip)
                                        if (isScanning.get() && (identity.hostName != null || identity.workgroup != null)) {
                                            emitOrMergeHost(
                                                DiscoveredSmbHost(
                                                    ip = ip,
                                                    port = SmbConfigUtils.DEFAULT_SMB_PORT,
                                                    hostName = identity.hostName,
                                                    workgroup = identity.workgroup,
                                                    viaTcpScan = true
                                                )
                                            )
                                        }
                                    }
                                } finally {
                                    latch.countDown()
                                }
                            }
                        } catch (_: Exception) {
                            latch.countDown()
                        }
                    }
                    latch.await(TCP_SCAN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } else {
                    Thread.sleep(MDNS_GRACE_WHEN_NO_SUBNET_MS)
                }

                if (isScanning.get()) {
                    Thread.sleep(MDNS_POST_SCAN_GRACE_MS)
                }
            } catch (_: InterruptedException) {
                // Scan cancelled
            } finally {
                finishScanOnMain(noLan && discoveredMap.isEmpty())
            }
        }

        mainHandler.postDelayed({
            if (isScanning.get()) {
                finishScanOnMain(noLan && discoveredMap.isEmpty())
            }
        }, MAX_SCAN_DURATION_MS)
    }

    fun stopScan() {
        isScanning.set(false)
        mainHandler.removeCallbacksAndMessages(null)

        val mgr = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        if (mgr != null && listener != null) {
            try {
                mgr.stopServiceDiscovery(listener)
            } catch (e: Exception) {
                FLog.d(TAG, "stopServiceDiscovery ignored: ${e.message}")
            }
        }

        if (mgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            for (cb in activeCallbacksApi34) {
                try {
                    mgr.unregisterServiceInfoCallback(cb)
                } catch (_: Exception) {
                }
            }
            activeCallbacksApi34.clear()
        }

        tcpExecutor?.shutdownNow()
        resolveExecutor?.shutdownNow()
        coordinatorExecutor?.shutdownNow()
        tcpExecutor = null
        resolveExecutor = null
        coordinatorExecutor = null
    }

    private fun finishScanOnMain(noLanDetected: Boolean) {
        if (!isFinishedNotified.compareAndSet(false, true)) {
            return
        }
        val listener = currentListener
        val count = discoveredMap.size
        stopScan()
        mainHandler.post {
            listener?.onScanFinished(count, noLanDetected)
        }
    }

    private fun startMdnsDiscovery(resolvePool: ExecutorService) {
        val mgr = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!isScanning.get()) {
                    return
                }
                if (!serviceInfo.serviceType.contains("_smb._tcp")) {
                    return
                }
                resolveMdnsService(mgr, serviceInfo, resolvePool)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                FLog.w(TAG, "mDNS discovery start failed: $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                FLog.d(TAG, "mDNS discovery stop failed: $errorCode")
            }
        }
        discoveryListener = listener
        try {
            mgr.discoverServices(SMB_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            FLog.w(TAG, "Unable to start NsdManager discovery: ${e.message}")
            discoveryListener = null
        }
    }

    private fun resolveMdnsService(
        mgr: NsdManager,
        serviceInfo: NsdServiceInfo,
        resolvePool: ExecutorService
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    activeCallbacksApi34.remove(this)
                }

                override fun onServiceUpdated(info: NsdServiceInfo) {
                    val hostAddr = pickBestAddress(info.hostAddresses)
                    if (hostAddr != null && isScanning.get()) {
                        val ip = hostAddr.hostAddress ?: return
                        val cleanName = info.serviceName?.takeIf { it.isNotBlank() }
                        emitOrMergeHost(
                            DiscoveredSmbHost(
                                ip = ip,
                                port = if (info.port > 0) info.port else SmbConfigUtils.DEFAULT_SMB_PORT,
                                hostName = cleanName,
                                viaMdns = true
                            )
                        )
                    }
                    try {
                        mgr.unregisterServiceInfoCallback(this)
                    } catch (_: Exception) {
                    }
                    activeCallbacksApi34.remove(this)
                }

                override fun onServiceLost() {}

                override fun onServiceInfoCallbackUnregistered() {
                    activeCallbacksApi34.remove(this)
                }
            }
            activeCallbacksApi34.add(callback)
            try {
                mgr.registerServiceInfoCallback(serviceInfo, resolvePool, callback)
            } catch (_: Exception) {
                activeCallbacksApi34.remove(callback)
            }
            return
        }

        resolvePool.execute {
            if (!isScanning.get()) {
                return@execute
            }
            val latch = CountDownLatch(1)
            @Suppress("DEPRECATION")
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    latch.countDown()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        val ip = info.host?.hostAddress
                        if (!ip.isNullOrBlank() && isScanning.get()) {
                            val cleanName = info.serviceName?.takeIf { it.isNotBlank() }
                            emitOrMergeHost(
                                DiscoveredSmbHost(
                                    ip = ip,
                                    port = if (info.port > 0) info.port else SmbConfigUtils.DEFAULT_SMB_PORT,
                                    hostName = cleanName,
                                    viaMdns = true
                                )
                            )
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            try {
                @Suppress("DEPRECATION")
                mgr.resolveService(serviceInfo, resolveListener)
                latch.await(1500, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    private fun pickBestAddress(addresses: List<InetAddress>): InetAddress? {
        return addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: addresses.firstOrNull { !it.isLoopbackAddress }
            ?: addresses.firstOrNull()
    }

    private fun emitOrMergeHost(candidate: DiscoveredSmbHost) {
        val key = "${candidate.ip}:${candidate.port}"
        val merged = synchronized(discoveredMap) {
            val existing = discoveredMap[key]
            val updated = if (existing == null) {
                candidate
            } else {
                DiscoveredSmbHost(
                    ip = candidate.ip,
                    port = candidate.port,
                    hostName = candidate.hostName ?: existing.hostName,
                    workgroup = candidate.workgroup ?: existing.workgroup,
                    viaMdns = existing.viaMdns || candidate.viaMdns,
                    viaTcpScan = existing.viaTcpScan || candidate.viaTcpScan
                )
            }
            discoveredMap[key] = updated
            updated
        }

        if (isScanning.get()) {
            mainHandler.post {
                if (isScanning.get()) {
                    currentListener?.onHostDiscovered(merged)
                }
            }
        }
    }

    private fun collectSubnetTargets(): List<String> {
        val targets = LinkedHashSet<String>()
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isPointToPoint) {
                    continue
                }
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        val hosts = SmbNetBiosUtils.computeScanHosts(
                            addr.address,
                            ifaceAddr.networkPrefixLength
                        )
                        targets.addAll(hosts)
                    }
                }
            }
        } catch (e: Exception) {
            FLog.w(TAG, "collectSubnetTargets failed: ${e.message}")
        }
        return targets.toList()
    }

    private fun isTcpPortOpen(ip: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), TCP_CONNECT_TIMEOUT_MS)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun queryNetBiosOrReverseDns(ip: String): NetBiosIdentity {
        val nbIdentity = queryNetBiosIdentity(ip)
        if (nbIdentity?.hostName != null) {
            return nbIdentity
        }
        val reverseName = try {
            val addr = InetAddress.getByName(ip)
            val host = addr.canonicalHostName
            if (host != ip) host else null
        } catch (_: Exception) {
            null
        }
        return NetBiosIdentity(reverseName, nbIdentity?.workgroup)
    }

    private fun queryNetBiosIdentity(ip: String): NetBiosIdentity? {
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = NETBIOS_TIMEOUT_MS
                val query = SmbNetBiosUtils.buildNbstatQuery()
                val address = InetAddress.getByName(ip)
                val outPacket = DatagramPacket(query, query.size, address, NETBIOS_PORT)
                socket.send(outPacket)

                val buffer = ByteArray(1024)
                val inPacket = DatagramPacket(buffer, buffer.size)
                socket.receive(inPacket)
                SmbNetBiosUtils.parseNbstatResponse(inPacket.data, inPacket.length)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "SmbLanScanner"
        private const val SMB_SERVICE_TYPE = "_smb._tcp."
        private const val TCP_THREAD_COUNT = 32
        private const val TCP_CONNECT_TIMEOUT_MS = 400
        private const val NETBIOS_PORT = 137
        private const val NETBIOS_TIMEOUT_MS = 300
        private const val TCP_SCAN_TIMEOUT_MS = 3800L
        private const val MDNS_POST_SCAN_GRACE_MS = 500L
        private const val MDNS_GRACE_WHEN_NO_SUBNET_MS = 1800L
        private const val MAX_SCAN_DURATION_MS = 5000L
    }
}
