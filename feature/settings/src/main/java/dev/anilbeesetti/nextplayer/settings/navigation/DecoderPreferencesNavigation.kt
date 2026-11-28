package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.decoder.DecoderPreferencesScreen
import dev.anilbeesetti.nextplayer.settings.screens.decoder.DecoderPreferencesViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
object DecoderPreferencesRoute : NavKey

fun NavBackStack<NavKey>.navigateToDecoderPreferences() {
    add(element = DecoderPreferencesRoute)
}

fun EntryProviderScope<NavKey>.decoderPreferencesEntry(onNavigateUp: () -> Unit) {
    entry<DecoderPreferencesRoute> {
        val output = DecoderPreferencesViewModel.Output(
            navigateUp = onNavigateUp,
        )
        val viewModel = koinViewModel<DecoderPreferencesViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        DecoderPreferencesScreen(viewModel = viewModel)
    }
}
