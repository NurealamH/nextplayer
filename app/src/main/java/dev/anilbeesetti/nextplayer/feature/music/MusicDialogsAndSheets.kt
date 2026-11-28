package dev.anilbeesetti.nextplayer.feature.music

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.model.AudioPlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.AudioTrackDetails
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.core.ui.theme.MxRedBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackContextBottomSheet(
    track: AudioTrack,
    isFavorite: Boolean,
    isInsidePlaylist: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToPrivateFolder: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 20.dp,
                        vertical = 10.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AudioArtworkThumbnail(
                    artworkUri = track.albumArtUriString,
                    modifier = Modifier.size(48.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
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
            }
            HorizontalDivider(color = MxElevatedCard)

            SheetActionRow(
                icon = NextIcons.Playlist,
                label = stringResource(R.string.play_next),
                onClick = onPlayNext,
            )
            SheetActionRow(
                icon = NextIcons.QueueMusic,
                label = stringResource(R.string.add_to_queue),
                onClick = onAddToQueue,
            )
            SheetActionRow(
                icon = NextIcons.PlaylistAdd,
                label = stringResource(R.string.add_to_playlist),
                onClick = onAddToPlaylist,
            )
            SheetActionRow(
                icon = if (isFavorite) NextIcons.Favorite else NextIcons.FavoriteBorder,
                iconTint = if (isFavorite) MxRedBadge else Color.White,
                label = stringResource(
                    if (isFavorite) R.string.unfavorite else R.string.favorite,
                ),
                onClick = onToggleFavorite,
            )
            if (isInsidePlaylist && onRemoveFromPlaylist != null) {
                SheetActionRow(
                    icon = NextIcons.Close,
                    label = stringResource(R.string.remove_from_playlist),
                    onClick = onRemoveFromPlaylist,
                )
            }
            SheetActionRow(
                icon = NextIcons.Lock,
                label = stringResource(R.string.move_to_private_folder),
                onClick = onMoveToPrivateFolder,
            )
            SheetActionRow(
                icon = NextIcons.Share,
                label = stringResource(R.string.share),
                onClick = onShare,
            )
            SheetActionRow(
                icon = NextIcons.Delete,
                iconTint = MxRedBadge,
                textColor = MxRedBadge,
                label = stringResource(R.string.delete),
                onClick = onDelete,
            )
            SheetActionRow(
                icon = NextIcons.Info,
                label = stringResource(R.string.track_details),
                onClick = onDetails,
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = Color.White,
    textColor: Color = Color.White,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                horizontal = 20.dp,
                vertical = 13.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToPlaylistBottomSheet(
    playlists: List<AudioPlaylistSummary>,
    onSelectPlaylist: (Long) -> Unit,
    onCreateNewClick: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                text = stringResource(R.string.add_to_playlist),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(
                    horizontal = 20.dp,
                    vertical = 8.dp,
                ),
            )
            HorizontalDivider(color = MxElevatedCard)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCreateNewClick)
                    .padding(
                        horizontal = 20.dp,
                        vertical = 14.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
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
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (playlists.isNotEmpty()) {
                HorizontalDivider(color = MxElevatedCard)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    items(
                        items = playlists,
                        key = { it.id },
                    ) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylist(playlist.id) }
                                .padding(
                                    horizontal = 20.dp,
                                    vertical = 12.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MxElevatedCard),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = NextIcons.Playlist,
                                    contentDescription = null,
                                    tint = Color.White,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyLarge,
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistNameDialog(
    title: String,
    initialName: String = "",
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val isValid = name.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
        title = {
            Text(
                text = title,
                color = Color.White,
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.playlist_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = isValid,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun DeletePlaylistDialog(
    playlistName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
        title = {
            Text(
                text = stringResource(R.string.delete_playlist),
                color = Color.White,
            )
        },
        text = {
            Text(
                text = stringResource(
                    R.string.delete_playlist_confirmation,
                    playlistName,
                ),
                color = MxMutedText,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.delete),
                    color = MxRedBadge,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun DeleteTracksDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
        title = {
            Text(
                text = stringResource(R.string.delete),
                color = Color.White,
            )
        },
        text = {
            Text(
                text = pluralStringResource(
                    R.plurals.delete_tracks_confirmation,
                    count,
                    count,
                ),
                color = MxMutedText,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.delete),
                    color = MxRedBadge,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun AudioTrackDetailsDialog(
    details: AudioTrackDetails,
    isLoading: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val track = details.track
    val pathValue = track.path.ifBlank { track.uriString }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MxCardSurface,
        title = {
            Text(
                text = track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                DetailRow(
                    label = stringResource(R.string.title),
                    value = track.title,
                )
                DetailRow(
                    label = stringResource(R.string.artist),
                    value = track.artist.ifBlank { stringResource(R.string.unknown_artist) },
                )
                DetailRow(
                    label = stringResource(R.string.album),
                    value = track.album.ifBlank { stringResource(R.string.unknown_album) },
                )
                DetailRow(
                    label = stringResource(R.string.file_path),
                    value = pathValue,
                )
                DetailRow(
                    label = stringResource(R.string.duration),
                    value = Utils.formatDurationMillis(track.duration),
                )
                DetailRow(
                    label = stringResource(R.string.size),
                    value = Utils.formatFileSize(track.size),
                )
                DetailRow(
                    label = stringResource(R.string.format),
                    value = details.format ?: track.mimeType,
                )
                details.codecName?.let { codec ->
                    DetailRow(
                        label = stringResource(R.string.codec),
                        value = codec,
                    )
                }
                Utils.formatBitrate(details.bitrate)?.let { bitrate ->
                    DetailRow(
                        label = stringResource(R.string.bitrate),
                        value = bitrate,
                    )
                }
                if (details.sampleRate > 0) {
                    DetailRow(
                        label = stringResource(R.string.sample_rate),
                        value = "${details.sampleRate} Hz",
                    )
                }
                if (details.channels > 0) {
                    val channelDesc = details.channelLayout?.takeIf { it.isNotBlank() }
                        ?: "${details.channels}"
                    DetailRow(
                        label = stringResource(R.string.channels),
                        value = channelDesc,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.okay))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText(
                            "path",
                            pathValue,
                        ),
                    )
                    Toast.makeText(
                        context,
                        R.string.path_copied,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            ) {
                Icon(
                    imageVector = NextIcons.Copy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.copy_path))
            }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MxMutedText,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
