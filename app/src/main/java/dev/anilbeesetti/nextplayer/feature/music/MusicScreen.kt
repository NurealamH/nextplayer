package dev.anilbeesetti.nextplayer.feature.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.audioStoragePermission
import dev.anilbeesetti.nextplayer.core.model.AudioAlbum
import dev.anilbeesetti.nextplayer.core.model.AudioFolder
import dev.anilbeesetti.nextplayer.core.model.AudioLibrary
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.AudioSort
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelBottomBarVisible
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelFab
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.composables.PermissionDetailView
import dev.anilbeesetti.nextplayer.core.ui.composables.PermissionRationaleDialog
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.core.ui.theme.MxRedBadge

@Composable
fun MusicScreen(viewModel: MusicViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    MusicScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalPermissionsApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
internal fun MusicScreenContent(state: MusicUiState, onAction: (MusicAction) -> Unit = {}) {
    val permissionState = rememberPermissionState(permission = audioStoragePermission)
    var wasPermissionGranted by remember { mutableStateOf(permissionState.status.isGranted) }
    val snackbarHostState = remember { SnackbarHostState() }

    var contextTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var pendingPlaylistCreationUris by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }
    var playlistToRename by remember { mutableStateOf<AudioPlaylistSummary?>(null) }
    var playlistToDelete by remember { mutableStateOf<AudioPlaylistSummary?>(null) }

    LaunchedEffect(permissionState.status.isGranted) {
        val isGranted = permissionState.status.isGranted
        if (isGranted && !wasPermissionGranted) {
            onAction(MusicAction.OnPermissionAccepted)
        }
        wasPermissionGranted = isGranted
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            onAction(MusicAction.ClearStatusMessage)
        }
    }

    val isSubViewOpen = state.selectedAlbum != null ||
        state.selectedFolder != null ||
        state.selectedPlaylist != null

    BackHandler(enabled = state.isSelectionMode || isSubViewOpen || state.isSearchActive) {
        when {
            state.isSelectionMode -> onAction(MusicAction.ClearSelection)
            state.selectedAlbum != null -> onAction(MusicAction.SelectAlbum(null))
            state.selectedFolder != null -> onAction(MusicAction.SelectFolder(null))
            state.selectedPlaylist != null -> onAction(MusicAction.SelectPlaylist(null))
            state.isSearchActive -> onAction(MusicAction.ToggleSearch(false))
        }
    }

    val library = (state.libraryState as? DataState.Success)?.value
    val visibleTracks = remember(
        library,
        state.selectedTab,
        state.sortBy,
        state.searchQuery,
        state.selectedAlbum,
        state.selectedFolder,
        state.selectedPlaylist,
        state.favoriteUris,
    ) {
        if (library == null) {
            emptyList()
        } else {
            resolveVisibleTracks(
                library = library,
                state = state,
            )
        }
    }

    val selectedTracks = remember(
        library,
        state.selectedTrackUris,
    ) {
        if (library == null || state.selectedTrackUris.isEmpty()) {
            emptyList()
        } else {
            library.tracks.filter { it.uriString in state.selectedTrackUris }
        }
    }

    val navigationBottomPadding = LocalNavigationBottomPadding.current
    val selectionBarPadding = if (state.isSelectionMode) 74.dp else 0.dp

    BindTopLevelBottomBarVisible(visible = !state.isSelectionMode)
    BindTopLevelFab(
        key = TopLevelFabKey.MUSIC,
        icon = if (state.playbackState.isPlaying) NextIcons.Pause else NextIcons.Play,
        onClick = {
            if (state.playbackState.currentTrack != null) {
                onAction(MusicAction.TogglePlayPause)
            } else {
                val tracksToPlay = visibleTracks.ifEmpty { library?.tracks.orEmpty() }
                if (tracksToPlay.isNotEmpty()) {
                    onAction(MusicAction.ShufflePlay(tracksToPlay))
                }
            }
        },
    )

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(
                    bottom = navigationBottomPadding + selectionBarPadding,
                ),
            )
        },
        topBar = {
            if (state.isSelectionMode) {
                NextTopAppBar(
                    title = {
                        Text(
                            text = stringResource(
                                R.string.selected_count,
                                state.selectedTrackUris.size,
                            ),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { onAction(MusicAction.ClearSelection) }) {
                            Icon(
                                imageVector = NextIcons.Close,
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    },
                    actions = {
                        val allSelected = visibleTracks.isNotEmpty() &&
                            visibleTracks.all { it.uriString in state.selectedTrackUris }
                        IconButton(
                            onClick = { onAction(MusicAction.SelectAllTracks(visibleTracks)) },
                        ) {
                            Icon(
                                imageVector = if (allSelected) {
                                    NextIcons.DeselectAll
                                } else {
                                    NextIcons.SelectAll
                                },
                                contentDescription = stringResource(R.string.select_all),
                            )
                        }
                    },
                )
            } else {
                NextTopAppBar(
                    title = {
                        val headerTitle = state.selectedAlbum?.name
                            ?: state.selectedFolder?.name
                            ?: state.selectedPlaylist?.name
                            ?: stringResource(R.string.music)
                        if (state.isSearchActive && !isSubViewOpen) {
                            TextField(
                                value = state.searchQuery,
                                onValueChange = { onAction(MusicAction.UpdateSearchQuery(it)) },
                                placeholder = {
                                    Text(text = stringResource(R.string.search_music))
                                },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = headerTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    },
                    navigationIcon = {
                        if (isSubViewOpen) {
                            FilledTonalIconButton(
                                onClick = {
                                    when {
                                        state.selectedAlbum != null ->
                                            onAction(MusicAction.SelectAlbum(null))

                                        state.selectedFolder != null ->
                                            onAction(MusicAction.SelectFolder(null))

                                        state.selectedPlaylist != null ->
                                            onAction(MusicAction.SelectPlaylist(null))
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = NextIcons.ArrowBack,
                                    contentDescription = stringResource(R.string.navigate_up),
                                )
                            }
                        } else if (state.isSearchActive) {
                            IconButton(onClick = { onAction(MusicAction.ToggleSearch(false)) }) {
                                Icon(
                                    imageVector = NextIcons.ArrowBack,
                                    contentDescription = stringResource(R.string.close_search),
                                )
                            }
                        }
                    },
                    actions = {
                        if (!isSubViewOpen) {
                            IconButton(
                                onClick = {
                                    onAction(MusicAction.ToggleSearch(!state.isSearchActive))
                                },
                            ) {
                                Icon(
                                    imageVector = if (state.isSearchActive) {
                                        NextIcons.Close
                                    } else {
                                        NextIcons.Search
                                    },
                                    contentDescription = stringResource(R.string.search_music),
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    imageVector = NextIcons.Sort,
                                    contentDescription = stringResource(R.string.sort_music),
                                )
                            }
                            MusicSortDropdownMenu(
                                expanded = showSortMenu,
                                selectedSort = state.sortBy,
                                onSelectSort = { sort ->
                                    showSortMenu = false
                                    onAction(MusicAction.ChangeSort(sort))
                                },
                                onDismiss = { showSortMenu = false },
                            )
                        }
                        IconButton(onClick = { onAction(MusicAction.OnSettingsClick) }) {
                            Icon(
                                imageVector = NextIcons.Settings,
                                contentDescription = stringResource(R.string.settings),
                            )
                        }
                    },
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(
                    RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (!permissionState.status.isGranted) {
                if (permissionState.status.shouldShowRationale) {
                    PermissionRationaleDialog(
                        text = stringResource(
                            id = R.string.audio_permission_info,
                            permissionState.permission,
                        ),
                        onConfirmButtonClick = { permissionState.launchPermissionRequest() },
                    )
                } else {
                    PermissionDetailView(
                        text = stringResource(
                            id = R.string.audio_permission_info,
                            permissionState.permission,
                        ),
                    )
                    LaunchedEffect(Unit) {
                        permissionState.launchPermissionRequest()
                    }
                }
                return@Scaffold
            }

            when (val libraryState = state.libraryState) {
                is DataState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is DataState.Error -> {
                    MusicEmptyState(modifier = Modifier.fillMaxSize())
                }

                is DataState.Success -> {
                    val bottomClearance = maxOf(
                        scaffoldPadding.calculateBottomPadding(),
                        navigationBottomPadding,
                    )
                    val listBottomPadding =
                        bottomClearance +
                            selectionBarPadding +
                            16.dp

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!isSubViewOpen) {
                            MusicTabSelector(
                                selectedTab = state.selectedTab,
                                onSelectTab = { onAction(MusicAction.SelectTab(it)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 16.dp,
                                        vertical = 10.dp,
                                    ),
                            )
                        }

                        val selectedAlbum = state.selectedAlbum
                        val selectedFolder = state.selectedFolder
                        val selectedPlaylist = state.selectedPlaylist

                        when {
                            selectedAlbum != null -> {
                                AudioTracksList(
                                    tracks = visibleTracks,
                                    currentTrackUri = state.playbackState.currentTrack?.uriString,
                                    selectedTrackUris = state.selectedTrackUris,
                                    isSelectionMode = state.isSelectionMode,
                                    bottomPadding = listBottomPadding,
                                    showShuffleHeader = visibleTracks.size > 1,
                                    onShufflePlay = {
                                        onAction(MusicAction.ShufflePlay(visibleTracks))
                                    },
                                    onTrackClick = { index ->
                                        onAction(
                                            MusicAction.PlayTrack(
                                                tracks = visibleTracks,
                                                index = index,
                                            ),
                                        )
                                    },
                                    onTrackLongClick = { track ->
                                        onAction(MusicAction.ToggleTrackSelection(track.uriString))
                                    },
                                    onTrackMoreClick = { track -> contextTrack = track },
                                )
                            }

                            selectedFolder != null -> {
                                AudioTracksList(
                                    tracks = visibleTracks,
                                    currentTrackUri = state.playbackState.currentTrack?.uriString,
                                    selectedTrackUris = state.selectedTrackUris,
                                    isSelectionMode = state.isSelectionMode,
                                    bottomPadding = listBottomPadding,
                                    showShuffleHeader = visibleTracks.size > 1,
                                    onShufflePlay = {
                                        onAction(MusicAction.ShufflePlay(visibleTracks))
                                    },
                                    onTrackClick = { index ->
                                        onAction(
                                            MusicAction.PlayTrack(
                                                tracks = visibleTracks,
                                                index = index,
                                            ),
                                        )
                                    },
                                    onTrackLongClick = { track ->
                                        onAction(MusicAction.ToggleTrackSelection(track.uriString))
                                    },
                                    onTrackMoreClick = { track -> contextTrack = track },
                                )
                            }

                            selectedPlaylist != null -> {
                                if (visibleTracks.isEmpty()) {
                                    MusicEmptyState(
                                        title = stringResource(R.string.empty_playlist_title),
                                        description = stringResource(
                                            R.string.empty_audio_playlist_description,
                                        ),
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    AudioTracksList(
                                        tracks = visibleTracks,
                                        currentTrackUri =
                                            state.playbackState.currentTrack?.uriString,
                                        selectedTrackUris = state.selectedTrackUris,
                                        isSelectionMode = state.isSelectionMode,
                                        bottomPadding = listBottomPadding,
                                        showShuffleHeader = visibleTracks.size > 1,
                                        onShufflePlay = {
                                            onAction(MusicAction.ShufflePlay(visibleTracks))
                                        },
                                        onTrackClick = { index ->
                                            onAction(
                                                MusicAction.PlayTrack(
                                                    tracks = visibleTracks,
                                                    index = index,
                                                ),
                                            )
                                        },
                                        onTrackLongClick = { track ->
                                            onAction(
                                                MusicAction.ToggleTrackSelection(track.uriString),
                                            )
                                        },
                                        onTrackMoreClick = { track -> contextTrack = track },
                                    )
                                }
                            }

                            else -> {
                                MusicLibraryTabsContent(
                                    library = libraryState.value,
                                    state = state,
                                    visibleTracks = visibleTracks,
                                    bottomPadding = listBottomPadding,
                                    onPlayTracks = { tracks, index ->
                                        onAction(
                                            MusicAction.PlayTrack(
                                                tracks = tracks,
                                                index = index,
                                            ),
                                        )
                                    },
                                    onShufflePlay = { tracks ->
                                        onAction(MusicAction.ShufflePlay(tracks))
                                    },
                                    onTrackLongClick = { track ->
                                        onAction(MusicAction.ToggleTrackSelection(track.uriString))
                                    },
                                    onToggleSelection = { uri ->
                                        onAction(MusicAction.ToggleTrackSelection(uri))
                                    },
                                    onTrackMoreClick = { track -> contextTrack = track },
                                    onAlbumClick = { album ->
                                        onAction(MusicAction.SelectAlbum(album))
                                    },
                                    onFolderClick = { folder ->
                                        onAction(MusicAction.SelectFolder(folder))
                                    },
                                    onPlaylistClick = { playlist ->
                                        onAction(MusicAction.SelectPlaylist(playlist.id))
                                    },
                                    onPlayPlaylist = { playlist ->
                                        onAction(MusicAction.PlayPlaylist(playlist.id))
                                    },
                                    onCreatePlaylistClick = {
                                        pendingPlaylistCreationUris = emptyList()
                                        showCreatePlaylistDialog = true
                                    },
                                    onRenamePlaylistClick = { playlistToRename = it },
                                    onDeletePlaylistClick = { playlistToDelete = it },
                                )
                            }
                        }
                    }

                    if (state.isSelectionMode) {
                        val allSelectedAreFavorites = selectedTracks.isNotEmpty() &&
                            selectedTracks.all { it.uriString in state.favoriteUris }
                        MultiSelectBottomActionBar(
                            selectedCount = selectedTracks.size,
                            allFavorite = allSelectedAreFavorites,
                            onPlayNext = { onAction(MusicAction.PlayNext(selectedTracks)) },
                            onAddToQueue = { onAction(MusicAction.AddToQueue(selectedTracks)) },
                            onAddToPlaylist = {
                                onAction(
                                    MusicAction.OpenAddToPlaylist(
                                        selectedTracks.map { it.uriString },
                                    ),
                                )
                            },
                            onToggleFavorite = {
                                onAction(
                                    MusicAction.ToggleFavorite(
                                        uris = selectedTracks.map { it.uriString },
                                        forceFavorite = !allSelectedAreFavorites,
                                    ),
                                )
                            },
                            onMoveToPrivateFolder = {
                                onAction(MusicAction.MoveToPrivateFolder(selectedTracks))
                            },
                            onShare = { onAction(MusicAction.ShareTracks(selectedTracks)) },
                            onDelete = {
                                onAction(MusicAction.RequestDeleteTracks(selectedTracks))
                            },
                            onDetails = selectedTracks.singleOrNull()?.let { track ->
                                { onAction(MusicAction.ShowTrackDetails(track)) }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    bottom = bottomClearance,
                                ),
                        )
                    }
                }
            }
        }
    }

    contextTrack?.let { track ->
        val currentPlaylistId = state.selectedPlaylistId
        TrackContextBottomSheet(
            track = track,
            isFavorite = track.uriString in state.favoriteUris,
            isInsidePlaylist = currentPlaylistId != null,
            onDismiss = { contextTrack = null },
            onPlayNext = {
                contextTrack = null
                onAction(MusicAction.PlayNext(listOf(track)))
            },
            onAddToQueue = {
                contextTrack = null
                onAction(MusicAction.AddToQueue(listOf(track)))
            },
            onAddToPlaylist = {
                contextTrack = null
                onAction(MusicAction.OpenAddToPlaylist(listOf(track.uriString)))
            },
            onToggleFavorite = {
                contextTrack = null
                onAction(MusicAction.ToggleFavorite(listOf(track.uriString)))
            },
            onRemoveFromPlaylist = currentPlaylistId?.let { playlistId ->
                {
                    contextTrack = null
                    onAction(
                        MusicAction.RemoveFromPlaylist(
                            playlistId = playlistId,
                            uri = track.uriString,
                        ),
                    )
                }
            },
            onMoveToPrivateFolder = {
                contextTrack = null
                onAction(MusicAction.MoveToPrivateFolder(listOf(track)))
            },
            onShare = {
                contextTrack = null
                onAction(MusicAction.ShareTracks(listOf(track)))
            },
            onDelete = {
                contextTrack = null
                onAction(MusicAction.RequestDeleteTracks(listOf(track)))
            },
            onDetails = {
                contextTrack = null
                onAction(MusicAction.ShowTrackDetails(track))
            },
        )
    }

    state.addToPlaylistTargetUris?.let { targetUris ->
        AddToPlaylistBottomSheet(
            playlists = state.playlists,
            onSelectPlaylist = { playlistId ->
                onAction(
                    MusicAction.AddTracksToPlaylist(
                        playlistId = playlistId,
                        uris = targetUris,
                    ),
                )
            },
            onCreateNewClick = {
                pendingPlaylistCreationUris = targetUris
                onAction(MusicAction.DismissAddToPlaylist)
                showCreatePlaylistDialog = true
            },
            onDismiss = { onAction(MusicAction.DismissAddToPlaylist) },
        )
    }

    if (showCreatePlaylistDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.create_playlist),
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                val uris = pendingPlaylistCreationUris
                pendingPlaylistCreationUris = emptyList()
                showCreatePlaylistDialog = false
                onAction(
                    MusicAction.CreatePlaylist(
                        name = name,
                        uris = uris,
                    ),
                )
            },
            onDismiss = {
                pendingPlaylistCreationUris = emptyList()
                showCreatePlaylistDialog = false
            },
        )
    }

    playlistToRename?.let { playlist ->
        PlaylistNameDialog(
            title = stringResource(R.string.rename_playlist),
            initialName = playlist.name,
            confirmLabel = stringResource(R.string.save),
            onConfirm = { name ->
                playlistToRename = null
                onAction(
                    MusicAction.RenamePlaylist(
                        playlistId = playlist.id,
                        name = name,
                    ),
                )
            },
            onDismiss = { playlistToRename = null },
        )
    }

    playlistToDelete?.let { playlist ->
        DeletePlaylistDialog(
            playlistName = playlist.name,
            onConfirm = {
                playlistToDelete = null
                onAction(MusicAction.DeletePlaylist(playlist.id))
            },
            onDismiss = { playlistToDelete = null },
        )
    }

    state.deleteConfirmationTracks?.let { tracks ->
        DeleteTracksDialog(
            count = tracks.size,
            onConfirm = { onAction(MusicAction.ConfirmDeleteTracks) },
            onDismiss = { onAction(MusicAction.DismissDeleteConfirmation) },
        )
    }

    state.trackDetailsDialog?.let { details ->
        AudioTrackDetailsDialog(
            details = details,
            isLoading = state.isLoadingDetails,
            onDismiss = { onAction(MusicAction.DismissTrackDetails) },
        )
    }
}

private fun resolveVisibleTracks(library: AudioLibrary, state: MusicUiState): List<AudioTrack> {
    val query = state.searchQuery.trim()
    val base = when {
        state.selectedAlbum != null -> state.selectedAlbum.tracks

        state.selectedFolder != null -> state.selectedFolder.tracks

        state.selectedPlaylist != null -> {
            val byUri = library.tracks.associateBy { it.uriString }
            state.selectedPlaylist.trackUris.mapNotNull { byUri[it] }
        }

        state.selectedTab == MusicTab.FAVORITES ->
            library.tracks.filter { it.uriString in state.favoriteUris }

        else -> library.tracks
    }
    val sorted = if (state.selectedPlaylist != null) {
        base
    } else {
        sortAudioTracks(
            base,
            state.sortBy,
        )
    }
    if (query.isEmpty()) return sorted
    return sorted.filter {
        it.title.contains(
            query,
            ignoreCase = true,
        ) ||
            it.artist.contains(
                query,
                ignoreCase = true,
            ) ||
            it.album.contains(
                query,
                ignoreCase = true,
            )
    }
}

@Composable
private fun MusicSortDropdownMenu(
    expanded: Boolean,
    selectedSort: AudioSort,
    onSelectSort: (AudioSort) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = remember {
        listOf(
            AudioSort.TITLE to R.string.sort_title_az,
            AudioSort.RECENTLY_ADDED to R.string.sort_recently_added,
            AudioSort.DURATION to R.string.sort_duration,
            AudioSort.ARTIST to R.string.sort_artist,
        )
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
    ) {
        options.forEach { (sort, labelRes) ->
            val isSelected = sort == selectedSort
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(labelRes),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                trailingIcon = {
                    if (isSelected) {
                        Icon(
                            imageVector = NextIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                onClick = { onSelectSort(sort) },
            )
        }
    }
}

@Composable
private fun MusicTabSelector(
    selectedTab: MusicTab,
    onSelectTab: (MusicTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MxCardSurface)
            .horizontalScroll(rememberScrollState())
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MusicTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val labelRes = when (tab) {
                MusicTab.TRACKS -> R.string.tracks
                MusicTab.ALBUMS -> R.string.albums
                MusicTab.FOLDERS -> R.string.folders
                MusicTab.PLAYLISTS -> R.string.playlists
                MusicTab.FAVORITES -> R.string.favorites
            }
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectTab(tab) },
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) Color.White else MxMutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(
                        horizontal = 14.dp,
                        vertical = 8.dp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MusicLibraryTabsContent(
    library: AudioLibrary,
    state: MusicUiState,
    visibleTracks: List<AudioTrack>,
    bottomPadding: Dp,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onShufflePlay: (List<AudioTrack>) -> Unit,
    onTrackLongClick: (AudioTrack) -> Unit,
    onToggleSelection: (String) -> Unit,
    onTrackMoreClick: (AudioTrack) -> Unit,
    onAlbumClick: (AudioAlbum) -> Unit,
    onFolderClick: (AudioFolder) -> Unit,
    onPlaylistClick: (AudioPlaylistSummary) -> Unit,
    onPlayPlaylist: (AudioPlaylistSummary) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onRenamePlaylistClick: (AudioPlaylistSummary) -> Unit,
    onDeletePlaylistClick: (AudioPlaylistSummary) -> Unit,
) {
    val query = state.searchQuery.trim()
    when (state.selectedTab) {
        MusicTab.TRACKS -> {
            if (visibleTracks.isEmpty()) {
                MusicEmptyState(modifier = Modifier.fillMaxSize())
            } else {
                AudioTracksList(
                    tracks = visibleTracks,
                    currentTrackUri = state.playbackState.currentTrack?.uriString,
                    selectedTrackUris = state.selectedTrackUris,
                    isSelectionMode = state.isSelectionMode,
                    bottomPadding = bottomPadding,
                    showShuffleHeader = true,
                    onShufflePlay = { onShufflePlay(visibleTracks) },
                    onTrackClick = { index ->
                        if (state.isSelectionMode) {
                            onToggleSelection(visibleTracks[index].uriString)
                        } else {
                            onPlayTracks(
                                visibleTracks,
                                index,
                            )
                        }
                    },
                    onTrackLongClick = onTrackLongClick,
                    onTrackMoreClick = onTrackMoreClick,
                )
            }
        }

        MusicTab.ALBUMS -> {
            val filteredAlbums = remember(
                library.albums,
                query,
            ) {
                if (query.isEmpty()) {
                    library.albums
                } else {
                    library.albums.filter {
                        it.name.contains(
                            query,
                            ignoreCase = true,
                        ) ||
                            it.artist.contains(
                                query,
                                ignoreCase = true,
                            )
                    }
                }
            }
            if (filteredAlbums.isEmpty()) {
                MusicEmptyState(modifier = Modifier.fillMaxSize())
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = bottomPadding,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = filteredAlbums,
                        key = { "${it.albumId}_${it.name}" },
                    ) { album ->
                        AudioAlbumCard(
                            album = album,
                            onClick = { onAlbumClick(album) },
                        )
                    }
                }
            }
        }

        MusicTab.FOLDERS -> {
            val filteredFolders = remember(
                library.folders,
                query,
            ) {
                if (query.isEmpty()) {
                    library.folders
                } else {
                    library.folders.filter {
                        it.name.contains(
                            query,
                            ignoreCase = true,
                        ) ||
                            it.path.contains(
                                query,
                                ignoreCase = true,
                            )
                    }
                }
            }
            if (filteredFolders.isEmpty()) {
                MusicEmptyState(modifier = Modifier.fillMaxSize())
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = bottomPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = filteredFolders,
                        key = { it.path },
                    ) { folder ->
                        AudioFolderRow(
                            folder = folder,
                            onClick = { onFolderClick(folder) },
                        )
                    }
                }
            }
        }

        MusicTab.PLAYLISTS -> {
            val filteredPlaylists = remember(
                state.playlists,
                query,
            ) {
                if (query.isEmpty()) {
                    state.playlists
                } else {
                    state.playlists.filter {
                        it.name.contains(
                            query,
                            ignoreCase = true,
                        )
                    }
                }
            }
            AudioPlaylistsTabContent(
                playlists = filteredPlaylists,
                bottomPadding = bottomPadding,
                onCreatePlaylistClick = onCreatePlaylistClick,
                onPlaylistClick = onPlaylistClick,
                onPlayPlaylist = onPlayPlaylist,
                onRenamePlaylistClick = onRenamePlaylistClick,
                onDeletePlaylistClick = onDeletePlaylistClick,
            )
        }

        MusicTab.FAVORITES -> {
            if (visibleTracks.isEmpty()) {
                MusicEmptyState(
                    title = stringResource(R.string.no_favorites_title),
                    description = stringResource(R.string.no_favorites_description),
                    icon = NextIcons.FavoriteBorder,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AudioTracksList(
                    tracks = visibleTracks,
                    currentTrackUri = state.playbackState.currentTrack?.uriString,
                    selectedTrackUris = state.selectedTrackUris,
                    isSelectionMode = state.isSelectionMode,
                    bottomPadding = bottomPadding,
                    showShuffleHeader = visibleTracks.size > 1,
                    onShufflePlay = { onShufflePlay(visibleTracks) },
                    onTrackClick = { index ->
                        if (state.isSelectionMode) {
                            onToggleSelection(visibleTracks[index].uriString)
                        } else {
                            onPlayTracks(
                                visibleTracks,
                                index,
                            )
                        }
                    },
                    onTrackLongClick = onTrackLongClick,
                    onTrackMoreClick = onTrackMoreClick,
                )
            }
        }
    }
}

@Composable
private fun AudioPlaylistsTabContent(
    playlists: List<AudioPlaylistSummary>,
    bottomPadding: Dp,
    onCreatePlaylistClick: () -> Unit,
    onPlaylistClick: (AudioPlaylistSummary) -> Unit,
    onPlayPlaylist: (AudioPlaylistSummary) -> Unit,
    onRenamePlaylistClick: (AudioPlaylistSummary) -> Unit,
    onDeletePlaylistClick: (AudioPlaylistSummary) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 4.dp,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "create_playlist_header") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onCreatePlaylistClick),
                color = MxCardSurface,
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 14.dp,
                        vertical = 14.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = NextIcons.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.create_new_playlist),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (playlists.isEmpty()) {
            item(key = "empty_playlists") {
                MusicEmptyState(
                    title = stringResource(R.string.no_playlists_title),
                    description = stringResource(R.string.no_audio_playlists_description),
                    icon = NextIcons.Playlist,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp),
                )
            }
        } else {
            items(
                items = playlists,
                key = { it.id },
            ) { playlist ->
                AudioPlaylistRow(
                    playlist = playlist,
                    onClick = { onPlaylistClick(playlist) },
                    onPlay = { onPlayPlaylist(playlist) },
                    onRename = { onRenamePlaylistClick(playlist) },
                    onDelete = { onDeletePlaylistClick(playlist) },
                )
            }
        }
    }
}

@Composable
private fun AudioPlaylistRow(
    playlist: AudioPlaylistSummary,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MxCardSurface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                end = 6.dp,
                top = 12.dp,
                bottom = 12.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MxElevatedCard),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.Playlist,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.tracks_count,
                        playlist.trackCount,
                        playlist.trackCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = NextIcons.MoreVert,
                        contentDescription = stringResource(R.string.playlist_actions),
                        tint = MxMutedText,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MxCardSurface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.play_all),
                                color = Color.White,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Play,
                                contentDescription = null,
                                tint = Color.White,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onPlay()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.rename_playlist),
                                color = Color.White,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Edit,
                                contentDescription = null,
                                tint = Color.White,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.delete_playlist),
                                color = MxRedBadge,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Delete,
                                contentDescription = null,
                                tint = MxRedBadge,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioTracksList(
    tracks: List<AudioTrack>,
    currentTrackUri: String?,
    selectedTrackUris: Set<String>,
    isSelectionMode: Boolean,
    bottomPadding: Dp,
    showShuffleHeader: Boolean,
    onShufflePlay: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackLongClick: (AudioTrack) -> Unit,
    onTrackMoreClick: (AudioTrack) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 4.dp,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showShuffleHeader && tracks.isNotEmpty() && !isSelectionMode) {
            item(key = "shuffle_all_header") {
                ShuffleAllHeader(
                    trackCount = tracks.size,
                    onClick = onShufflePlay,
                )
            }
        }
        itemsIndexed(
            items = tracks,
            key = { _, track -> track.id },
        ) { index, track ->
            AudioTrackRow(
                track = track,
                isPlayingTrack = track.uriString == currentTrackUri,
                isSelected = track.uriString in selectedTrackUris,
                isSelectionMode = isSelectionMode,
                onClick = {
                    if (isSelectionMode) {
                        onTrackLongClick(track)
                    } else {
                        onTrackClick(index)
                    }
                },
                onLongClick = { onTrackLongClick(track) },
                onMoreClick = { onTrackMoreClick(track) },
            )
        }
    }
}

@Composable
private fun ShuffleAllHeader(trackCount: Int, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = MxCardSurface,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 14.dp,
                vertical = 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.Shuffle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(R.string.shuffle_all),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = pluralStringResource(
                    R.plurals.tracks_count,
                    trackCount,
                    trackCount,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MxMutedText,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioTrackRow(
    track: AudioTrack,
    isPlayingTrack: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val subtitle = remember(
        track.artist,
        track.album,
    ) {
        listOfNotNull(
            track.artist.takeIf { it.isNotBlank() },
            track.album.takeIf { it.isNotBlank() },
        ).joinToString(separator = " • ")
    }

    val backgroundColor = when {
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        isPlayingTrack -> MxElevatedCard
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(
                start = 10.dp,
                end = 4.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isSelectionMode) {
            Icon(
                imageVector = if (isSelected) NextIcons.CheckBox else NextIcons.CheckBoxOutline,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MxMutedText,
                modifier = Modifier.size(24.dp),
            )
        }

        AudioArtworkThumbnail(
            artworkUri = track.albumArtUriString,
            isPlayingTrack = isPlayingTrack,
            modifier = Modifier.size(48.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isPlayingTrack) FontWeight.Bold else FontWeight.Medium,
                color = if (isPlayingTrack) MaterialTheme.colorScheme.primary else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle.ifBlank { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodySmall,
                color = MxMutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (track.duration > 0L) {
            Text(
                text = Utils.formatDurationMillis(track.duration),
                style = MaterialTheme.typography.labelMedium,
                color = if (isPlayingTrack) MaterialTheme.colorScheme.primary else MxMutedText,
            )
        }

        if (!isSelectionMode) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = NextIcons.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                    tint = MxMutedText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MultiSelectBottomActionBar(
    selectedCount: Int,
    allFavorite: Boolean,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToPrivateFolder: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDetails: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = 12.dp,
                vertical = 6.dp,
            ),
        shape = RoundedCornerShape(18.dp),
        color = MxElevatedCard,
        shadowElevation = 10.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 6.dp,
                    vertical = 6.dp,
                ),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionBarButton(
                icon = NextIcons.Playlist,
                label = stringResource(R.string.play_next),
                onClick = onPlayNext,
            )
            ActionBarButton(
                icon = NextIcons.QueueMusic,
                label = stringResource(R.string.queue),
                onClick = onAddToQueue,
            )
            ActionBarButton(
                icon = NextIcons.PlaylistAdd,
                label = stringResource(R.string.playlists),
                onClick = onAddToPlaylist,
            )
            ActionBarButton(
                icon = if (allFavorite) NextIcons.Favorite else NextIcons.FavoriteBorder,
                iconTint = if (allFavorite) MxRedBadge else Color.White,
                label = stringResource(
                    if (allFavorite) R.string.unfavorite else R.string.favorite,
                ),
                onClick = onToggleFavorite,
            )
            Box {
                ActionBarButton(
                    icon = NextIcons.MoreVert,
                    label = stringResource(R.string.more),
                    onClick = { showMoreMenu = true },
                )
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = MxCardSurface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.move_to_private_folder),
                                color = Color.White,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Lock,
                                contentDescription = null,
                                tint = Color.White,
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            onMoveToPrivateFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.share),
                                color = Color.White,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Share,
                                contentDescription = null,
                                tint = Color.White,
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.delete),
                                color = MxRedBadge,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                NextIcons.Delete,
                                contentDescription = null,
                                tint = MxRedBadge,
                            )
                        },
                        onClick = {
                            showMoreMenu = false
                            onDelete()
                        },
                    )
                    if (selectedCount == 1 && onDetails != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.track_details),
                                    color = Color.White,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    NextIcons.Info,
                                    contentDescription = null,
                                    tint = Color.White,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onDetails()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionBarButton(
    icon: ImageVector,
    label: String,
    iconTint: Color = Color.White,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(
            horizontal = 6.dp,
            vertical = 4.dp,
        ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AudioAlbumCard(album: AudioAlbum, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MxCardSurface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MxElevatedCard),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(44.dp),
                )
                if (album.albumArtUriString.isNotBlank()) {
                    AsyncImage(
                        model = album.albumArtUriString,
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artist.ifBlank {
                        pluralStringResource(
                            R.plurals.tracks_count,
                            album.trackCount,
                            album.trackCount,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AudioFolderRow(folder: AudioFolder, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MxCardSurface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 14.dp,
                vertical = 14.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.tracks_count,
                        folder.trackCount,
                        folder.trackCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                )
            }
            Icon(
                imageVector = NextIcons.ArrowForward,
                contentDescription = null,
                tint = MxMutedText,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun AudioArtworkThumbnail(
    artworkUri: String,
    isPlayingTrack: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MxElevatedCard),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlayingTrack) NextIcons.GraphicEq else NextIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        if (artworkUri.isNotBlank()) {
            AsyncImage(
                model = artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isPlayingTrack && artworkUri.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun MusicEmptyState(
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.no_music_found),
    description: String = stringResource(R.string.no_music_description),
    icon: ImageVector = NextIcons.MusicNote,
) {
    Box(
        modifier = modifier.padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MxCardSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MxMutedText,
                textAlign = TextAlign.Center,
            )
        }
    }
}
