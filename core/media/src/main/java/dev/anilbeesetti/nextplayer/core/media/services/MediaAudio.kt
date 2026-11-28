package dev.anilbeesetti.nextplayer.core.media.services

import android.net.Uri

data class MediaAudio(
    val id: Long,
    val uri: Uri,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUri: Uri?,
    val parentPath: String,
    val folderName: String,
    val displayName: String,
    val duration: Long,
    val size: Long,
    val dateModified: Long,
    val dateAdded: Long,
    val mimeType: String,
)
