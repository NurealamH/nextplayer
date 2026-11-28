package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.database.dao.AudioPlaylistDao
import dev.anilbeesetti.nextplayer.core.database.entities.AudioFavoriteEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistItemEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistSummaryEntity
import dev.anilbeesetti.nextplayer.core.database.entities.AudioPlaylistWithItems
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioPlaylistRepositoryTest {

    private val dao = FakeAudioPlaylistDao()
    private val repository = LocalAudioPlaylistRepository(audioPlaylistDao = dao)

    @Test
    fun `createPlaylist trims name and deduplicates track uris`() = runTest {
        val id = repository.createPlaylist(
            name = "  Road Trip  ",
            uris = listOf(
                "content://audio/1",
                "content://audio/2",
                "content://audio/1",
            ),
        )

        val playlist = repository.observePlaylist(playlistId = id).first()
        assertEquals(
            "Road Trip",
            playlist?.name,
        )
        assertEquals(
            listOf(
                "content://audio/1",
                "content://audio/2",
            ),
            playlist?.trackUris,
        )

        val summaries = repository.observePlaylists().first()
        assertEquals(
            1,
            summaries.size,
        )
        assertEquals(
            2,
            summaries.first().trackCount,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `createPlaylist rejects blank names`() = runTest {
        repository.createPlaylist(name = "   ")
    }

    @Test
    fun `addTracksToPlaylist and removeTrackFromPlaylist preserve ordering`() = runTest {
        val id = repository.createPlaylist(
            name = "Workout",
            uris = listOf("content://audio/1"),
        )

        val added = repository.addTracksToPlaylist(
            playlistId = id,
            uris = listOf(
                "content://audio/1",
                "content://audio/2",
                "content://audio/3",
            ),
        )
        assertEquals(
            2,
            added,
        )

        repository.removeTrackFromPlaylist(
            playlistId = id,
            uri = "content://audio/2",
        )

        val playlist = repository.observePlaylist(playlistId = id).first()
        assertEquals(
            listOf(
                "content://audio/1",
                "content://audio/3",
            ),
            playlist?.trackUris,
        )
    }

    @Test
    fun `toggleFavorite and setFavorites update favorites set`() = runTest {
        assertTrue(repository.toggleFavorite(uri = "content://audio/1"))
        assertEquals(
            setOf("content://audio/1"),
            repository.observeFavoriteUris().first(),
        )

        assertFalse(repository.toggleFavorite(uri = "content://audio/1"))
        assertEquals(
            emptySet<String>(),
            repository.observeFavoriteUris().first(),
        )

        repository.setFavorites(
            uris = listOf(
                "content://audio/2",
                "content://audio/3",
            ),
            favorite = true,
        )
        assertEquals(
            setOf(
                "content://audio/2",
                "content://audio/3",
            ),
            repository.observeFavoriteUris().first(),
        )

        repository.setFavorites(
            uris = listOf("content://audio/2"),
            favorite = false,
        )
        assertEquals(
            setOf("content://audio/3"),
            repository.observeFavoriteUris().first(),
        )
    }

    private class FakeAudioPlaylistDao : AudioPlaylistDao {
        private var nextId = 1L
        private val playlists = MutableStateFlow<List<AudioPlaylistEntity>>(emptyList())
        private val items = MutableStateFlow<List<AudioPlaylistItemEntity>>(emptyList())
        private val favorites = MutableStateFlow<List<AudioFavoriteEntity>>(emptyList())

        override fun observeSummaries(): Flow<List<AudioPlaylistSummaryEntity>> =
            playlists.map { list ->
                list.map { playlist ->
                    AudioPlaylistSummaryEntity(
                        id = playlist.id,
                        name = playlist.name,
                        createdAt = playlist.createdAt,
                        itemCount = items.value.count { it.playlistId == playlist.id },
                    )
                }
            }

        override fun observePlaylist(playlistId: Long): Flow<AudioPlaylistWithItems?> =
            playlists.map { list ->
                val playlist = list.firstOrNull { it.id == playlistId } ?: return@map null
                AudioPlaylistWithItems(
                    playlist = playlist,
                    items = items.value.filter {
                        it.playlistId == playlistId
                    }.sortedBy { it.position },
                )
            }

        override suspend fun getItems(playlistId: Long): List<AudioPlaylistItemEntity> =
            items.value.filter { it.playlistId == playlistId }.sortedBy { it.position }

        override suspend fun insertPlaylist(playlist: AudioPlaylistEntity): Long {
            val id = nextId++
            playlists.value = playlists.value + playlist.copy(id = id)
            return id
        }

        override suspend fun insertItems(items: List<AudioPlaylistItemEntity>): List<Long> {
            val existing = this.items.value.toMutableList()
            return items.mapIndexed { idx, item ->
                if (existing.any { it.playlistId == item.playlistId && it.uri == item.uri }) {
                    -1L
                } else {
                    existing.add(item)
                    this.items.value = existing.toList()
                    (idx + 1).toLong()
                }
            }
        }

        override suspend fun renamePlaylist(playlistId: Long, name: String) {
            playlists.value = playlists.value.map {
                if (it.id == playlistId) it.copy(name = name) else it
            }
        }

        override suspend fun deletePlaylist(playlistId: Long) {
            playlists.value = playlists.value.filterNot { it.id == playlistId }
            items.value = items.value.filterNot { it.playlistId == playlistId }
        }

        override suspend fun deleteItem(playlistId: Long, uri: String) {
            items.value = items.value.filterNot { it.playlistId == playlistId && it.uri == uri }
        }

        override suspend fun shiftPositions(playlistId: Long, offset: Int) {
            items.value = items.value.map {
                if (it.playlistId == playlistId) it.copy(position = it.position + offset) else it
            }
        }

        override suspend fun updateItems(items: List<AudioPlaylistItemEntity>) {
            val byKey = items.associateBy { it.playlistId to it.uri }
            this.items.value = this.items.value.map { existing ->
                byKey[existing.playlistId to existing.uri] ?: existing
            }
        }

        override fun observeFavoriteUris(): Flow<List<String>> =
            favorites.map { list -> list.map { it.uri } }

        override suspend fun isFavorite(uri: String): Boolean =
            favorites.value.any { it.uri == uri }

        override suspend fun insertFavorites(favorites: List<AudioFavoriteEntity>) {
            val known = this.favorites.value.mapTo(mutableSetOf()) { it.uri }
            val additions = favorites.filter { known.add(it.uri) }
            if (additions.isNotEmpty()) {
                this.favorites.value = this.favorites.value + additions
            }
        }

        override suspend fun deleteFavorites(uris: List<String>) {
            val toRemove = uris.toSet()
            favorites.value = favorites.value.filterNot { it.uri in toRemove }
        }
    }
}
