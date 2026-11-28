package dev.anilbeesetti.nextplayer.feature.share.engine

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareSha256
import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareSocketTuning
import dev.anilbeesetti.nextplayer.feature.share.engine.network.MxShareWireFraming
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.BatchManifestPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.ChunkPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.ManifestFileItem
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.MxSharePacketType
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionAction
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionControlPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.SessionReason
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.TransferAckPacket
import dev.anilbeesetti.nextplayer.feature.share.engine.storage.MxShareScopedStorageWriter
import dev.anilbeesetti.nextplayer.feature.share.engine.storage.MxShareStorageSanitizer
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MxShareQueuedFile(
    val fileName: String,
    val fileSizeBytes: Long,
    val expectedSha256: String = "",
    val uri: Uri? = null,
    val relativePath: String = fileName,
    val mimeType: String = "*/*",
)

data class MxShareProgress(
    val fileName: String,
    val currentFileIndex: Int,
    val totalFiles: Int,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedMBps: Double,
    val percentage: Float,
    val etaSeconds: Long,
    val isReceiving: Boolean,
    val isPreparing: Boolean = false,
)

sealed interface MxShareTransferEvent {
    data class Started(val fileName: String, val isReceiving: Boolean) : MxShareTransferEvent

    data class Progress(val progress: MxShareProgress) : MxShareTransferEvent

    data class Completed(
        val fileName: String,
        val success: Boolean,
        val message: String,
        val savedPath: String = "",
        val savedUri: Uri? = null,
        val fileSizeBytes: Long = 0L,
        val isReceiving: Boolean = false,
        val isBatchSummary: Boolean = false,
    ) : MxShareTransferEvent
}

/**
 * Chunked TCP P2P file transfer engine on port 46554 with 1 MiB chunk streaming,
 * live throughput/ETA telemetry, dual-layer SHA-256 verification, and Scoped Storage MediaStore output.
 */
class MxShareTransferEngine(context: Context, private val preferredPort: Int = DEFAULT_PORT) {
    private val appContext = context.applicationContext
    private val storageWriter = MxShareScopedStorageWriter(appContext)

    private var scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val incomingSockets = Collections.synchronizedSet(mutableSetOf<Socket>())
    private val outgoingSockets = Collections.synchronizedSet(mutableSetOf<Socket>())

    @Volatile
    private var activeTransferJob: Job? = null
    private var serverSocket: ServerSocket? = null

    var activePort: Int = preferredPort
        private set

    @Volatile
    var isListening: Boolean = false
        private set

    private val _events = MutableSharedFlow<MxShareTransferEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<MxShareTransferEvent> = _events.asSharedFlow()

    private val _incomingProgress = MutableStateFlow<MxShareProgress?>(null)
    val incomingProgress: StateFlow<MxShareProgress?> = _incomingProgress.asStateFlow()

    private val _outgoingProgress = MutableStateFlow<MxShareProgress?>(null)
    val outgoingProgress: StateFlow<MxShareProgress?> = _outgoingProgress.asStateFlow()

    val activeProgress: StateFlow<MxShareProgress?> = combine(
        _incomingProgress,
        _outgoingProgress,
    ) { inc, out ->
        inc ?: out
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = null,
    )

    @Synchronized
    fun startServer() {
        if (isListening) return
        if (!scope.isActive) {
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        }
        isListening = true

        scope.launch {
            try {
                serverSocket = bindWithFallback(
                    startPort = preferredPort,
                    endPort = MAX_FALLBACK_PORT,
                )
                activePort = serverSocket?.localPort ?: preferredPort

                while (isActive && isListening) {
                    val clientSocket = serverSocket?.accept() ?: break
                    try {
                        MxShareSocketTuning.tuneTransferSocket(
                            socket = clientSocket,
                            readTimeoutMs = 120_000,
                        )
                        launch { handleIncomingSession(clientSocket) }
                    } catch (e: Exception) {
                        Logger.logError(
                            TAG,
                            "Failed tuning client socket: ${e.message}",
                        )
                        runCatching { clientSocket.close() }
                    }
                }
            } catch (e: Exception) {
                if (isActive && isListening) {
                    _events.emit(
                        MxShareTransferEvent.Completed(
                            fileName = "Server",
                            success = false,
                            message = e.message ?: "Receiver error",
                            isReceiving = true,
                        ),
                    )
                }
            }
        }
    }

    private fun bindWithFallback(startPort: Int, endPort: Int): ServerSocket {
        for (candidatePort in startPort..endPort) {
            try {
                return ServerSocket().apply {
                    MxShareSocketTuning.tuneServerSocket(this)
                    bind(
                        InetSocketAddress(
                            "0.0.0.0",
                            candidatePort,
                        ),
                        128,
                    )
                }
            } catch (_: BindException) {
            }
        }
        throw IOException("Failed to bind TCP server in range $startPort-$endPort")
    }

    private suspend fun handleIncomingSession(socket: Socket) = withContext(Dispatchers.IO) {
        incomingSockets.add(socket)
        val wakeLock = createWakeLock()
        val wifiLock = createWifiLock()
        runCatching { wakeLock?.acquire(60 * 60 * 1000L) }
        runCatching { wifiLock?.acquire() }

        try {
            socket.use { s ->
                val rawIn = BufferedInputStream(
                    s.getInputStream(),
                    CHUNK_SIZE,
                )
                val rawOut = BufferedOutputStream(
                    s.getOutputStream(),
                    64 * 1024,
                )

                while (isActive && isListening && s.isConnected && !s.isClosed) {
                    val totalLength = try {
                        MxShareWireFraming.readFrameLength(rawIn)
                    } catch (_: EOFException) {
                        break
                    } catch (_: Exception) {
                        break
                    }

                    if (totalLength < 1) break
                    val msgTypeByte = rawIn.read()
                    if (msgTypeByte == -1) break

                    when (msgTypeByte.toByte()) {
                        MxSharePacketType.BATCH_MANIFEST.opCode -> {
                            handleWireBatchTransfer(
                                manifestTotalLength = totalLength,
                                rawIn = rawIn,
                                rawOut = rawOut,
                            )
                        }

                        MxSharePacketType.SESSION_CONTROL.opCode -> {
                            SessionControlPacket.readFromStream(
                                input = rawIn,
                                totalLength = totalLength,
                            )
                            val reply = SessionControlPacket.createAccept(SessionReason.NORMAL)
                            rawOut.write(reply.toWireBytes())
                            rawOut.flush()
                        }

                        else -> {
                            val nack = TransferAckPacket.batchAck(
                                success = false,
                                message = "Unsupported OpCode: 0x%02X".format(msgTypeByte),
                            )
                            rawOut.write(nack.toWireBytes())
                            rawOut.flush()
                            break
                        }
                    }
                }
            }
        } catch (_: Exception) {
            _incomingProgress.value = null
        } finally {
            incomingSockets.remove(socket)
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
        }
    }

    private suspend fun handleWireBatchTransfer(
        manifestTotalLength: Int,
        rawIn: InputStream,
        rawOut: OutputStream,
    ) {
        try {
            val manifest = BatchManifestPacket.readFromStream(
                input = rawIn,
                totalLength = manifestTotalLength,
                msgTypeAlreadyRead = true,
            )
            if (manifest.files.isEmpty()) {
                rawOut.write(SessionControlPacket.createReject(SessionReason.NORMAL).toWireBytes())
                rawOut.flush()
                _events.emit(
                    MxShareTransferEvent.Completed(
                        fileName = "Batch",
                        success = false,
                        message = "Empty file list in incoming transfer",
                        isReceiving = true,
                    ),
                )
                return
            }

            val usableBytes = storageWriter.getAvailableSpaceBytes()
            val requiredBytes = manifest.totalBatchBytes + (20L * 1024 * 1024)
            if (usableBytes < requiredBytes) {
                rawOut.write(
                    SessionControlPacket.createReject(SessionReason.DISK_FULL).toWireBytes(),
                )
                rawOut.flush()
                _events.emit(
                    MxShareTransferEvent.Completed(
                        fileName = "Batch",
                        success = false,
                        message = "Insufficient storage space on receiver",
                        isReceiving = true,
                    ),
                )
                return
            }

            rawOut.write(SessionControlPacket.createAccept(SessionReason.NORMAL).toWireBytes())
            rawOut.flush()

            var batchTransferred = 0L
            val totalBatchBytes = manifest.totalBatchBytes
            val startTime = System.currentTimeMillis()
            var lastProgressTime = 0L
            val chunkBuffer = ByteArray(CHUNK_SIZE)

            for ((fileIdx, fileEntry) in manifest.files.withIndex()) {
                val safeName = MxShareStorageSanitizer.sanitizeFilename(
                    fileEntry.fileName.ifEmpty { fileEntry.relativePath },
                )
                _events.emit(
                    MxShareTransferEvent.Started(
                        fileName = safeName,
                        isReceiving = true,
                    ),
                )

                val sinkSession = storageWriter.openSink(
                    fileName = fileEntry.fileName,
                    relativePath = fileEntry.relativePath.ifBlank { fileEntry.fileName },
                    declaredMimeType = fileEntry.mimeType,
                )

                val wholeFileDigest = MessageDigest.getInstance("SHA-256")
                var fileReceivedBytes = 0L
                val expectedChunks = fileEntry.totalChunks
                var verifiedSuccess = false

                try {
                    sinkSession.use { session ->
                        var bytesSinceLastFlush = 0L
                        for (chunkIdx in 0 until expectedChunks) {
                            val frameLen = MxShareWireFraming.readFrameLength(rawIn)
                            val chunkMsgType = rawIn.read()
                            if (chunkMsgType == -1) {
                                throw EOFException("Socket closed while reading chunk frame")
                            }
                            if (chunkMsgType.toByte() == MxSharePacketType.SESSION_CONTROL.opCode) {
                                val control = SessionControlPacket.readFromStream(
                                    rawIn,
                                    frameLen,
                                )
                                if (control.action == SessionAction.CANCEL) {
                                    throw CancellationException("Transfer cancelled by sender")
                                }
                            }
                            if (chunkMsgType.toByte() != MxSharePacketType.CHUNK_DATA.opCode) {
                                throw IOException(
                                    "Expected ChunkData frame, received 0x%02X".format(
                                        chunkMsgType,
                                    ),
                                )
                            }

                            val chunkHeader = ChunkPacket.readHeaderFromStream(
                                input = rawIn,
                                opCodeAlreadyRead = true,
                            )
                            val dataLength = chunkHeader.payloadLength
                            var cRead = 0
                            while (cRead < dataLength) {
                                val r = rawIn.read(
                                    chunkBuffer,
                                    cRead,
                                    dataLength - cRead,
                                )
                                if (r == -1) {
                                    throw EOFException("Premature EOF while reading chunk payload")
                                }
                                cRead += r
                            }

                            val calculatedChunkHash = MxShareSha256.computeSha256(
                                data = chunkBuffer,
                                offset = 0,
                                length = dataLength,
                            )
                            if (!calculatedChunkHash.contentEquals(chunkHeader.chunkSha256)) {
                                val nack = TransferAckPacket.chunkAck(
                                    fileIndex = fileIdx,
                                    chunkIndex = chunkIdx,
                                    success = false,
                                    message = "Chunk SHA-256 mismatch",
                                )
                                rawOut.write(nack.toWireBytes())
                                rawOut.flush()
                                throw IOException(
                                    "Chunk $chunkIdx verification failed for $safeName",
                                )
                            }

                            session.writeBytes(
                                bytes = chunkBuffer,
                                offset = 0,
                                length = dataLength,
                            )
                            wholeFileDigest.update(
                                chunkBuffer,
                                0,
                                dataLength,
                            )

                            fileReceivedBytes += dataLength
                            batchTransferred += dataLength
                            bytesSinceLastFlush += dataLength

                            if (bytesSinceLastFlush >= 16L * 1024 * 1024) {
                                session.flush()
                                bytesSinceLastFlush = 0L
                            }

                            val now = System.currentTimeMillis()
                            if (now - lastProgressTime >= 150L ||
                                chunkIdx == expectedChunks - 1 ||
                                batchTransferred == totalBatchBytes
                            ) {
                                lastProgressTime = now
                                val progress = buildProgress(
                                    fileName = session.sanitizedFileName,
                                    currentFileIndex = fileIdx + 1,
                                    totalFiles = manifest.files.size,
                                    bytesTransferred = batchTransferred,
                                    totalBytes = totalBatchBytes,
                                    startTimeMs = startTime,
                                    nowMs = now,
                                    isReceiving = true,
                                )
                                _incomingProgress.value = progress
                                _events.emit(MxShareTransferEvent.Progress(progress))
                            }
                        }

                        if (fileReceivedBytes != fileEntry.fileSizeBytes) {
                            val expectedBytes = fileEntry.fileSizeBytes
                            val fileNack = TransferAckPacket.fileAck(
                                fileIndex = fileIdx,
                                success = false,
                                message = "Length mismatch: $fileReceivedBytes/$expectedBytes",
                            )
                            rawOut.write(fileNack.toWireBytes())
                            rawOut.flush()
                            throw IOException("File length mismatch on $safeName")
                        }

                        val finalHash = MxShareSha256.bytesToHex(wholeFileDigest.digest())
                        val hashMatch = fileEntry.expectedSha256.isEmpty() ||
                            finalHash.equals(
                                fileEntry.expectedSha256,
                                ignoreCase = true,
                            )
                        if (!hashMatch) {
                            val fileNack = TransferAckPacket.fileAck(
                                fileIndex = fileIdx,
                                success = false,
                                message = "Whole-file SHA-256 mismatch",
                            )
                            rawOut.write(fileNack.toWireBytes())
                            rawOut.flush()
                            throw IOException("Whole-file SHA-256 mismatch on $safeName")
                        }

                        verifiedSuccess = true
                        session.finalize(verified = true)
                    }
                } catch (t: Throwable) {
                    if (!verifiedSuccess) {
                        runCatching { sinkSession.finalize(verified = false) }
                    }
                    _events.emit(
                        MxShareTransferEvent.Completed(
                            fileName = safeName,
                            success = false,
                            message = t.message ?: "Transfer interrupted",
                            fileSizeBytes = fileReceivedBytes,
                            isReceiving = true,
                        ),
                    )
                    throw t
                }

                val fileAck = TransferAckPacket.fileAck(
                    fileIndex = fileIdx,
                    success = true,
                    message = "Verified OK",
                )
                rawOut.write(fileAck.toWireBytes())
                rawOut.flush()

                _events.emit(
                    MxShareTransferEvent.Completed(
                        fileName = sinkSession.sanitizedFileName,
                        success = true,
                        message = "Saved to ${sinkSession.displayPath}",
                        savedPath = sinkSession.displayPath,
                        savedUri = sinkSession.uri,
                        fileSizeBytes = fileReceivedBytes,
                        isReceiving = true,
                    ),
                )
            }

            rawOut.write(
                TransferAckPacket.batchAck(
                    true,
                    "Batch completed",
                ).toWireBytes(),
            )
            rawOut.flush()

            _events.emit(
                MxShareTransferEvent.Completed(
                    fileName = "Batch (${manifest.files.size} files)",
                    success = true,
                    message = "All files verified and saved",
                    fileSizeBytes = batchTransferred,
                    isReceiving = true,
                    isBatchSummary = true,
                ),
            )
        } finally {
            _incomingProgress.value = null
        }
    }

    suspend fun testConnectionDetailed(targetIp: String, targetPort: Int): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val effectiveIp = targetIp.trim()
            try {
                val socket = Socket()
                MxShareSocketTuning.tuneTransferSocket(
                    socket = socket,
                    readTimeoutMs = 5000,
                )
                socket.connect(
                    InetSocketAddress(
                        effectiveIp,
                        targetPort,
                    ),
                    5000,
                )
                socket.use { s ->
                    val out = s.getOutputStream()
                    out.write(SessionControlPacket.createHeartbeat().toWireBytes())
                    out.flush()
                }
                Pair(
                    true,
                    "Connected to $effectiveIp:$targetPort",
                )
            } catch (_: java.net.SocketTimeoutException) {
                Pair(
                    false,
                    "Connection timed out at $effectiveIp:$targetPort",
                )
            } catch (_: java.net.ConnectException) {
                Pair(
                    false,
                    "Receiver not listening on $effectiveIp:$targetPort",
                )
            } catch (_: java.net.NoRouteToHostException) {
                Pair(
                    false,
                    "No route to host for $effectiveIp",
                )
            } catch (e: Exception) {
                Pair(
                    false,
                    "Connection failed: ${e.message ?: "Unknown error"}",
                )
            }
        }

    fun launchTransferAsync(targetIp: String, targetPort: Int, items: List<MxShareQueuedFile>) {
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            sendQueuedFiles(
                targetIp = targetIp,
                targetPort = targetPort,
                queuedItems = items,
            )
        }
    }

    suspend fun sendQueuedFiles(
        targetIp: String,
        targetPort: Int,
        queuedItems: List<MxShareQueuedFile>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (queuedItems.isEmpty()) return@withContext false

        val wakeLock = createWakeLock()
        val wifiLock = createWifiLock()
        runCatching { wakeLock?.acquire(60 * 60 * 1000L) }
        runCatching { wifiLock?.acquire() }

        val preparedItems = mutableListOf<MxShareQueuedFile>()
        val completedKeys = mutableSetOf<String>()

        try {
            for ((idx, queued) in queuedItems.withIndex()) {
                val uri = queued.uri
                    ?: throw IllegalArgumentException("Missing URI for ${queued.fileName}")
                _outgoingProgress.value = MxShareProgress(
                    fileName = queued.fileName,
                    currentFileIndex = idx + 1,
                    totalFiles = queuedItems.size,
                    bytesTransferred = 0L,
                    totalBytes = queued.fileSizeBytes,
                    speedMBps = 0.0,
                    percentage = 0f,
                    etaSeconds = -1L,
                    isReceiving = false,
                    isPreparing = true,
                )
                _events.emit(
                    MxShareTransferEvent.Started(
                        fileName = queued.fileName,
                        isReceiving = false,
                    ),
                )
                val (size, hash) = computeFileMetadata(uri)
                preparedItems.add(
                    queued.copy(
                        fileSizeBytes = if (size > 0L) size else queued.fileSizeBytes,
                        expectedSha256 = hash,
                    ),
                )
            }

            val effectiveIp = targetIp.trim()
            val socket = Socket().apply {
                MxShareSocketTuning.tuneTransferSocket(
                    socket = this,
                    readTimeoutMs = 120_000,
                )
                connect(
                    InetSocketAddress(
                        effectiveIp,
                        targetPort,
                    ),
                    15_000,
                )
            }
            outgoingSockets.add(socket)

            try {
                socket.use { s ->
                    val rawOut = BufferedOutputStream(
                        s.getOutputStream(),
                        CHUNK_SIZE,
                    )
                    val rawIn = BufferedInputStream(
                        s.getInputStream(),
                        1024,
                    )

                    val manifestItems = preparedItems.mapIndexed { idx, item ->
                        ManifestFileItem(
                            fileIndex = idx,
                            relativePath = item.relativePath.ifBlank { item.fileName },
                            fileName = item.fileName,
                            fileSizeBytes = item.fileSizeBytes,
                            expectedSha256 = item.expectedSha256,
                            mimeType = item.mimeType,
                            chunkSizeBytes = CHUNK_SIZE,
                            totalChunks = if (item.fileSizeBytes > 0) {
                                ceil(item.fileSizeBytes.toDouble() / CHUNK_SIZE).toInt()
                            } else {
                                1
                            },
                        )
                    }
                    val totalBatchBytes = preparedItems.sumOf { it.fileSizeBytes }
                    val manifest = BatchManifestPacket(
                        batchId = UUID.randomUUID().toString(),
                        totalBatchBytes = totalBatchBytes,
                        totalFiles = preparedItems.size,
                        files = manifestItems,
                    )
                    BatchManifestPacket.writeToStream(
                        rawOut,
                        manifest,
                    )

                    val sessionLen = MxShareWireFraming.readFrameLength(rawIn)
                    val sessionMsgType = rawIn.read()
                    if (sessionMsgType.toByte() != MxSharePacketType.SESSION_CONTROL.opCode) {
                        preparedItems.forEach { item ->
                            _events.emit(
                                MxShareTransferEvent.Completed(
                                    fileName = item.fileName,
                                    success = false,
                                    message = "Unexpected response from receiver",
                                    fileSizeBytes = item.fileSizeBytes,
                                    isReceiving = false,
                                ),
                            )
                        }
                        return@withContext false
                    }
                    val sessionControl = SessionControlPacket.readFromStream(
                        rawIn,
                        sessionLen,
                    )
                    if (sessionControl.action != SessionAction.ACCEPT) {
                        val reason = if (sessionControl.reason == SessionReason.DISK_FULL) {
                            "Insufficient storage space on receiver"
                        } else {
                            "Transfer rejected by receiver"
                        }
                        preparedItems.forEach { item ->
                            _events.emit(
                                MxShareTransferEvent.Completed(
                                    fileName = item.fileName,
                                    success = false,
                                    message = reason,
                                    fileSizeBytes = item.fileSizeBytes,
                                    isReceiving = false,
                                ),
                            )
                        }
                        return@withContext false
                    }

                    var batchTransferred = 0L
                    val startTime = System.currentTimeMillis()
                    var lastProgressTime = 0L
                    val buffer = ByteArray(CHUNK_SIZE)

                    for ((index, item) in preparedItems.withIndex()) {
                        _events.emit(
                            MxShareTransferEvent.Started(
                                fileName = item.fileName,
                                isReceiving = false,
                            ),
                        )
                        val itemUri = item.uri
                            ?: throw IllegalArgumentException("Missing URI for ${item.fileName}")
                        val inputStream = appContext.contentResolver.openInputStream(itemUri)
                            ?: throw FileNotFoundException("Could not open $itemUri")

                        var fileSentBytes = 0L
                        var chunkIndex = 0

                        inputStream.use { fis ->
                            while (fileSentBytes < item.fileSizeBytes ||
                                (item.fileSizeBytes == 0L && chunkIndex == 0)
                            ) {
                                val toRead = min(
                                    CHUNK_SIZE.toLong(),
                                    item.fileSizeBytes - fileSentBytes,
                                ).toInt()
                                var read = 0
                                if (toRead > 0) {
                                    while (read < toRead) {
                                        val r = fis.read(
                                            buffer,
                                            read,
                                            toRead - read,
                                        )
                                        if (r == -1) {
                                            if (read == 0) {
                                                throw EOFException(
                                                    "Premature EOF for ${item.fileName}",
                                                )
                                            }
                                            break
                                        }
                                        read += r
                                    }
                                }

                                val chunkSha256 = MxShareSha256.computeSha256(
                                    data = buffer,
                                    offset = 0,
                                    length = read,
                                )
                                ChunkPacket.writeFramedHeader(
                                    output = rawOut,
                                    fileIndex = index,
                                    chunkIndex = chunkIndex,
                                    chunkOffset = fileSentBytes,
                                    payloadLength = read,
                                    chunkSha256 = chunkSha256,
                                )
                                if (read > 0) {
                                    rawOut.write(
                                        buffer,
                                        0,
                                        read,
                                    )
                                }
                                rawOut.flush()

                                fileSentBytes += read
                                batchTransferred += read
                                chunkIndex++

                                val now = System.currentTimeMillis()
                                if (now - lastProgressTime >= 150L ||
                                    fileSentBytes >= item.fileSizeBytes ||
                                    batchTransferred >= totalBatchBytes
                                ) {
                                    lastProgressTime = now
                                    val progress = buildProgress(
                                        fileName = item.fileName,
                                        currentFileIndex = index + 1,
                                        totalFiles = preparedItems.size,
                                        bytesTransferred = batchTransferred,
                                        totalBytes = totalBatchBytes,
                                        startTimeMs = startTime,
                                        nowMs = now,
                                        isReceiving = false,
                                    )
                                    _outgoingProgress.value = progress
                                    _events.emit(MxShareTransferEvent.Progress(progress))
                                }

                                if (item.fileSizeBytes == 0L) break
                            }
                        }

                        val ackLen = MxShareWireFraming.readFrameLength(rawIn)
                        val ackMsgType = rawIn.read()
                        if (ackMsgType.toByte() != MxSharePacketType.TRANSFER_ACK.opCode) {
                            _events.emit(
                                MxShareTransferEvent.Completed(
                                    fileName = item.fileName,
                                    success = false,
                                    message = "Invalid acknowledgment from receiver",
                                    fileSizeBytes = item.fileSizeBytes,
                                    isReceiving = false,
                                ),
                            )
                            return@withContext false
                        }
                        val fileAck = TransferAckPacket.readFromStream(
                            input = rawIn,
                            totalLength = ackLen,
                            msgTypeAlreadyRead = true,
                        )
                        completedKeys.add("${index}_${item.fileName}")
                        _events.emit(
                            MxShareTransferEvent.Completed(
                                fileName = item.fileName,
                                success = fileAck.success,
                                message = fileAck.message,
                                fileSizeBytes = item.fileSizeBytes,
                                isReceiving = false,
                            ),
                        )
                        if (!fileAck.success) return@withContext false
                    }

                    runCatching {
                        val batchAckLen = MxShareWireFraming.readFrameLength(rawIn)
                        val batchAckType = rawIn.read()
                        if (batchAckType.toByte() == MxSharePacketType.TRANSFER_ACK.opCode) {
                            val batchAck = TransferAckPacket.readFromStream(
                                input = rawIn,
                                totalLength = batchAckLen,
                                msgTypeAlreadyRead = true,
                            )
                            _events.emit(
                                MxShareTransferEvent.Completed(
                                    fileName = "Batch (${preparedItems.size} files)",
                                    success = batchAck.success,
                                    message = batchAck.message,
                                    fileSizeBytes = totalBatchBytes,
                                    isReceiving = false,
                                    isBatchSummary = true,
                                ),
                            )
                        }
                    }

                    _outgoingProgress.value = null
                    return@withContext true
                }
            } finally {
                outgoingSockets.remove(socket)
            }
        } catch (e: Exception) {
            _outgoingProgress.value = null
            preparedItems.forEachIndexed { index, item ->
                if ("${index}_${item.fileName}" !in completedKeys) {
                    _events.emit(
                        MxShareTransferEvent.Completed(
                            fileName = item.fileName,
                            success = false,
                            message = e.message ?: "Transfer failed",
                            fileSizeBytes = item.fileSizeBytes,
                            isReceiving = false,
                        ),
                    )
                }
            }
            return@withContext false
        } finally {
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
        }
    }

    fun resolveQueuedFilesFromUris(uris: List<Uri>): List<MxShareQueuedFile> =
        uris.mapNotNull { uri ->
            val name = queryFileName(uri)
            val size = queryFileSize(uri)
            val mimeType = appContext.contentResolver.getType(uri)
                ?: MxShareScopedStorageWriter.resolveMimeType(name)
            MxShareQueuedFile(
                fileName = name,
                fileSizeBytes = size,
                uri = uri,
                relativePath = name,
                mimeType = mimeType,
            )
        }

    fun resolveQueuedFilesFromFolderTree(treeUri: Uri): List<MxShareQueuedFile> {
        val root = DocumentFile.fromTreeUri(
            appContext,
            treeUri,
        ) ?: return emptyList()
        val folderName = root.name?.takeIf { it.isNotBlank() } ?: "Shared Folder"
        val collected = mutableListOf<MxShareQueuedFile>()
        collectDocumentFiles(
            dir = root,
            prefix = folderName,
            out = collected,
        )
        return collected
    }

    private fun collectDocumentFiles(
        dir: DocumentFile,
        prefix: String,
        out: MutableList<MxShareQueuedFile>,
    ) {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            val rel = "$prefix/$name"
            if (child.isDirectory) {
                collectDocumentFiles(
                    dir = child,
                    prefix = rel,
                    out = out,
                )
            } else if (child.isFile) {
                val mime = child.type ?: MxShareScopedStorageWriter.resolveMimeType(name)
                out.add(
                    MxShareQueuedFile(
                        fileName = name,
                        fileSizeBytes = child.length().coerceAtLeast(0L),
                        uri = child.uri,
                        relativePath = rel,
                        mimeType = mime,
                    ),
                )
            }
        }
    }

    private fun buildProgress(
        fileName: String,
        currentFileIndex: Int,
        totalFiles: Int,
        bytesTransferred: Long,
        totalBytes: Long,
        startTimeMs: Long,
        nowMs: Long,
        isReceiving: Boolean,
    ): MxShareProgress {
        val elapsedSec = (nowMs - startTimeMs) / 1000.0
        val bytesPerSec = if (elapsedSec > 0.05) bytesTransferred / elapsedSec else 0.0
        val speedMBps = bytesPerSec / (1024.0 * 1024.0)
        val pct = if (totalBytes > 0) {
            ((bytesTransferred.toDouble() / totalBytes.toDouble()) * 100.0)
                .toFloat()
                .coerceIn(
                    0f,
                    100f,
                )
        } else {
            100f
        }
        val remainingBytes = (totalBytes - bytesTransferred).coerceAtLeast(0L)
        val etaSeconds = if (bytesPerSec > 1024.0) {
            (remainingBytes / bytesPerSec).toLong()
        } else {
            -1L
        }
        return MxShareProgress(
            fileName = fileName,
            currentFileIndex = currentFileIndex,
            totalFiles = totalFiles,
            bytesTransferred = bytesTransferred,
            totalBytes = totalBytes,
            speedMBps = speedMBps,
            percentage = pct,
            etaSeconds = etaSeconds,
            isReceiving = isReceiving,
        )
    }

    private fun computeFileMetadata(uri: Uri): Pair<Long, String> {
        val queriedSize = queryFileSize(uri)
        if (queriedSize > 500L * 1024 * 1024) {
            return Pair(
                queriedSize,
                "",
            )
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        try {
            appContext.contentResolver.openInputStream(uri)?.use { fis ->
                val buf = ByteArray(128 * 1024)
                var n: Int
                while (fis.read(buf).also { n = it } != -1) {
                    digest.update(
                        buf,
                        0,
                        n,
                    )
                    totalBytes += n
                }
            } ?: return Pair(
                queriedSize.coerceAtLeast(0L),
                "",
            )
        } catch (_: Exception) {
            return Pair(
                queriedSize.coerceAtLeast(0L),
                "",
            )
        }
        return Pair(
            totalBytes,
            MxShareSha256.bytesToHex(digest.digest()),
        )
    }

    private fun queryFileSize(uri: Uri): Long {
        if (uri.scheme == "content") {
            runCatching {
                appContext.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            return cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
        } else if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            if (file.exists()) return file.length()
        }
        return 0L
    }

    private fun queryFileName(uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                appContext.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && !cursor.isNull(idx)) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        val lastSegment = uri.lastPathSegment
        if (!lastSegment.isNullOrBlank()) {
            return lastSegment.substringAfterLast('/')
        }
        val pathName = uri.path?.substringAfterLast('/')
        return if (!pathName.isNullOrBlank()) pathName else "file_${System.currentTimeMillis()}.bin"
    }

    private fun createWakeLock(): PowerManager.WakeLock? = runCatching {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "MXPro:ShareWakeLock",
        )?.apply {
            setReferenceCounted(false)
        }
    }.getOrNull()

    private fun createWifiLock(): WifiManager.WifiLock? = runCatching {
        val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wm?.createWifiLock(
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
                "MXPro:ShareWifiLock",
            )
        } else {
            @Suppress("DEPRECATION")
            wm?.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "MXPro:ShareWifiLock",
            )
        }?.apply {
            setReferenceCounted(false)
        }
    }.getOrNull()

    @Synchronized
    fun cancelIncomingTransfer() {
        _incomingProgress.value = null
        synchronized(incomingSockets) {
            incomingSockets.forEach { runCatching { it.close() } }
            incomingSockets.clear()
        }
        scope.launch {
            _events.emit(
                MxShareTransferEvent.Completed(
                    fileName = "Incoming Transfer",
                    success = false,
                    message = "Cancelled",
                    isReceiving = true,
                ),
            )
        }
    }

    @Synchronized
    fun cancelOutgoingTransfer() {
        _outgoingProgress.value = null
        activeTransferJob?.cancel()
        activeTransferJob = null
        synchronized(outgoingSockets) {
            outgoingSockets.forEach { runCatching { it.close() } }
            outgoingSockets.clear()
        }
        scope.launch {
            _events.emit(
                MxShareTransferEvent.Completed(
                    fileName = "Outgoing Transfer",
                    success = false,
                    message = "Cancelled",
                    isReceiving = false,
                ),
            )
        }
    }

    @Synchronized
    fun cancelCurrentTransfer() {
        cancelIncomingTransfer()
        cancelOutgoingTransfer()
    }

    @Synchronized
    fun stopServer() {
        isListening = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        synchronized(incomingSockets) {
            incomingSockets.forEach { runCatching { it.close() } }
            incomingSockets.clear()
        }
    }

    @Synchronized
    fun stopAll() {
        stopServer()
        activeTransferJob?.cancel()
        activeTransferJob = null
        synchronized(outgoingSockets) {
            outgoingSockets.forEach { runCatching { it.close() } }
            outgoingSockets.clear()
        }
        scope.cancel()
    }

    companion object {
        private const val TAG = "MxShareTransferEngine"
        const val DEFAULT_PORT = 46554
        const val MAX_FALLBACK_PORT = 46564
        const val CHUNK_SIZE = 1024 * 1024
    }
}
