package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.ComponentName
import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackManager
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackState
import dev.anilbeesetti.nextplayer.core.model.AudioRepeatMode
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.SleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

@Single(binds = [MusicPlaybackManager::class])
class PlayerMusicPlaybackManager(
    private val context: Context,
    @Named(DiQualifiers.APPLICATION_SCOPE) private val applicationScope: CoroutineScope,
) : MusicPlaybackManager {

    private val _state = MutableStateFlow(MusicPlaybackState())
    override val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    private val controllerMutex = Mutex()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionPollingJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var endOfTrackArmedUri: String? = null

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val currentSleepMode = _state.value.sleepTimerMode
            if (currentSleepMode == SleepTimerMode.END_OF_TRACK &&
                endOfTrackArmedUri != null &&
                (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                    )
            ) {
                triggerSleepTimerPause(seekToStart = true)
                return
            }
            mediaController?.let(::syncFromPlayer)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mediaController?.let(::syncFromPlayer)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED &&
                _state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK
            ) {
                triggerSleepTimerPause(seekToStart = false)
                return
            }
            mediaController?.let(::syncFromPlayer)
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            mediaController?.let(::syncFromPlayer)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = repeatMode.toAudioRepeatMode()) }
        }
    }

    override fun playTracks(tracks: List<AudioTrack>, startIndex: Int, shuffle: Boolean) {
        val uniqueTracks = tracks.distinctBy { it.uriString }
        if (uniqueTracks.isEmpty()) return
        val safeIndex = if (shuffle && uniqueTracks.size > 1 && startIndex == 0) {
            uniqueTracks.indices.random()
        } else {
            startIndex.coerceIn(uniqueTracks.indices)
        }
        val targetTrack = uniqueTracks[safeIndex]

        if (_state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
            endOfTrackArmedUri = targetTrack.uriString
        }

        _state.update {
            it.copy(
                currentTrack = targetTrack,
                queue = uniqueTracks,
                currentIndex = safeIndex,
                isPlaying = true,
                currentPositionMs = 0L,
                durationMs = targetTrack.duration,
                shuffleEnabled = shuffle,
            )
        }

        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            val mediaItems = uniqueTracks.map { it.toMediaItem() }
            controller.shuffleModeEnabled = shuffle
            controller.setMediaItems(
                mediaItems,
                safeIndex,
                0L,
            )
            controller.prepare()
            controller.play()
            syncFromPlayer(controller)
        }
    }

    override fun playTrack(track: AudioTrack) {
        playTracks(
            tracks = listOf(track),
            startIndex = 0,
        )
    }

    override fun playNext(tracks: List<AudioTrack>) {
        val incoming = tracks.distinctBy { it.uriString }
        if (incoming.isEmpty()) return
        val currentState = _state.value
        val activeTrack = currentState.currentTrack
        if (activeTrack == null || currentState.queue.isEmpty()) {
            playTracks(
                tracks = incoming,
                startIndex = 0,
            )
            return
        }

        val currentUri = activeTrack.uriString
        val incomingToInsert = incoming.filterNot { it.uriString == currentUri }
        if (incomingToInsert.isEmpty()) return

        val insertUris = incomingToInsert.map { it.uriString }.toSet()
        val remainingBeforeCurrent = mutableListOf<AudioTrack>()
        val remainingAfterCurrent = mutableListOf<AudioTrack>()
        currentState.queue.forEachIndexed { index, track ->
            if (track.uriString == currentUri || track.uriString !in insertUris) {
                if (index <= currentState.currentIndex) {
                    remainingBeforeCurrent += track
                } else {
                    remainingAfterCurrent += track
                }
            }
        }
        val newQueue = remainingBeforeCurrent + incomingToInsert + remainingAfterCurrent
        val newCurrentIndex = remainingBeforeCurrent.indexOfFirst { it.uriString == currentUri }
            .coerceAtLeast(0)

        _state.update {
            it.copy(
                queue = newQueue,
                currentIndex = newCurrentIndex,
            )
        }

        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            val existingCount = controller.mediaItemCount
            val currentPlayerIndex = controller.currentMediaItemIndex
            for (idx in existingCount - 1 downTo 0) {
                if (idx != currentPlayerIndex &&
                    controller.getMediaItemAt(idx).mediaId in insertUris
                ) {
                    controller.removeMediaItem(idx)
                }
            }
            val insertAt = (controller.currentMediaItemIndex + 1)
                .coerceIn(
                    0,
                    controller.mediaItemCount,
                )
            controller.addMediaItems(
                insertAt,
                incomingToInsert.map { it.toMediaItem() },
            )
            syncFromPlayer(controller)
        }
    }

    override fun addToQueue(tracks: List<AudioTrack>) {
        val incoming = tracks.distinctBy { it.uriString }
        if (incoming.isEmpty()) return
        val currentState = _state.value
        if (currentState.currentTrack == null || currentState.queue.isEmpty()) {
            playTracks(
                tracks = incoming,
                startIndex = 0,
            )
            return
        }

        val existingUris = currentState.queue.mapTo(mutableSetOf()) { it.uriString }
        val toAppend = incoming.filterNot { it.uriString in existingUris }
        if (toAppend.isEmpty()) return

        val newQueue = currentState.queue + toAppend
        _state.update { it.copy(queue = newQueue) }

        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            controller.addMediaItems(toAppend.map { it.toMediaItem() })
            syncFromPlayer(controller)
        }
    }

    override fun jumpToQueueIndex(index: Int) {
        val currentQueue = _state.value.queue
        if (index !in currentQueue.indices) return
        val target = currentQueue[index]
        if (_state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
            endOfTrackArmedUri = target.uriString
        }
        _state.update {
            it.copy(
                currentTrack = target,
                currentIndex = index,
                currentPositionMs = 0L,
                durationMs = target.duration,
                isPlaying = true,
            )
        }
        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            if (index in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(index)
                controller.play()
                syncFromPlayer(controller)
            }
        }
    }

    override fun removeFromQueue(index: Int) {
        val currentState = _state.value
        val currentQueue = currentState.queue
        if (index !in currentQueue.indices) return
        if (currentQueue.size <= 1) {
            stop()
            return
        }

        val mutableQueue = currentQueue.toMutableList()
        val removed = mutableQueue.removeAt(index)
        val wasCurrent = index == currentState.currentIndex
        val newIndex = when {
            wasCurrent -> index.coerceAtMost(mutableQueue.lastIndex)
            index < currentState.currentIndex -> currentState.currentIndex - 1
            else -> currentState.currentIndex
        }
        val newCurrent = mutableQueue.getOrNull(newIndex)
        if (wasCurrent && _state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
            endOfTrackArmedUri = newCurrent?.uriString
        }

        _state.update {
            it.copy(
                queue = mutableQueue,
                currentIndex = newIndex,
                currentTrack = newCurrent,
                durationMs = if (wasCurrent) newCurrent?.duration ?: 0L else it.durationMs,
                currentPositionMs = if (wasCurrent) 0L else it.currentPositionMs,
            )
        }

        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            if (index in 0 until controller.mediaItemCount) {
                controller.removeMediaItem(index)
            } else {
                val playerIdx = (0 until controller.mediaItemCount)
                    .firstOrNull { controller.getMediaItemAt(it).mediaId == removed.uriString }
                if (playerIdx != null) {
                    controller.removeMediaItem(playerIdx)
                }
            }
            syncFromPlayer(controller)
        }
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val currentState = _state.value
        val currentQueue = currentState.queue
        if (fromIndex !in currentQueue.indices ||
            toIndex !in currentQueue.indices ||
            fromIndex == toIndex
        ) {
            return
        }

        val currentUri = currentState.currentTrack?.uriString
        val mutableQueue = currentQueue.toMutableList()
        val moved = mutableQueue.removeAt(fromIndex)
        mutableQueue.add(
            index = toIndex,
            element = moved,
        )
        val newCurrentIndex = mutableQueue.indexOfFirst { it.uriString == currentUri }

        _state.update {
            it.copy(
                queue = mutableQueue,
                currentIndex = newCurrentIndex,
            )
        }

        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            if (fromIndex in 0 until controller.mediaItemCount &&
                toIndex in 0 until controller.mediaItemCount
            ) {
                controller.moveMediaItem(
                    fromIndex,
                    toIndex,
                )
            }
        }
    }

    override fun togglePlayPause() {
        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            controller.volume = 1f
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_ENDED) {
                    controller.seekTo(0L)
                }
                controller.play()
            }
            syncFromPlayer(controller)
        }
    }

    override fun toggleShuffle() {
        val nextShuffle = !_state.value.shuffleEnabled
        _state.update { it.copy(shuffleEnabled = nextShuffle) }
        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            controller.shuffleModeEnabled = nextShuffle
        }
    }

    override fun cycleRepeatMode() {
        val nextMode = when (_state.value.repeatMode) {
            AudioRepeatMode.OFF -> AudioRepeatMode.ALL
            AudioRepeatMode.ALL -> AudioRepeatMode.ONE
            AudioRepeatMode.ONE -> AudioRepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = nextMode) }
        applicationScope.launch(Dispatchers.Main) {
            val controller = getOrCreateController() ?: return@launch
            controller.repeatMode = nextMode.toPlayerRepeatMode()
        }
    }

    override fun setSleepTimer(mode: SleepTimerMode) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        endOfTrackArmedUri = null

        when (mode) {
            SleepTimerMode.OFF -> {
                _state.update {
                    it.copy(
                        sleepTimerMode = SleepTimerMode.OFF,
                        sleepTimerRemainingMs = 0L,
                    )
                }
                applicationScope.launch(Dispatchers.Main) {
                    mediaController?.volume = 1f
                }
            }

            SleepTimerMode.END_OF_TRACK -> {
                endOfTrackArmedUri = _state.value.currentTrack?.uriString
                _state.update {
                    it.copy(
                        sleepTimerMode = SleepTimerMode.END_OF_TRACK,
                        sleepTimerRemainingMs = 0L,
                    )
                }
            }

            SleepTimerMode.MINUTES_15,
            SleepTimerMode.MINUTES_30,
            SleepTimerMode.MINUTES_45,
            SleepTimerMode.MINUTES_60,
            -> {
                val totalMs = mode.durationMinutes() * 60_000L
                _state.update {
                    it.copy(
                        sleepTimerMode = mode,
                        sleepTimerRemainingMs = totalMs,
                    )
                }
                sleepTimerJob = applicationScope.launch(Dispatchers.Main) {
                    val deadlineMs = System.currentTimeMillis() + totalMs
                    while (isActive) {
                        val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        _state.update { it.copy(sleepTimerRemainingMs = remaining) }
                        if (remaining <= 0L) {
                            fadeOutAndPause()
                            break
                        }
                        if (remaining <= SLEEP_FADE_OUT_MS) {
                            val fraction = (remaining.toFloat() / SLEEP_FADE_OUT_MS.toFloat())
                                .coerceIn(
                                    0.05f,
                                    1f,
                                )
                            mediaController?.volume = fraction
                        }
                        delay(
                            minOf(
                                500L,
                                remaining,
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _state.update { it.copy(currentPositionMs = clamped) }
        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            controller.seekTo(clamped)
            syncFromPlayer(controller)
        }
    }

    override fun skipToNext() {
        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
                controller.play()
                syncFromPlayer(controller)
            }
        }
    }

    override fun skipToPrevious() {
        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            if (controller.currentPosition > 3_000L || !controller.hasPreviousMediaItem()) {
                controller.seekTo(0L)
            } else {
                controller.seekToPreviousMediaItem()
                controller.play()
            }
            syncFromPlayer(controller)
        }
    }

    override fun stop() {
        positionPollingJob?.cancel()
        positionPollingJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        endOfTrackArmedUri = null
        _state.update {
            it.copy(
                currentTrack = null,
                queue = emptyList(),
                currentIndex = -1,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = 0L,
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerRemainingMs = 0L,
            )
        }
        applicationScope.launch(Dispatchers.Main) {
            mediaController?.volume = 1f
            mediaController?.stopPlayerSession()
        }
    }

    override fun setPlayerActivityVisible(visible: Boolean) {
        _state.update { it.copy(isPlayerActivityVisible = visible) }
    }

    private suspend fun fadeOutAndPause() {
        val controller = mediaController
        if (controller != null && controller.isPlaying) {
            val steps = 8
            for (step in steps downTo 1) {
                controller.volume = (step.toFloat() / steps.toFloat()).coerceIn(
                    0.05f,
                    1f,
                )
                delay(150L)
            }
        }
        triggerSleepTimerPause(seekToStart = false)
    }

    private fun triggerSleepTimerPause(seekToStart: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        endOfTrackArmedUri = null
        _state.update {
            it.copy(
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerRemainingMs = 0L,
            )
        }
        applicationScope.launch(Dispatchers.Main) {
            val controller = mediaController ?: return@launch
            controller.pause()
            if (seekToStart) {
                controller.seekTo(0L)
            }
            controller.volume = 1f
            syncFromPlayer(controller)
        }
    }

    private suspend fun getOrCreateController(): MediaController? = controllerMutex.withLock {
        val existing = mediaController
        if (existing != null && existing.isConnected) return@withLock existing

        return@withLock runCatching {
            val token = SessionToken(
                context,
                ComponentName(
                    context,
                    PlayerService::class.java,
                ),
            )
            val future = MediaController.Builder(
                context,
                token,
            ).buildAsync()
            controllerFuture = future
            val controller = future.await()
            controller.addListener(playerListener)
            mediaController = controller
            controller
        }.getOrNull()
    }

    private fun syncFromPlayer(controller: MediaController) {
        val currentItem = controller.currentMediaItem
        val isMusic = currentItem?.mediaMetadata?.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC
        if (currentItem == null || !isMusic || controller.mediaItemCount == 0) {
            positionPollingJob?.cancel()
            positionPollingJob = null
            _state.update {
                it.copy(
                    currentTrack = null,
                    queue = emptyList(),
                    currentIndex = -1,
                    isPlaying = false,
                    currentPositionMs = 0L,
                    durationMs = 0L,
                )
            }
            return
        }

        val currentQueue = _state.value.queue
        val matchedIndex = currentQueue.indexOfFirst { it.uriString == currentItem.mediaId }
            .takeIf { it >= 0 }
            ?: controller.currentMediaItemIndex.takeIf { it in currentQueue.indices }
            ?: -1

        val track = currentQueue.getOrNull(matchedIndex) ?: currentItem.toFallbackAudioTrack(
            controller.duration.coerceAtLeast(0L),
        )

        val resolvedDuration = controller.duration.takeIf { it > 0L } ?: track.duration
        if (_state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
            endOfTrackArmedUri = track.uriString
        }
        _state.update {
            it.copy(
                currentTrack = track,
                currentIndex = matchedIndex,
                isPlaying = controller.isPlaying,
                currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = resolvedDuration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = controller.repeatMode.toAudioRepeatMode(),
            )
        }

        if (controller.isPlaying) {
            startPositionPolling()
        } else {
            positionPollingJob?.cancel()
            positionPollingJob = null
        }
    }

    private fun startPositionPolling() {
        if (positionPollingJob?.isActive == true) return
        positionPollingJob = applicationScope.launch(Dispatchers.Main) {
            while (isActive) {
                val controller = mediaController
                if (controller == null || !controller.isConnected || !controller.isPlaying) {
                    break
                }
                val currentItem = controller.currentMediaItem
                if (currentItem?.mediaMetadata?.mediaType != MediaMetadata.MEDIA_TYPE_MUSIC) {
                    break
                }
                val position = controller.currentPosition.coerceAtLeast(0L)
                val duration = controller.duration.takeIf { d -> d > 0L }
                    ?: _state.value.durationMs
                if (_state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK && duration > 0L) {
                    val remaining = duration - position
                    if (remaining in 1L..SLEEP_FADE_OUT_MS) {
                        controller.volume = (remaining.toFloat() / SLEEP_FADE_OUT_MS.toFloat())
                            .coerceIn(
                                0.05f,
                                1f,
                            )
                    } else if (remaining > SLEEP_FADE_OUT_MS && controller.volume != 1f) {
                        controller.volume = 1f
                    }
                }
                _state.update {
                    it.copy(
                        currentPositionMs = position,
                        durationMs = duration,
                    )
                }
                delay(500L)
            }
        }
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val artworkUri = albumArtUriString.takeIf { it.isNotBlank() }?.toUri()
        return MediaItem.Builder()
            .setMediaId(uriString)
            .setUri(uriString)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist.ifBlank { null })
                    .setAlbumTitle(album.ifBlank { null })
                    .setArtworkUri(artworkUri)
                    .setDurationMs(duration)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()
    }

    private fun MediaItem.toFallbackAudioTrack(fallbackDuration: Long): AudioTrack = AudioTrack(
        id = 0L,
        uriString = mediaId,
        path = localConfiguration?.uri?.path.orEmpty(),
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString().orEmpty(),
        albumId = 0L,
        albumArtUriString = mediaMetadata.artworkUri?.toString().orEmpty(),
        parentPath = "",
        folderName = "",
        displayName = mediaMetadata.title?.toString().orEmpty(),
        duration = mediaMetadata.durationMs ?: fallbackDuration,
        size = 0L,
        dateModified = 0L,
        dateAdded = 0L,
        mimeType = "audio/*",
    )

    companion object {
        private const val SLEEP_FADE_OUT_MS = 2_000L
    }
}

private fun Int.toAudioRepeatMode(): AudioRepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> AudioRepeatMode.ALL
    Player.REPEAT_MODE_ONE -> AudioRepeatMode.ONE
    else -> AudioRepeatMode.OFF
}

private fun AudioRepeatMode.toPlayerRepeatMode(): Int = when (this) {
    AudioRepeatMode.OFF -> Player.REPEAT_MODE_OFF
    AudioRepeatMode.ALL -> Player.REPEAT_MODE_ALL
    AudioRepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

private fun SleepTimerMode.durationMinutes(): Long = when (this) {
    SleepTimerMode.MINUTES_15 -> 15L
    SleepTimerMode.MINUTES_30 -> 30L
    SleepTimerMode.MINUTES_45 -> 45L
    SleepTimerMode.MINUTES_60 -> 60L
    SleepTimerMode.OFF, SleepTimerMode.END_OF_TRACK -> 0L
}
