package dev.anilbeesetti.nextplayer.feature.music

import android.net.Uri
import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.navigation.navigateToSettings
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
data object MusicRoute : NavKey

fun EntryProviderScope<NavKey>.musicNavGraph(
    backStack: NavBackStack<NavKey>,
    onShareAudio: (List<Uri>) -> Unit = {},
) {
    musicEntry(
        onSettingsClick = backStack::navigateToSettings,
        onShareAudio = onShareAudio,
    )
}

fun EntryProviderScope<NavKey>.musicEntry(
    onSettingsClick: () -> Unit,
    onShareAudio: (List<Uri>) -> Unit = {},
) {
    entry<MusicRoute> {
        val output = MusicViewModel.Output(
            openSettings = onSettingsClick,
            openShare = onShareAudio,
        )
        val viewModel = koinViewModel<MusicViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        MusicScreen(viewModel = viewModel)
    }
}
