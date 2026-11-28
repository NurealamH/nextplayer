package dev.anilbeesetti.nextplayer.feature.share.navigation

import android.net.Uri
import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.feature.share.MxShareScreen
import dev.anilbeesetti.nextplayer.feature.share.MxShareViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
data class MxShareRoute(
    val initialUriStrings: List<String> = emptyList(),
    val initialMimeType: String = "*/*",
) : NavKey

fun NavBackStack<NavKey>.navigateToMxShare(
    uris: List<Uri> = emptyList(),
    mimeType: String = "*/*",
) {
    add(
        element = MxShareRoute(
            initialUriStrings = uris.map { it.toString() },
            initialMimeType = mimeType,
        ),
    )
}

fun EntryProviderScope<NavKey>.mxShareNavGraph(onNavigateUp: () -> Unit) {
    entry<MxShareRoute> { key ->
        val output = MxShareViewModel.Output(navigateUp = onNavigateUp)
        val viewModel = koinViewModel<MxShareViewModel>(
            parameters = {
                parametersOf(
                    MxShareViewModel.Input(
                        initialUriStrings = key.initialUriStrings,
                        initialMimeType = key.initialMimeType,
                    ),
                    output,
                )
            },
        )
        SideEffect { viewModel.output = output }
        MxShareScreen(viewModel = viewModel)
    }
}
