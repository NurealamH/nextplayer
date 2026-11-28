package dev.anilbeesetti.nextplayer.feature.music

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.audioStoragePermission
import dev.anilbeesetti.nextplayer.core.data.repository.AudioPlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.AudioRepository
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackManager
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackState
import dev.anilbeesetti.nextplayer.core.data.repository.VaultRepository
import dev.anilbeesetti.nextplayer.core.domain.GetAudioLibraryUseCase
import dev.anilbeesetti.nextplayer.core.media.services.MediaOperationsService
import dev.anilbeesetti.nextplayer.core.model.AudioAlbum
import dev.anilbeesetti.nextplayer.core.model.AudioFolder
import dev.anilbeesetti.nextplayer.core.model.AudioLibrary
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylist
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.AudioSort
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.AudioTrackDetails
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

enum class MusicTab {
    TRACKS,
    ALBUMS,
    FOLDERS,
    PLAYLISTS,
    FAVORITES,
}

data class MusicUiState(
    val libraryState: DataState<AudioLibrary> = DataState.Loading,
    val selectedTab: MusicTab = MusicTab.TRACKS,
    val sortBy: AudioSort = AudioSort.TITLE,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val selectedAlbum: AudioAlbum? = null,
    val selectedFolder: AudioFolder? = null,
    val selectedPlaylistId: Long? = null,
    val selectedPlaylist: AudioPlaylist? = null,
    val playlists: List<AudioPlaylistSummary> = emptyList(),
    val favoriteUris: Set<String> = emptySet(),
    val selectedTrackUris: Set<String> = emptySet(),
    val playbackState: MusicPlaybackState = MusicPlaybackState(),
    val addToPlaylistTargetUris: List<String>? = null,
    val deleteConfirmationTracks: List<AudioTrack>? = null,
    val trackDetailsDialog: AudioTrackDetails? = null,
    val isLoadingDetails: Boolean = false,
    val statusMessage: String? = null,
) {
    val isSelectionMode: Boolean
        get() = selectedTrackUris.isNotEmpty()
}

sealed interface MusicAction {
    data object OnPermissionAccepted : MusicAction
    data object OnSettingsClick : MusicAction
    data class SelectTab(val tab: MusicTab) : MusicAction
    data class ChangeSort(val sort: AudioSort) : MusicAction
    data class ToggleSearch(val active: Boolean) : MusicAction
    data class UpdateSearchQuery(val query: String) : MusicAction
    data class SelectAlbum(val album: AudioAlbum?) : MusicAction
    data class SelectFolder(val folder: AudioFolder?) : MusicAction
    data class SelectPlaylist(val playlistId: Long?) : MusicAction
    data class PlayTrack(val tracks: List<AudioTrack>, val index: Int) : MusicAction
    data object TogglePlayPause : MusicAction
    data class PlayPlaylist(val playlistId: Long) : MusicAction
    data class ShufflePlay(val tracks: List<AudioTrack>) : MusicAction
    data class PlayNext(val tracks: List<AudioTrack>) : MusicAction
    data class AddToQueue(val tracks: List<AudioTrack>) : MusicAction
    data class ToggleTrackSelection(val uri: String) : MusicAction
    data class SelectAllTracks(val tracks: List<AudioTrack>) : MusicAction
    data object ClearSelection : MusicAction
    data class ToggleFavorite(val uris: List<String>, val forceFavorite: Boolean? = null) :
        MusicAction
    data class OpenAddToPlaylist(val uris: List<String>) : MusicAction
    data object DismissAddToPlaylist : MusicAction
    data class AddTracksToPlaylist(val playlistId: Long, val uris: List<String>) : MusicAction
    data class CreatePlaylist(val name: String, val uris: List<String> = emptyList()) : MusicAction
    data class RenamePlaylist(val playlistId: Long, val name: String) : MusicAction
    data class DeletePlaylist(val playlistId: Long) : MusicAction
    data class RemoveFromPlaylist(val playlistId: Long, val uri: String) : MusicAction
    data class MoveToPrivateFolder(val tracks: List<AudioTrack>) : MusicAction
    data class ShareTracks(val tracks: List<AudioTrack>) : MusicAction
    data class RequestDeleteTracks(val tracks: List<AudioTrack>) : MusicAction
    data object ConfirmDeleteTracks : MusicAction
    data object DismissDeleteConfirmation : MusicAction
    data class ShowTrackDetails(val track: AudioTrack) : MusicAction
    data object DismissTrackDetails : MusicAction
    data object ClearStatusMessage : MusicAction
}

@OptIn(ExperimentalCoroutinesApi::class)
@KoinViewModel
class MusicViewModel(
    private val getAudioLibraryUseCase: GetAudioLibraryUseCase,
    private val audioRepository: AudioRepository,
    private val audioPlaylistRepository: AudioPlaylistRepository,
    private val musicPlaybackManager: MusicPlaybackManager,
    private val mediaOperationsService: MediaOperationsService,
    private val vaultRepository: VaultRepository,
    private val context: Context,
    @InjectedParam internal var output: Output,
) : MviViewModel<MusicUiState, MusicAction>() {

    data class Output(val openSettings: () -> Unit, val openShare: (List<Uri>) -> Unit = {})

    private val stateInternal = MutableStateFlow(MusicUiState())
    override val state: StateFlow<MusicUiState> = stateInternal.asStateFlow()

    private var audioCollectJob: Job? = null

    init {
        if (ContextCompat.checkSelfPermission(
                context,
                audioStoragePermission,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startAudioCollection()
        }
        viewModelScope.launch {
            musicPlaybackManager.state.collect { playbackState ->
                stateInternal.update { it.copy(playbackState = playbackState) }
            }
        }
        viewModelScope.launch {
            audioPlaylistRepository.observePlaylists().collect { playlists ->
                stateInternal.update { it.copy(playlists = playlists) }
            }
        }
        viewModelScope.launch {
            audioPlaylistRepository.observeFavoriteUris().collect { favoriteUris ->
                stateInternal.update { it.copy(favoriteUris = favoriteUris) }
            }
        }
        viewModelScope.launch {
            stateInternal
                .map { it.selectedPlaylistId }
                .flatMapLatest { playlistId ->
                    if (playlistId == null) {
                        flowOf(null)
                    } else {
                        audioPlaylistRepository.observePlaylist(playlistId)
                    }
                }
                .collect { playlist ->
                    stateInternal.update { current ->
                        current.copy(
                            selectedPlaylist = playlist,
                            selectedPlaylistId = if (current.selectedPlaylistId != null &&
                                playlist == null
                            ) {
                                null
                            } else {
                                current.selectedPlaylistId
                            },
                        )
                    }
                }
        }
    }

    override fun onAction(action: MusicAction) {
        when (action) {
            is MusicAction.OnPermissionAccepted -> startAudioCollection()

            is MusicAction.OnSettingsClick -> output.openSettings()

            is MusicAction.SelectTab -> stateInternal.update {
                it.copy(
                    selectedTab = action.tab,
                    selectedAlbum = null,
                    selectedFolder = null,
                    selectedPlaylistId = null,
                    selectedTrackUris = emptySet(),
                )
            }

            is MusicAction.ChangeSort -> stateInternal.update {
                it.copy(sortBy = action.sort)
            }

            is MusicAction.ToggleSearch -> stateInternal.update {
                it.copy(
                    isSearchActive = action.active,
                    searchQuery = if (action.active) it.searchQuery else "",
                )
            }

            is MusicAction.UpdateSearchQuery -> stateInternal.update {
                it.copy(searchQuery = action.query)
            }

            is MusicAction.SelectAlbum -> stateInternal.update {
                it.copy(
                    selectedAlbum = action.album,
                    selectedTrackUris = emptySet(),
                )
            }

            is MusicAction.SelectFolder -> stateInternal.update {
                it.copy(
                    selectedFolder = action.folder,
                    selectedTrackUris = emptySet(),
                )
            }

            is MusicAction.SelectPlaylist -> stateInternal.update {
                it.copy(
                    selectedPlaylistId = action.playlistId,
                    selectedTrackUris = emptySet(),
                )
            }

            is MusicAction.PlayTrack -> musicPlaybackManager.playTracks(
                tracks = action.tracks,
                startIndex = action.index,
                shuffle = false,
            )

            is MusicAction.TogglePlayPause -> musicPlaybackManager.togglePlayPause()

            is MusicAction.PlayPlaylist -> viewModelScope.launch {
                val playlist = audioPlaylistRepository.observePlaylist(action.playlistId).first()
                val library = (stateInternal.value.libraryState as? DataState.Success)?.value
                val tracks = if (playlist != null && library != null) {
                    val tracksByUri = library.tracks.associateBy { it.uriString }
                    playlist.trackUris.mapNotNull { tracksByUri[it] }
                } else {
                    emptyList()
                }
                if (tracks.isNotEmpty()) {
                    musicPlaybackManager.playTracks(
                        tracks = tracks,
                        startIndex = 0,
                        shuffle = false,
                    )
                } else {
                    stateInternal.update {
                        it.copy(
                            selectedPlaylistId = action.playlistId,
                            selectedTrackUris = emptySet(),
                        )
                    }
                }
            }

            is MusicAction.ShufflePlay -> musicPlaybackManager.playTracks(
                tracks = action.tracks,
                startIndex = 0,
                shuffle = true,
            )

            is MusicAction.PlayNext -> {
                if (action.tracks.isEmpty()) return
                musicPlaybackManager.playNext(action.tracks)
                stateInternal.update {
                    it.copy(
                        selectedTrackUris = emptySet(),
                        statusMessage = context.getString(R.string.playing_next_toast),
                    )
                }
            }

            is MusicAction.AddToQueue -> {
                if (action.tracks.isEmpty()) return
                musicPlaybackManager.addToQueue(action.tracks)
                stateInternal.update {
                    it.copy(
                        selectedTrackUris = emptySet(),
                        statusMessage = context.getString(R.string.added_to_queue_toast),
                    )
                }
            }

            is MusicAction.ToggleTrackSelection -> stateInternal.update { current ->
                val next = current.selectedTrackUris.toMutableSet()
                if (!next.add(action.uri)) {
                    next.remove(action.uri)
                }
                current.copy(selectedTrackUris = next)
            }

            is MusicAction.SelectAllTracks -> stateInternal.update { current ->
                val allUris = action.tracks.mapTo(mutableSetOf()) { it.uriString }
                val allAlreadySelected = allUris.isNotEmpty() &&
                    allUris.all { it in current.selectedTrackUris }
                current.copy(
                    selectedTrackUris = if (allAlreadySelected) emptySet() else allUris,
                )
            }

            is MusicAction.ClearSelection -> stateInternal.update {
                it.copy(selectedTrackUris = emptySet())
            }

            is MusicAction.ToggleFavorite -> viewModelScope.launch {
                val uris = action.uris.distinct()
                if (uris.isEmpty()) return@launch
                val added = if (action.forceFavorite != null) {
                    audioPlaylistRepository.setFavorites(
                        uris = uris,
                        favorite = action.forceFavorite,
                    )
                    action.forceFavorite
                } else if (uris.size == 1) {
                    audioPlaylistRepository.toggleFavorite(uris.first())
                } else {
                    val currentFavs = stateInternal.value.favoriteUris
                    val shouldFavorite = !uris.all { it in currentFavs }
                    audioPlaylistRepository.setFavorites(
                        uris = uris,
                        favorite = shouldFavorite,
                    )
                    shouldFavorite
                }
                stateInternal.update {
                    it.copy(
                        selectedTrackUris = emptySet(),
                        statusMessage = context.getString(
                            if (added) {
                                R.string.added_to_favorites
                            } else {
                                R.string.removed_from_favorites
                            },
                        ),
                    )
                }
            }

            is MusicAction.OpenAddToPlaylist -> stateInternal.update {
                it.copy(addToPlaylistTargetUris = action.uris)
            }

            is MusicAction.DismissAddToPlaylist -> stateInternal.update {
                it.copy(addToPlaylistTargetUris = null)
            }

            is MusicAction.AddTracksToPlaylist -> viewModelScope.launch {
                val addedCount = audioPlaylistRepository.addTracksToPlaylist(
                    playlistId = action.playlistId,
                    uris = action.uris,
                )
                stateInternal.update {
                    it.copy(
                        addToPlaylistTargetUris = null,
                        selectedTrackUris = emptySet(),
                        statusMessage = if (addedCount > 0) {
                            context.resources.getQuantityString(
                                R.plurals.added_tracks_to_playlist,
                                addedCount,
                                addedCount,
                            )
                        } else {
                            context.getString(R.string.already_in_playlist)
                        },
                    )
                }
            }

            is MusicAction.CreatePlaylist -> viewModelScope.launch {
                runCatching {
                    audioPlaylistRepository.createPlaylist(
                        name = action.name,
                        uris = action.uris,
                    )
                }.onSuccess {
                    stateInternal.update {
                        it.copy(
                            addToPlaylistTargetUris = null,
                            selectedTrackUris = emptySet(),
                            statusMessage = if (action.uris.isNotEmpty()) {
                                context.resources.getQuantityString(
                                    R.plurals.added_tracks_to_playlist,
                                    action.uris.size,
                                    action.uris.size,
                                )
                            } else {
                                null
                            },
                        )
                    }
                }.onFailure {
                    stateInternal.update {
                        it.copy(statusMessage = context.getString(R.string.playlist_save_failed))
                    }
                }
            }

            is MusicAction.RenamePlaylist -> viewModelScope.launch {
                runCatching {
                    audioPlaylistRepository.renamePlaylist(
                        playlistId = action.playlistId,
                        name = action.name,
                    )
                }
            }

            is MusicAction.DeletePlaylist -> viewModelScope.launch {
                runCatching {
                    audioPlaylistRepository.deletePlaylist(playlistId = action.playlistId)
                }
            }

            is MusicAction.RemoveFromPlaylist -> viewModelScope.launch {
                audioPlaylistRepository.removeTrackFromPlaylist(
                    playlistId = action.playlistId,
                    uri = action.uri,
                )
            }

            is MusicAction.MoveToPrivateFolder -> viewModelScope.launch {
                if (action.tracks.isEmpty()) return@launch
                runCatching {
                    vaultRepository.hideVideos(action.tracks.map { it.toVaultVideo() })
                }.onSuccess {
                    stateInternal.update {
                        it.copy(
                            selectedTrackUris = emptySet(),
                            statusMessage = context.getString(R.string.moved_to_private_folder),
                        )
                    }
                }
            }

            is MusicAction.ShareTracks -> {
                if (action.tracks.isEmpty()) return
                val uris = action.tracks.map { it.uriString.toUri() }
                stateInternal.update { it.copy(selectedTrackUris = emptySet()) }
                output.openShare(uris)
            }

            is MusicAction.RequestDeleteTracks -> {
                if (action.tracks.isEmpty()) return
                if (MediaOperationsService.willSystemAsksForDeleteConfirmation()) {
                    executeDelete(action.tracks)
                } else {
                    stateInternal.update { it.copy(deleteConfirmationTracks = action.tracks) }
                }
            }

            is MusicAction.ConfirmDeleteTracks -> {
                val tracks = stateInternal.value.deleteConfirmationTracks.orEmpty()
                stateInternal.update { it.copy(deleteConfirmationTracks = null) }
                if (tracks.isNotEmpty()) {
                    executeDelete(tracks)
                }
            }

            is MusicAction.DismissDeleteConfirmation -> stateInternal.update {
                it.copy(deleteConfirmationTracks = null)
            }

            is MusicAction.ShowTrackDetails -> {
                stateInternal.update {
                    it.copy(
                        trackDetailsDialog = AudioTrackDetails(track = action.track),
                        isLoadingDetails = true,
                        selectedTrackUris = emptySet(),
                    )
                }
                viewModelScope.launch {
                    val details = audioRepository.getAudioTrackDetails(action.track)
                    stateInternal.update { current ->
                        if (current.trackDetailsDialog?.track?.uriString ==
                            action.track.uriString
                        ) {
                            current.copy(
                                trackDetailsDialog = details,
                                isLoadingDetails = false,
                            )
                        } else {
                            current
                        }
                    }
                }
            }

            is MusicAction.DismissTrackDetails -> stateInternal.update {
                it.copy(
                    trackDetailsDialog = null,
                    isLoadingDetails = false,
                )
            }

            is MusicAction.ClearStatusMessage -> stateInternal.update {
                it.copy(statusMessage = null)
            }
        }
    }

    private fun executeDelete(tracks: List<AudioTrack>) {
        viewModelScope.launch {
            mediaOperationsService.deleteMedia(
                uris = tracks.map { it.uriString.toUri() },
                permanently = false,
            )
            stateInternal.update { it.copy(selectedTrackUris = emptySet()) }
        }
    }

    private fun startAudioCollection() {
        audioCollectJob?.cancel()
        audioCollectJob = viewModelScope.launch {
            getAudioLibraryUseCase()
                .catch { error ->
                    stateInternal.update { it.copy(libraryState = DataState.Error(value = error)) }
                }
                .collect { library ->
                    stateInternal.update { current ->
                        val refreshedAlbum = current.selectedAlbum?.let { selected ->
                            library.albums.find {
                                it.albumId == selected.albumId && it.name == selected.name
                            }
                        }
                        val refreshedFolder = current.selectedFolder?.let { selected ->
                            library.folders.find { it.path == selected.path }
                        }
                        current.copy(
                            libraryState = DataState.Success(value = library),
                            selectedAlbum = refreshedAlbum,
                            selectedFolder = refreshedFolder,
                        )
                    }
                }
        }
    }
}

internal fun sortAudioTracks(tracks: List<AudioTrack>, sort: AudioSort): List<AudioTrack> =
    when (sort) {
        AudioSort.TITLE -> tracks.sortedBy { it.title.lowercase() }

        AudioSort.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAdded }

        AudioSort.DURATION -> tracks.sortedByDescending { it.duration }

        AudioSort.ARTIST -> tracks.sortedWith(
            compareBy<AudioTrack> { it.artist.lowercase() }
                .thenBy { it.title.lowercase() },
        )
    }

private fun AudioTrack.toVaultVideo(): Video = Video(
    id = id,
    path = path,
    parentPath = parentPath,
    duration = duration,
    uriString = uriString,
    nameWithExtension = displayName,
    width = 0,
    height = 0,
    size = size,
    dateModified = dateModified,
    dateAdded = dateAdded,
    formattedDuration = Utils.formatDurationMillis(millis = duration),
    formattedFileSize = Utils.formatFileSize(size = size),
)
