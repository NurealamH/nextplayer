package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.model.AudioPlaylist
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylistSummary
import kotlinx.coroutines.flow.Flow

interface AudioPlaylistRepository {
    fun observePlaylists(): Flow<List<AudioPlaylistSummary>>
    fun observePlaylist(playlistId: Long): Flow<AudioPlaylist?>
    fun observeFavoriteUris(): Flow<Set<String>>

    suspend fun createPlaylist(name: String, uris: List<String> = emptyList()): Long
    suspend fun renamePlaylist(playlistId: Long, name: String)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addTracksToPlaylist(playlistId: Long, uris: List<String>): Int
    suspend fun removeTrackFromPlaylist(playlistId: Long, uri: String)
    suspend fun toggleFavorite(uri: String): Boolean
    suspend fun setFavorites(uris: List<String>, favorite: Boolean)
}
