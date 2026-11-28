package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.model.AudioRepeatMode
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.SleepTimerMode
import kotlinx.coroutines.flow.StateFlow

data class MusicPlaybackState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerRemainingMs: Long = 0L,
    val isPlayerActivityVisible: Boolean = false,
) {
    val shouldShowMiniPlayer: Boolean
        get() = currentTrack != null && !isPlayerActivityVisible

    val hasNextTrack: Boolean
        get() = queue.isNotEmpty() && (
            currentIndex in 0 until queue.lastIndex ||
                repeatMode == AudioRepeatMode.ALL ||
                shuffleEnabled
            )
}

interface MusicPlaybackManager {
    val state: StateFlow<MusicPlaybackState>

    fun playTracks(tracks: List<AudioTrack>, startIndex: Int = 0, shuffle: Boolean = false)

    fun playTrack(track: AudioTrack)
    fun playNext(tracks: List<AudioTrack>)
    fun addToQueue(tracks: List<AudioTrack>)
    fun jumpToQueueIndex(index: Int)
    fun removeFromQueue(index: Int)
    fun moveQueueItem(fromIndex: Int, toIndex: Int)
    fun togglePlayPause()
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun setSleepTimer(mode: SleepTimerMode)
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
    fun stop()
    fun setPlayerActivityVisible(visible: Boolean)
}
