package dev.anilbeesetti.nextplayer

import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.AudioPlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackManager
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackState
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.SleepTimerMode
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val musicPlaybackManager: MusicPlaybackManager,
    private val audioPlaylistRepository: AudioPlaylistRepository,
) : MviViewModel<MainActivityUiState, Nothing>() {

    private val stateInternal =
        MutableStateFlow<MainActivityUiState>(value = MainActivityUiState.Loading)
    override val state: StateFlow<MainActivityUiState> = stateInternal.asStateFlow()

    val musicPlaybackState: StateFlow<MusicPlaybackState> = musicPlaybackManager.state

    val favoriteAudioUris: StateFlow<Set<String>> = audioPlaylistRepository.observeFavoriteUris()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet(),
        )

    init {
        viewModelScope.launch {
            var appliedLaunchDefault = false
            preferencesRepository.applicationPreferences.collect { preferences ->
                if (!appliedLaunchDefault) {
                    appliedLaunchDefault = true
                    if (preferences.makeVideosDefaultOnLaunch &&
                        preferences.mediaViewMode != MediaViewMode.VIDEOS
                    ) {
                        preferencesRepository.updateApplicationPreferences {
                            it.copy(mediaViewMode = MediaViewMode.VIDEOS)
                        }
                    }
                }
                stateInternal.update { MainActivityUiState.Success(preferences = preferences) }
            }
        }
    }

    fun toggleMusicPlayPause() = musicPlaybackManager.togglePlayPause()

    fun skipToNextMusic() = musicPlaybackManager.skipToNext()

    fun skipToPreviousMusic() = musicPlaybackManager.skipToPrevious()

    fun seekMusicTo(positionMs: Long) = musicPlaybackManager.seekTo(positionMs)

    fun toggleMusicShuffle() = musicPlaybackManager.toggleShuffle()

    fun cycleMusicRepeatMode() = musicPlaybackManager.cycleRepeatMode()

    fun setMusicSleepTimer(mode: SleepTimerMode) = musicPlaybackManager.setSleepTimer(mode)

    fun jumpToMusicQueueIndex(index: Int) = musicPlaybackManager.jumpToQueueIndex(index)

    fun removeFromMusicQueue(index: Int) = musicPlaybackManager.removeFromQueue(index)

    fun moveMusicQueueItem(fromIndex: Int, toIndex: Int) = musicPlaybackManager.moveQueueItem(
        fromIndex = fromIndex,
        toIndex = toIndex,
    )

    fun toggleMusicFavorite(uri: String) {
        viewModelScope.launch {
            audioPlaylistRepository.toggleFavorite(uri = uri)
        }
    }

    fun stopMusic() = musicPlaybackManager.stop()

    // Application preferences are observed only; this view model has no input actions.
    override fun onAction(action: Nothing) = Unit
}

sealed interface MainActivityUiState {
    object Loading : MainActivityUiState
    data class Success(val preferences: ApplicationPreferences) : MainActivityUiState
}
