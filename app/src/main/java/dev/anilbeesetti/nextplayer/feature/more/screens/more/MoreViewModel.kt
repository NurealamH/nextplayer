package dev.anilbeesetti.nextplayer.feature.more.screens.more

import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class MoreViewModel(
    mediaRepository: MediaRepository,
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<MoreUiState, MoreAction>() {

    private val stateInternal = MutableStateFlow(
        value = MoreUiState(
            preferences = preferencesRepository.applicationPreferences.value,
            playerPreferences = preferencesRepository.playerPreferences.value,
        ),
    )
    override val state: StateFlow<MoreUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            mediaRepository.observePlaybackHistory()
                .catch { error ->
                    stateInternal.update { it.copy(history = DataState.Error(value = error)) }
                }
                .collect { history ->
                    stateInternal.update { it.copy(history = DataState.Success(value = history)) }
                }
        }
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                stateInternal.update { it.copy(preferences = preferences) }
            }
        }
        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { playerPreferences ->
                stateInternal.update { it.copy(playerPreferences = playerPreferences) }
            }
        }
    }

    override fun onAction(action: MoreAction) {
        when (action) {
            is MoreAction.OpenHistory -> output.openHistory()

            is MoreAction.PlayVideo -> output.playVideo(action.uri)

            is MoreAction.OpenSettings -> output.openSettings()

            is MoreAction.OpenTrash -> output.openTrash()

            is MoreAction.OpenVault -> output.openVault()

            is MoreAction.OpenPlaylists -> output.openPlaylists()

            is MoreAction.OpenNetwork -> output.openNetwork()

            is MoreAction.OpenDownloads -> output.openDownloads()

            is MoreAction.OpenMxShare -> output.openMxShare()

            is MoreAction.ToggleMakeVideosDefault -> viewModelScope.launch {
                preferencesRepository.updateApplicationPreferences {
                    it.copy(
                        makeVideosDefaultOnLaunch = action.enabled,
                        mediaViewMode = if (action.enabled) {
                            MediaViewMode.VIDEOS
                        } else {
                            MediaViewMode.FOLDERS
                        },
                    )
                }
            }

            is MoreAction.ToggleCustomPopupPlay -> viewModelScope.launch {
                preferencesRepository.updatePlayerPreferences {
                    it.copy(autoPip = action.enabled)
                }
            }
        }
    }

    data class Output(
        val openHistory: () -> Unit,
        val playVideo: (String) -> Unit,
        val openSettings: () -> Unit,
        val openTrash: () -> Unit,
        val openVault: () -> Unit,
        val openPlaylists: () -> Unit,
        val openNetwork: () -> Unit,
        val openDownloads: () -> Unit,
        val openMxShare: () -> Unit = {},
    )
}

data class MoreUiState(
    val history: DataState<List<Video>> = DataState.Loading,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    val playerPreferences: PlayerPreferences = PlayerPreferences(),
)

sealed interface MoreAction {
    data object OpenHistory : MoreAction
    data class PlayVideo(val uri: String) : MoreAction
    data object OpenSettings : MoreAction
    data object OpenTrash : MoreAction
    data object OpenVault : MoreAction
    data object OpenPlaylists : MoreAction
    data object OpenNetwork : MoreAction
    data object OpenDownloads : MoreAction
    data object OpenMxShare : MoreAction
    data class ToggleMakeVideosDefault(val enabled: Boolean) : MoreAction
    data class ToggleCustomPopupPlay(val enabled: Boolean) : MoreAction
}
