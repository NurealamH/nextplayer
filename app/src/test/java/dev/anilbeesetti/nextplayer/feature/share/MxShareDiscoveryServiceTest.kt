package dev.anilbeesetti.nextplayer.feature.share

import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.MxShareDiscoveryService
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.DiscoveryBeaconPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MxShareDiscoveryServiceTest {

    @Test
    fun `qr payload builder and parser roundtrip`() {
        val service = MxShareDiscoveryService(
            localDeviceId = "mxpro_host01",
            localDeviceName = "Pixel 9",
            localTcpPort = 46554,
        )
        val payload = service.buildQrPairingPayload(
            ipAddress = "192.168.1.44",
            tcpPort = 46554,
        )

        val parsed = MxShareDiscoveryService.parseQrPairingPayload(payload)
        assertNotNull(parsed)
        assertEquals(
            "192.168.1.44",
            parsed?.ipAddress,
        )
        assertEquals(
            46554,
            parsed?.tcpPort,
        )
        assertEquals(
            "Pixel 9",
            parsed?.deviceName,
        )
        assertEquals(
            "mxpro_host01",
            parsed?.deviceId,
        )
    }

    @Test
    fun `qr parser handles ip port and rejects invalid payloads`() {
        val ipPort = MxShareDiscoveryService.parseQrPairingPayload("192.168.43.1:46554")
        assertNotNull(ipPort)
        assertEquals(
            "192.168.43.1",
            ipPort?.ipAddress,
        )
        assertEquals(
            46554,
            ipPort?.tcpPort,
        )

        assertNull(MxShareDiscoveryService.parseQrPairingPayload("https://example.com/not-mx"))
        assertNull(MxShareDiscoveryService.parseQrPairingPayload("999.999.1.1"))
    }

    @Test
    fun `self broadcast is ignored and stale peers are evicted while manual peers stay`() {
        val service = MxShareDiscoveryService(
            localDeviceId = "mxpro_self",
            localDeviceName = "Self Phone",
        )
        val selfWire = DiscoveryBeaconPacket(
            deviceId = "mxpro_self",
            deviceName = "Self Phone",
        ).toWireBytes()
        service.handleIncomingPacket(
            data = selfWire,
            offset = 0,
            length = selfWire.size,
            senderIp = "192.168.1.10",
        )
        assertEquals(
            0,
            service.discoveredPeers.value.size,
        )

        val peerWire = DiscoveryBeaconPacket(
            deviceId = "mxpro_peer1",
            deviceName = "Other Phone",
            tcpPort = 46554,
        ).toWireBytes()
        service.handleIncomingPacket(
            data = peerWire,
            offset = 0,
            length = peerWire.size,
            senderIp = "192.168.1.25",
        )
        service.addManualPeer(
            ipAddress = "192.168.1.99",
            tcpPort = 46554,
            deviceName = "Manual Peer",
        )
        assertEquals(
            2,
            service.discoveredPeers.value.size,
        )

        val futureTime = System.currentTimeMillis() +
            MxShareDiscoveryService.PEER_EVICTION_TIMEOUT_MS + 1000L
        val evicted = service.evictStalePeers(now = futureTime)
        assertEquals(
            1,
            evicted,
        )
        assertEquals(
            1,
            service.discoveredPeers.value.size,
        )
        assertEquals(
            "192.168.1.99",
            service.discoveredPeers.value.first().ipAddress,
        )
    }
}
