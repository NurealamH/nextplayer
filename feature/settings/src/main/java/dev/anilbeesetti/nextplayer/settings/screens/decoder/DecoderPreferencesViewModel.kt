package dev.anilbeesetti.nextplayer.settings.screens.decoder

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.DecoderPreference
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class DecoderPreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<DecoderPreferencesUiState, DecoderPreferencesUiEvent>() {

    data class Output(val navigateUp: () -> Unit)

    private val stateInternal = MutableStateFlow(
        value = DecoderPreferencesUiState(
            preferences = preferencesRepository.applicationPreferences.value,
        ),
    )
    override val state: StateFlow<DecoderPreferencesUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                stateInternal.update { currentState ->
                    currentState.copy(preferences = preferences)
                }
            }
        }
    }

    override fun onAction(action: DecoderPreferencesUiEvent) {
        when (action) {
            is DecoderPreferencesUiEvent.NavigateUp -> output.navigateUp()

            is DecoderPreferencesUiEvent.UpdateVideoDecoderMode -> updateVideoDecoderMode(
                action.mode,
            )

            is DecoderPreferencesUiEvent.UpdateAudioDecoderMode -> updateAudioDecoderMode(
                action.mode,
            )
        }
    }

    private fun updateVideoDecoderMode(mode: DecoderPreference) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(videoDecoderMode = mode)
            }
        }
    }

    private fun updateAudioDecoderMode(mode: DecoderPreference) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences {
                it.copy(audioDecoderMode = mode)
            }
        }
    }
}

@Stable
data class DecoderPreferencesUiState(
    val preferences: ApplicationPreferences = ApplicationPreferences(),
)

sealed interface DecoderPreferencesUiEvent {
    data object NavigateUp : DecoderPreferencesUiEvent
    data class UpdateVideoDecoderMode(val mode: DecoderPreference) : DecoderPreferencesUiEvent
    data class UpdateAudioDecoderMode(val mode: DecoderPreference) : DecoderPreferencesUiEvent
}
