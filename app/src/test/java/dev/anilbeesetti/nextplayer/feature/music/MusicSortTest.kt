package dev.anilbeesetti.nextplayer.feature.music

import dev.anilbeesetti.nextplayer.core.model.AudioSort
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicSortTest {

    private val tracks = listOf(
        AudioTrack.sample.copy(
            id = 1L,
            uriString = "content://audio/1",
            title = "Zebra",
            artist = "Charlie",
            duration = 120_000L,
            dateAdded = 100L,
        ),
        AudioTrack.sample.copy(
            id = 2L,
            uriString = "content://audio/2",
            title = "Alpha",
            artist = "Bob",
            duration = 300_000L,
            dateAdded = 300L,
        ),
        AudioTrack.sample.copy(
            id = 3L,
            uriString = "content://audio/3",
            title = "Middle",
            artist = "Alice",
            duration = 200_000L,
            dateAdded = 200L,
        ),
    )

    @Test
    fun `sort by title orders alphabetically`() {
        val sorted = sortAudioTracks(
            tracks,
            AudioSort.TITLE,
        )
        assertEquals(
            listOf(
                "Alpha",
                "Middle",
                "Zebra",
            ),
            sorted.map { it.title },
        )
    }

    @Test
    fun `sort by recently added orders newest first`() {
        val sorted = sortAudioTracks(
            tracks,
            AudioSort.RECENTLY_ADDED,
        )
        assertEquals(
            listOf(
                "Alpha",
                "Middle",
                "Zebra",
            ),
            sorted.map { it.title },
        )
    }

    @Test
    fun `sort by duration orders longest first`() {
        val sorted = sortAudioTracks(
            tracks,
            AudioSort.DURATION,
        )
        assertEquals(
            listOf(
                300_000L,
                200_000L,
                120_000L,
            ),
            sorted.map { it.duration },
        )
    }

    @Test
    fun `sort by artist orders alphabetically by artist then title`() {
        val sorted = sortAudioTracks(
            tracks,
            AudioSort.ARTIST,
        )
        assertEquals(
            listOf(
                "Alice",
                "Bob",
                "Charlie",
            ),
            sorted.map { it.artist },
        )
    }
}
