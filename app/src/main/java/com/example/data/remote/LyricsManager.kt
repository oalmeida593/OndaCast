package com.example.data.remote

import android.content.Context
import com.example.data.model.DEVICE_MUSIC_FEED_KEY
import com.example.data.model.EpisodeItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class LyricsResult(
    val trackName: String,
    val artistName: String,
    val syncedLines: List<LyricLine>,
    val plainLyrics: String,
    val fromCache: Boolean = false,
) {
    val hasSynced: Boolean get() = syncedLines.isNotEmpty()
    val hasAny: Boolean get() = hasSynced || plainLyrics.isNotBlank()
}

sealed interface LyricsOutcome {
    data class Found(val lyrics: LyricsResult) : LyricsOutcome
    data object NotFound : LyricsOutcome
    data class Failed(val message: String) : LyricsOutcome
}

/**
 * Letra sincronizada via LRCLIB (lrclib.net), API publica e gratuita,
 * sem chave. Cache em arquivo no aparelho: depois da primeira busca a
 * letra funciona offline. Tudo fora da thread principal.
 */
class LyricsManager(context: Context) {

    private val cacheDir = File(context.filesDir, "lyrics")
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchForEpisode(
        episode: EpisodeItem,
        forceRefresh: Boolean = false,
        overrideTitle: String? = null,
        overrideArtist: String? = null,
    ): LyricsOutcome = withContext(Dispatchers.IO) {
        val (parsedTitle, parsedArtist) = parseTitleArtist(episode)
        val title = overrideTitle?.trim()?.takeIf { it.isNotBlank() } ?: parsedTitle
        val artist = overrideArtist?.trim() ?: parsedArtist
        if (title.isBlank()) return@withContext LyricsOutcome.NotFound

        val cacheKey = cacheKey(episode.id, title, artist)
        if (!forceRefresh) {
            readCache(cacheKey)?.let { return@withContext LyricsOutcome.Found(it) }
        }

        val durationSec = (episode.durationMs / 1000L).toInt()
        try {
            // 1) Casamento exato por titulo + artista + duracao.
            if (artist.isNotBlank() && durationSec > 0) {
                getExact(title, artist, durationSec)?.let { result ->
                    if (result.hasAny) {
                        writeCache(cacheKey, result)
                        return@withContext LyricsOutcome.Found(result)
                    }
                }
            }
            // 2) Busca livre; escolhe o melhor candidato (sincronizada
            // primeiro, duracao mais perto da faixa).
            val found = search(title, artist, durationSec)
            if (found != null && found.hasAny) {
                writeCache(cacheKey, found)
                LyricsOutcome.Found(found)
            } else {
                LyricsOutcome.NotFound
            }
        } catch (e: IOException) {
            // Sem internet ou servidor fora: tenta o cache mesmo forcando,
            // senao avisa sem travar o player.
            readCache(cacheKey)?.let { return@withContext LyricsOutcome.Found(it) }
            LyricsOutcome.Failed(
                "Sem conexão para buscar a letra. Verifique a internet e tente de novo."
            )
        } catch (e: Exception) {
            readCache(cacheKey)?.let { return@withContext LyricsOutcome.Found(it) }
            LyricsOutcome.Failed("Não foi possível buscar a letra agora.")
        }
    }

    private fun getExact(title: String, artist: String, durationSec: Int): LyricsResult? {
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("album_name", "")
            .addQueryParameter("duration", durationSec.toString())
            .build()
        val body = httpGet(url.toString()) ?: return null
        return parseRecord(JSONObject(body))
    }

    private fun search(title: String, artist: String, durationSec: Int): LyricsResult? {
        val builder = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
        if (artist.isNotBlank()) builder.addQueryParameter("artist_name", artist)
        val body = httpGet(builder.build().toString()) ?: return null
        val array = JSONArray(body)
        var best: LyricsResult? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until array.length()) {
            val record = array.optJSONObject(i) ?: continue
            val result = parseRecord(record) ?: continue
            if (!result.hasAny) continue
            var score = 0
            if (result.hasSynced) score += 100
            val recordDuration = record.optDouble("duration", 0.0)
            if (durationSec > 0 && recordDuration > 0) {
                val diff = abs(recordDuration - durationSec).toInt()
                score += when {
                    diff <= 2 -> 50
                    diff <= 5 -> 30
                    diff <= 15 -> 10
                    else -> -diff
                }
            }
            if (artist.isNotBlank() &&
                result.artistName.equals(artist, ignoreCase = true)
            ) score += 20
            if (score > bestScore) {
                bestScore = score
                best = result
            }
        }
        return best
    }

    private fun httpGet(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OndaCast Android (letra sincronizada)")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string()
        }
    }

    private fun parseRecord(json: JSONObject): LyricsResult? {
        if (json.optBoolean("instrumental", false)) return null
        val synced = json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        return LyricsResult(
            trackName = json.optString("trackName"),
            artistName = json.optString("artistName"),
            syncedLines = synced?.let { parseLrc(it) } ?: emptyList(),
            plainLyrics = plain ?: synced?.let { stripLrcTimestamps(it) } ?: "",
        )
    }

    // ---------- cache local ----------

    private fun cacheKey(episodeId: String, title: String, artist: String): String {
        val raw = "$episodeId|${title.lowercase()}|${artist.lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun readCache(key: String): LyricsResult? {
        val file = File(cacheDir, "$key.json")
        if (!file.isFile) return null
        return try {
            val json = JSONObject(file.readText())
            val synced = json.optString("syncedLyrics").takeIf { it.isNotBlank() }
            LyricsResult(
                trackName = json.optString("trackName"),
                artistName = json.optString("artistName"),
                syncedLines = synced?.let { parseLrc(it) } ?: emptyList(),
                plainLyrics = json.optString("plainLyrics"),
                fromCache = true,
            ).takeIf { it.hasAny }
        } catch (e: Exception) {
            null
        }
    }

    private fun writeCache(key: String, result: LyricsResult) {
        try {
            cacheDir.mkdirs()
            val syncedText = result.syncedLines.joinToString("\n") { line ->
                val totalSec = line.timeMs / 1000
                "[%02d:%02d.%02d]%s".format(
                    totalSec / 60, totalSec % 60, (line.timeMs % 1000) / 10, line.text,
                )
            }
            val json = JSONObject()
                .put("trackName", result.trackName)
                .put("artistName", result.artistName)
                .put("syncedLyrics", syncedText)
                .put("plainLyrics", result.plainLyrics)
            File(cacheDir, "$key.json").writeText(json.toString())
        } catch (e: Exception) {
            // Cache e so otimizacao: falhar aqui nao pode quebrar a letra.
        }
    }

    companion object {
        /** Musica de verdade: pasta de musicas ou audio curto. Podcast e
         * audiolivro (longos, outra origem) nao buscam letra sozinhos. */
        fun looksLikeMusic(episode: EpisodeItem): Boolean =
            !episode.isLiveNewsBulletin && (episode.feedUrl == DEVICE_MUSIC_FEED_KEY || episode.isShortAudio)

        private val genericFolders = setOf(
            "ytdlp-android", "quick share", "download", "downloads",
            "music", "musicas", "músicas", "podcasts", "whatsapp audio",
        )

        /** Titulo costuma vir "Artista - Musica (official video).m4a" e o
         * podcastTitle e a pasta. Limpa os dois para casar no LRCLIB. */
        fun parseTitleArtist(episode: EpisodeItem): Pair<String, String> {
            var title = episode.title
                .replace(Regex("""\.(mp3|m4a|aac|ogg|opus|flac|wav)$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\((official|video|audio|lyric|lyrics|clipe|ao vivo|live)[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\[(official|video|audio|lyric|lyrics)[^]]*]""", RegexOption.IGNORE_CASE), "")
                .trim()
            var artist = episode.podcastTitle.trim()
            if (artist.lowercase() in genericFolders) artist = ""
            val dash = title.indexOf(" - ")
            if (dash > 0) {
                val maybeArtist = title.substring(0, dash).trim()
                val maybeTitle = title.substring(dash + 3).trim()
                if (maybeTitle.isNotBlank()) {
                    if (artist.isBlank()) artist = maybeArtist
                    title = maybeTitle
                }
            }
            title = title.replace(Regex("""\s+"""), " ").trim(' ', '-', '–')
            return title to artist
        }

        private val lrcLine = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

        fun parseLrc(lrc: String): List<LyricLine> {
            val lines = mutableListOf<LyricLine>()
            for (raw in lrc.lineSequence()) {
                val matches = lrcLine.findAll(raw).toList()
                if (matches.isEmpty()) continue
                val text = raw.substring(matches.last().range.last + 1).trim()
                for (match in matches) {
                    val min = match.groupValues[1].toLongOrNull() ?: continue
                    val sec = match.groupValues[2].toLongOrNull() ?: continue
                    val frac = match.groupValues[3]
                    val fracMs = when (frac.length) {
                        0 -> 0L
                        1 -> frac.toLong() * 100
                        2 -> frac.toLong() * 10
                        else -> frac.take(3).toLong()
                    }
                    lines += LyricLine(min * 60_000 + sec * 1000 + fracMs, text)
                }
            }
            return lines.sortedBy { it.timeMs }
        }

        fun stripLrcTimestamps(lrc: String): String =
            lrc.lineSequence()
                .map { it.replace(lrcLine, "").trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
    }
}
