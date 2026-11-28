package dev.anilbeesetti.nextplayer.feature.share.engine.network

import java.net.Inet4Address
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface

object MxShareNetworkUtils {

    fun resolveActiveWifiIp(): String = findBestActiveInterfaceAddress()?.address?.hostAddress ?: ""

    fun findBestActiveInterfaceAddress(): InterfaceAddress? = try {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        val candidates = mutableListOf<Pair<InterfaceAddress, Int>>()

        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue

            val ifaceName = iface.name.lowercase()
            if (isDisallowedInterface(ifaceName)) continue

            for (ifaceAddr in iface.interfaceAddresses) {
                val addr = ifaceAddr.address
                if (addr is Inet4Address &&
                    !addr.isLoopbackAddress &&
                    !addr.isLinkLocalAddress &&
                    !addr.isAnyLocalAddress
                ) {
                    val isWifiOrEth = isLanInterface(ifaceName)
                    val score = scoreCandidate(
                        ifaceName = ifaceName,
                        addr = addr,
                        isWifiOrEth = isWifiOrEth,
                    )
                    if (score > 0) {
                        candidates.add(
                            Pair(
                                ifaceAddr,
                                score,
                            ),
                        )
                    }
                }
            }
        }

        candidates.maxByOrNull { it.second }?.first
    } catch (_: Exception) {
        null
    }

    fun calculateBroadcastAddress(ifaceAddr: InterfaceAddress): InetAddress? {
        ifaceAddr.broadcast?.let { return it }
        val addr = ifaceAddr.address
        val prefixLength = ifaceAddr.networkPrefixLength.toInt()
        if (addr !is Inet4Address || prefixLength !in 1..31) {
            return null
        }
        return computeDirectedBroadcast(
            ipv4 = addr,
            prefixLength = prefixLength,
        )
    }

    fun computeDirectedBroadcast(ipv4: Inet4Address, prefixLength: Int): InetAddress? {
        if (prefixLength !in 1..31) return null
        return try {
            val bytes = ipv4.address
            var ipInt = 0
            for (b in bytes) {
                ipInt = (ipInt shl 8) or (b.toInt() and 0xFF)
            }
            val mask = (-1) shl (32 - prefixLength)
            val broadcastInt = ipInt or mask.inv()

            val bBytes = ByteArray(4)
            bBytes[0] = ((broadcastInt ushr 24) and 0xFF).toByte()
            bBytes[1] = ((broadcastInt ushr 16) and 0xFF).toByte()
            bBytes[2] = ((broadcastInt ushr 8) and 0xFF).toByte()
            bBytes[3] = (broadcastInt and 0xFF).toByte()

            InetAddress.getByAddress(bBytes)
        } catch (_: Exception) {
            null
        }
    }

    fun getTargetBroadcastAddresses(): Set<InetAddress> {
        val targets = mutableSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }

        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return targets
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue

                val ifaceName = iface.name.lowercase()
                if (ifaceName.startsWith("dummy") ||
                    ifaceName.contains("rmnet") ||
                    ifaceName.contains("clat") ||
                    ifaceName.startsWith("v4-") ||
                    ifaceName.startsWith("tun") ||
                    ifaceName.startsWith("tap")
                ) {
                    continue
                }

                for (ifaceAddr in iface.interfaceAddresses) {
                    val broadcast = calculateBroadcastAddress(ifaceAddr)
                    if (broadcast != null && !broadcast.isLoopbackAddress) {
                        targets.add(broadcast)
                    }
                }
            }
        }

        return targets
    }

    private fun isDisallowedInterface(ifaceName: String): Boolean = ifaceName.startsWith("dummy") ||
        ifaceName.contains("rmnet") ||
        ifaceName.contains("clat") ||
        ifaceName.startsWith("v4-") ||
        ifaceName.startsWith("tun") ||
        ifaceName.startsWith("tap") ||
        ifaceName.startsWith("p2p") ||
        ifaceName.startsWith("ccmni")

    private fun isLanInterface(ifaceName: String): Boolean = ifaceName.startsWith("wlan") ||
        ifaceName.startsWith("ap") ||
        ifaceName.startsWith("swlan") ||
        ifaceName.startsWith("eth")

    private fun scoreCandidate(ifaceName: String, addr: Inet4Address, isWifiOrEth: Boolean): Int {
        var score = 0
        if (ifaceName.startsWith("wlan") ||
            ifaceName.startsWith("ap") ||
            ifaceName.startsWith("swlan")
        ) {
            score += 1000
        } else if (ifaceName.startsWith("eth")) {
            score += 500
        }

        val bytes = addr.address
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val isRfc1918 = (b0 == 192 && b1 == 168) ||
            (b0 == 10) ||
            (b0 == 172 && b1 in 16..31)

        if (b0 == 192 && b1 == 168) {
            score += 200
        } else if (b0 == 10) {
            score += 150
        } else if (b0 == 172 && b1 in 16..31) {
            score += 100
        }

        return if ((isRfc1918 || isWifiOrEth) && score > 0) score else 0
    }
}
