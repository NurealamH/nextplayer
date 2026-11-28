package dev.anilbeesetti.nextplayer.feature.share.engine.storage

object MxShareStorageSanitizer {

    const val MAX_FILENAME_BYTES = 255
    private val ILLEGAL_CHARS_REGEX = Regex("[/\\\\:*?\"<>|\u0000-\u001F\u007F]")

    fun sanitizeFilename(rawPath: String): String {
        val normalized = rawPath.replace(
            '\\',
            '/',
        )
        val basename = normalized.substringAfterLast('/')

        if (basename.isEmpty() || basename == "." || basename == ".." || basename.contains("..")) {
            return "mxpro_transfer_${System.currentTimeMillis()}.bin"
        }

        var cleaned = basename.replace(
            ILLEGAL_CHARS_REGEX,
            "_",
        )
        if (cleaned.startsWith('.')) {
            cleaned = "_" + cleaned.removePrefix(".")
        }

        val utf8Bytes = cleaned.toByteArray(Charsets.UTF_8)
        if (utf8Bytes.size > MAX_FILENAME_BYTES) {
            val extension = cleaned.substringAfterLast(
                '.',
                "",
            )
            val extLengthWithDot = if (extension.isNotEmpty()) extension.length + 1 else 0
            val maxBaseLength = MAX_FILENAME_BYTES - extLengthWithDot
            val truncatedBase = cleaned.take(maxBaseLength.coerceAtLeast(1))
            cleaned = if (extension.isNotEmpty()) "$truncatedBase.$extension" else truncatedBase
        }

        return cleaned
    }

    /**
     * Sanitizes a relative subdirectory path (excluding filename) using forward slashes
     * suitable for MediaStore.RELATIVE_PATH. Returns empty string if no subdirectory.
     */
    fun sanitizeSubdirectoryPath(rawRelativePath: String): String {
        val normalized = rawRelativePath.replace(
            '\\',
            '/',
        ).trim(
            '/',
            ' ',
            '\t',
        )
        if (!normalized.contains('/')) return ""
        val dirPart = normalized.substringBeforeLast(
            '/',
            "",
        )
        if (dirPart.isBlank()) return ""

        val safeSegments = mutableListOf<String>()
        for (segment in dirPart.split('/')) {
            val trimmed = segment.trim()
            if (trimmed.isEmpty() || trimmed == ".") continue
            if (trimmed == ".." || trimmed.contains(':')) {
                throw SecurityException("Malicious path traversal detected: $rawRelativePath")
            }
            var cleanSegment = trimmed.replace(
                ILLEGAL_CHARS_REGEX,
                "_",
            ).trim(
                '.',
                ' ',
                '\t',
            )
            if (cleanSegment.isEmpty()) cleanSegment = "folder"
            safeSegments.add(cleanSegment)
        }
        return safeSegments.joinToString("/")
    }
}
