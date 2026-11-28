package dev.anilbeesetti.nextplayer.core.model

data class AudioAlbum(
    val albumId: Long,
    val name: String,
    val artist: String,
    val albumArtUriString: String,
    val trackCount: Int,
    val totalDuration: Long,
    val tracks: List<AudioTrack>,
)
