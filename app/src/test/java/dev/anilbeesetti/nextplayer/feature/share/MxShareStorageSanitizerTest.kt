package dev.anilbeesetti.nextplayer.feature.share

import dev.anilbeesetti.nextplayer.feature.share.engine.storage.MxShareStorageSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MxShareStorageSanitizerTest {

    @Test
    fun `sanitizeFilename strips illegal characters and hidden dots`() {
        assertEquals(
            "_secret_movie_1_.mp4",
            MxShareStorageSanitizer.sanitizeFilename(".secret:movie*1?.mp4"),
        )
        assertEquals(
            "clip.mkv",
            MxShareStorageSanitizer.sanitizeFilename("../../folder\\clip.mkv"),
        )
    }

    @Test
    fun `sanitizeFilename rejects dot-dot basename`() {
        val sanitized = MxShareStorageSanitizer.sanitizeFilename("..")
        assertTrue(sanitized.startsWith("mxpro_transfer_"))
        assertFalse(sanitized.contains(".."))
    }

    @Test
    fun `sanitizeFilename truncates long names while keeping extension`() {
        val longName = "a".repeat(280) + ".mp4"
        val result = MxShareStorageSanitizer.sanitizeFilename(longName)
        assertTrue(result.toByteArray(Charsets.UTF_8).size <= 255)
        assertTrue(result.endsWith(".mp4"))
    }

    @Test
    fun `sanitizeSubdirectoryPath validates nested folder and blocks traversal`() {
        assertEquals(
            "Holidays/2026",
            MxShareStorageSanitizer.sanitizeSubdirectoryPath("Holidays/2026/video.mp4"),
        )
        assertEquals(
            "",
            MxShareStorageSanitizer.sanitizeSubdirectoryPath("video.mp4"),
        )
        assertThrows(SecurityException::class.java) {
            MxShareStorageSanitizer.sanitizeSubdirectoryPath("safe/../../etc/passwd")
        }
    }
}
