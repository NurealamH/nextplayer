package dev.anilbeesetti.nextplayer.feature.share.engine.network

import java.io.EOFException
import java.io.InputStream

object MxShareWireFraming {

    const val MAX_FRAME_LENGTH: Int = 64 * 1024 * 1024 // 64 MiB ceiling

    class FramingException(message: String) : Exception(message)

    fun readFrameLength(input: InputStream): Int {
        val b0 = input.read()
        val b1 = input.read()
        val b2 = input.read()
        val b3 = input.read()

        if ((b0 or b1 or b2 or b3) < 0) {
            throw EOFException("Reached EOF while reading 4-byte framing length")
        }

        val length = (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        if (length < 0) {
            throw FramingException("Invalid negative framing length: $length")
        }
        if (length > MAX_FRAME_LENGTH) {
            throw FramingException(
                "Framing length $length bytes exceeds 64 MiB ceiling ($MAX_FRAME_LENGTH bytes)",
            )
        }

        return length
    }
}
