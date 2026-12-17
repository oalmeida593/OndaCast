package com.example.data.remote

import androidx.core.text.HtmlCompat
import com.example.data.model.EpisodeItem
import com.example.data.model.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale

data class ParsedPodcastFeed(
    val show: PodcastShow,
    val episodes: List<EpisodeItem>,
)

class RssFeedParser(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun fetchAndParse(
        feedUrl: String,
        fallbackGenre: String = "Podcast",
        fallbackArtwork: String = "",
    ): ParsedPodcastFeed = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(feedUrl)
            .header("User-Agent", "OndaCast/1.0 (Android Podcast Player)")
            .build()

        val xmlBody = okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Falha ao carregar feed (${response.code})")
            }
            response.body?.string() ?: throw IllegalStateException("Feed vazio")
        }

        parseXml(
            feedUrl = feedUrl,
            xml = xmlBody,
            fallbackGenre = fallbackGenre,
            fallbackArtwork = fallbackArtwork,
        )
    }

    internal fun parseXml(
        feedUrl: String,
        xml: String,
        fallbackGenre: String = "Podcast",
        fallbackArtwork: String = "",
    ): ParsedPodcastFeed {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var channelTitle = ""
        var channelAuthor = ""
        var channelDescription = ""
        var channelArtwork = fallbackArtwork
        var channelGenre = fallbackGenre

        var inChannel = false
        var inItem = false
        var inImageTag = false

        var itemTitle = ""
        var itemDescription = ""
        var itemGuid = ""
        var itemAudioUrl = ""
        var itemArtwork = ""
        var itemPubDate = ""
        var itemDurationRaw = ""

        val episodes = mutableListOf<EpisodeItem>()
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tagName = parser.name?.lowercase(Locale.US).orEmpty()
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tagName) {
                        "channel" -> inChannel = true
                        "item" -> {
                            inItem = true
                            itemTitle = ""
                            itemDescription = ""
                            itemGuid = ""
                            itemAudioUrl = ""
                            itemArtwork = ""
                            itemPubDate = ""
                            itemDurationRaw = ""
                        }
                        "image" -> if (!inItem) inImageTag = true
                        "itunes:image" -> {
                            val href = parser.getAttributeValue(null, "href").orEmpty()
                            if (href.isNotBlank()) {
                                if (inItem) {
                                    itemArtwork = href
                                } else if (channelArtwork.isBlank()) {
                                    channelArtwork = href
                                }
                            }
                        }
                        "itunes:category" -> {
                            if (!inItem && channelGenre == fallbackGenre) {
                                val text = parser.getAttributeValue(null, "text").orEmpty()
                                if (text.isNotBlank()) channelGenre = text
                            }
                        }
                        "enclosure" -> {
                            if (inItem) {
                                val url = parser.getAttributeValue(null, "url").orEmpty()
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                if (url.isNotBlank() && (type.startsWith("audio") || type.isBlank() || itemAudioUrl.isBlank())) {
                                    itemAudioUrl = url
                                }
                            }
                        }
                        "media:content" -> {
                            if (inItem && itemAudioUrl.isBlank()) {
                                val url = parser.getAttributeValue(null, "url").orEmpty()
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                if (url.isNotBlank() && (type.startsWith("audio") || url.endsWith(".mp3", ignoreCase = true) || url.endsWith(".m4a", ignoreCase = true))) {
                                    itemAudioUrl = url
                                }
                            }
                        }
                        "title" -> {
                            val text = safeNextText(parser)
                            if (inItem) {
                                if (itemTitle.isBlank()) itemTitle = text
                            } else if (inChannel && !inImageTag && channelTitle.isBlank()) {
                                channelTitle = text
                            }
                        }
                        "itunes:author", "author", "dc:creator" -> {
                            val text = safeNextText(parser)
                            if (!inItem && inChannel && channelAuthor.isBlank()) {
                                channelAuthor = text
                            }
                        }
                        "description", "itunes:summary", "content:encoded" -> {
                            val text = safeNextText(parser)
                            if (inItem) {
                                if (itemDescription.isBlank() || tagName == "itunes:summary") {
                                    itemDescription = stripHtml(text)
                                }
                            } else if (inChannel && channelDescription.isBlank()) {
                                channelDescription = stripHtml(text)
                            }
                        }
                        "guid" -> if (inItem) itemGuid = safeNextText(parser)
                        "pubdate" -> if (inItem) itemPubDate = safeNextText(parser)
                        "itunes:duration" -> if (inItem) itemDurationRaw = safeNextText(parser)
                        "url" -> {
                            if (inImageTag && !inItem) {
                                val text = safeNextText(parser)
                                if (channelArtwork.isBlank() && text.isNotBlank()) {
                                    channelArtwork = text
                                }
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    when (tagName) {
                        "image" -> inImageTag = false
                        "item" -> {
                            if (itemAudioUrl.isNotBlank()) {
                                val cleanTitle = itemTitle.ifBlank { "Episódio sem título" }
                                val uniqueKey = "$feedUrl|${itemGuid.ifBlank { itemAudioUrl }}"
                                val epochMs = parsePubDate(itemPubDate)
                                val durationMs = parseDurationMs(itemDurationRaw)
                                episodes.add(
                                    EpisodeItem(
                                        id = sha256Short(uniqueKey),
                                        feedUrl = feedUrl,
                                        podcastTitle = channelTitle.ifBlank { "Podcast" },
                                        podcastArtworkUrl = channelArtwork,
                                        title = cleanTitle,
                                        description = itemDescription,
                                        audioUrl = itemAudioUrl,
                                        artworkUrl = itemArtwork,
                                        pubDate = formatShortDate(epochMs, itemPubDate),
                                        publishedEpochMs = epochMs,
                                        durationMs = durationMs,
                                    )
                                )
                            }
                            inItem = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val resolvedShowTitle = channelTitle.ifBlank { "Podcast RSS" }
        val normalizedEpisodes = episodes.take(60).map { ep ->
            ep.copy(
                podcastTitle = resolvedShowTitle,
                podcastArtworkUrl = channelArtwork,
            )
        }

        val show = PodcastShow(
            feedUrl = feedUrl,
            title = resolvedShowTitle,
            author = channelAuthor.ifBlank { "Criador independente" },
            description = channelDescription.ifBlank { "Feed RSS conectado ao OndaCast." },
            artworkUrl = channelArtwork,
            genre = channelGenre,
        )

        return ParsedPodcastFeed(show = show, episodes = normalizedEpisodes)
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun parseDurationMs(raw: String): Long {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return 0L
        val parts = cleaned.split(":").mapNotNull { it.trim().toLongOrNull() }
        val totalSeconds = when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
        return (totalSeconds * 1000L).coerceAtLeast(0L)
    }

    private fun parsePubDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (pattern in formats) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(raw.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return 0L
    }

    private fun formatShortDate(epochMs: Long, fallbackRaw: String): String {
        if (epochMs <= 0L) return fallbackRaw.take(16)
        return SimpleDateFormat("dd MMM yyyy", Locale.forLanguageTag("pt-BR")).format(epochMs)
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}
