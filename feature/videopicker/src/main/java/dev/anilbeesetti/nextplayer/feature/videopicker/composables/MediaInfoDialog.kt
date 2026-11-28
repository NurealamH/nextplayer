package dev.anilbeesetti.nextplayer.feature.videopicker.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaInfoDialog(mediaInfo: MediaInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fullPath = remember(mediaInfo.video) {
        mediaInfo.video.path.ifBlank { mediaInfo.video.parentPath }
    }
    val modifiedText = remember(mediaInfo.video.dateModified) {
        formatTimestamp(mediaInfo.video.dateModified)
    }

    if (isTv) {
        LaunchedEffect(key1 = Unit) { runCatching { focusRequester.requestFocus() } }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Black,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PropertiesHeader(
                title = mediaInfo.video.displayName,
                subtitle = stringResource(R.string.properties),
                pathToCopy = fullPath,
                onCopyPath = {
                    copyPathToClipboard(
                        context = context,
                        path = fullPath,
                    )
                },
            )

            HorizontalDivider(color = MxElevatedCard)

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(state = scrollState)
                    .thenIf(condition = isTv) {
                        focusRequester(focusRequester = focusRequester)
                            .focusable()
                            .onKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                val amount =
                                    (scrollState.viewportSize * 0.8f).takeIf { it > 0f } ?: 400f
                                when (event.key) {
                                    Key.DirectionDown -> if (scrollState.canScrollForward) {
                                        scope.launch { scrollState.animateScrollBy(value = amount) }
                                        true
                                    } else {
                                        false
                                    }

                                    Key.DirectionUp -> if (scrollState.canScrollBackward) {
                                        scope.launch {
                                            scrollState.animateScrollBy(value = -amount)
                                        }
                                        true
                                    } else {
                                        false
                                    }

                                    else -> false
                                }
                            }
                    },
            ) {
                PropertiesSectionCard(title = stringResource(R.string.file)) {
                    PropertyRow(
                        label = stringResource(id = R.string.file),
                        value = mediaInfo.video.nameWithExtension,
                    )
                    PropertyRow(
                        label = stringResource(id = R.string.full_path),
                        value = fullPath,
                    )
                    PropertyRow(
                        label = stringResource(id = R.string.size),
                        value = mediaInfo.video.formattedFileSize,
                    )
                    PropertyRow(
                        label = stringResource(id = R.string.duration),
                        value = mediaInfo.video.formattedDuration,
                    )
                    modifiedText?.let {
                        PropertyRow(
                            label = stringResource(id = R.string.date_modified),
                            value = it,
                        )
                    }
                    mediaInfo.video.format?.let {
                        PropertyRow(
                            label = stringResource(id = R.string.format),
                            value = it,
                        )
                    }
                    if (mediaInfo.videoStream == null &&
                        mediaInfo.video.width > 0 &&
                        mediaInfo.video.height > 0
                    ) {
                        PropertyRow(
                            label = stringResource(id = R.string.resolution),
                            value = "${mediaInfo.video.width} x ${mediaInfo.video.height}",
                        )
                    }
                }

                mediaInfo.videoStream?.let { videoStream ->
                    PropertiesSectionCard(title = stringResource(id = R.string.video_track)) {
                        videoStream.title?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.title),
                                value = it,
                            )
                        }
                        PropertyRow(
                            label = stringResource(id = R.string.codec),
                            value = videoStream.codecName,
                        )
                        PropertyRow(
                            label = stringResource(id = R.string.resolution),
                            value = "${videoStream.frameWidth} x ${videoStream.frameHeight}",
                        )
                        PropertyRow(
                            label = stringResource(id = R.string.frame_rate),
                            value = "${videoStream.frameRate.toInt()} fps",
                        )
                        Utils.formatBitrate(videoStream.bitRate)?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.bitrate),
                                value = it,
                            )
                        }
                    }
                }

                mediaInfo.audioStreams.forEachIndexed { index, audioStream ->
                    PropertiesSectionCard(
                        title = "${stringResource(id = R.string.audio_track)} #${index + 1}",
                    ) {
                        audioStream.title?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.title),
                                value = it,
                            )
                        }
                        PropertyRow(
                            label = stringResource(id = R.string.codec),
                            value = audioStream.codecName,
                        )
                        PropertyRow(
                            label = stringResource(id = R.string.sample_rate),
                            value = "${audioStream.sampleRate} Hz",
                        )
                        PropertyRow(
                            label = stringResource(id = R.string.sample_format),
                            value = audioStream.sampleFormat.toString(),
                        )
                        Utils.formatBitrate(audioStream.bitRate)?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.bitrate),
                                value = it,
                            )
                        }
                        PropertyRow(
                            label = stringResource(id = R.string.channels),
                            value = audioStream.channelLayout ?: audioStream.channels.toString(),
                        )
                        Utils.formatLanguage(audioStream.language)?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.language),
                                value = it,
                            )
                        }
                    }
                }

                mediaInfo.subtitleStreams.forEachIndexed { index, subtitleStream ->
                    PropertiesSectionCard(
                        title = "${stringResource(id = R.string.subtitle_track)} #${index + 1}",
                    ) {
                        subtitleStream.title?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.title),
                                value = it,
                            )
                        }
                        PropertyRow(
                            label = stringResource(id = R.string.codec),
                            value = subtitleStream.codecName,
                        )
                        Utils.formatLanguage(subtitleStream.language)?.let {
                            PropertyRow(
                                label = stringResource(id = R.string.language),
                                value = it,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderInfoDialog(folder: Folder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modifiedText = remember(folder.dateModified) {
        formatTimestamp(folder.dateModified)
    }
    val contentsText = buildString {
        if (folder.foldersCount > 0) {
            append("${folder.foldersCount} ")
            append(
                stringResource(
                    id = R.string.folder.takeIf { folder.foldersCount == 1 } ?: R.string.folders,
                ),
            )
            if (folder.videosCount > 0) append(", ")
        }
        if (folder.videosCount > 0 || folder.foldersCount == 0) {
            append("${folder.videosCount} ")
            append(
                stringResource(
                    id = R.string.video.takeIf { folder.videosCount == 1 } ?: R.string.videos,
                ),
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Black,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PropertiesHeader(
                title = folder.name,
                subtitle = stringResource(R.string.properties),
                pathToCopy = folder.path,
                onCopyPath = {
                    copyPathToClipboard(
                        context = context,
                        path = folder.path,
                    )
                },
            )

            HorizontalDivider(color = MxElevatedCard)

            PropertiesSectionCard(title = stringResource(R.string.folder)) {
                PropertyRow(
                    label = stringResource(id = R.string.full_path),
                    value = folder.path,
                )
                PropertyRow(
                    label = stringResource(id = R.string.folder_contents),
                    value = contentsText,
                )
                PropertyRow(
                    label = stringResource(id = R.string.total_size),
                    value = Utils.formatFileSize(folder.totalSize),
                )
                if (folder.totalDuration > 0L) {
                    PropertyRow(
                        label = stringResource(id = R.string.duration),
                        value = Utils.formatDurationMillis(folder.totalDuration),
                    )
                }
                modifiedText?.let {
                    PropertyRow(
                        label = stringResource(id = R.string.date_modified),
                        value = it,
                    )
                }
            }
        }
    }
}

@Composable
private fun PropertiesHeader(
    title: String,
    subtitle: String,
    pathToCopy: String,
    onCopyPath: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pathToCopy.isNotBlank()) {
            FilledTonalButton(
                onClick = onCopyPath,
                contentPadding = PaddingValues(
                    horizontal = 12.dp,
                    vertical = 8.dp,
                ),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MxCardSurface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Icon(
                    imageVector = NextIcons.Copy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.copy_path),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PropertiesSectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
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

private fun formatTimestamp(rawTimestamp: Long): String? {
    if (rawTimestamp <= 0L) return null
    val millis = if (rawTimestamp > 10_000_000_000L) rawTimestamp else rawTimestamp * 1000L
    return DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM,
        DateFormat.SHORT,
    ).format(Date(millis))
}

private fun copyPathToClipboard(context: Context, path: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(
        ClipData.newPlainText(
            "path",
            path,
        ),
    )
    Toast.makeText(
        context,
        R.string.path_copied,
        Toast.LENGTH_SHORT,
    ).show()
}
