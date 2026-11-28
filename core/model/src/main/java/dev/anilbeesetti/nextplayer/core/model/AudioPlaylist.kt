package dev.anilbeesetti.nextplayer.core.model

data class AudioPlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val createdAt: Long,
)

data class AudioPlaylist(
    val id: Long,
    val name: String,
    val trackUris: List<String>,
    val createdAt: Long,
)

data class AudioTrackDetails(
    val track: AudioTrack,
    val format: String? = null,
    val codecName: String? = null,
    val bitrate: Long = 0L,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val channelLayout: String? = null,
)

enum class AudioSort {
    TITLE,
    RECENTLY_ADDED,
    DURATION,
    ARTIST,
}

enum class AudioRepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class SleepTimerMode {
    OFF,
    MINUTES_15,
    MINUTES_30,
    MINUTES_45,
    MINUTES_60,
    END_OF_TRACK,
}
