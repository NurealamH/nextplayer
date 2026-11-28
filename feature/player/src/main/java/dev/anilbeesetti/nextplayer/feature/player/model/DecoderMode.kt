package dev.anilbeesetti.nextplayer.feature.player.model

import dev.anilbeesetti.nextplayer.core.model.DecoderPreference
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode as NextDecoderMode

/** Extraction and decoder preferences presented by MXPro. */
enum class DecoderMode {
    AUTO,
    HARDWARE,
    HW_PLUS,
    FFMPEG,
    ;

    val systemDecoderMode: NextDecoderMode
        get() = when (this) {
            AUTO -> NextDecoderMode.AUTO
            HARDWARE, HW_PLUS -> NextDecoderMode.SYSTEM
            FFMPEG -> NextDecoderMode.FFMPEG
        }
}

internal fun NextDecoderMode.playerMode(): DecoderMode = when (this) {
    NextDecoderMode.AUTO -> DecoderMode.AUTO
    NextDecoderMode.FFMPEG -> DecoderMode.FFMPEG
    else -> DecoderMode.HARDWARE
}

fun DecoderMode.toPreference(): DecoderPreference = when (this) {
    DecoderMode.AUTO -> DecoderPreference.AUTO
    DecoderMode.HARDWARE -> DecoderPreference.HARDWARE
    DecoderMode.HW_PLUS -> DecoderPreference.HW_PLUS
    DecoderMode.FFMPEG -> DecoderPreference.FFMPEG
}

fun DecoderPreference.toDecoderMode(): DecoderMode = when (this) {
    DecoderPreference.AUTO -> DecoderMode.AUTO
    DecoderPreference.HARDWARE -> DecoderMode.HARDWARE
    DecoderPreference.HW_PLUS -> DecoderMode.HW_PLUS
    DecoderPreference.FFMPEG -> DecoderMode.FFMPEG
}
