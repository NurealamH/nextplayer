package dev.anilbeesetti.nextplayer.settings.screens.decoder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.DecoderPreference
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.SingleSelectablePreference
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

@Composable
fun DecoderPreferencesScreen(viewModel: DecoderPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    DecoderPreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun DecoderPreferencesScreenContent(
    state: DecoderPreferencesUiState,
    onAction: (DecoderPreferencesUiEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    val videoModes = listOf(
        DecoderPreference.HARDWARE,
        DecoderPreference.HW_PLUS,
        DecoderPreference.FFMPEG,
        DecoderPreference.AUTO,
    )
    val audioModes = listOf(
        DecoderPreference.AUTO,
        DecoderPreference.HARDWARE,
        DecoderPreference.FFMPEG,
    )

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.decoder),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(DecoderPreferencesUiEvent.NavigateUp) },
                        modifier = Modifier.tvFocusDown(target = listFocusRequester),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .tvListFocus(focusRequester = listFocusRequester)
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            ListSectionTitle(text = stringResource(id = R.string.video_decoder))
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                videoModes.forEachIndexed { index, mode ->
                    SingleSelectablePreference(
                        title = stringResource(id = mode.titleRes()),
                        description = stringResource(id = mode.descriptionRes()),
                        selected = state.preferences.videoDecoderMode == mode,
                        onClick = {
                            onAction(DecoderPreferencesUiEvent.UpdateVideoDecoderMode(mode))
                        },
                        isFirstItem = index == 0,
                        isLastItem = index == videoModes.lastIndex,
                    )
                }
            }

            ListSectionTitle(text = stringResource(id = R.string.audio_decoder))
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                audioModes.forEachIndexed { index, mode ->
                    SingleSelectablePreference(
                        title = stringResource(id = mode.titleRes()),
                        description = stringResource(id = mode.descriptionRes()),
                        selected = state.preferences.audioDecoderMode == mode,
                        onClick = {
                            onAction(DecoderPreferencesUiEvent.UpdateAudioDecoderMode(mode))
                        },
                        isFirstItem = index == 0,
                        isLastItem = index == audioModes.lastIndex,
                    )
                }
            }
        }
    }
}

private fun DecoderPreference.titleRes(): Int = when (this) {
    DecoderPreference.HARDWARE -> R.string.decoder_hardware_title
    DecoderPreference.HW_PLUS -> R.string.decoder_hardware_plus_title
    DecoderPreference.FFMPEG -> R.string.decoder_app_software_title
    DecoderPreference.AUTO -> R.string.decoder_auto_title
}

private fun DecoderPreference.descriptionRes(): Int = when (this) {
    DecoderPreference.HARDWARE -> R.string.decoder_system_description
    DecoderPreference.HW_PLUS -> R.string.decoder_hardware_plus_description
    DecoderPreference.FFMPEG -> R.string.decoder_app_software_description
    DecoderPreference.AUTO -> R.string.decoder_auto_description
}

@PreviewLightDark
@Composable
private fun DecoderPreferencesScreenPreview() {
    NextPlayerTheme {
        DecoderPreferencesScreenContent(
            state = DecoderPreferencesUiState(),
            onAction = {},
        )
    }
}
