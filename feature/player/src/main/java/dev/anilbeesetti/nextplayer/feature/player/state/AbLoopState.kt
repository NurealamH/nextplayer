package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.listen
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Composable
fun rememberAbLoopState(
    player: Player,
    progressState: ProgressStateWithTickInterval,
): AbLoopState {
    val abLoopState = remember(player) { AbLoopState(player = player) }

    LaunchedEffect(player) {
        player.listen { events ->
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                abLoopState.clear()
            }
        }
    }

    LaunchedEffect(
        abLoopState.pointA,
        abLoopState.pointB,
        progressState.currentPositionMs,
    ) {
        abLoopState.onPositionTick(progressState.currentPositionMs)
    }

    LaunchedEffect(abLoopState.isActive) {
        if (!abLoopState.isActive) return@LaunchedEffect
        while (abLoopState.isActive) {
            if (player.isPlaying) {
                abLoopState.onPositionTick(player.currentPosition)
            }
            delay(100.milliseconds)
        }
    }

    return abLoopState
}

@Stable
class AbLoopState(private val player: Player) {
    var pointA: Long? by mutableStateOf(value = null)
        private set

    var pointB: Long? by mutableStateOf(value = null)
        private set

    val isActive: Boolean
        get() = pointA != null && pointB != null

    fun onCycleTap() {
        val duration = player.duration.takeIf { it > 0L } ?: return
        val position = player.currentPosition.coerceIn(
            minimumValue = 0L,
            maximumValue = duration,
        )
        when {
            pointA == null -> {
                pointA = position
                pointB = null
            }

            pointB == null -> {
                val start = pointA!!
                when {
                    position > start + MIN_LOOP_DURATION_MS -> {
                        pointB = position
                        player.seekTo(start)
                    }

                    position < start - MIN_LOOP_DURATION_MS -> {
                        pointA = position
                        pointB = start
                        player.seekTo(position)
                    }

                    else -> clear()
                }
            }

            else -> clear()
        }
    }

    fun clear() {
        pointA = null
        pointB = null
    }

    fun onPositionTick(positionMs: Long) {
        val a = pointA ?: return
        val b = pointB ?: return
        if (positionMs >= b) {
            player.seekTo(a)
        }
    }

    companion object {
        private const val MIN_LOOP_DURATION_MS = 500L
    }
}
