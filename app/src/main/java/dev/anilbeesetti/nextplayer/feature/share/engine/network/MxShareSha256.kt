package dev.anilbeesetti.nextplayer.feature.share.engine.network

import java.security.MessageDigest

object MxShareSha256 {

    fun createDigest(): MessageDigest = MessageDigest.getInstance("SHA-256")

    fun computeSha256(
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size - offset,
    ): ByteArray {
        val digest = createDigest()
        digest.update(
            data,
            offset,
            length,
        )
        return digest.digest()
    }

    fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString().uppercase()
    }
}
