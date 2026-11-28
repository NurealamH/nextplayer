package dev.anilbeesetti.nextplayer.feature.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.data.repository.MusicPlaybackState
import dev.anilbeesetti.nextplayer.core.model.AudioRepeatMode
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.SleepTimerMode
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.MxAmoledBlack
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.core.ui.theme.MxRedBadge
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicMiniPlayerBar(
    playbackState: MusicPlaybackState,
    favoriteUris: Set<String> = emptySet(),
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit = {},
    onCycleRepeatMode: () -> Unit = {},
    onSelectSleepTimer: (SleepTimerMode) -> Unit = {},
    onToggleFavorite: (String) -> Unit = {},
    onJumpToQueueIndex: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showNowPlayingSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }

    AnimatedVisibility(
        visible = playbackState.shouldShowMiniPlayer,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier,
    ) {
        val track = playbackState.currentTrack ?: return@AnimatedVisibility
        val progress = remember(
            playbackState.currentPositionMs,
            playbackState.durationMs,
        ) {
            if (playbackState.durationMs > 0L) {
                (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat())
                    .coerceIn(
                        0f,
                        1f,
                    )
            } else {
                0f
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { showNowPlayingSheet = true },
            shape = RoundedCornerShape(16.dp),
            color = MxElevatedCard,
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MxCardSurface,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 10.dp,
                            vertical = 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AudioArtworkThumbnail(
                        artworkUri = track.albumArtUriString,
                        isPlayingTrack = false,
                        modifier = Modifier.size(42.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist.ifBlank { stringResource(R.string.unknown_artist) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MxMutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) {
                                NextIcons.Pause
                            } else {
                                NextIcons.Play
                            },
                            contentDescription = stringResource(R.string.play_pause),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = onSkipNext,
                        enabled = playbackState.hasNextTrack,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.SkipNext,
                            contentDescription = stringResource(R.string.next_track),
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.Close,
                            contentDescription = stringResource(R.string.close_player),
                            tint = MxMutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    if (showNowPlayingSheet && playbackState.currentTrack != null) {
        val track = playbackState.currentTrack ?: return
        val isFavorite = track.uriString in favoriteUris
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNowPlayingSheet = false },
            sheetState = sheetState,
            containerColor = MxAmoledBlack,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(
                            imageVector = NextIcons.QueueMusic,
                            contentDescription = stringResource(R.string.queue),
                            tint = Color.White,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.now_playing),
                            style = MaterialTheme.typography.labelLarge,
                            color = MxMutedText,
                        )
                        if (playbackState.sleepTimerMode != SleepTimerMode.OFF) {
                            val badgeLabel =
                                if (playbackState.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
                                    stringResource(R.string.sleep_timer_end_of_track)
                                } else {
                                    stringResource(
                                        R.string.sleep_timer_remaining,
                                        Utils.formatDurationMillis(
                                            playbackState.sleepTimerRemainingMs,
                                        ),
                                    )
                                }
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    IconButton(onClick = { showSleepTimerSheet = true }) {
                        Icon(
                            imageVector = NextIcons.Bedtime,
                            contentDescription = stringResource(R.string.sleep_timer),
                            tint = if (playbackState.sleepTimerMode != SleepTimerMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White
                            },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(236.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MxCardSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(92.dp),
                    )
                    if (track.albumArtUriString.isNotBlank()) {
                        AsyncImage(
                            model = track.albumArtUriString,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artistAlbum = listOfNotNull(
                            track.artist.takeIf { it.isNotBlank() },
                            track.album.takeIf { it.isNotBlank() },
                        ).joinToString(separator = " • ")
                        Text(
                            text = artistAlbum.ifBlank { stringResource(R.string.unknown_artist) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MxMutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track.uriString) }) {
                        Icon(
                            imageVector = if (isFavorite) {
                                NextIcons.Favorite
                            } else {
                                NextIcons.FavoriteBorder
                            },
                            contentDescription = stringResource(
                                if (isFavorite) R.string.unfavorite else R.string.favorite,
                            ),
                            tint = if (isFavorite) MxRedBadge else Color.White,
                        )
                    }
                }

                val durationMs = playbackState.durationMs.coerceAtLeast(1L)
                var isDragging by remember { mutableStateOf(false) }
                var sliderPosition by remember(track.uriString) {
                    mutableStateOf(playbackState.currentPositionMs.toFloat())
                }
                LaunchedEffect(
                    playbackState.currentPositionMs,
                    isDragging,
                ) {
                    if (!isDragging) {
                        sliderPosition = playbackState.currentPositionMs.toFloat()
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = sliderPosition.coerceIn(
                            0f,
                            durationMs.toFloat(),
                        ),
                        onValueChange = {
                            isDragging = true
                            sliderPosition = it
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            onSeekTo(sliderPosition.toLong())
                        },
                        valueRange = 0f..durationMs.toFloat(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = Utils.formatDurationMillis(sliderPosition.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MxMutedText,
                        )
                        Text(
                            text = Utils.formatDurationMillis(playbackState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MxMutedText,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            tint = if (playbackState.shuffleEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MxMutedText
                            },
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.SkipPrevious,
                            contentDescription = stringResource(R.string.previous_track),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(66.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) {
                                NextIcons.Pause
                            } else {
                                NextIcons.Play
                            },
                            contentDescription = stringResource(R.string.play_pause),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(
                        onClick = onSkipNext,
                        enabled = playbackState.hasNextTrack,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.SkipNext,
                            contentDescription = stringResource(R.string.next_track),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    IconButton(
                        onClick = onCycleRepeatMode,
                        modifier = Modifier.size(44.dp),
                    ) {
                        val repeatIcon = if (playbackState.repeatMode == AudioRepeatMode.ONE) {
                            NextIcons.RepeatOne
                        } else {
                            NextIcons.Repeat
                        }
                        val repeatDesc = when (playbackState.repeatMode) {
                            AudioRepeatMode.OFF -> R.string.repeat_off
                            AudioRepeatMode.ALL -> R.string.repeat_all
                            AudioRepeatMode.ONE -> R.string.repeat_one
                        }
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = stringResource(repeatDesc),
                            tint = if (playbackState.repeatMode != AudioRepeatMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MxMutedText
                            },
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }

    if (showSleepTimerSheet) {
        SleepTimerBottomSheet(
            selectedMode = playbackState.sleepTimerMode,
            onSelectMode = { mode ->
                onSelectSleepTimer(mode)
                showSleepTimerSheet = false
            },
            onDismiss = { showSleepTimerSheet = false },
        )
    }

    if (showQueueSheet) {
        MusicQueueBottomSheet(
            queue = playbackState.queue,
            currentIndex = playbackState.currentIndex,
            onTrackClick = onJumpToQueueIndex,
            onRemoveTrack = onRemoveFromQueue,
            onMoveTrack = onMoveQueueItem,
            onDismiss = { showQueueSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerBottomSheet(
    selectedMode: SleepTimerMode,
    onSelectMode: (SleepTimerMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = remember {
        listOf(
            SleepTimerMode.OFF to R.string.sleep_timer_off,
            SleepTimerMode.MINUTES_15 to R.string.sleep_timer_15_min,
            SleepTimerMode.MINUTES_30 to R.string.sleep_timer_30_min,
            SleepTimerMode.MINUTES_45 to R.string.sleep_timer_45_min,
            SleepTimerMode.MINUTES_60 to R.string.sleep_timer_60_min,
            SleepTimerMode.END_OF_TRACK to R.string.sleep_timer_end_of_track,
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.sleep_timer),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(
                    horizontal = 20.dp,
                    vertical = 8.dp,
                ),
            )
            HorizontalDivider(color = MxElevatedCard)
            options.forEach { (mode, labelRes) ->
                val isSelected = mode == selectedMode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectMode(mode) }
                        .padding(
                            horizontal = 20.dp,
                            vertical = 14.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = NextIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicQueueBottomSheet(
    queue: List<AudioTrack>,
    currentIndex: Int,
    onTrackClick: (Int) -> Unit,
    onRemoveTrack: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val lazyListState = rememberLazyListState()
    val hapticFeedback = LocalHapticFeedback.current
    val reorderableState =
        rememberReorderableLazyListState(lazyListState = lazyListState) { from, to ->
            onMoveTrack(
                from.index,
                to.index,
            )
            hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }

    LaunchedEffect(Unit) {
        if (currentIndex in queue.indices) {
            lazyListState.scrollToItem(currentIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MxAmoledBlack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 20.dp,
                        vertical = 8.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.up_next),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.tracks_count,
                        queue.size,
                        queue.size,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MxMutedText,
                )
            }
            HorizontalDivider(color = MxElevatedCard)

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = 12.dp,
                    vertical = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { _, track -> track.uriString },
                ) { index, track ->
                    ReorderableItem(
                        state = reorderableState,
                        key = track.uriString,
                    ) {
                        QueueTrackRow(
                            track = track,
                            isCurrent = index == currentIndex,
                            onClick = { onTrackClick(index) },
                            onRemove = { onRemoveTrack(index) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReorderableCollectionItemScope.QueueTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val dismissState = rememberSwipeToDismissBoxState()

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onRemove()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MxRedBadge.copy(alpha = 0.25f))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = NextIcons.Delete,
                    contentDescription = stringResource(R.string.remove_from_queue),
                    tint = MxRedBadge,
                )
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isCurrent) MxElevatedCard else MxCardSurface)
                .clickable(onClick = onClick)
                .padding(
                    horizontal = 10.dp,
                    vertical = 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = NextIcons.DragHandle,
                contentDescription = stringResource(R.string.reorder),
                tint = if (isCurrent) MaterialTheme.colorScheme.primary else MxMutedText,
                modifier = Modifier.draggableHandle(
                    onDragStarted = {
                        hapticFeedback.performHapticFeedback(
                            HapticFeedbackType.GestureThresholdActivate,
                        )
                    },
                    onDragStopped = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    },
                    interactionSource = interactionSource,
                ),
            )
            AudioArtworkThumbnail(
                artworkUri = track.albumArtUriString,
                isPlayingTrack = isCurrent,
                modifier = Modifier.size(40.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist.ifBlank { stringResource(R.string.unknown_artist) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Close,
                    contentDescription = stringResource(R.string.remove_from_queue),
                    tint = MxMutedText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
