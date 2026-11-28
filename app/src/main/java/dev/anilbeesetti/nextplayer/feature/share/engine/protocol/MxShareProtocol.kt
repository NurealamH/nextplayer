package dev.anilbeesetti.nextplayer.feature.share.engine.protocol

import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareWireFraming
import dev.anilbeesetti.nextplayer.feature.share.engine.network.readInt32BigEndian
import dev.anilbeesetti.nextplayer.feature.share.engine.network.readInt64BigEndian
import dev.anilbeesetti.nextplayer.feature.share.engine.network.readUInt16BigEndian
import dev.anilbeesetti.nextplayer.feature.share.engine.network.writeInt32BigEndian
import dev.anilbeesetti.nextplayer.feature.share.engine.network.writeInt64BigEndian
import dev.anilbeesetti.nextplayer.feature.share.engine.network.writeUInt16BigEndian
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.ceil
import org.json.JSONArray
import org.json.JSONObject

enum class MxSharePacketType(val opCode: Byte) {
    BATCH_MANIFEST(0x01.toByte()),
    CHUNK_DATA(0x03.toByte()),
    TRANSFER_ACK(0x04.toByte()),
    SESSION_CONTROL(0x05.toByte()),
    ERROR_FRAME(0x06.toByte()),
    ;

    companion object {
        fun fromOpCodeOrNull(opCode: Byte): MxSharePacketType? =
            entries.firstOrNull { it.opCode == opCode }
    }
}

data class DiscoveryBeaconPacket(
    val deviceId: String,
    val deviceName: String,
    val tcpPort: Int = DEFAULT_TCP_PORT,
    val platform: String = "Android",
    val protocolVersion: String = "1.0",
    val capabilities: List<String> = DEFAULT_CAPABILITIES,
    val subtype: Byte = SUBTYPE_ALIVE,
) {
    fun toJson(): String {
        val root = JSONObject().apply {
            put(
                DISCOVERY_MAGIC_KEY,
                DISCOVERY_MAGIC_VALUE,
            )
            put(
                "Version",
                SCHEMA_VERSION,
            )
            put(
                "DeviceId",
                deviceId,
            )
            put(
                "DeviceName",
                deviceName,
            )
            put(
                "Platform",
                platform,
            )
            put(
                "Os",
                platform,
            )
            put(
                "TcpPort",
                tcpPort,
            )
            put(
                "ProtocolVersion",
                1,
            )
            put(
                "TimestampUtc",
                System.currentTimeMillis(),
            )
            val caps = JSONArray()
            capabilities.forEach { caps.put(it) }
            put(
                "Capabilities",
                caps,
            )
        }
        return root.toString()
    }

    fun toWireBytes(customSubtype: Byte = this.subtype): ByteArray = encodeWire(
        packet = this,
        subtype = customSubtype,
    )

    companion object {
        val MAGIC_BYTES = byteArrayOf(
            0x53.toByte(),
            0x4D.toByte(),
            0x43.toByte(),
            0x01.toByte(),
        )
        val MX_MAGIC_BYTES = byteArrayOf(
            0x4D.toByte(),
            0x58.toByte(),
            0x53.toByte(),
            0x01.toByte(),
        )
        const val DISCOVERY_MAGIC_KEY = "Magic"
        const val DISCOVERY_MAGIC_VALUE = "MXPRO_SHARE"
        const val SCHEMA_VERSION = 1
        const val DEFAULT_DISCOVERY_PORT = 45454
        const val DEFAULT_TCP_PORT = 46554

        const val SUBTYPE_ALIVE: Byte = 0x01
        const val SUBTYPE_PROBE: Byte = 0x02
        const val SUBTYPE_GOODBYE: Byte = 0x03

        val DEFAULT_CAPABILITIES = listOf(
            "batch_stream",
            "dual_sha256",
        )

        fun encodeWire(packet: DiscoveryBeaconPacket, subtype: Byte = packet.subtype): ByteArray {
            val jsonBytes = packet.toJson().toByteArray(Charsets.UTF_8)
            val totalSize = 4 + 1 + 2 + jsonBytes.size
            val wireBytes = ByteArray(totalSize)

            System.arraycopy(
                MAGIC_BYTES,
                0,
                wireBytes,
                0,
                4,
            )
            wireBytes[4] = subtype
            wireBytes[5] = ((jsonBytes.size ushr 8) and 0xFF).toByte()
            wireBytes[6] = (jsonBytes.size and 0xFF).toByte()
            System.arraycopy(
                jsonBytes,
                0,
                wireBytes,
                7,
                jsonBytes.size,
            )
            return wireBytes
        }

        fun decodeWire(
            bytes: ByteArray,
            offset: Int = 0,
            length: Int = bytes.size - offset,
        ): DiscoveryBeaconPacket {
            require(length >= 4) { "Payload too short for discovery packet: length=$length" }

            val hasSmcMagic = matchesMagic(
                bytes,
                offset,
                MAGIC_BYTES,
            )
            val hasMxMagic = matchesMagic(
                bytes,
                offset,
                MX_MAGIC_BYTES,
            )
            val hasMagicHeader = hasSmcMagic || hasMxMagic

            var parsedSubtype: Byte = SUBTYPE_ALIVE
            val jsonString: String = if (hasMagicHeader) {
                if (length >= 7) {
                    val candidateSubtype = bytes[offset + 4]
                    val len2 = ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                        (bytes[offset + 6].toInt() and 0xFF)
                    if (candidateSubtype in 0x01..0x03 && len2 in 1..(length - 7)) {
                        parsedSubtype = candidateSubtype
                        String(
                            bytes,
                            offset + 7,
                            len2,
                            Charsets.UTF_8,
                        )
                    } else if (length >= 8) {
                        val len4 = bytes.readInt32BigEndian(offset + 4)
                        if (len4 in 1..(length - 8)) {
                            String(
                                bytes,
                                offset + 8,
                                len4,
                                Charsets.UTF_8,
                            )
                        } else {
                            findJsonCandidate(
                                bytes,
                                offset,
                                length,
                            )
                        }
                    } else {
                        findJsonCandidate(
                            bytes,
                            offset,
                            length,
                        )
                    }
                } else {
                    findJsonCandidate(
                        bytes,
                        offset,
                        length,
                    )
                }
            } else {
                findJsonCandidate(
                    bytes,
                    offset,
                    length,
                )
            }

            return fromJson(jsonString).copy(subtype = parsedSubtype)
        }

        private fun matchesMagic(bytes: ByteArray, offset: Int, magic: ByteArray): Boolean =
            bytes[offset] == magic[0] &&
                bytes[offset + 1] == magic[1] &&
                bytes[offset + 2] == magic[2] &&
                bytes[offset + 3] == magic[3]

        private fun findJsonCandidate(bytes: ByteArray, offset: Int, length: Int): String {
            val candidate = String(
                bytes,
                offset,
                length,
                Charsets.UTF_8,
            ).trim()
            if (candidate.startsWith("{") && candidate.endsWith("}")) {
                return candidate
            }
            throw IllegalArgumentException("Invalid magic header and non-JSON payload")
        }

        fun fromJson(jsonString: String): DiscoveryBeaconPacket {
            val json = JSONObject(jsonString)

            val deviceId = json.optString(
                "DeviceId",
                "",
            ).ifEmpty {
                json.optString(
                    "deviceId",
                    "",
                )
            }
            require(deviceId.isNotEmpty()) { "Beacon missing required DeviceId" }

            val deviceName = json.optString(
                "DeviceName",
                "",
            ).ifEmpty {
                json.optString(
                    "deviceName",
                    "Unknown Device",
                )
            }

            val tcpPort = json.optInt(
                "TcpPort",
                0,
            ).let {
                if (it in 1..65535) {
                    it
                } else {
                    json.optInt(
                        "tcpPort",
                        DEFAULT_TCP_PORT,
                    )
                }
            }

            val platform = json.optString(
                "Platform",
                "",
            ).ifEmpty {
                json.optString(
                    "platform",
                    "",
                ).ifEmpty {
                    json.optString(
                        "Os",
                        "",
                    ).ifEmpty {
                        json.optString(
                            "os",
                            "Android",
                        )
                    }
                }
            }

            val protocolVersion = json.optString(
                "ProtocolVersion",
                "",
            ).ifEmpty {
                json.optString(
                    "protocolVersion",
                    "1.0",
                )
            }

            val caps = mutableListOf<String>()
            val capsArray = json.optJSONArray("Capabilities") ?: json.optJSONArray("capabilities")
            if (capsArray != null) {
                for (i in 0 until capsArray.length()) {
                    caps.add(capsArray.getString(i))
                }
            } else {
                caps.addAll(DEFAULT_CAPABILITIES)
            }

            return DiscoveryBeaconPacket(
                deviceId = deviceId,
                deviceName = deviceName,
                tcpPort = tcpPort,
                platform = platform,
                protocolVersion = protocolVersion,
                capabilities = caps,
            )
        }
    }
}

data class ManifestFileItem(
    val fileIndex: Int,
    val relativePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val expectedSha256: String = "",
    val mimeType: String = "*/*",
    val chunkSizeBytes: Int = DEFAULT_CHUNK_SIZE,
    val totalChunks: Int = if (fileSizeBytes > 0) {
        ceil(fileSizeBytes.toDouble() / DEFAULT_CHUNK_SIZE).toInt()
    } else {
        1
    },
) {
    companion object {
        const val DEFAULT_CHUNK_SIZE = 1024 * 1024
    }
}

data class BatchManifestPacket(
    val batchId: String,
    val totalBatchBytes: Long,
    val totalFiles: Int,
    val files: List<ManifestFileItem>,
) {
    fun toJsonArrayBytes(): ByteArray {
        val arr = JSONArray()
        files.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put(
                        "batchId",
                        batchId,
                    )
                    put(
                        "fileIndex",
                        item.fileIndex,
                    )
                    put(
                        "FileIndex",
                        item.fileIndex,
                    )
                    put(
                        "relativePath",
                        item.relativePath,
                    )
                    put(
                        "RelativePath",
                        item.relativePath,
                    )
                    put(
                        "fileName",
                        item.fileName,
                    )
                    put(
                        "FileName",
                        item.fileName,
                    )
                    put(
                        "fileSizeBytes",
                        item.fileSizeBytes,
                    )
                    put(
                        "FileSizeBytes",
                        item.fileSizeBytes,
                    )
                    put(
                        "sizeBytes",
                        item.fileSizeBytes,
                    )
                    put(
                        "chunkSizeBytes",
                        item.chunkSizeBytes,
                    )
                    put(
                        "ChunkSizeBytes",
                        item.chunkSizeBytes,
                    )
                    put(
                        "totalChunks",
                        item.totalChunks,
                    )
                    put(
                        "TotalChunks",
                        item.totalChunks,
                    )
                    put(
                        "sha256Hash",
                        item.expectedSha256,
                    )
                    put(
                        "Sha256Hash",
                        item.expectedSha256,
                    )
                    put(
                        "sha256",
                        item.expectedSha256,
                    )
                    put(
                        "mimeType",
                        item.mimeType,
                    )
                },
            )
        }
        return arr.toString().toByteArray(Charsets.UTF_8)
    }

    fun toWireBytes(): ByteArray = encodeWire(this)

    companion object {
        val OPCODE_BATCH_MANIFEST = MxSharePacketType.BATCH_MANIFEST.opCode
        const val HEADER_SIZE = 13

        fun encodeWire(manifest: BatchManifestPacket): ByteArray {
            val jsonBytes = manifest.toJsonArrayBytes()
            val totalLength = HEADER_SIZE + jsonBytes.size
            val wireBytes = ByteArray(4 + totalLength)

            wireBytes.writeInt32BigEndian(
                totalLength,
                0,
            )
            wireBytes[4] = OPCODE_BATCH_MANIFEST
            wireBytes.writeInt64BigEndian(
                manifest.totalBatchBytes,
                5,
            )
            wireBytes.writeInt32BigEndian(
                manifest.totalFiles,
                13,
            )
            System.arraycopy(
                jsonBytes,
                0,
                wireBytes,
                17,
                jsonBytes.size,
            )
            return wireBytes
        }

        fun readFromStream(
            input: InputStream,
            totalLength: Int = 0,
            msgTypeAlreadyRead: Boolean = false,
        ): BatchManifestPacket {
            val effLength = if (totalLength > 0) {
                totalLength
            } else {
                MxShareWireFraming.readFrameLength(input)
            }

            require(effLength in HEADER_SIZE..MxShareWireFraming.MAX_FRAME_LENGTH) {
                "Invalid manifest envelope length: $effLength"
            }

            if (!msgTypeAlreadyRead) {
                val op = input.read()
                if (op == -1) throw EOFException("EOF while reading manifest opcode")
            }

            val headerBytes = ByteArray(12)
            var hRead = 0
            while (hRead < 12) {
                val r = input.read(
                    headerBytes,
                    hRead,
                    12 - hRead,
                )
                if (r == -1) throw EOFException("EOF while reading manifest header fields")
                hRead += r
            }

            val totalBatchBytes = headerBytes.readInt64BigEndian(0)
            val fileCount = headerBytes.readInt32BigEndian(8)
            val jsonLength = effLength - HEADER_SIZE

            val jsonBytes = ByteArray(jsonLength)
            var jRead = 0
            while (jRead < jsonLength) {
                val r = input.read(
                    jsonBytes,
                    jRead,
                    jsonLength - jRead,
                )
                if (r == -1) throw EOFException("EOF while reading manifest JSON payload")
                jRead += r
            }

            val jsonString = String(
                jsonBytes,
                Charsets.UTF_8,
            )
            return fromJson(
                jsonStr = jsonString,
                fallbackTotalBytes = totalBatchBytes,
                fallbackCount = fileCount,
            )
        }

        fun writeToStream(output: OutputStream, manifest: BatchManifestPacket) {
            output.write(encodeWire(manifest))
            output.flush()
        }

        fun decodeWire(
            bytes: ByteArray,
            offset: Int = 0,
            length: Int = bytes.size - offset,
        ): BatchManifestPacket {
            require(length >= 4) { "Insufficient bytes for manifest packet: length=$length" }
            val totalLength = bytes.readInt32BigEndian(offset)
            if (totalLength in HEADER_SIZE..MxShareWireFraming.MAX_FRAME_LENGTH &&
                length >= 4 + totalLength &&
                bytes[offset + 4] == OPCODE_BATCH_MANIFEST
            ) {
                val totalBatchBytes = bytes.readInt64BigEndian(offset + 5)
                val fileCount = bytes.readInt32BigEndian(offset + 13)
                val jsonLen = totalLength - HEADER_SIZE
                val jsonString = String(
                    bytes,
                    offset + 17,
                    jsonLen,
                    Charsets.UTF_8,
                )
                return fromJson(
                    jsonString,
                    totalBatchBytes,
                    fileCount,
                )
            }
            val candidate = String(
                bytes,
                offset,
                length,
                Charsets.UTF_8,
            ).trim()
            val jsonStartObj = candidate.indexOf('{')
            val jsonStartArr = candidate.indexOf('[')
            val jsonStart = when {
                jsonStartObj >= 0 && jsonStartArr >= 0 -> minOf(
                    jsonStartObj,
                    jsonStartArr,
                )

                jsonStartObj >= 0 -> jsonStartObj

                jsonStartArr >= 0 -> jsonStartArr

                else -> -1
            }
            if (jsonStart != -1) {
                return fromJson(candidate.substring(jsonStart))
            }
            throw IllegalArgumentException("Malformed manifest packet")
        }

        fun fromJson(
            jsonStr: String,
            fallbackTotalBytes: Long = 0L,
            fallbackCount: Int = 0,
        ): BatchManifestPacket {
            val trimmed = jsonStr.trim()
            val filesList = mutableListOf<ManifestFileItem>()
            var totalBatchBytes = fallbackTotalBytes
            var totalFiles = fallbackCount
            var batchId = "batch_${System.currentTimeMillis()}"

            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.has("batchId")) {
                        batchId = obj.getString("batchId")
                    } else if (obj.has("BatchId")) {
                        batchId = obj.getString("BatchId")
                    }
                    filesList.add(
                        parseManifestItem(
                            obj,
                            i,
                        ),
                    )
                }
            } else {
                val root = JSONObject(trimmed)
                batchId = root.optString(
                    "batchId",
                    root.optString(
                        "BatchId",
                        batchId,
                    ),
                )
                totalBatchBytes = root.optLong(
                    "totalBatchBytes",
                    root.optLong(
                        "TotalBatchBytes",
                        fallbackTotalBytes,
                    ),
                )
                totalFiles = root.optInt(
                    "totalFiles",
                    root.optInt(
                        "TotalFiles",
                        fallbackCount,
                    ),
                )
                val arr = when {
                    root.has("Files") -> root.getJSONArray("Files")
                    root.has("files") -> root.getJSONArray("files")
                    else -> null
                }
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        filesList.add(
                            parseManifestItem(
                                arr.getJSONObject(i),
                                i,
                            ),
                        )
                    }
                } else if (root.has("FileName") || root.has("fileName")) {
                    filesList.add(
                        parseManifestItem(
                            root,
                            0,
                        ),
                    )
                }
            }

            val computedTotalBytes = if (totalBatchBytes > 0L) {
                totalBatchBytes
            } else {
                filesList.sumOf { it.fileSizeBytes }
            }
            val computedCount = if (totalFiles > 0) totalFiles else filesList.size
            return BatchManifestPacket(
                batchId = batchId,
                totalBatchBytes = computedTotalBytes,
                totalFiles = computedCount,
                files = filesList,
            )
        }

        private fun parseManifestItem(obj: JSONObject, defaultIndex: Int): ManifestFileItem {
            val idx = obj.optInt(
                "fileIndex",
                obj.optInt(
                    "FileIndex",
                    defaultIndex,
                ),
            )
            val relPath = obj.optString(
                "relativePath",
                obj.optString(
                    "RelativePath",
                    obj.optString(
                        "fileName",
                        obj.optString(
                            "FileName",
                            "file_$defaultIndex",
                        ),
                    ),
                ),
            )
            val fileName = obj.optString(
                "fileName",
                obj.optString(
                    "FileName",
                    relPath.substringAfterLast('/').substringAfterLast('\\'),
                ),
            )
            val size = obj.optLong(
                "fileSizeBytes",
                obj.optLong(
                    "FileSizeBytes",
                    0L,
                ),
            )
            val sha = obj.optString(
                "sha256Hash",
                obj.optString(
                    "Sha256Hash",
                    obj.optString(
                        "expectedSha256",
                        obj.optString(
                            "ExpectedSha256",
                            "",
                        ),
                    ),
                ),
            )
            val mime = obj.optString(
                "mimeType",
                "*/*",
            )
            val chunkBytes = obj.optInt(
                "chunkSizeBytes",
                obj.optInt(
                    "ChunkSizeBytes",
                    ManifestFileItem.DEFAULT_CHUNK_SIZE,
                ),
            )
            val totalChunks = obj.optInt(
                "totalChunks",
                obj.optInt(
                    "TotalChunks",
                    if (chunkBytes > 0 && size > 0) {
                        ceil(size.toDouble() / chunkBytes).toInt()
                    } else {
                        1
                    },
                ),
            )
            return ManifestFileItem(
                fileIndex = idx,
                relativePath = relPath,
                fileName = fileName,
                fileSizeBytes = size,
                expectedSha256 = sha,
                mimeType = mime,
                chunkSizeBytes = chunkBytes,
                totalChunks = totalChunks,
            )
        }
    }
}

data class ChunkHeader(
    val fileIndex: Int,
    val chunkIndex: Int,
    val chunkOffset: Long,
    val payloadLength: Int,
    val chunkSha256: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ChunkHeader
        return fileIndex == other.fileIndex &&
            chunkIndex == other.chunkIndex &&
            chunkOffset == other.chunkOffset &&
            payloadLength == other.payloadLength &&
            chunkSha256.contentEquals(other.chunkSha256)
    }

    override fun hashCode(): Int {
        var result = fileIndex
        result = 31 * result + chunkIndex
        result = 31 * result + chunkOffset.hashCode()
        result = 31 * result + payloadLength
        result = 31 * result + chunkSha256.contentHashCode()
        return result
    }
}

object ChunkPacket {

    const val HEADER_SIZE = 53
    val OPCODE_CHUNK_DATA = MxSharePacketType.CHUNK_DATA.opCode
    const val SHA256_DIGEST_LENGTH = 32

    fun serializeHeader(
        fileIndex: Int,
        chunkIndex: Int,
        chunkOffset: Long,
        payloadLength: Int,
        chunkSha256: ByteArray,
    ): ByteArray {
        require(chunkSha256.size == SHA256_DIGEST_LENGTH) {
            "SHA-256 digest must be exactly 32 bytes, received: ${chunkSha256.size}"
        }
        val bytes = ByteArray(HEADER_SIZE)
        bytes[0] = OPCODE_CHUNK_DATA
        bytes.writeInt32BigEndian(
            fileIndex,
            1,
        )
        bytes.writeInt32BigEndian(
            chunkIndex,
            5,
        )
        bytes.writeInt64BigEndian(
            chunkOffset,
            9,
        )
        bytes.writeInt32BigEndian(
            payloadLength,
            17,
        )
        System.arraycopy(
            chunkSha256,
            0,
            bytes,
            21,
            SHA256_DIGEST_LENGTH,
        )
        return bytes
    }

    fun writeFramedHeader(
        output: OutputStream,
        fileIndex: Int,
        chunkIndex: Int,
        chunkOffset: Long,
        payloadLength: Int,
        chunkSha256: ByteArray,
    ) {
        val totalLength = HEADER_SIZE + payloadLength
        val headerBytes = ByteArray(4 + HEADER_SIZE)
        headerBytes.writeInt32BigEndian(
            totalLength,
            0,
        )
        val chunkHdr = serializeHeader(
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            chunkOffset = chunkOffset,
            payloadLength = payloadLength,
            chunkSha256 = chunkSha256,
        )
        System.arraycopy(
            chunkHdr,
            0,
            headerBytes,
            4,
            HEADER_SIZE,
        )
        output.write(headerBytes)
    }

    fun deserializeHeader(bytes: ByteArray, offset: Int = 0): ChunkHeader {
        val available = bytes.size - offset
        require(available >= HEADER_SIZE) {
            "Insufficient bytes for chunk header: expected $HEADER_SIZE, available $available"
        }
        val opCode = bytes[offset]
        if (opCode != OPCODE_CHUNK_DATA) {
            throw IllegalArgumentException(
                "Invalid OpCode for chunk data: expected 0x03, received 0x%02X".format(opCode),
            )
        }
        val fileIndex = bytes.readInt32BigEndian(offset + 1)
        val chunkIndex = bytes.readInt32BigEndian(offset + 5)
        val chunkOffset = bytes.readInt64BigEndian(offset + 9)
        val payloadLength = bytes.readInt32BigEndian(offset + 17)
        val sha256 = ByteArray(SHA256_DIGEST_LENGTH)
        System.arraycopy(
            bytes,
            offset + 21,
            sha256,
            0,
            SHA256_DIGEST_LENGTH,
        )
        return ChunkHeader(
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            chunkOffset = chunkOffset,
            payloadLength = payloadLength,
            chunkSha256 = sha256,
        )
    }

    fun readHeaderFromStream(input: InputStream, opCodeAlreadyRead: Boolean = false): ChunkHeader {
        val headerBytes = ByteArray(HEADER_SIZE)
        var totalRead = 0
        if (opCodeAlreadyRead) {
            headerBytes[0] = OPCODE_CHUNK_DATA
            totalRead = 1
        }
        while (totalRead < HEADER_SIZE) {
            val r = input.read(
                headerBytes,
                totalRead,
                HEADER_SIZE - totalRead,
            )
            if (r == -1) {
                throw EOFException(
                    "Stream severed while reading chunk header ($totalRead/$HEADER_SIZE bytes)",
                )
            }
            totalRead += r
        }
        return deserializeHeader(
            headerBytes,
            0,
        )
    }
}

enum class SessionAction(val byteValue: Byte) {
    ACCEPT(0x01.toByte()),
    REJECT(0x02.toByte()),
    PAUSE(0x03.toByte()),
    RESUME(0x04.toByte()),
    CANCEL(0x05.toByte()),
    HEARTBEAT(0x08.toByte()),
    ;

    companion object {
        fun fromByte(b: Byte): SessionAction =
            entries.firstOrNull { it.byteValue == b } ?: HEARTBEAT
    }
}

enum class SessionReason(val byteValue: Byte) {
    NORMAL(0x00.toByte()),
    DISK_FULL(0x01.toByte()),
    UNAUTHORIZED(0x02.toByte()),
    RESOURCE_BUSY(0x03.toByte()),
    ;

    companion object {
        fun fromByte(b: Byte): SessionReason = entries.firstOrNull { it.byteValue == b } ?: NORMAL
    }
}

data class SessionControlPacket(
    val action: SessionAction,
    val reason: SessionReason = SessionReason.NORMAL,
    val payload: ByteArray = ByteArray(0),
) {
    fun toWireBytes(): ByteArray = encodeWire(this)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SessionControlPacket
        return action == other.action &&
            reason == other.reason &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = action.hashCode()
        result = 31 * result + reason.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        val OPCODE_SESSION_CONTROL = MxSharePacketType.SESSION_CONTROL.opCode
        const val PACKET_SIZE = 3

        fun createAccept(reason: SessionReason = SessionReason.NORMAL): SessionControlPacket =
            SessionControlPacket(
                action = SessionAction.ACCEPT,
                reason = reason,
            )

        fun createReject(reason: SessionReason = SessionReason.DISK_FULL): SessionControlPacket =
            SessionControlPacket(
                action = SessionAction.REJECT,
                reason = reason,
            )

        fun createCancel(reason: String = "User cancelled"): SessionControlPacket =
            SessionControlPacket(
                action = SessionAction.CANCEL,
                reason = SessionReason.NORMAL,
                payload = reason.toByteArray(Charsets.UTF_8),
            )

        fun createHeartbeat(): SessionControlPacket = SessionControlPacket(
            action = SessionAction.HEARTBEAT,
            reason = SessionReason.NORMAL,
        )

        fun encodeWire(packet: SessionControlPacket): ByteArray {
            val totalLength = PACKET_SIZE + packet.payload.size
            val wireBytes = ByteArray(4 + totalLength)
            wireBytes.writeInt32BigEndian(
                totalLength,
                0,
            )
            wireBytes[4] = OPCODE_SESSION_CONTROL
            wireBytes[5] = packet.action.byteValue
            wireBytes[6] = packet.reason.byteValue
            if (packet.payload.isNotEmpty()) {
                System.arraycopy(
                    packet.payload,
                    0,
                    wireBytes,
                    7,
                    packet.payload.size,
                )
            }
            return wireBytes
        }

        fun readFromStream(
            input: InputStream,
            totalLength: Int = PACKET_SIZE,
        ): SessionControlPacket {
            val buffer = ByteArray(2)
            var read = 0
            while (read < 2) {
                val r = input.read(
                    buffer,
                    read,
                    2 - read,
                )
                if (r == -1) throw EOFException("EOF while reading SessionControlPacket body")
                read += r
            }
            if (totalLength > PACKET_SIZE) {
                val excess = totalLength - PACKET_SIZE
                var skipped = 0L
                while (skipped < excess) {
                    val s = input.skip(excess - skipped)
                    if (s <= 0) break
                    skipped += s
                }
            }
            return SessionControlPacket(
                action = SessionAction.fromByte(buffer[0]),
                reason = SessionReason.fromByte(buffer[1]),
            )
        }
    }
}

enum class AckScope(val byteValue: Byte) {
    CHUNK(0x01.toByte()),
    FILE(0x02.toByte()),
    BATCH(0x03.toByte()),
    ;

    companion object {
        fun fromByte(b: Byte): AckScope = entries.firstOrNull { it.byteValue == b } ?: CHUNK
    }
}

enum class AckStatus(val byteValue: Byte) {
    SUCCESS(0x00.toByte()),
    CHECKSUM_MISMATCH(0x01.toByte()),
    DISK_WRITE_ERROR(0x02.toByte()),
    SEQUENCE_ERROR(0x03.toByte()),
    ;

    companion object {
        fun fromByte(b: Byte): AckStatus = entries.firstOrNull { it.byteValue == b } ?: SUCCESS
    }
}

data class TransferAckPacket(
    val scope: AckScope,
    val success: Boolean,
    val fileIndex: Int = 0,
    val chunkIndex: Int = 0,
    val message: String = "",
    val status: AckStatus = if (success) AckStatus.SUCCESS else AckStatus.CHECKSUM_MISMATCH,
) {
    fun toWireBytes(): ByteArray = encodeWire(this)

    companion object {
        val OPCODE_TRANSFER_ACK = MxSharePacketType.TRANSFER_ACK.opCode
        const val FIXED_HEADER_SIZE = 13

        fun chunkAck(
            fileIndex: Int,
            chunkIndex: Int,
            success: Boolean,
            message: String = "",
        ): TransferAckPacket = TransferAckPacket(
            scope = AckScope.CHUNK,
            success = success,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            message = message,
            status = if (success) AckStatus.SUCCESS else AckStatus.CHECKSUM_MISMATCH,
        )

        fun fileAck(fileIndex: Int, success: Boolean, message: String = ""): TransferAckPacket =
            TransferAckPacket(
                scope = AckScope.FILE,
                success = success,
                fileIndex = fileIndex,
                chunkIndex = 0,
                message = message,
                status = if (success) AckStatus.SUCCESS else AckStatus.CHECKSUM_MISMATCH,
            )

        fun batchAck(success: Boolean, message: String = ""): TransferAckPacket = TransferAckPacket(
            scope = AckScope.BATCH,
            success = success,
            fileIndex = -1,
            chunkIndex = -1,
            message = message,
            status = if (success) AckStatus.SUCCESS else AckStatus.CHECKSUM_MISMATCH,
        )

        fun encodeWire(ack: TransferAckPacket): ByteArray {
            val msgBytes = ack.message.toByteArray(Charsets.UTF_8)
            val totalLength = FIXED_HEADER_SIZE + msgBytes.size
            val bytes = ByteArray(4 + totalLength)

            bytes.writeInt32BigEndian(
                totalLength,
                0,
            )
            bytes[4] = OPCODE_TRANSFER_ACK
            bytes[5] = ack.scope.byteValue
            bytes[6] = ack.status.byteValue
            bytes.writeInt32BigEndian(
                ack.fileIndex,
                7,
            )
            bytes.writeInt32BigEndian(
                ack.chunkIndex,
                11,
            )
            bytes.writeUInt16BigEndian(
                msgBytes.size,
                15,
            )
            if (msgBytes.isNotEmpty()) {
                System.arraycopy(
                    msgBytes,
                    0,
                    bytes,
                    17,
                    msgBytes.size,
                )
            }
            return bytes
        }

        fun readFromStream(
            input: InputStream,
            totalLength: Int = 0,
            msgTypeAlreadyRead: Boolean = false,
        ): TransferAckPacket {
            val effLength = if (totalLength > 0) {
                if (msgTypeAlreadyRead) totalLength - 1 else totalLength
            } else {
                MxShareWireFraming.readFrameLength(input)
            }

            val payloadBytes = ByteArray(effLength)
            var totalRead = 0
            while (totalRead < effLength) {
                val r = input.read(
                    payloadBytes,
                    totalRead,
                    effLength - totalRead,
                )
                if (r == -1) {
                    throw EOFException(
                        "EOF while reading TransferAckPacket body ($totalRead/$effLength bytes)",
                    )
                }
                totalRead += r
            }

            val startIdx = if (!msgTypeAlreadyRead &&
                payloadBytes.isNotEmpty() &&
                payloadBytes[0] == OPCODE_TRANSFER_ACK
            ) {
                1
            } else {
                0
            }
            val scope = AckScope.fromByte(payloadBytes[startIdx])
            val statusByte = payloadBytes[startIdx + 1]
            val status = AckStatus.fromByte(statusByte)
            val success = statusByte == 0x00.toByte()
            val fileIndex = payloadBytes.readInt32BigEndian(startIdx + 2)
            val chunkIndex = payloadBytes.readInt32BigEndian(startIdx + 6)
            val msgLength = payloadBytes.readUInt16BigEndian(startIdx + 10)

            val message = if (msgLength > 0 && payloadBytes.size >= (startIdx + 12 + msgLength)) {
                String(
                    payloadBytes,
                    startIdx + 12,
                    msgLength,
                    Charsets.UTF_8,
                )
            } else {
                ""
            }

            return TransferAckPacket(
                scope = scope,
                success = success,
                fileIndex = fileIndex,
                chunkIndex = chunkIndex,
                message = message,
                status = status,
            )
        }
    }
}
