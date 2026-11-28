package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.model.AudioTrack
import dev.anilbeesetti.nextplayer.core.model.AudioTrackDetails
import kotlinx.coroutines.flow.Flow

interface AudioRepository {
    fun observeAudioTracks(): Flow<List<AudioTrack>>
    suspend fun fetchAudioTracks(): List<AudioTrack>
    suspend fun getAudioTrackByUri(uri: String): AudioTrack?
    suspend fun getAudioTrackDetails(track: AudioTrack): AudioTrackDetails
}
