package dev.anilbeesetti.nextplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DecoderPreference {
    AUTO,
    HARDWARE,
    HW_PLUS,
    FFMPEG,
}
