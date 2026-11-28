package dev.anilbeesetti.nextplayer.feature.share.engine.discovery

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareNetworkUtils
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.DiscoveryBeaconPacket
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class DiscoveredPeer(
    val deviceId: String,
    val deviceName: String,
    val ipAddress: String,
    val tcpPort: Int,
    val platform: String = "Android",
    val capabilities: List<String> = emptyList(),
    val lastSeenTimestamp: Long = System.currentTimeMillis(),
)

data class QrPeerInfo(
    val ipAddress: String,
    val tcpPort: Int,
    val deviceName: String,
    val deviceId: String = "",
)

/**
 * UDP LAN Peer Discovery Service on port 45454 with dual-broadcast (directed subnet +
 * 255.255.255.255), WifiManager.MulticastLock lifecycle, self-broadcast rejection,
 * and 6000 ms stale-peer eviction.
 */
class MxShareDiscoveryService(
    context: Context? = null,
    val localDeviceId: String = "mxpro_" + UUID.randomUUID().toString()
        .replace(
            "-",
            "",
        )
        .take(8),
    val localDeviceName: String = runCatching {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        when {
            model.isEmpty() -> "MXPro Device"

            manufacturer.isNotEmpty() && !model.startsWith(
                prefix = manufacturer,
                ignoreCase = true,
            ) -> "${manufacturer.replaceFirstChar { it.uppercase() }} $model"

            else -> model
        }
    }.getOrDefault("MXPro Device"),
    var localTcpPort: Int = DiscoveryBeaconPacket.DEFAULT_TCP_PORT,
) {

    private val appContext: Context? = context?.applicationContext

    val activeWifiIp: String
        get() = MxShareNetworkUtils.resolveActiveWifiIp()

    private var scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var multicastLock: WifiManager.MulticastLock? = null
    private var socket: DatagramSocket? = null

    private val peersMap = ConcurrentHashMap<String, DiscoveredPeer>()
    private val manualPeers = ConcurrentHashMap<String, DiscoveredPeer>()
    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    @Volatile
    var isRunning: Boolean = false
        private set

    @Synchronized
    fun start() {
        if (isRunning) return
        isRunning = true
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        acquireMulticastLock()
        initSocket()
        startListening()
        startBroadcasting()
        startPeerEvictionLoop()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifiManager = appContext
                ?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifiManager?.createMulticastLock("MXPro:ShareDiscoveryLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    private fun initSocket() {
        try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
        } catch (_: Exception) {
            socket = try {
                DatagramSocket(DISCOVERY_PORT).apply {
                    reuseAddress = true
                    broadcast = true
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun startListening() {
        scope.launch {
            val buffer = ByteArray(BUFFER_SIZE)
            val packet = DatagramPacket(
                buffer,
                buffer.size,
            )

            while (isActive && isRunning) {
                try {
                    val s = socket ?: break
                    s.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    handleIncomingPacket(
                        data = packet.data,
                        offset = packet.offset,
                        length = packet.length,
                        senderIp = senderIp,
                    )
                } catch (_: Exception) {
                    if (!isActive || !isRunning) break
                }
            }
        }
    }

    fun handleIncomingPacket(data: ByteArray, offset: Int, length: Int, senderIp: String) {
        try {
            val beacon = DiscoveryBeaconPacket.decodeWire(
                bytes = data,
                offset = offset,
                length = length,
            )
            if (beacon.deviceId == localDeviceId) return

            val peer = DiscoveredPeer(
                deviceId = beacon.deviceId,
                deviceName = beacon.deviceName,
                ipAddress = senderIp,
                tcpPort = beacon.tcpPort,
                platform = beacon.platform,
                capabilities = beacon.capabilities,
                lastSeenTimestamp = System.currentTimeMillis(),
            )
            peersMap[beacon.deviceId] = peer
            publishPeers()
        } catch (_: Exception) {
            // Ignore foreign or malformed UDP packets
        }
    }

    private fun startBroadcasting() {
        scope.launch {
            while (isActive && isRunning) {
                try {
                    val beacon = DiscoveryBeaconPacket(
                        deviceId = localDeviceId,
                        deviceName = localDeviceName,
                        tcpPort = localTcpPort,
                        platform = "Android",
                        subtype = DiscoveryBeaconPacket.SUBTYPE_ALIVE,
                    )
                    val wireBytes = beacon.toWireBytes()

                    val targets = MxShareNetworkUtils.getTargetBroadcastAddresses()
                    for (target in targets) {
                        runCatching {
                            val datagram = DatagramPacket(
                                wireBytes,
                                wireBytes.size,
                                target,
                                DISCOVERY_PORT,
                            )
                            socket?.send(datagram)
                        }
                    }

                    for (manualPeer in manualPeers.values) {
                        runCatching {
                            val targetAddress = InetAddress.getByName(manualPeer.ipAddress)
                            val datagram = DatagramPacket(
                                wireBytes,
                                wireBytes.size,
                                targetAddress,
                                DISCOVERY_PORT,
                            )
                            socket?.send(datagram)
                        }
                    }
                } catch (_: Exception) {
                }

                delay(BROADCAST_INTERVAL_MS)
            }
        }
    }

    suspend fun sendUnicastBeacon(targetIp: String, targetPort: Int = DISCOVERY_PORT) =
        withContext(Dispatchers.IO) {
            runCatching {
                val beacon = DiscoveryBeaconPacket(
                    deviceId = localDeviceId,
                    deviceName = localDeviceName,
                    tcpPort = localTcpPort,
                    platform = "Android",
                    subtype = DiscoveryBeaconPacket.SUBTYPE_ALIVE,
                )
                val wireBytes = beacon.toWireBytes()
                val targetAddress = InetAddress.getByName(targetIp.trim())
                val datagram = DatagramPacket(
                    wireBytes,
                    wireBytes.size,
                    targetAddress,
                    targetPort,
                )
                socket?.send(datagram)
            }
        }

    private fun startPeerEvictionLoop() {
        scope.launch {
            while (isActive && isRunning) {
                delay(1000L)
                evictStalePeers()
            }
        }
    }

    fun evictStalePeers(now: Long = System.currentTimeMillis()): Int {
        var evictedCount = 0
        val iterator = peersMap.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.lastSeenTimestamp == Long.MAX_VALUE) continue
            if (now - entry.value.lastSeenTimestamp > PEER_EVICTION_TIMEOUT_MS) {
                iterator.remove()
                evictedCount++
            }
        }
        if (evictedCount > 0) {
            publishPeers()
        }
        return evictedCount
    }

    fun addManualPeer(
        ipAddress: String,
        tcpPort: Int = DiscoveryBeaconPacket.DEFAULT_TCP_PORT,
        deviceName: String = "Peer ($ipAddress)",
        deviceId: String? = null,
    ): DiscoveredPeer {
        val sanitizedIp = ipAddress.trim()
        val effectiveId = deviceId?.takeIf { it.isNotBlank() }
            ?: "manual_${sanitizedIp.replace(
                '.',
                '_',
            )}_$tcpPort"
        val peer = DiscoveredPeer(
            deviceId = effectiveId,
            deviceName = deviceName.ifBlank { "Peer ($sanitizedIp)" },
            ipAddress = sanitizedIp,
            tcpPort = tcpPort,
            platform = "Android",
            capabilities = DiscoveryBeaconPacket.DEFAULT_CAPABILITIES,
            lastSeenTimestamp = Long.MAX_VALUE,
        )
        manualPeers[sanitizedIp] = peer
        peersMap[effectiveId] = peer
        publishPeers()

        if (isRunning) {
            scope.launch {
                sendUnicastBeacon(
                    targetIp = sanitizedIp,
                    targetPort = DISCOVERY_PORT,
                )
            }
        }
        return peer
    }

    fun buildQrPairingPayload(
        ipAddress: String = activeWifiIp,
        tcpPort: Int = localTcpPort,
    ): String = Uri.Builder()
        .scheme("mxpro")
        .authority("share")
        .appendQueryParameter(
            "ip",
            ipAddress,
        )
        .appendQueryParameter(
            "port",
            tcpPort.toString(),
        )
        .appendQueryParameter(
            "name",
            localDeviceName,
        )
        .appendQueryParameter(
            "id",
            localDeviceId,
        )
        .build()
        .toString()

    private fun publishPeers() {
        _discoveredPeers.value = peersMap.values.toList().sortedWith(
            compareBy(
                { it.deviceName.lowercase() },
                { it.ipAddress },
            ),
        )
    }

    @Synchronized
    fun stop() {
        isRunning = false
        scope.cancel()
        runCatching { socket?.close() }
        socket = null
        releaseMulticastLock()
        peersMap.clear()
        manualPeers.clear()
        _discoveredPeers.value = emptyList()
    }

    companion object {
        const val DISCOVERY_PORT = 45454
        const val BROADCAST_INTERVAL_MS = 2000L
        const val PEER_EVICTION_TIMEOUT_MS = 6000L
        const val BUFFER_SIZE = 4096

        fun parseQrPairingPayload(raw: String): QrPeerInfo? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith(
                    "mxpro://",
                    ignoreCase = true,
                )
            ) {
                val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
                val ip = uri.getQueryParameter("ip")?.trim().orEmpty()
                if (!isValidIpv4(ip)) return null
                val port = uri.getQueryParameter("port")?.toIntOrNull()
                    ?.takeIf { it in 1..65535 }
                    ?: DiscoveryBeaconPacket.DEFAULT_TCP_PORT
                val name = uri.getQueryParameter("name")?.trim().orEmpty()
                    .ifBlank { "MXPro ($ip)" }
                val id = uri.getQueryParameter("id")?.trim().orEmpty()
                return QrPeerInfo(
                    ipAddress = ip,
                    tcpPort = port,
                    deviceName = name,
                    deviceId = id,
                )
            }

            if (trimmed.startsWith("{")) {
                return runCatching {
                    val json = JSONObject(trimmed)
                    val ip = json.optString(
                        "ip",
                        json.optString(
                            "ipAddress",
                            "",
                        ),
                    ).trim()
                    if (!isValidIpv4(ip)) return null
                    val port = json.optInt(
                        "port",
                        json.optInt(
                            "tcpPort",
                            DiscoveryBeaconPacket.DEFAULT_TCP_PORT,
                        ),
                    ).takeIf { it in 1..65535 } ?: DiscoveryBeaconPacket.DEFAULT_TCP_PORT
                    val name = json.optString(
                        "name",
                        json.optString(
                            "deviceName",
                            "MXPro ($ip)",
                        ),
                    )
                    val id = json.optString(
                        "id",
                        json.optString(
                            "deviceId",
                            "",
                        ),
                    )
                    QrPeerInfo(
                        ipAddress = ip,
                        tcpPort = port,
                        deviceName = name,
                        deviceId = id,
                    )
                }.getOrNull()
            }

            val parts = trimmed.split(':')
            if (parts.size == 2 && isValidIpv4(parts[0].trim())) {
                val port = parts[1].trim().toIntOrNull()
                    ?.takeIf { it in 1..65535 }
                    ?: DiscoveryBeaconPacket.DEFAULT_TCP_PORT
                val ip = parts[0].trim()
                return QrPeerInfo(
                    ipAddress = ip,
                    tcpPort = port,
                    deviceName = "MXPro ($ip)",
                )
            }

            if (isValidIpv4(trimmed)) {
                return QrPeerInfo(
                    ipAddress = trimmed,
                    tcpPort = DiscoveryBeaconPacket.DEFAULT_TCP_PORT,
                    deviceName = "MXPro ($trimmed)",
                )
            }

            return null
        }

        fun isValidIpv4(ip: String): Boolean {
            val segments = ip.split('.')
            if (segments.size != 4) return false
            return segments.all { seg ->
                val n = seg.toIntOrNull() ?: return@all false
                n in 0..255
            }
        }
    }
}
