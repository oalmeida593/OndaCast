package com.example.data.model

const val SHORT_AUDIO_THRESHOLD_MS: Long = 10L * 60L * 1000L

data class PodcastShow(
    val feedUrl: String,
    val title: String,
    val author: String,
    val description: String,
    val artworkUrl: String,
    val genre: String,
    val isSubscribed: Boolean = false,
)

data class EpisodeItem(
    val id: String,
    val feedUrl: String,
    val podcastTitle: String,
    val podcastArtworkUrl: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val artworkUrl: String,
    val pubDate: String,
    val publishedEpochMs: Long,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val queuedOrder: Int? = null,
    val lastPlayedAt: Long = 0L,
    val isLocal: Boolean = false,
    val trackNumber: Int = 0,
    val isShortAudio: Boolean = durationMs in 1L until SHORT_AUDIO_THRESHOLD_MS,
) {
    val effectiveArtworkUrl: String
        get() = artworkUrl.ifBlank { podcastArtworkUrl }

    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class LocalFolderBook(
    val treeUri: String,
    val title: String,
    val author: String,
    val coverUri: String,
    val trackCount: Int,
    val audiobookTrackCount: Int,
    val shortTrackCount: Int,
    val totalDurationMs: Long,
    val lastTrackId: String?,
    val lastTrackTitle: String?,
    val lastPlayedAt: Long,
    val addedAt: Long,
)
