package dev.anilbeesetti.nextplayer.core.model

data class AudioFolder(
    val name: String,
    val path: String,
    val trackCount: Int,
    val totalDuration: Long,
    val totalSize: Long,
    val dateModified: Long,
    val tracks: List<AudioTrack>,
)
