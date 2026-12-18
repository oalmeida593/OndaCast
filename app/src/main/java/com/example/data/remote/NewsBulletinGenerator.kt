package com.example.data.remote

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.core.text.HtmlCompat
import com.example.R
import com.example.data.model.AI_NEWS_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.PodcastShow
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "NewsBulletinGenerator"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val TTS_TIMEOUT_MS = 45_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:429|503|504)\b""")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(?:400|401|403)\b""")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)
private val SAMPLE_RATE_REGEX = Regex("""rate\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)

enum class NewsBulletinStage {
    FETCHING_NEWS,
    WRITING_SCRIPT,
    SYNTHESIZING_AUDIO,
}

data class BulletinVoiceOption(
    val id: String,
    val label: String,
    val subtitle: String,
)

data class NewsHeadline(
    val title: String,
    val source: String,
    val pubDate: String,
    val snippet: String = "",
)

data class GeneratedNewsBulletin(
    val episode: EpisodeItem,
    val topic: String,
    val summary: String,
    val script: String,
    val headlines: List<NewsHeadline>,
)

private data class StructuredBulletinScript(
    val episodeTitle: String,
    val summary: String,
    val narrationScript: String,
    val highlights: List<String>,
)

class NewsBulletinGenerator(
    context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val appContext = context.applicationContext
    private val bulletinsDir = File(appContext.filesDir, "ai_bulletins")

    private val scriptSchema = Schema.obj(
        properties = mapOf(
            "episodeTitle" to Schema.string(description = "Título curto e jornalístico para o episódio de boletim em português"),
            "summary" to Schema.string(description = "Resumo breve em 2 a 3 frases sobre as principais notícias do boletim"),
            "narrationScript" to Schema.string(description = "Roteiro natural de locução de podcast em português do Brasil, pronto para ser lido em voz alta, entre 100 e 160 palavras, sem markdown ou marcações"),
            "highlights" to Schema.array(
                items = Schema.string(),
                description = "Lista com as 3 a 5 manchetes principais resumidas",
            ),
        ),
    )

    private fun createScriptConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scriptSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryScriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createScriptConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackScriptModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createScriptConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val ttsModelsByVoice = ConcurrentHashMap<String, GenerativeModel>()

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateTtsModel(voiceId: String): GenerativeModel {
        val safeVoice = AVAILABLE_VOICES.firstOrNull { it.id == voiceId }?.id ?: DEFAULT_VOICE_ID
        return ttsModelsByVoice.getOrPut(safeVoice) {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.1-flash-tts-preview",
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(
                        voice = Voice(safeVoice),
                        languageCode = "pt-BR",
                    )
                },
            )
        }
    }

    fun defaultShow(): PodcastShow {
        val artUri = "android.resource://${appContext.packageName}/${R.drawable.img_podcast_studio_1797188983461}"
        return PodcastShow(
            feedUrl = AI_NEWS_FEED_KEY,
            title = appContext.getString(R.string.ai_news_show_title),
            author = "OndaCast • IA",
            description = appContext.getString(R.string.ai_news_featured_subtitle),
            artworkUrl = artUri,
            genre = "Notícias",
            isSubscribed = true,
        )
    }

    suspend fun generateBulletin(
        topic: String,
        voiceId: String = DEFAULT_VOICE_ID,
        onStage: (NewsBulletinStage) -> Unit = {},
    ): GeneratedNewsBulletin = withContext(Dispatchers.IO) {
        val cleanTopic = topic.trim().ifBlank { DEFAULT_TOPIC }

        onStage(NewsBulletinStage.FETCHING_NEWS)
        val headlines = fetchRecentNews(cleanTopic)
        if (headlines.isEmpty()) {
            throw IllegalStateException(
                "Nenhuma notícia recente encontrada para \"$cleanTopic\". Tente outro tema ou cidade."
            )
        }

        onStage(NewsBulletinStage.WRITING_SCRIPT)
        val scriptData = generateScriptWithGemini(cleanTopic, headlines)

        onStage(NewsBulletinStage.SYNTHESIZING_AUDIO)
        val audioResult = synthesizeAudioWithGemini(
            narrationScript = scriptData.narrationScript,
            voiceId = voiceId,
        )

        val now = System.currentTimeMillis()
        val timeLabel = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR")).format(Date(now))
        val artUri = "android.resource://${appContext.packageName}/${R.drawable.img_podcast_studio_1797188983461}"
        val descriptionText = buildString {
            append(scriptData.summary)
            if (scriptData.highlights.isNotEmpty()) {
                append("\n\nDestaques:\n")
                scriptData.highlights.forEach { line ->
                    append("• ").append(line).append('\n')
                }
            }
            append("\nRoteiro narrado:\n")
            append(scriptData.narrationScript)
        }.trim()

        val episode = EpisodeItem(
            id = "ai_news_${now}_${cleanTopic.lowercase(Locale.US).hashCode()}",
            feedUrl = AI_NEWS_FEED_KEY,
            podcastTitle = "Boletim Ao Vivo • $cleanTopic",
            podcastArtworkUrl = artUri,
            title = scriptData.episodeTitle.ifBlank { "Boletim $cleanTopic ($timeLabel)" },
            description = descriptionText,
            audioUrl = Uri.fromFile(audioResult.file).toString(),
            artworkUrl = artUri,
            pubDate = timeLabel,
            publishedEpochMs = now,
            durationMs = audioResult.durationMs,
            isLocal = false,
            isShortAudio = false,
            relativePath = audioResult.file.name,
        )

        GeneratedNewsBulletin(
            episode = episode,
            topic = cleanTopic,
            summary = scriptData.summary,
            script = scriptData.narrationScript,
            headlines = headlines,
        )
    }

    private fun fetchRecentNews(topic: String): List<NewsHeadline> {
        val url = "https://news.google.com/rss/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", topic)
            .addQueryParameter("hl", "pt-BR")
            .addQueryParameter("gl", "BR")
            .addQueryParameter("ceid", "BR:pt-419")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OndaCast/1.0 (Android News Podcast)")
            .build()

        val xml = okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Não foi possível buscar notícias agora (HTTP ${response.code}).")
            }
            response.body?.string().orEmpty()
        }
        if (xml.isBlank()) return emptyList()
        return parseGoogleNewsRss(xml, maxItems = 8)
    }

    private suspend fun generateScriptWithGemini(
        topic: String,
        headlines: List<NewsHeadline>,
    ): StructuredBulletinScript {
        val todayLabel = SimpleDateFormat("EEEE, dd 'de' MMMM 'de' yyyy, HH:mm", Locale("pt", "BR"))
            .format(Date())
        val headlinesBlock = headlines.mapIndexed { idx, item ->
            buildString {
                append("${idx + 1}. ${item.title}")
                if (item.source.isNotBlank()) append(" (${item.source})")
                if (item.pubDate.isNotBlank()) append(" — ${item.pubDate}")
                if (item.snippet.isNotBlank()) append("\n   Resumo: ${item.snippet}")
            }
        }.joinToString("\n")

        val prompt = """
            Você é o editor e roteirista do boletim de notícias em podcast do aplicativo OndaCast.
            Data/hora atual: $todayLabel
            Tema/Cidade solicitada pelo ouvinte: $topic

            Manchetes reais coletadas agora:
            $headlinesBlock

            Tarefa:
            Crie um boletim jornalístico estilo podcast em português do Brasil baseado APENAS nessas manchetes reais.
            Regras obrigatórias para `narrationScript`:
            - Escreva entre 100 e 160 palavras em português natural para leitura em voz alta.
            - Comece com uma saudação rápida citando "$topic" e apresentando o boletim de hoje.
            - Resuma as 4 notícias mais relevantes de forma clara, objetiva e fluida, citando os veículos quando útil.
            - Termine com um fechamento curto de podcast ("Esse foi o boletim OndaCast...").
            - NÃO use asteriscos, hashtags, emojis, listas numeradas ou marcações markdown no campo `narrationScript`.
        """.trimIndent()

        val jsonText = runWithFallback(
            primary = primaryScriptModel,
            fallback = fallbackScriptModel,
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("A IA não retornou o roteiro do boletim.")
        }

        val json = JSONObject(jsonText)
        val title = json.optString("episodeTitle").trim()
        val summary = json.optString("summary").trim()
        val narrationScript = json.optString("narrationScript").trim()
        val highlightsArray = json.optJSONArray("highlights")
        val highlights = buildList {
            if (highlightsArray != null) {
                for (i in 0 until highlightsArray.length()) {
                    val item = highlightsArray.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }
        if (narrationScript.isBlank()) {
            throw IllegalStateException("O roteiro gerado veio vazio.")
        }
        return StructuredBulletinScript(
            episodeTitle = title,
            summary = summary.ifBlank { highlights.joinToString(" • ") },
            narrationScript = narrationScript,
            highlights = highlights,
        )
    }

    private data class SynthesizedAudioFile(
        val file: File,
        val durationMs: Long,
    )

    private suspend fun synthesizeAudioWithGemini(
        narrationScript: String,
        voiceId: String,
    ): SynthesizedAudioFile {
        val ttsModel = getOrCreateTtsModel(voiceId)
        val ttsPrompt = "Leia o texto a seguir em português do Brasil com voz clara, natural e ritmo de apresentador de podcast jornalístico:\n\n$narrationScript"

        val (rawAudioBytes, mimeType) = collectTtsAudioWithRetry(ttsModel, ttsPrompt)
        if (rawAudioBytes.isEmpty()) {
            throw IllegalStateException("O gerador de voz não retornou dados de áudio.")
        }

        bulletinsDir.mkdirs()
        pruneOldBulletins(maxToKeep = 15)

        val lowerMime = mimeType.lowercase(Locale.US)
        val isRawPcm = lowerMime.contains("pcm") || lowerMime.contains("l16") || lowerMime.isBlank()
        val timestamp = System.currentTimeMillis()

        return if (isRawPcm) {
            val sampleRate = parseSampleRateHz(mimeType)
            val littleEndianPcm = if (lowerMime.contains("big") || lowerMime.contains("endian=be")) {
                swap16BitEndianness(rawAudioBytes)
            } else {
                rawAudioBytes
            }
            val wavBytes = buildWavBytes(
                pcm16MonoBytes = littleEndianPcm,
                sampleRateHz = sampleRate,
            )
            val outFile = File(bulletinsDir, "boletim_$timestamp.wav")
            outFile.writeBytes(wavBytes)
            val durationMs = computePcmDurationMs(littleEndianPcm.size, sampleRate)
            SynthesizedAudioFile(file = outFile, durationMs = durationMs)
        } else {
            val ext = when {
                lowerMime.contains("wav") -> "wav"
                lowerMime.contains("mpeg") || lowerMime.contains("mp3") -> "mp3"
                lowerMime.contains("ogg") -> "ogg"
                lowerMime.contains("aac") || lowerMime.contains("mp4") -> "m4a"
                else -> "wav"
            }
            val outFile = File(bulletinsDir, "boletim_$timestamp.$ext")
            outFile.writeBytes(rawAudioBytes)
            val durationMs = readDurationMs(outFile)
            SynthesizedAudioFile(file = outFile, durationMs = durationMs)
        }
    }

    private suspend fun collectTtsAudioWithRetry(
        ttsModel: GenerativeModel,
        ttsPrompt: String,
    ): Pair<ByteArray, String> {
        var lastTransient: Exception? = null
        repeat(2) { attempt ->
            try {
                return withTimeout(TTS_TIMEOUT_MS) {
                    val audioOut = ByteArrayOutputStream()
                    var detectedMime = ""
                    ttsModel.generateContentStream(ttsPrompt).collect { chunk ->
                        for (candidate in chunk.candidates) {
                            for (part in candidate.content.parts) {
                                if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                                    if (detectedMime.isBlank() && part.mimeType.isNotBlank()) {
                                        detectedMime = part.mimeType
                                    }
                                    audioOut.write(part.inlineData)
                                }
                            }
                        }
                    }
                    audioOut.toByteArray() to detectedMime
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastTransient = e
                Log.w(TAG, "TTS attempt ${attempt + 1} timed out", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e) || attempt == 1) {
                    throw e
                }
                lastTransient = e
                Log.w(TAG, "TTS attempt ${attempt + 1} hit transient error; retrying", e)
            }
        }
        throw lastTransient ?: IllegalStateException("Falha ao gerar áudio do boletim.")
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini script model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini script model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun readDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun pruneOldBulletins(maxToKeep: Int) {
        val files = bulletinsDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size <= maxToKeep) return
        files.drop(maxToKeep).forEach { old ->
            try {
                old.delete()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val DEFAULT_TOPIC = "Araraquara"
        const val DEFAULT_VOICE_ID = "Kore"

        val QUICK_TOPICS = listOf(
            "Araraquara",
            "Brasil",
            "Tecnologia",
            "Economia",
            "Esportes",
        )

        val AVAILABLE_VOICES = listOf(
            BulletinVoiceOption(id = "Kore", label = "Âncora", subtitle = "Firme e jornalístico"),
            BulletinVoiceOption(id = "Aoede", label = "Apresentadora", subtitle = "Clara e fluida"),
            BulletinVoiceOption(id = "Charon", label = "Locutor Grave", subtitle = "Tom de rádio"),
        )

        internal fun parseGoogleNewsRss(xml: String, maxItems: Int = 8): List<NewsHeadline> {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            val results = mutableListOf<NewsHeadline>()
            var inItem = false
            var title = ""
            var source = ""
            var pubDate = ""
            var description = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && results.size < maxItems) {
                val tag = parser.name?.lowercase(Locale.US).orEmpty()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "item" -> {
                                inItem = true
                                title = ""
                                source = ""
                                pubDate = ""
                                description = ""
                            }
                            "title" -> if (inItem && title.isBlank()) title = safeNextText(parser)
                            "source" -> if (inItem && source.isBlank()) source = safeNextText(parser)
                            "pubdate" -> if (inItem && pubDate.isBlank()) pubDate = safeNextText(parser)
                            "description" -> if (inItem && description.isBlank()) {
                                description = cleanHtmlText(safeNextText(parser))
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tag == "item" && inItem) {
                            inItem = false
                            val cleanedTitle = title.trim()
                            if (cleanedTitle.isNotBlank()) {
                                val resolvedSource = source.ifBlank {
                                    cleanedTitle.substringAfterLast(" - ", "").trim()
                                }
                                val cleanHeadline = if (resolvedSource.isNotBlank() && cleanedTitle.endsWith(" - $resolvedSource")) {
                                    cleanedTitle.removeSuffix(" - $resolvedSource").trim()
                                } else {
                                    cleanedTitle
                                }
                                results.add(
                                    NewsHeadline(
                                        title = cleanHeadline,
                                        source = resolvedSource,
                                        pubDate = pubDate.trim(),
                                        snippet = description.take(220),
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
            return results
        }

        internal fun parseSampleRateHz(mimeType: String): Int {
            val match = SAMPLE_RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return if (match != null && match in 8000..96000) match else 24000
        }

        internal fun computePcmDurationMs(byteCount: Int, sampleRateHz: Int, channels: Int = 1): Long {
            if (byteCount <= 0 || sampleRateHz <= 0 || channels <= 0) return 0L
            return (byteCount.toLong() * 1000L) / (sampleRateHz.toLong() * channels.toLong() * 2L)
        }

        internal fun swap16BitEndianness(bytes: ByteArray): ByteArray {
            val out = bytes.copyOf()
            var i = 0
            while (i + 1 < out.size) {
                val b0 = out[i]
                out[i] = out[i + 1]
                out[i + 1] = b0
                i += 2
            }
            return out
        }

        internal fun buildWavBytes(
            pcm16MonoBytes: ByteArray,
            sampleRateHz: Int = 24000,
            channels: Int = 1,
        ): ByteArray {
            val bitsPerSample = 16
            val dataSize = pcm16MonoBytes.size
            val chunkSize = 36 + dataSize
            val byteRate = sampleRateHz * channels * (bitsPerSample / 8)
            val blockAlign = channels * (bitsPerSample / 8)

            val out = ByteArray(44 + dataSize)
            // RIFF header
            out[0] = 'R'.code.toByte()
            out[1] = 'I'.code.toByte()
            out[2] = 'F'.code.toByte()
            out[3] = 'F'.code.toByte()
            writeIntLe(out, 4, chunkSize)
            out[8] = 'W'.code.toByte()
            out[9] = 'A'.code.toByte()
            out[10] = 'V'.code.toByte()
            out[11] = 'E'.code.toByte()
            // fmt subchunk
            out[12] = 'f'.code.toByte()
            out[13] = 'm'.code.toByte()
            out[14] = 't'.code.toByte()
            out[15] = ' '.code.toByte()
            writeIntLe(out, 16, 16) // PCM subchunk size
            writeShortLe(out, 20, 1) // AudioFormat = PCM
            writeShortLe(out, 22, channels)
            writeIntLe(out, 24, sampleRateHz)
            writeIntLe(out, 28, byteRate)
            writeShortLe(out, 32, blockAlign)
            writeShortLe(out, 34, bitsPerSample)
            // data subchunk
            out[36] = 'd'.code.toByte()
            out[37] = 'a'.code.toByte()
            out[38] = 't'.code.toByte()
            out[39] = 'a'.code.toByte()
            writeIntLe(out, 40, dataSize)
            System.arraycopy(pcm16MonoBytes, 0, out, 44, dataSize)
            return out
        }

        private fun writeIntLe(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
            buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
            buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
        }

        private fun writeShortLe(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        private fun safeNextText(parser: XmlPullParser): String {
            return try {
                parser.nextText()?.trim().orEmpty()
            } catch (_: Exception) {
                ""
            }
        }

        private fun cleanHtmlText(raw: String): String {
            if (raw.isBlank()) return ""
            return try {
                HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT)
                    .toString()
                    .replace('\u00A0', ' ')
                    .replace(Regex("""\s+"""), " ")
                    .trim()
            } catch (_: Throwable) {
                raw.replace(Regex("<[^>]*>"), " ").replace(Regex("""\s+"""), " ").trim()
            }
        }
    }
}
