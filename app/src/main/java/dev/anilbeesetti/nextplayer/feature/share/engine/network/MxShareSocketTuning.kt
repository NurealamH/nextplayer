package dev.anilbeesetti.nextplayer.feature.share.engine.network

import java.net.ServerSocket
import java.net.Socket

object MxShareSocketTuning {

    const val KERNEL_BUFFER_SIZE = 1024 * 1024 // 1 MiB socket window
    const val DEFAULT_READ_TIMEOUT_MS = 60_000

    fun tuneTransferSocket(socket: Socket, readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS) {
        socket.apply {
            tcpNoDelay = true
            keepAlive = true
            soTimeout = readTimeoutMs
            runCatching { receiveBufferSize = KERNEL_BUFFER_SIZE }
            runCatching { sendBufferSize = KERNEL_BUFFER_SIZE }
        }
    }

    fun tuneServerSocket(serverSocket: ServerSocket) {
        serverSocket.apply {
            reuseAddress = true
            runCatching { receiveBufferSize = KERNEL_BUFFER_SIZE }
        }
    }
}
