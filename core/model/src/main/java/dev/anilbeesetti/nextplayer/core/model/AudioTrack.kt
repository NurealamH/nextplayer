package dev.anilbeesetti.nextplayer.core.model

data class AudioTrack(
    val id: Long,
    val uriString: String,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUriString: String,
    val parentPath: String,
    val folderName: String,
    val displayName: String,
    val duration: Long,
    val size: Long,
    val dateModified: Long,
    val dateAdded: Long,
    val mimeType: String,
) {
    companion object {
        val sample = AudioTrack(
            id = 1L,
            uriString = "content://media/external/audio/media/1",
            path = "/storage/emulated/0/Music/Track.mp3",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            albumId = 10L,
            albumArtUriString = "",
            parentPath = "/storage/emulated/0/Music",
            folderName = "Music",
            displayName = "Track.mp3",
            duration = 243_000L,
            size = 8_400_000L,
            dateModified = 1_700_000_000L,
            dateAdded = 1_700_000_000L,
            mimeType = "audio/mpeg",
        )
    }
}
