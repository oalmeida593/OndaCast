package com.example.data.model

import androidx.compose.runtime.Immutable

const val SHORT_AUDIO_THRESHOLD_MS: Long = 10L * 60L * 1000L
const val AUDIOBOOK_LONG_DURATION_MS: Long = 45L * 60L * 1000L
const val DEVICE_AUDIOBOOK_FEED_KEY: String = "device://scanned_audiobooks"
const val DEVICE_PODCAST_FEED_KEY: String = "device://scanned_podcasts"
const val DEVICE_MUSIC_FEED_KEY: String = "device://scanned_music"
const val LIVE_NEWS_BULLETIN_FEED_KEY: String = "ondacast://live_news_bulletins"

@Immutable
data class PodcastShow(
    val feedUrl: String,
    val title: String,
    val author: String,
    val description: String,
    val artworkUrl: String,
    val genre: String,
    val isSubscribed: Boolean = false,
    val isFavorite: Boolean = false,
)

@Immutable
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
    val isFavorite: Boolean = false,
    val relativePath: String = "",
) {
    val effectiveArtworkUrl: String
        get() = artworkUrl.ifBlank { podcastArtworkUrl }

    val isLiveNewsBulletin: Boolean
        get() = feedUrl == LIVE_NEWS_BULLETIN_FEED_KEY

    val isAudiobookTrack: Boolean
        get() = !isShortAudio && (
            feedUrl == DEVICE_AUDIOBOOK_FEED_KEY ||
                (!feedUrl.startsWith("http", ignoreCase = true) &&
                    feedUrl != DEVICE_PODCAST_FEED_KEY &&
                    feedUrl != DEVICE_MUSIC_FEED_KEY &&
                    feedUrl != LIVE_NEWS_BULLETIN_FEED_KEY)
            )

    // Audio menor que 10 min nao salva nem retoma posicao: sempre comeca do inicio.
    val savesPlaybackPosition: Boolean
        get() = durationMs !in 1L until SHORT_AUDIO_THRESHOLD_MS

    val progressFraction: Float
        get() = if (savesPlaybackPosition && durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

@Immutable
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
    val isFavorite: Boolean = false,
)

@Immutable
data class PlaylistItem(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUri: String = "",
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Immutable
data class SystemTargetFolder(
    val treeUri: String,
    val displayName: String,
)
