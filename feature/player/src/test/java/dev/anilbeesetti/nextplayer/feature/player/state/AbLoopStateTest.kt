package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class AbLoopStateTest {

    @Test
    fun cycleTapSetsAThenBAndSeeksBackToA() {
        val player = mock(Player::class.java)
        `when`(player.duration).thenReturn(60_000L)
        `when`(player.currentPosition).thenReturn(
            10_000L,
            25_000L,
        )

        val state = AbLoopState(player = player)

        state.onCycleTap()
        assertEquals(
            10_000L,
            state.pointA,
        )
        assertNull(state.pointB)
        assertFalse(state.isActive)
        verify(
            player,
            never(),
        ).seekTo(10_000L)

        state.onCycleTap()
        assertEquals(
            10_000L,
            state.pointA,
        )
        assertEquals(
            25_000L,
            state.pointB,
        )
        assertTrue(state.isActive)
        verify(player).seekTo(10_000L)

        state.onCycleTap()
        assertNull(state.pointA)
        assertNull(state.pointB)
        assertFalse(state.isActive)
    }

    @Test
    fun cycleTapSwapsPointsWhenSecondTapIsBeforeFirst() {
        val player = mock(Player::class.java)
        `when`(player.duration).thenReturn(60_000L)
        `when`(player.currentPosition).thenReturn(
            30_000L,
            12_000L,
        )

        val state = AbLoopState(player = player)

        state.onCycleTap()
        state.onCycleTap()

        assertEquals(
            12_000L,
            state.pointA,
        )
        assertEquals(
            30_000L,
            state.pointB,
        )
        assertTrue(state.isActive)
        verify(player).seekTo(12_000L)
    }

    @Test
    fun cycleTapClearsWhenSpanIsTooShort() {
        val player = mock(Player::class.java)
        `when`(player.duration).thenReturn(60_000L)
        `when`(player.currentPosition).thenReturn(
            10_000L,
            10_200L,
        )

        val state = AbLoopState(player = player)

        state.onCycleTap()
        state.onCycleTap()

        assertNull(state.pointA)
        assertNull(state.pointB)
        assertFalse(state.isActive)
    }

    @Test
    fun onPositionTickLoopsBackToPointAAtOrPastPointB() {
        val player = mock(Player::class.java)
        `when`(player.duration).thenReturn(60_000L)
        `when`(player.currentPosition).thenReturn(
            5_000L,
            15_000L,
        )

        val state = AbLoopState(player = player)
        state.onCycleTap()
        state.onCycleTap()

        state.onPositionTick(positionMs = 14_999L)
        verify(
            player,
            never(),
        ).seekTo(5_001L)

        state.onPositionTick(positionMs = 15_000L)
        verify(
            player,
            org.mockito.Mockito.times(2),
        ).seekTo(5_000L)
    }

    @Test
    fun clearResetsBothMarkers() {
        val player = mock(Player::class.java)
        `when`(player.duration).thenReturn(60_000L)
        `when`(player.currentPosition).thenReturn(
            4_000L,
            20_000L,
        )

        val state = AbLoopState(player = player)
        state.onCycleTap()
        state.onCycleTap()
        assertTrue(state.isActive)

        state.clear()
        assertNull(state.pointA)
        assertNull(state.pointB)
        assertFalse(state.isActive)
    }
}
