package dev.anilbeesetti.nextplayer.core.data.repository

import android.content.Context
import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.core.data.mappers.toAudioTrack
import dev.anilbeesetti.nextplayer.core.media.services.AudioService
import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.AudioTrackDetails
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Factory

@Factory
class LocalAudioRepository(private val audioService: AudioService, private val context: Context) :
    AudioRepository {

    override fun observeAudioTracks(): Flow<List<AudioTrack>> =
        audioService.observeAudioTracks().map { tracks ->
            tracks.map { it.toAudioTrack() }
        }

    override suspend fun fetchAudioTracks(): List<AudioTrack> =
        audioService.fetchAudioTracks().map { it.toAudioTrack() }

    override suspend fun getAudioTrackByUri(uri: String): AudioTrack? =
        audioService.findAudioTrack(uri = uri.toUri())?.toAudioTrack()

    override suspend fun getAudioTrackDetails(track: AudioTrack): AudioTrackDetails =
        withContext(Dispatchers.IO) {
            val mediaInfo = runCatching {
                MediaInfoBuilder().from(
                    context = context,
                    uri = track.uriString.toUri(),
                ).build()
            }.getOrNull()
            try {
                val primaryStream = mediaInfo?.audioStreams?.firstOrNull()
                AudioTrackDetails(
                    track = track,
                    format = mediaInfo?.format,
                    codecName = primaryStream?.codecName,
                    bitrate = primaryStream?.bitRate ?: 0L,
                    sampleRate = primaryStream?.sampleRate ?: 0,
                    channels = primaryStream?.channels ?: 0,
                    channelLayout = primaryStream?.channelLayout,
                )
            } finally {
                mediaInfo?.release()
            }
        }
}
