package com.example.data.remote

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.Reader
import java.io.StringReader
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class BulletinLength(val label: String, val maxItems: Int) {
    QUICK("Rápido", 3),
    STANDARD("Padrão", 5),
    FULL("Completo", 8),
}

data class NewsHeadlineItem(
    val title: String,
    val summary: String,
    val source: String,
    val link: String,
    val publishedEpochMs: Long,
)

data class NewsBulletinScript(
    val topic: String,
    val episodeTitle: String,
    val spokenText: String,
    val descriptionText: String,
    val headlines: List<NewsHeadlineItem>,
    val generatedAtMs: Long,
)

data class NewsFeedSource(
    val name: String,
    val url: String,
    val isGoogleNews: Boolean,
)

/**
 * Busca manchetes reais em feeds RSS públicos (G1 e Google Notícias),
 * sem servidor próprio e sem chave de API, e monta um roteiro de boletim
 * no formato de podcast em português do Brasil.
 */
class LiveNewsBulletinFetcher(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun fetchLatestBulletin(
        rawTopic: String,
        length: BulletinLength = BulletinLength.STANDARD,
        nowMs: Long = System.currentTimeMillis(),
    ): NewsBulletinScript = withContext(Dispatchers.IO) {
        val topic = normalizeTopic(rawTopic)
        val primarySources = buildFeedSources(topic, recentOnly = true)

        val collected = mutableListOf<NewsHeadlineItem>()
        var lastError: Exception? = null
        var anyFeedSucceeded = false

        for (source in primarySources) {
            try {
                val items = fetchFeed(source)
                anyFeedSucceeded = true
                collected.addAll(items)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }

        // Se o filtro de 3 dias não trouxe resultados suficientes para um assunto específico,
        // repete a busca no Google Notícias sem limite estrito de data.
        if (collected.size < length.maxItems) {
            val fallbackSources = buildFeedSources(topic, recentOnly = false)
                .filter { candidate -> primarySources.none { it.url == candidate.url } }
            for (source in fallbackSources) {
                try {
                    val items = fetchFeed(source)
                    anyFeedSucceeded = true
                    collected.addAll(items)
                    if (collected.size >= length.maxItems * 2) break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }

        if (collected.isEmpty()) {
            if (!anyFeedSucceeded && lastError is IOException) {
                throw IOException(
                    "Sem conexão para buscar as notícias agora. Verifique a internet e tente novamente.",
                    lastError,
                )
            }
            if (!anyFeedSucceeded && lastError != null) {
                throw IllegalStateException(
                    "Não foi possível acessar os feeds de notícias agora. Tente novamente em instantes.",
                    lastError,
                )
            }
            throw IllegalStateException(
                "Nenhuma notícia recente foi encontrada para \"$topic\". Tente outra cidade ou assunto.",
            )
        }

        val selected = selectAndRankHeadlines(
            items = collected,
            topic = topic,
            maxItems = length.maxItems,
        )
        if (selected.isEmpty()) {
            throw IllegalStateException(
                "Nenhuma notícia recente foi encontrada para \"$topic\". Tente outra cidade ou assunto.",
            )
        }

        buildScript(
            topic = topic,
            headlines = selected,
            nowMs = nowMs,
        )
    }

    private fun fetchFeed(source: NewsFeedSource): List<NewsHeadlineItem> {
        val request = Request.Builder()
            .url(source.url)
            .header("User-Agent", "OndaCast/1.0 (Android Podcast Player)")
            .header("Accept", "application/rss+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
            .build()

        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Falha HTTP ${response.code} ao carregar ${source.name}")
            }
            val body = response.body ?: return emptyList()
            body.charStream().buffered().use { reader ->
                parseNewsRss(
                    reader = reader,
                    defaultSource = source.name,
                    isGoogleNews = source.isGoogleNews,
                )
            }
        }
    }

    internal fun buildFeedSources(
        topic: String,
        recentOnly: Boolean = true,
    ): List<NewsFeedSource> {
        val folded = foldText(topic)
        return when {
            folded.contains("araraquara") || folded.contains("sao carlos") -> listOf(
                NewsFeedSource(
                    name = "G1 São Carlos e Araraquara",
                    url = G1_SAO_CARLOS_ARARAQUARA_RSS,
                    isGoogleNews = false,
                ),
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(topic, recentOnly = recentOnly),
                    isGoogleNews = true,
                ),
            )

            folded == "brasil" -> if (recentOnly) {
                listOf(
                    NewsFeedSource(
                        name = GOOGLE_NEWS_SOURCE,
                        url = GOOGLE_NEWS_TOP_BR_RSS,
                        isGoogleNews = true,
                    ),
                )
            } else {
                listOf(
                    NewsFeedSource(
                        name = GOOGLE_NEWS_SOURCE,
                        url = GOOGLE_NEWS_TOP_BR_RSS,
                        isGoogleNews = true,
                    ),
                    NewsFeedSource(
                        name = "G1",
                        url = G1_HOME_RSS,
                        isGoogleNews = false,
                    ),
                )
            }

            folded == "tecnologia" -> listOf(
                NewsFeedSource(
                    name = "G1 Tecnologia",
                    url = G1_TECNOLOGIA_RSS,
                    isGoogleNews = false,
                ),
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl("Tecnologia Brasil", recentOnly = recentOnly),
                    isGoogleNews = true,
                ),
            )

            else -> listOf(
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(topic, recentOnly = recentOnly),
                    isGoogleNews = true,
                ),
            )
        }
    }

    internal fun parseNewsRss(
        xml: String,
        defaultSource: String,
        isGoogleNews: Boolean = false,
        maxParsedItems: Int = MAX_PARSED_ITEMS_PER_FEED,
    ): List<NewsHeadlineItem> = parseNewsRss(
        reader = StringReader(xml),
        defaultSource = defaultSource,
        isGoogleNews = isGoogleNews,
        maxParsedItems = maxParsedItems,
    )

    private fun parseNewsRss(
        reader: Reader,
        defaultSource: String,
        isGoogleNews: Boolean,
        maxParsedItems: Int = MAX_PARSED_ITEMS_PER_FEED,
    ): List<NewsHeadlineItem> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(reader)

        val items = mutableListOf<NewsHeadlineItem>()
        var inItem = false
        var title = ""
        var description = ""
        var link = ""
        var pubDate = ""
        var sourceName = ""

        try {
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && items.size < maxParsedItems) {
                val tagName = parser.name?.lowercase(Locale.US).orEmpty()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when {
                            tagName == "item" -> {
                                inItem = true
                                title = ""
                                description = ""
                                link = ""
                                pubDate = ""
                                sourceName = ""
                            }

                            inItem && (tagName == "content:encoded" || tagName.startsWith("media:")) -> {
                                // Ignora o corpo completo da matéria (pode ter vários KB por item no G1).
                                skipCurrentTag(parser)
                            }

                            inItem && tagName == "title" && title.isBlank() -> {
                                title = safeNextText(parser)
                            }

                            inItem && tagName == "description" && description.isBlank() -> {
                                description = safeNextText(parser)
                            }

                            inItem && tagName == "link" && link.isBlank() -> {
                                link = safeNextText(parser)
                            }

                            inItem && tagName == "pubdate" && pubDate.isBlank() -> {
                                pubDate = safeNextText(parser)
                            }

                            inItem && tagName == "source" && sourceName.isBlank() -> {
                                sourceName = safeNextText(parser)
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (tagName == "item" && inItem) {
                            buildHeadlineItem(
                                rawTitle = title,
                                rawDescription = description,
                                rawLink = link,
                                rawPubDate = pubDate,
                                rawSource = sourceName,
                                defaultSource = defaultSource,
                                isGoogleNews = isGoogleNews,
                            )?.let { items.add(it) }
                            inItem = false
                        }
                    }
                }
                if (parser.eventType == XmlPullParser.END_DOCUMENT) break
                eventType = parser.next()
            }
        } catch (e: Exception) {
            if (items.isEmpty()) throw e
        }

        return items
    }

    private fun buildHeadlineItem(
        rawTitle: String,
        rawDescription: String,
        rawLink: String,
        rawPubDate: String,
        rawSource: String,
        defaultSource: String,
        isGoogleNews: Boolean,
    ): NewsHeadlineItem? {
        val cleanLink = rawLink.trim()
        if (isSponsoredOrBoilerplateLink(cleanLink)) return null

        val resolvedSource = cleanPlainText(rawSource).ifBlank { defaultSource }
        var cleanTitle = cleanPlainText(stripHtml(rawTitle))
            .replace(MEDIA_PREFIX_REGEX, "")
            .trim()

        if (isGoogleNews && cleanTitle.isNotBlank()) {
            cleanTitle = stripTrailingSourceSuffix(cleanTitle, resolvedSource)
        }
        cleanTitle = normalizeAllCaps(cleanTitle)
        if (cleanTitle.length < 12 || isSponsoredOrBoilerplateTitle(cleanTitle)) return null

        val rawDescTrimmed = rawDescription.trim()
        val isGoogleNewsLinkList = isGoogleNews ||
            rawDescTrimmed.contains("<ol>", ignoreCase = true) ||
            rawDescTrimmed.startsWith("<a ", ignoreCase = true)

        val cleanSummary = if (isGoogleNewsLinkList || rawDescTrimmed.isBlank()) {
            ""
        } else {
            val stripped = cleanPlainText(stripHtml(rawDescTrimmed))
            val trimmedLead = takeConciseLead(stripped, MAX_SUMMARY_CHARS)
            if (trimmedLead.length < 20 ||
                isBoilerplateSummary(trimmedLead) ||
                isDuplicateText(cleanTitle, trimmedLead)
            ) {
                ""
            } else {
                normalizeAllCaps(trimmedLead)
            }
        }

        return NewsHeadlineItem(
            title = cleanTitle,
            summary = cleanSummary,
            source = resolvedSource,
            link = cleanLink,
            publishedEpochMs = parsePubDate(rawPubDate),
        )
    }

    internal fun selectAndRankHeadlines(
        items: List<NewsHeadlineItem>,
        topic: String,
        maxItems: Int,
    ): List<NewsHeadlineItem> {
        if (items.isEmpty() || maxItems <= 0) return emptyList()

        // Remove duplicatas mantendo primeiro quem tem resumo e é mais recente.
        val deduped = mutableListOf<NewsHeadlineItem>()
        val sortedCandidates = items.sortedWith(
            compareByDescending<NewsHeadlineItem> { it.publishedEpochMs }
                .thenByDescending { it.summary.isNotBlank() },
        )

        for (candidate in sortedCandidates) {
            val existingIdx = deduped.indexOfFirst { isDuplicateText(it.title, candidate.title) }
            if (existingIdx < 0) {
                deduped.add(candidate)
            } else if (deduped[existingIdx].summary.isBlank() && candidate.summary.isNotBlank()) {
                deduped[existingIdx] = candidate
            }
        }

        val focusKeyword = resolveLocalFocusKeyword(topic)
        val ranked = if (focusKeyword != null) {
            deduped.sortedWith(
                compareByDescending<NewsHeadlineItem> { item ->
                    val haystack = foldText("${item.title} ${item.summary}")
                    haystack.contains(focusKeyword)
                }.thenByDescending { it.publishedEpochMs },
            )
        } else {
            deduped
        }

        return ranked.take(maxItems)
    }

    internal fun buildScript(
        topic: String,
        headlines: List<NewsHeadlineItem>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): NewsBulletinScript {
        val locale = Locale.forLanguageTag("pt-BR")
        val calendar = Calendar.getInstance(timeZone, locale).apply {
            timeInMillis = nowMs
        }
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val greeting = when (hour) {
            in 5..11 -> "Bom dia!"
            in 12..17 -> "Boa tarde!"
            else -> "Boa noite!"
        }

        val dayFormat = SimpleDateFormat("EEEE, d 'de' MMMM", locale).apply {
            this.timeZone = timeZone
        }
        val shortDateFormat = SimpleDateFormat("dd 'de' MMM, HH:mm", locale).apply {
            this.timeZone = timeZone
        }
        val hourFormat = SimpleDateFormat("HH:mm", locale).apply {
            this.timeZone = timeZone
        }

        val dayLabel = dayFormat.format(nowMs)
        val shortHourLabel = hourFormat.format(nowMs)
        val spokenHour = formatSpokenHour(hour, minute)
        val normalizedTopic = normalizeTopic(topic)

        val spoken = StringBuilder()
        spoken.append(
            "$greeting Você está ouvindo o boletim do OndaCast com as principais notícias de " +
                "$normalizedTopic, atualizado hoje, $dayLabel, às $spokenHour.\n\n",
        )

        headlines.forEachIndexed { index, item ->
            val transition = transitionPhrase(index = index, total = headlines.size)
            val sourcePrefix = if (
                item.source.isNotBlank() &&
                !item.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)
            ) {
                "Segundo ${item.source}, "
            } else {
                ""
            }
            val headlineSentence = ensureTerminalPunctuation(item.title)
            spoken.append("$transition $sourcePrefix$headlineSentence")
            if (item.summary.isNotBlank()) {
                spoken.append(" ")
                spoken.append(ensureTerminalPunctuation(item.summary))
            }
            spoken.append("\n\n")
        }

        spoken.append(
            "Esse foi o seu boletim do OndaCast sobre $normalizedTopic. " +
                "Quando quiser uma edição nova, é só tocar no destaque para gerar outro áudio na hora. " +
                "Até a próxima!",
        )

        val description = buildString {
            append("Boletim gerado sob demanda em ${shortDateFormat.format(nowMs)}.\n")
            append("Fontes consultadas ao vivo via RSS (G1 e Google Notícias).\n\n")
            append("Destaques desta edição:\n")
            headlines.forEachIndexed { idx, item ->
                append("${idx + 1}. ${item.title}")
                if (item.source.isNotBlank() && !item.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)) {
                    append(" (${item.source})")
                }
                append("\n")
                if (item.summary.isNotBlank()) {
                    append("${item.summary}\n")
                }
                if (idx < headlines.lastIndex) append("\n")
            }
        }

        return NewsBulletinScript(
            topic = normalizedTopic,
            episodeTitle = "Boletim $normalizedTopic • $shortHourLabel",
            spokenText = spoken.toString().trim(),
            descriptionText = description.trim(),
            headlines = headlines,
            generatedAtMs = nowMs,
        )
    }

    private fun googleNewsSearchUrl(query: String, recentOnly: Boolean): String {
        val fullQuery = if (recentOnly) "$query when:3d" else query
        return GOOGLE_NEWS_SEARCH_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("q", fullQuery)
            .addQueryParameter("hl", "pt-BR")
            .addQueryParameter("gl", "BR")
            .addQueryParameter("ceid", "BR:pt-419")
            .build()
            .toString()
    }

    private fun resolveLocalFocusKeyword(topic: String): String? {
        val folded = foldText(topic)
        return when {
            folded.contains("araraquara") && !folded.contains("sao carlos") -> "araraquara"
            folded.contains("sao carlos") && !folded.contains("araraquara") -> "sao carlos"
            else -> null
        }
    }

    private fun transitionPhrase(index: Int, total: Int): String = when {
        index == 0 -> "Vamos ao primeiro destaque."
        index == total - 1 && total > 1 -> "E para fechar o boletim."
        index == 1 -> "Seguindo com as notícias."
        index == 2 -> "Outro destaque."
        index == 3 -> "Também está em pauta."
        index == 4 -> "Em outra atualização."
        index == 5 -> "Mais uma notícia."
        else -> "Ainda hoje."
    }

    private fun formatSpokenHour(hour: Int, minute: Int): String = when {
        minute == 0 -> "$hour horas"
        minute < 10 -> "$hour horas e $minute minutos"
        else -> "$hour e $minute"
    }

    private fun ensureTerminalPunctuation(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.last() in charArrayOf('.', '!', '?')) trimmed else "$trimmed."
    }

    private fun stripTrailingSourceSuffix(title: String, source: String): String {
        if (source.isNotBlank() && title.endsWith(" - $source", ignoreCase = true)) {
            return title.dropLast(source.length + 3).trim()
        }
        val lastDash = title.lastIndexOf(" - ")
        if (lastDash in 16 until title.length - 1) {
            val suffix = title.substring(lastDash + 3).trim()
            if (suffix.length <= 40 && !suffix.contains('.')) {
                return title.substring(0, lastDash).trim()
            }
        }
        return title
    }

    private fun normalizeAllCaps(text: String): String {
        val letters = text.filter { it.isLetter() }
        if (letters.length < 16) return text
        val upperRatio = letters.count { it.isUpperCase() } * 100 / letters.length
        if (upperRatio < 75) return text

        val locale = Locale.forLanguageTag("pt-BR")
        val lowered = text.lowercase(locale)
        val rebuilt = WORD_REGEX.replace(lowered) { match ->
            val word = match.value
            val upper = word.uppercase(locale)
            if (upper in PRESERVED_ACRONYMS) upper else word
        }
        return rebuilt.replaceFirstChar { it.titlecase(locale) }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace("\uFFFC", " ")
            .replace("]]>", " ")
    }

    private fun cleanPlainText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(URL_REGEX, " ")
            .replace(EMOJI_AND_SYMBOL_REGEX, " ")
            .replace(MULTISPACE_REGEX, " ")
            .trim()
    }

    private fun takeConciseLead(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val slice = text.substring(0, maxChars)
        val sentenceEnd = maxOf(
            slice.lastIndexOf(". "),
            slice.lastIndexOf("! "),
            slice.lastIndexOf("? "),
        )
        if (sentenceEnd >= 60) {
            return slice.substring(0, sentenceEnd + 1).trim()
        }
        val lastSpace = slice.lastIndexOf(' ')
        return if (lastSpace >= 40) {
            slice.substring(0, lastSpace).trimEnd(',', ';', ':', '-') + "."
        } else {
            slice.trim() + "."
        }
    }

    private fun isSponsoredOrBoilerplateLink(link: String): Boolean {
        val lower = link.lowercase(Locale.US)
        return lower.contains("/especial-publicitario/") ||
            lower.contains("/publieditorial/") ||
            lower.contains("/informe-publicitario/") ||
            lower.contains("/ao-vivo/")
    }

    private fun isSponsoredOrBoilerplateTitle(title: String): Boolean {
        val folded = foldText(title)
        return folded.startsWith("especial publicitario") ||
            folded.startsWith("informe publicitario") ||
            folded.startsWith("publieditorial") ||
            folded.startsWith("siga o ") ||
            folded.startsWith("acompanhe o ")
    }

    private fun isBoilerplateSummary(summary: String): Boolean {
        val folded = foldText(summary)
        return folded.startsWith("siga o g1") ||
            folded.startsWith("veja mais noticias") ||
            folded.startsWith("clique aqui") ||
            folded.startsWith("participe do canal") ||
            folded.startsWith("videos:")
    }

    private fun isDuplicateText(a: String, b: String): Boolean {
        val normA = foldText(a).replace(NON_ALNUM_SPACE_REGEX, " ").replace(MULTISPACE_REGEX, " ").trim()
        val normB = foldText(b).replace(NON_ALNUM_SPACE_REGEX, " ").replace(MULTISPACE_REGEX, " ").trim()
        if (normA.isBlank() || normB.isBlank()) return false
        if (normA == normB || normA.startsWith(normB) || normB.startsWith(normA)) return true

        val tokensA = normA.split(' ').filter { it.length >= 4 }.toSet()
        val tokensB = normB.split(' ').filter { it.length >= 4 }.toSet()
        if (tokensA.size < 3 || tokensB.size < 3) return false
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return union > 0 && (intersection.toFloat() / union.toFloat()) >= 0.6f
    }

    private fun foldText(raw: String): String {
        val normalized = Normalizer.normalize(raw, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "").lowercase(Locale.US).trim()
    }

    private fun safeNextText(parser: XmlPullParser): String = try {
        parser.nextText().trim()
    } catch (_: Exception) {
        ""
    }

    private fun skipCurrentTag(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun parsePubDate(raw: String): Long {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return 0L
        for (pattern in DATE_PATTERNS) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // tenta próximo formato
            }
        }
        return 0L
    }

    companion object {
        const val DEFAULT_TOPIC: String = "Araraquara"
        val SUGGESTED_TOPICS: List<String> = listOf(
            "Araraquara",
            "São Carlos e região",
            "Brasil",
            "Tecnologia",
            "Esportes",
        )

        internal const val G1_SAO_CARLOS_ARARAQUARA_RSS =
            "https://g1.globo.com/rss/g1/sp/sao-carlos-regiao/"
        internal const val G1_TECNOLOGIA_RSS =
            "https://g1.globo.com/rss/g1/tecnologia/"
        internal const val G1_HOME_RSS =
            "https://g1.globo.com/rss/g1/"
        internal const val GOOGLE_NEWS_TOP_BR_RSS =
            "https://news.google.com/rss?hl=pt-BR&gl=BR&ceid=BR:pt-419"
        private const val GOOGLE_NEWS_SEARCH_BASE =
            "https://news.google.com/rss/search"
        private const val GOOGLE_NEWS_SOURCE = "Google Notícias"

        private const val MAX_PARSED_ITEMS_PER_FEED = 30
        private const val MAX_SUMMARY_CHARS = 210

        private val MEDIA_PREFIX_REGEX =
            Regex("""^(?:V[ÍI]DEOS?|FOTOS?|OU[ÇC]A|ASSISTA|AO VIVO)\s*:\s*""", RegexOption.IGNORE_CASE)
        private val URL_REGEX = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
        private val EMOJI_AND_SYMBOL_REGEX = Regex("""[\p{So}\p{Cs}\uFE0F\u200D\u20E3\uFFFC]""")
        private val MULTISPACE_REGEX = Regex("""\s+""")
        private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
        private val NON_ALNUM_SPACE_REGEX = Regex("""[^a-z0-9\s]""")
        private val WORD_REGEX = Regex("""[\p{L}\p{N}]+""")

        private val PRESERVED_ACRONYMS = setOf(
            "SP", "RJ", "MG", "RS", "PR", "SC", "BA", "DF", "BR",
            "DAAE", "EPTV", "SUS", "INSS", "IBGE", "STF", "TSE", "ONU",
            "PM", "SAMU", "UNESP", "USP", "UFSCAR", "CPF", "CNPJ", "PIX",
            "IA", "TV", "G1", "FATEC", "DETRAN", "IPTU", "IPVA", "ENEM",
            "SENAI", "SESC", "SENAC", "IBAMA", "CMO", "BC", "CBF", "FPF",
        )

        private val DATE_PATTERNS = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )

        fun normalizeTopic(raw: String): String {
            val cleaned = raw.replace(MULTISPACE_REGEX, " ").trim().take(60)
            return cleaned.ifBlank { DEFAULT_TOPIC }
        }
    }
}
