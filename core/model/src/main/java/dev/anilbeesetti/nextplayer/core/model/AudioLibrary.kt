package dev.anilbeesetti.nextplayer.core.model

data class AudioLibrary(
    val tracks: List<AudioTrack> = emptyList(),
    val albums: List<AudioAlbum> = emptyList(),
    val folders: List<AudioFolder> = emptyList(),
)
