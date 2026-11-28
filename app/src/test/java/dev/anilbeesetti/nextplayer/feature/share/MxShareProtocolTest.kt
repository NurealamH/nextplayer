package dev.anilbeesetti.nextplayer.feature.share

import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareWireFraming
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.AckScope
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.BatchManifestPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.DiscoveryBeaconPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.ManifestFileItem
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.MxSharePacketType
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionAction
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionControlPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionReason
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.TransferAckPacket
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MxShareProtocolTest {

    @Test
    fun `discovery beacon wire roundtrip preserves fields`() {
        val original = DiscoveryBeaconPacket(
            deviceId = "mxpro_12345678",
            deviceName = "Pixel 9 Pro",
            tcpPort = 46555,
            platform = "Android",
            subtype = DiscoveryBeaconPacket.SUBTYPE_PROBE,
        )

        val wireBytes = original.toWireBytes()
        val decoded = DiscoveryBeaconPacket.decodeWire(bytes = wireBytes)

        assertEquals(
            original.deviceId,
            decoded.deviceId,
        )
        assertEquals(
            original.deviceName,
            decoded.deviceName,
        )
        assertEquals(
            original.tcpPort,
            decoded.tcpPort,
        )
        assertEquals(
            original.platform,
            decoded.platform,
        )
        assertEquals(
            DiscoveryBeaconPacket.SUBTYPE_PROBE,
            decoded.subtype,
        )
    }

    @Test
    fun `batch manifest stream roundtrip preserves files and sizes`() {
        val items = listOf(
            ManifestFileItem(
                fileIndex = 0,
                relativePath = "Trip/clip.mp4",
                fileName = "clip.mp4",
                fileSizeBytes = 2_097_152L,
                expectedSha256 = "abc123",
                mimeType = "video/mp4",
            ),
            ManifestFileItem(
                fileIndex = 1,
                relativePath = "track.mp3",
                fileName = "track.mp3",
                fileSizeBytes = 1024L,
                expectedSha256 = "def456",
                mimeType = "audio/mpeg",
            ),
        )
        val packet = BatchManifestPacket(
            batchId = "batch-99",
            totalBatchBytes = 2_098_176L,
            totalFiles = 2,
            files = items,
        )

        val out = ByteArrayOutputStream()
        BatchManifestPacket.writeToStream(
            output = out,
            manifest = packet,
        )

        val input = ByteArrayInputStream(out.toByteArray())
        val frameLen = MxShareWireFraming.readFrameLength(input)
        val opCode = input.read().toByte()
        assertEquals(
            MxSharePacketType.BATCH_MANIFEST.opCode,
            opCode,
        )

        val decoded = BatchManifestPacket.readFromStream(
            input = input,
            totalLength = frameLen,
            msgTypeAlreadyRead = true,
        )
        assertEquals(
            2,
            decoded.totalFiles,
        )
        assertEquals(
            2_098_176L,
            decoded.totalBatchBytes,
        )
        assertEquals(
            "Trip/clip.mp4",
            decoded.files[0].relativePath,
        )
        assertEquals(
            "audio/mpeg",
            decoded.files[1].mimeType,
        )
    }

    @Test
    fun `session control and transfer ack roundtrip`() {
        val reject = SessionControlPacket.createReject(SessionReason.DISK_FULL)
        val rejectStream = ByteArrayInputStream(reject.toWireBytes())
        val rejectLen = MxShareWireFraming.readFrameLength(rejectStream)
        val rejectOpCode = rejectStream.read().toByte()
        assertEquals(
            MxSharePacketType.SESSION_CONTROL.opCode,
            rejectOpCode,
        )
        val decodedReject = SessionControlPacket.readFromStream(
            input = rejectStream,
            totalLength = rejectLen,
        )
        assertEquals(
            SessionAction.REJECT,
            decodedReject.action,
        )
        assertEquals(
            SessionReason.DISK_FULL,
            decodedReject.reason,
        )

        val ack = TransferAckPacket.fileAck(
            fileIndex = 3,
            success = true,
            message = "OK",
        )
        val ackStream = ByteArrayInputStream(ack.toWireBytes())
        val ackLen = MxShareWireFraming.readFrameLength(ackStream)
        val decodedAck = TransferAckPacket.readFromStream(
            input = ackStream,
            totalLength = ackLen,
            msgTypeAlreadyRead = false,
        )
        assertTrue(decodedAck.success)
        assertEquals(
            3,
            decodedAck.fileIndex,
        )
        assertEquals(
            AckScope.FILE,
            decodedAck.scope,
        )
        assertEquals(
            "OK",
            decodedAck.message,
        )
    }
}
