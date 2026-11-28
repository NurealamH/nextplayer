package dev.anilbeesetti.nextplayer.feature.share.engine.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/**
 * Android 10+ Scoped Storage sink writing directly to MediaStore.Video (Movies/MXPro Share/)
 * for videos and MediaStore.Downloads (Download/MXPro Share/) for audio/APKs/other files.
 * Enforces IS_PENDING = 1 isolation during active streaming and flips to IS_PENDING = 0 only
 * after SHA-256 verification succeeds, deleting the pending record on failure or cancellation.
 */
class MxShareScopedStorageWriter(private val context: Context) {

    class SinkSession(
        val uri: Uri?,
        val outputStream: OutputStream,
        val sanitizedFileName: String,
        val displayPath: String,
        private val onFinalize: (Boolean) -> Unit,
    ) : AutoCloseable {

        fun writeBytes(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
            outputStream.write(
                bytes,
                offset,
                length,
            )
        }

        fun flush() {
            outputStream.flush()
        }

        fun finalize(verified: Boolean) {
            runCatching { flush() }
            onFinalize(verified)
        }

        override fun close() {
            runCatching { outputStream.close() }
        }
    }

    fun getAvailableSpaceBytes(): Long = try {
        val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.filesDir
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        if (!dir.exists()) dir.mkdirs()
        StatFs(dir.path).availableBytes
    } catch (_: Exception) {
        Long.MAX_VALUE
    }

    fun openSink(
        fileName: String,
        relativePath: String = fileName,
        declaredMimeType: String = "*/*",
    ): SinkSession {
        val safeName = MxShareStorageSanitizer.sanitizeFilename(
            fileName.ifBlank { relativePath },
        )
        val safeSubDir = MxShareStorageSanitizer.sanitizeSubdirectoryPath(relativePath)
        val mimeType = resolveMimeType(
            fileName = safeName,
            declaredMimeType = declaredMimeType,
        )
        val isVideo = mimeType.startsWith("video/")

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            openMediaStoreSink(
                safeName = safeName,
                safeSubDir = safeSubDir,
                mimeType = mimeType,
                isVideo = isVideo,
            )
        } else {
            openLegacyPublicSink(
                safeName = safeName,
                safeSubDir = safeSubDir,
                mimeType = mimeType,
                isVideo = isVideo,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun openMediaStoreSink(
        safeName: String,
        safeSubDir: String,
        mimeType: String,
        isVideo: Boolean,
    ): SinkSession {
        val resolver = context.contentResolver
        val baseDir = if (isVideo) {
            "${Environment.DIRECTORY_MOVIES}/$SHARE_FOLDER_NAME"
        } else {
            "${Environment.DIRECTORY_DOWNLOADS}/$SHARE_FOLDER_NAME"
        }
        val fullRelativePath = if (safeSubDir.isNotEmpty()) "$baseDir/$safeSubDir" else baseDir
        val collectionUri = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }

        val contentValues = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                safeName,
            )
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                mimeType,
            )
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                fullRelativePath,
            )
            put(
                MediaStore.MediaColumns.IS_PENDING,
                1,
            )
        }

        val targetUri = resolver.insert(
            collectionUri,
            contentValues,
        )
            ?: throw IOException("Failed to create MediaStore entry for $safeName")

        val outputStream = try {
            resolver.openOutputStream(
                targetUri,
                "w",
            )
                ?: throw IOException("Failed to open output stream for $targetUri")
        } catch (t: Throwable) {
            runCatching {
                resolver.delete(
                    targetUri,
                    null,
                    null,
                )
            }
            throw t
        }

        return SinkSession(
            uri = targetUri,
            outputStream = outputStream,
            sanitizedFileName = safeName,
            displayPath = "$fullRelativePath/$safeName",
            onFinalize = { verified ->
                if (verified) {
                    val updateValues = ContentValues().apply {
                        put(
                            MediaStore.MediaColumns.IS_PENDING,
                            0,
                        )
                    }
                    resolver.update(
                        targetUri,
                        updateValues,
                        null,
                        null,
                    )
                } else {
                    resolver.delete(
                        targetUri,
                        null,
                        null,
                    )
                }
            },
        )
    }

    private fun openLegacyPublicSink(
        safeName: String,
        safeSubDir: String,
        mimeType: String,
        isVideo: Boolean,
    ): SinkSession {
        val publicRoot = Environment.getExternalStoragePublicDirectory(
            if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS,
        )
        var targetDir = File(
            publicRoot,
            SHARE_FOLDER_NAME,
        )
        if (safeSubDir.isNotEmpty()) {
            targetDir = File(
                targetDir,
                safeSubDir.replace(
                    '/',
                    File.separatorChar,
                ),
            )
        }
        if (!targetDir.exists()) targetDir.mkdirs()

        if (!targetDir.exists() || !targetDir.canWrite()) {
            val fallbackBase = context.getExternalFilesDir(
                if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS,
            ) ?: context.filesDir
            targetDir = File(
                fallbackBase,
                SHARE_FOLDER_NAME,
            )
            if (safeSubDir.isNotEmpty()) {
                targetDir = File(
                    targetDir,
                    safeSubDir.replace(
                        '/',
                        File.separatorChar,
                    ),
                )
            }
            if (!targetDir.exists()) targetDir.mkdirs()
        }

        val partId = UUID.randomUUID().toString().take(8)
        val partFile = File(
            targetDir,
            "$safeName.$partId.part",
        )
        if (partFile.exists()) partFile.delete()

        val fos = FileOutputStream(partFile)
        val resolvedTarget = resolveFileCollision(
            directory = targetDir,
            fileName = safeName,
        )

        return SinkSession(
            uri = Uri.fromFile(resolvedTarget),
            outputStream = fos,
            sanitizedFileName = resolvedTarget.name,
            displayPath = resolvedTarget.absolutePath,
            onFinalize = { verified ->
                if (verified) {
                    val moved = if (partFile.renameTo(resolvedTarget)) {
                        true
                    } else {
                        runCatching {
                            partFile.copyTo(
                                resolvedTarget,
                                overwrite = true,
                            )
                            partFile.delete()
                            true
                        }.getOrDefault(false)
                    }
                    if (moved) {
                        runCatching {
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(resolvedTarget.absolutePath),
                                arrayOf(mimeType),
                                null,
                            )
                        }
                    } else {
                        partFile.delete()
                    }
                } else if (partFile.exists()) {
                    partFile.delete()
                }
            },
        )
    }

    private fun resolveFileCollision(directory: File, fileName: String): File {
        var file = File(
            directory,
            fileName,
        )
        if (!file.exists()) return file
        val nameWithoutExt = fileName.substringBeforeLast('.')
        val ext = if (fileName.contains('.')) "." + fileName.substringAfterLast('.') else ""
        var counter = 1
        while (file.exists()) {
            file = File(
                directory,
                "$nameWithoutExt ($counter)$ext",
            )
            counter++
        }
        return file
    }

    companion object {
        const val SHARE_FOLDER_NAME = "MXPro Share"

        fun resolveMimeType(fileName: String, declaredMimeType: String = "*/*"): String {
            if (declaredMimeType.isNotBlank() && declaredMimeType != "*/*") {
                return declaredMimeType
            }
            val ext = fileName.substringAfterLast(
                '.',
                "",
            ).lowercase()
            return when (ext) {
                "mp4", "m4v" -> "video/mp4"

                "mkv" -> "video/x-matroska"

                "webm" -> "video/webm"

                "mov" -> "video/quicktime"

                "avi" -> "video/x-msvideo"

                "ts", "m2ts" -> "video/mp2t"

                "3gp" -> "video/3gpp"

                "mp3" -> "audio/mpeg"

                "m4a", "aac" -> "audio/mp4"

                "flac" -> "audio/flac"

                "ogg", "opus" -> "audio/ogg"

                "wav" -> "audio/wav"

                "apk" -> "application/vnd.android.package-archive"

                "srt" -> "application/x-subrip"

                "ass", "ssa" -> "text/plain"

                "vtt" -> "text/vtt"

                else -> MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(ext)
                    ?: "application/octet-stream"
            }
        }
    }
}
