package dev.anilbeesetti.nextplayer.core.domain

import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.data.repository.AudioRepository
import dev.anilbeesetti.nextplayer.core.model.AudioAlbum
import dev.anilbeesetti.nextplayer.core.model.AudioFolder
import dev.anilbeesetti.nextplayer.core.model.AudioLibrary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Factory
import org.koin.core.annotation.Named

@Factory
class GetAudioLibraryUseCase(
    private val audioRepository: AudioRepository,
    @Named(DiQualifiers.DEFAULT_DISPATCHER) private val defaultDispatcher: CoroutineDispatcher,
) {
    operator fun invoke(): Flow<AudioLibrary> = audioRepository.observeAudioTracks()
        .map { rawTracks ->
            val tracks = rawTracks.sortedBy { it.title.lowercase() }

            val albums = tracks
                .groupBy { track ->
                    val normalizedAlbum = track.album.ifBlank { "Unknown Album" }
                    track.albumId to normalizedAlbum
                }
                .map { (key, albumTracks) ->
                    val (albumId, albumName) = key
                    val firstTrack = albumTracks.first()
                    AudioAlbum(
                        albumId = albumId,
                        name = albumName,
                        artist = firstTrack.artist,
                        albumArtUriString = albumTracks.firstNotNullOfOrNull { track ->
                            track.albumArtUriString.takeIf { it.isNotBlank() }
                        }.orEmpty(),
                        trackCount = albumTracks.size,
                        totalDuration = albumTracks.sumOf { it.duration },
                        tracks = albumTracks,
                    )
                }
                .sortedBy { it.name.lowercase() }

            val folders = tracks
                .groupBy { it.parentPath }
                .map { (path, folderTracks) ->
                    AudioFolder(
                        name = folderTracks.first().folderName,
                        path = path,
                        trackCount = folderTracks.size,
                        totalDuration = folderTracks.sumOf { it.duration },
                        totalSize = folderTracks.sumOf { it.size },
                        dateModified = folderTracks.maxOfOrNull { it.dateModified } ?: 0L,
                        tracks = folderTracks,
                    )
                }
                .sortedBy { it.name.lowercase() }

            AudioLibrary(
                tracks = tracks,
                albums = albums,
                folders = folders,
            )
        }
        .flowOn(defaultDispatcher)
}
