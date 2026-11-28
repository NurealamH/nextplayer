package dev.anilbeesetti.nextplayer.core.media.services

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.common.extensions.AUDIO_COLLECTION_URI
import dev.anilbeesetti.nextplayer.core.common.extensions.prettyName
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

@Single
class MediaStoreAudioService(
    private val context: Context,
    @Named(DiQualifiers.APPLICATION_SCOPE) private val applicationScope: CoroutineScope,
) : AudioService {

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 250L
        private val ALBUM_ART_BASE_URI: Uri = "content://media/external/audio/albumart".toUri()

        private val AUDIO_PROJECTION = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
        )
    }

    @OptIn(FlowPreview::class)
    private val audioChanges: Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(element = Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            AUDIO_COLLECTION_URI,
            true,
            observer,
        )
        trySend(element = Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }
        .debounce(OBSERVER_DEBOUNCE_MS.milliseconds)
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            replay = 1,
        )

    override fun observeAudioTracks(): Flow<List<MediaAudio>> = audioChanges
        .map {
            try {
                queryAudioTracks()
            } catch (_: SecurityException) {
                emptyList()
            } catch (e: IllegalArgumentException) {
                if (e.message?.startsWith(prefix = "Volume ") == true &&
                    e.message?.endsWith(suffix = " not found") == true
                ) {
                    emptyList()
                } else {
                    throw e
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .distinctUntilChanged()

    override suspend fun fetchAudioTracks(): List<MediaAudio> = withContext(Dispatchers.IO) {
        try {
            queryAudioTracks()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    override suspend fun findAudioTrack(uri: Uri): MediaAudio? = withContext(Dispatchers.IO) {
        return@withContext try {
            context.contentResolver.query(
                uri,
                AUDIO_PROJECTION,
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                cursor.toMediaAudio()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryAudioTracks(): List<MediaAudio> {
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"
        val tracks = mutableListOf<MediaAudio>()
        val cursor = context.contentResolver.query(
            AUDIO_COLLECTION_URI,
            AUDIO_PROJECTION,
            selection,
            null,
            sortOrder,
        ) ?: return emptyList()

        cursor.use {
            while (it.moveToNext()) {
                val track = it.toMediaAudio() ?: continue
                tracks.add(track)
            }
        }
        return tracks
    }

    private fun Cursor.toMediaAudio(): MediaAudio? {
        val idIndex = getColumnIndex(MediaStore.Audio.Media._ID).takeIf { it >= 0 } ?: return null
        val dataIndex =
            getColumnIndex(MediaStore.Audio.Media.DATA).takeIf { it >= 0 } ?: return null
        val titleIndex = getColumnIndex(MediaStore.Audio.Media.TITLE).takeIf { it >= 0 }
        val artistIndex = getColumnIndex(MediaStore.Audio.Media.ARTIST).takeIf { it >= 0 }
        val albumIndex = getColumnIndex(MediaStore.Audio.Media.ALBUM).takeIf { it >= 0 }
        val albumIdIndex = getColumnIndex(MediaStore.Audio.Media.ALBUM_ID).takeIf { it >= 0 }
        val displayNameIndex = getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME).takeIf {
            it >= 0
        }
        val durationIndex = getColumnIndex(MediaStore.Audio.Media.DURATION).takeIf { it >= 0 }
        val sizeIndex = getColumnIndex(MediaStore.Audio.Media.SIZE).takeIf { it >= 0 }
        val dateModifiedIndex = getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED).takeIf {
            it >=
                0
        }
        val dateAddedIndex = getColumnIndex(MediaStore.Audio.Media.DATE_ADDED).takeIf { it >= 0 }
        val mimeTypeIndex = getColumnIndex(MediaStore.Audio.Media.MIME_TYPE).takeIf { it >= 0 }

        val path = getString(dataIndex) ?: return null
        val file = File(path)
        if (!file.exists()) return null

        val id = getLong(idIndex)
        val albumId = albumIdIndex?.let { getLong(it) } ?: 0L
        val displayName = displayNameIndex?.let { getString(it) } ?: file.name
        val rawTitle = titleIndex?.let { getString(it) }?.takeIf { it.isNotBlank() }
        val title = rawTitle ?: file.nameWithoutExtension.ifBlank { displayName }
        val rawArtist = artistIndex?.let { getString(it) }?.takeIf {
            it.isNotBlank() && !it.equals(
                "<unknown>",
                ignoreCase = true,
            )
        } ?: ""
        val rawAlbum = albumIndex?.let { getString(it) }?.takeIf {
            it.isNotBlank() && !it.equals(
                "<unknown>",
                ignoreCase = true,
            )
        } ?: ""
        val parentFile = file.parentFile
        val folderName = parentFile?.prettyName ?: "/"
        // MediaStore falls back to the parent directory name (e.g., "Download") for ALBUM
        // when an MP3 lacks ID3 tags. Clear it when artist is also blank so the UI
        // displays "Unknown artist" cleanly instead of the folder name.
        val album = if (rawArtist.isEmpty() && rawAlbum.equals(
                folderName,
                ignoreCase = true,
            )
        ) {
            ""
        } else {
            rawAlbum
        }

        return MediaAudio(
            id = id,
            uri = ContentUris.withAppendedId(
                AUDIO_COLLECTION_URI,
                id,
            ),
            path = path,
            title = title,
            artist = rawArtist,
            album = album,
            albumId = albumId,
            albumArtUri = albumId.takeIf { it > 0L }?.let {
                ContentUris.withAppendedId(
                    ALBUM_ART_BASE_URI,
                    it,
                )
            },
            parentPath = parentFile?.path ?: "/",
            folderName = folderName,
            displayName = displayName,
            duration = durationIndex?.let { getLong(it) }?.coerceAtLeast(0L) ?: 0L,
            size = sizeIndex?.let { getLong(it) }?.coerceAtLeast(0L) ?: 0L,
            dateModified = dateModifiedIndex?.let { getLong(it) } ?: 0L,
            dateAdded = dateAddedIndex?.let { getLong(it) } ?: 0L,
            mimeType = mimeTypeIndex?.let { getString(it) } ?: "audio/*",
        )
    }
}
