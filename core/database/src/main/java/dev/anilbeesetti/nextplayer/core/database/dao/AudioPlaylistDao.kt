package dev.anilbeesetti.nextplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.anilbeesetti.nextplayer.core.database.entities.AudioFavoriteEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistItemEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistSummaryEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistWithItems
import kotlinx.coroutines.flow.Flow

@Dao
interface AudioPlaylistDao {

    @Query(
        """
        SELECT audio_playlist.id, audio_playlist.name, audio_playlist.created_at,
            COUNT(audio_playlist_item.uri) AS item_count
        FROM audio_playlist
        LEFT JOIN audio_playlist_item ON audio_playlist.id = audio_playlist_item.playlist_id
        GROUP BY audio_playlist.id
        ORDER BY audio_playlist.created_at DESC, audio_playlist.id DESC
        """,
    )
    fun observeSummaries(): Flow<List<AudioPlaylistSummaryEntity>>

    @Transaction
    @Query("SELECT * FROM audio_playlist WHERE id = :playlistId")
    fun observePlaylist(playlistId: Long): Flow<AudioPlaylistWithItems?>

    @Query("SELECT * FROM audio_playlist_item WHERE playlist_id = :playlistId ORDER BY position")
    suspend fun getItems(playlistId: Long): List<AudioPlaylistItemEntity>

    @Insert
    suspend fun insertPlaylist(playlist: AudioPlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(items: List<AudioPlaylistItemEntity>): List<Long>

    @Query("UPDATE audio_playlist SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("DELETE FROM audio_playlist WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("DELETE FROM audio_playlist_item WHERE playlist_id = :playlistId AND uri = :uri")
    suspend fun deleteItem(playlistId: Long, uri: String)

    @Query(
        "UPDATE audio_playlist_item SET position = position + :offset WHERE playlist_id = :playlistId",
    )
    suspend fun shiftPositions(playlistId: Long, offset: Int)

    @Update
    suspend fun updateItems(items: List<AudioPlaylistItemEntity>)

    @Transaction
    suspend fun createPlaylist(name: String, uris: List<String>): Long {
        val playlistId = insertPlaylist(playlist = AudioPlaylistEntity(name = name))
        if (uris.isNotEmpty()) {
            addItems(
                playlistId = playlistId,
                uris = uris,
            )
        }
        return playlistId
    }

    @Transaction
    suspend fun addItems(playlistId: Long, uris: List<String>): Int {
        val currentItems = getItems(playlistId = playlistId)
        val knownUris = currentItems.mapTo(destination = mutableSetOf()) { it.uri }
        var nextPosition = currentItems.size
        val newItems = uris.mapNotNull { uri ->
            if (knownUris.add(element = uri)) {
                AudioPlaylistItemEntity(
                    playlistId = playlistId,
                    uri = uri,
                    position = nextPosition++,
                )
            } else {
                null
            }
        }
        return insertItems(items = newItems).count { it != -1L }
    }

    @Transaction
    suspend fun removeItem(playlistId: Long, uri: String) {
        deleteItem(
            playlistId = playlistId,
            uri = uri,
        )
        normalizePositions(playlistId = playlistId)
    }

    private suspend fun normalizePositions(playlistId: Long) {
        val items = getItems(playlistId = playlistId)
        if (items.withIndex().all { (index, item) -> item.position == index }) return

        shiftPositions(
            playlistId = playlistId,
            offset = items.size + 1,
        )
        updateItems(items.mapIndexed { position, item -> item.copy(position = position) })
    }

    @Query("SELECT uri FROM audio_favorite ORDER BY added_at DESC")
    fun observeFavoriteUris(): Flow<List<String>>

    @Query("SELECT EXISTS(SELECT 1 FROM audio_favorite WHERE uri = :uri)")
    suspend fun isFavorite(uri: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFavorites(favorites: List<AudioFavoriteEntity>)

    @Query("DELETE FROM audio_favorite WHERE uri IN (:uris)")
    suspend fun deleteFavorites(uris: List<String>)

    @Transaction
    suspend fun toggleFavorite(uri: String): Boolean {
        val currentlyFavorite = isFavorite(uri = uri)
        if (currentlyFavorite) {
            deleteFavorites(uris = listOf(uri))
        } else {
            insertFavorites(favorites = listOf(AudioFavoriteEntity(uri = uri)))
        }
        return !currentlyFavorite
    }
}
