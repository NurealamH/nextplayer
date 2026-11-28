package dev.anilbeesetti.nextplayer.core.data.mappers

import dev.anilbeesetti.nextplayer.core.media.services.MediaAudio
import dev.anilbeesetti.nextplayer.core.model.AudioTrack

fun MediaAudio.toAudioTrack(): AudioTrack = AudioTrack(
    id = id,
    uriString = uri.toString(),
    path = path,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    albumArtUriString = albumArtUri?.toString().orEmpty(),
    parentPath = parentPath,
    folderName = folderName,
    displayName = displayName,
    duration = duration,
    size = size,
    dateModified = dateModified,
    dateAdded = dateAdded,
    mimeType = mimeType,
)
