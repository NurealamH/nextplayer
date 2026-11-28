package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.database.dao.AudioPlaylistDao
import dev.anilbeesetti.nextplayer.core.database.entities.AudioFavoriteEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistSummaryEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistWithItems
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylist
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylistSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single

@Single
class LocalAudioPlaylistRepository(private val audioPlaylistDao: AudioPlaylistDao) :
    AudioPlaylistRepository {

    override fun observePlaylists(): Flow<List<AudioPlaylistSummary>> =
        audioPlaylistDao.observeSummaries().map { summaries ->
            summaries.map(AudioPlaylistSummaryEntity::toModel)
        }

    override fun observePlaylist(playlistId: Long): Flow<AudioPlaylist?> =
        audioPlaylistDao.observePlaylist(playlistId = playlistId).map { it?.toModel() }

    override fun observeFavoriteUris(): Flow<Set<String>> =
        audioPlaylistDao.observeFavoriteUris().map { it.toSet() }

    override suspend fun createPlaylist(name: String, uris: List<String>): Long =
        audioPlaylistDao.createPlaylist(
            name = name.trim().also {
                require(it.isNotEmpty()) { "Playlist name cannot be blank" }
            },
            uris = uris.distinct(),
        )

    override suspend fun renamePlaylist(playlistId: Long, name: String) {
        audioPlaylistDao.renamePlaylist(
            playlistId = playlistId,
            name = name.trim().also {
                require(it.isNotEmpty()) { "Playlist name cannot be blank" }
            },
        )
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        audioPlaylistDao.deletePlaylist(playlistId = playlistId)
    }

    override suspend fun addTracksToPlaylist(playlistId: Long, uris: List<String>): Int =
        audioPlaylistDao.addItems(
            playlistId = playlistId,
            uris = uris.distinct(),
        )

    override suspend fun removeTrackFromPlaylist(playlistId: Long, uri: String) {
        audioPlaylistDao.removeItem(
            playlistId = playlistId,
            uri = uri,
        )
    }

    override suspend fun toggleFavorite(uri: String): Boolean =
        audioPlaylistDao.toggleFavorite(uri = uri)

    override suspend fun setFavorites(uris: List<String>, favorite: Boolean) {
        val cleanUris = uris.distinct()
        if (cleanUris.isEmpty()) return
        if (favorite) {
            audioPlaylistDao.insertFavorites(
                favorites = cleanUris.map { AudioFavoriteEntity(uri = it) },
            )
        } else {
            audioPlaylistDao.deleteFavorites(uris = cleanUris)
        }
    }
}

private fun AudioPlaylistSummaryEntity.toModel() = AudioPlaylistSummary(
    id = id,
    name = name,
    trackCount = itemCount,
    createdAt = createdAt,
)

private fun AudioPlaylistWithItems.toModel() = AudioPlaylist(
    id = playlist.id,
    name = playlist.name,
    trackUris = items.sortedBy { it.position }.map { it.uri },
    createdAt = playlist.createdAt,
)
