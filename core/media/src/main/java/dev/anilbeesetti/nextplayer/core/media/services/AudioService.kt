package dev.anilbeesetti.nextplayer.core.media.services

import android.net.Uri
import kotlinx.coroutines.flow.Flow

interface AudioService {
    fun observeAudioTracks(): Flow<List<MediaAudio>>
    suspend fun fetchAudioTracks(): List<MediaAudio>
    suspend fun findAudioTrack(uri: Uri): MediaAudio?
}
