package com.example.data.remote

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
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
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val qualifierKeywords: List<String> = emptyList(),
)

internal data class WeatherQuery(
    val rawTopic: String,
    val locationQuery: String,
    val stateCode: String?,
    val isCountryWide: Boolean,
)

internal data class WeatherLocation(
    val name: String,
    val admin1: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
)

internal data class WeatherDayForecast(
    val isoDate: String,
    val weatherCode: Int,
    val tempMinC: Double,
    val tempMaxC: Double,
    val precipitationSumMm: Double,
    val precipitationProbabilityMax: Int,
)

internal data class WeatherForecast(
    val location: WeatherLocation,
    val currentIsoTime: String,
    val temperatureC: Double,
    val apparentTemperatureC: Double,
    val humidityPercent: Int,
    val precipitationMm: Double,
    val weatherCode: Int,
    val windSpeedKmh: Double,
    val timezoneId: String,
    val hourlyRainByIsoTime: List<Pair<String, Int>>,
    val daily: List<WeatherDayForecast>,
)

/**
 * Busca manchetes reais em feeds RSS públicos (G1 e Google Notícias) e
 * previsão do tempo ao vivo (Open-Meteo), sem servidor próprio e sem chave
 * de API, e monta um roteiro de boletim no formato de podcast em português.
 */
class LiveNewsBulletinFetcher(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun fetchLatestBulletin(
        rawTopic: String,
        length: BulletinLength = BulletinLength.STANDARD,
        nowMs: Long = System.currentTimeMillis(),
    ): NewsBulletinScript = withContext(Dispatchers.IO) {
        val topic = canonicalizeTopic(rawTopic)
        val weatherQuery = parseWeatherQuery(topic)
        if (weatherQuery != null) {
            return@withContext fetchWeatherBulletin(
                query = weatherQuery,
                length = length,
                nowMs = nowMs,
            )
        }

        val primarySources = buildFeedSources(topic, recentOnly = true)

        val collected = mutableListOf<NewsHeadlineItem>()
        var lastError: Exception? = null
        var anyFeedSucceeded = false

        for (source in primarySources) {
            try {
                val items = filterSourceItems(fetchFeed(source), source)
                anyFeedSucceeded = true
                collected.addAll(items)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }

        // Se o filtro de 3 dias não trouxe resultados relevantes suficientes para o assunto,
        // repete a busca no Google Notícias sem limite estrito de data.
        var selected = selectAndRankHeadlines(
            items = collected,
            topic = topic,
            maxItems = length.maxItems,
        )
        if (selected.size < length.maxItems) {
            val fallbackSources = buildFeedSources(topic, recentOnly = false)
                .filter { candidate -> primarySources.none { it.url == candidate.url } }
            for (source in fallbackSources) {
                try {
                    val items = filterSourceItems(fetchFeed(source), source)
                    anyFeedSucceeded = true
                    collected.addAll(items)
                    selected = selectAndRankHeadlines(
                        items = collected,
                        topic = topic,
                        maxItems = length.maxItems,
                    )
                    if (selected.size >= length.maxItems) break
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

    private fun fetchWeatherBulletin(
        query: WeatherQuery,
        length: BulletinLength,
        nowMs: Long,
    ): NewsBulletinScript {
        var lastError: Exception? = null
        var anySourceSucceeded = false
        var forecast: WeatherForecast? = null

        if (!query.isCountryWide) {
            try {
                val location = resolveWeatherLocation(query.locationQuery, query.stateCode)
                anySourceSucceeded = true
                if (location != null) {
                    forecast = fetchWeatherForecast(location)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }

        val liveForecast = forecast
        if (liveForecast != null) {
            val maxAlerts = when (length) {
                BulletinLength.QUICK -> 0
                BulletinLength.STANDARD -> 1
                BulletinLength.FULL -> 2
            }
            val alerts = if (maxAlerts > 0) {
                fetchWeatherAlertsBestEffort(
                    location = liveForecast.location,
                    maxAlerts = maxAlerts,
                    nowMs = nowMs,
                )
            } else {
                emptyList()
            }
            val tz = resolveTimeZone(liveForecast.timezoneId)
            return buildWeatherScript(
                forecast = liveForecast,
                alerts = alerts,
                length = length,
                nowMs = nowMs,
                timeZone = tz,
            )
        }

        // Fallback via RSS estritamente filtrado para meteorologia (ex.: "tempo Brasil"
        // ou indisponibilidade momentânea da API Open-Meteo).
        val weatherRssItems = mutableListOf<NewsHeadlineItem>()
        val searchTerms = "${query.locationQuery} \"previsão do tempo\" OR chuva OR calor OR temporal OR temperatura"
        val sources = buildList {
            add(
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(searchTerms, recentOnly = true),
                    isGoogleNews = true,
                ),
            )
            if (isLocalRegionName(query.locationQuery)) {
                add(
                    NewsFeedSource(
                        name = "G1 São Carlos e Araraquara",
                        url = G1_SAO_CARLOS_ARARAQUARA_RSS,
                        isGoogleNews = false,
                    ),
                )
            }
        }
        for (source in sources) {
            try {
                weatherRssItems.addAll(fetchFeed(source))
                anySourceSucceeded = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }

        var filtered = filterWeatherHeadlines(
            items = weatherRssItems,
            locationName = query.locationQuery,
            alertsOnly = false,
            nowMs = nowMs,
            maxAgeHours = 48L,
            maxItems = length.maxItems.coerceAtMost(4),
        )
        if (filtered.isEmpty()) {
            try {
                val broader = NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(searchTerms, recentOnly = false),
                    isGoogleNews = true,
                )
                weatherRssItems.addAll(fetchFeed(broader))
                anySourceSucceeded = true
                filtered = filterWeatherHeadlines(
                    items = weatherRssItems,
                    locationName = query.locationQuery,
                    alertsOnly = false,
                    nowMs = nowMs,
                    maxAgeHours = 168L,
                    maxItems = length.maxItems.coerceAtMost(4),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (filtered.isEmpty()) {
            if (!anySourceSucceeded && lastError is IOException) {
                throw IOException(
                    "Sem conexão para buscar a previsão do tempo agora. Verifique a internet e tente novamente.",
                    lastError,
                )
            }
            throw IllegalStateException(
                "Não foi possível obter a previsão do tempo para \"${query.locationQuery}\" agora. Tente outra cidade.",
            )
        }

        return buildWeatherFallbackScript(
            locationLabel = query.locationQuery,
            headlines = filtered,
            nowMs = nowMs,
        )
    }

    private fun fetchWeatherAlertsBestEffort(
        location: WeatherLocation,
        maxAlerts: Int,
        nowMs: Long,
    ): List<NewsHeadlineItem> {
        val alertQuery =
            "${location.name} alerta chuva OR temporal OR \"onda de calor\" OR inmet OR \"defesa civil\""
        val sources = buildList {
            add(
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(alertQuery, recentOnly = true, windowDays = 2),
                    isGoogleNews = true,
                ),
            )
            if (isLocalRegionName(location.name)) {
                add(
                    NewsFeedSource(
                        name = "G1 São Carlos e Araraquara",
                        url = G1_SAO_CARLOS_ARARAQUARA_RSS,
                        isGoogleNews = false,
                    ),
                )
            }
        }
        val raw = mutableListOf<NewsHeadlineItem>()
        for (source in sources) {
            try {
                raw.addAll(fetchFeed(source))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // O boletim meteorológico principal já foi carregado; alertas são opcionais.
            }
        }
        return filterWeatherHeadlines(
            items = raw,
            locationName = location.name,
            stateName = location.admin1,
            alertsOnly = true,
            nowMs = nowMs,
            maxAgeHours = 36L,
            maxItems = maxAlerts,
        )
    }

    private fun resolveWeatherLocation(
        locationQuery: String,
        stateCode: String?,
    ): WeatherLocation? {
        val preferredAdmin = stateCode?.let { BR_STATE_NAMES[it.uppercase(Locale.US)] }
        val brResults = queryGeocoding(locationQuery, countryCode = "BR")
        if (brResults != null) {
            pickBestWeatherLocation(brResults, locationQuery, preferredAdmin)?.let { return it }
        }
        val globalResults = queryGeocoding(locationQuery, countryCode = null)
        return globalResults?.let { pickBestWeatherLocation(it, locationQuery, preferredAdmin) }
    }

    private fun queryGeocoding(name: String, countryCode: String?): JSONObject? {
        val builder = OPEN_METEO_GEOCODING_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("name", name)
            .addQueryParameter("count", "5")
            .addQueryParameter("language", "pt")
            .addQueryParameter("format", "json")
        if (!countryCode.isNullOrBlank()) {
            builder.addQueryParameter("countryCode", countryCode)
        }
        val body = fetchJsonText(builder.build().toString()) ?: return null
        return JSONObject(body)
    }

    internal fun pickBestWeatherLocation(
        root: JSONObject,
        locationQuery: String,
        preferredAdmin: String?,
    ): WeatherLocation? {
        val results = root.optJSONArray("results") ?: return null
        val targetFolded = foldText(locationQuery)
        val adminFolded = preferredAdmin?.let(::foldText)

        var bestLocation: WeatherLocation? = null
        var bestScore = Long.MIN_VALUE

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val name = obj.optCleanString("name")
            val lat = obj.optDouble("latitude", Double.NaN)
            val lon = obj.optDouble("longitude", Double.NaN)
            if (name.isEmpty() || !lat.isFinite() || !lon.isFinite()) continue
            val admin1 = obj.optCleanString("admin1")
            val countryCode = obj.optCleanString("country_code")
            val population = obj.optLong("population", 0L).coerceAtLeast(0L)

            var score = population
            if (foldText(name) == targetFolded) score += 10_000_000L
            if (adminFolded != null && foldText(admin1) == adminFolded) score += 100_000_000L

            if (score > bestScore) {
                bestScore = score
                bestLocation = WeatherLocation(
                    name = name,
                    admin1 = admin1,
                    countryCode = countryCode,
                    latitude = lat,
                    longitude = lon,
                )
            }
        }
        return bestLocation
    }

    private fun fetchWeatherForecast(location: WeatherLocation): WeatherForecast {
        val url = OPEN_METEO_FORECAST_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("latitude", String.format(Locale.US, "%.4f", location.latitude))
            .addQueryParameter("longitude", String.format(Locale.US, "%.4f", location.longitude))
            .addQueryParameter(
                "current",
                "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,rain,weather_code,wind_speed_10m",
            )
            .addQueryParameter("hourly", "precipitation_probability")
            .addQueryParameter(
                "daily",
                "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max",
            )
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "3")
            .build()
            .toString()

        val body = fetchJsonText(url)
            ?: throw IOException("Resposta vazia da previsão do tempo.")
        return parseWeatherForecastJson(body, location)
    }

    internal fun parseWeatherForecastJson(
        json: String,
        location: WeatherLocation,
    ): WeatherForecast {
        val root = JSONObject(json)
        val current = root.optJSONObject("current")
            ?: throw IllegalStateException("Dados atuais de tempo indisponíveis.")
        val temp = current.optDouble("temperature_2m", Double.NaN)
        if (!temp.isFinite()) {
            throw IllegalStateException("Temperatura atual indisponível.")
        }
        val apparentRaw = current.optDouble("apparent_temperature", temp)
        val apparent = if (apparentRaw.isFinite()) apparentRaw else temp
        val humidity = current.optInt("relative_humidity_2m", -1)
        val precipRaw = current.optDouble("precipitation", 0.0)
        val precipitation = if (precipRaw.isFinite() && precipRaw >= 0.0) precipRaw else 0.0
        val weatherCode = current.optInt("weather_code", -1)
        val windRaw = current.optDouble("wind_speed_10m", 0.0)
        val wind = if (windRaw.isFinite() && windRaw >= 0.0) windRaw else 0.0
        val currentTime = current.optCleanString("time")
        val timezoneId = root.optCleanString("timezone")

        val hourlyList = mutableListOf<Pair<String, Int>>()
        val hourly = root.optJSONObject("hourly")
        if (hourly != null) {
            val times = hourly.optJSONArray("time")
            val probs = hourly.optJSONArray("precipitation_probability")
            if (times != null && probs != null) {
                val count = minOf(times.length(), probs.length())
                for (i in 0 until count) {
                    val t = times.optString(i).trim()
                    val p = probs.optInt(i, -1)
                    if (t.length >= 13 && p >= 0) {
                        hourlyList.add(t to p.coerceIn(0, 100))
                    }
                }
            }
        }

        val dailyList = mutableListOf<WeatherDayForecast>()
        val daily = root.optJSONObject("daily")
        if (daily != null) {
            val times = daily.optJSONArray("time")
            val codes = daily.optJSONArray("weather_code")
            val maxTemps = daily.optJSONArray("temperature_2m_max")
            val minTemps = daily.optJSONArray("temperature_2m_min")
            val precipSums = daily.optJSONArray("precipitation_sum")
            val precipProbs = daily.optJSONArray("precipitation_probability_max")
            if (times != null && maxTemps != null && minTemps != null) {
                val count = minOf(times.length(), maxTemps.length(), minTemps.length())
                for (i in 0 until count) {
                    val isoDate = times.optString(i).trim()
                    val tMax = maxTemps.optDouble(i, Double.NaN)
                    val tMin = minTemps.optDouble(i, Double.NaN)
                    if (isoDate.length < 10 || !tMax.isFinite() || !tMin.isFinite()) continue
                    val sumRaw = precipSums?.optDouble(i, 0.0) ?: 0.0
                    val sum = if (sumRaw.isFinite() && sumRaw >= 0.0) sumRaw else 0.0
                    val prob = (precipProbs?.optInt(i, 0) ?: 0).coerceIn(0, 100)
                    val code = codes?.optInt(i, -1) ?: -1
                    dailyList.add(
                        WeatherDayForecast(
                            isoDate = isoDate,
                            weatherCode = code,
                            tempMinC = tMin,
                            tempMaxC = tMax,
                            precipitationSumMm = sum,
                            precipitationProbabilityMax = prob,
                        ),
                    )
                }
            }
        }

        return WeatherForecast(
            location = location,
            currentIsoTime = currentTime,
            temperatureC = temp,
            apparentTemperatureC = apparent,
            humidityPercent = humidity,
            precipitationMm = precipitation,
            weatherCode = weatherCode,
            windSpeedKmh = wind,
            timezoneId = timezoneId,
            hourlyRainByIsoTime = hourlyList,
            daily = dailyList,
        )
    }

    private fun JSONObject.optCleanString(key: String): String =
        if (isNull(key)) "" else optString(key, "").trim()

    private fun fetchJsonText(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OndaCast/1.0 (Android Podcast Player)")
            .header("Accept", "application/json")
            .build()

        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Falha HTTP ${response.code} ao consultar dados do tempo")
            }
            response.body?.string()?.takeIf { it.isNotBlank() }
        }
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

    private fun filterSourceItems(
        items: List<NewsHeadlineItem>,
        source: NewsFeedSource,
    ): List<NewsHeadlineItem> {
        if (source.qualifierKeywords.isEmpty()) return items
        return items.filter { item ->
            val tokens = extractFoldedTokens("${item.title} ${item.summary}")
            val folded = foldText("${item.title} ${item.summary}")
            source.qualifierKeywords.any { kw -> matchesKeyword(folded, tokens, kw) }
        }
    }

    internal fun buildFeedSources(
        topic: String,
        recentOnly: Boolean = true,
    ): List<NewsFeedSource> {
        val folded = foldText(topic)
        val weatherQuery = parseWeatherQuery(topic)
        if (weatherQuery != null) {
            val searchTerms =
                "${weatherQuery.locationQuery} \"previsão do tempo\" OR chuva OR calor OR temporal OR temperatura"
            return listOf(
                NewsFeedSource(
                    name = GOOGLE_NEWS_SOURCE,
                    url = googleNewsSearchUrl(searchTerms, recentOnly = recentOnly),
                    isGoogleNews = true,
                ),
            )
        }
        return when {
            isGeneralLocalTopic(topic) -> listOf(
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

            folded.contains("araraquara") || folded.contains("sao carlos") -> {
                val qualifiers = extractLocalQualifierKeywords(topic)
                buildList {
                    add(
                        NewsFeedSource(
                            name = GOOGLE_NEWS_SOURCE,
                            url = googleNewsSearchUrl(topic, recentOnly = recentOnly),
                            isGoogleNews = true,
                        ),
                    )
                    if (qualifiers.isNotEmpty()) {
                        add(
                            NewsFeedSource(
                                name = "G1 São Carlos e Araraquara",
                                url = G1_SAO_CARLOS_ARARAQUARA_RSS,
                                isGoogleNews = false,
                                qualifierKeywords = qualifiers,
                            ),
                        )
                    }
                }
            }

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
        val qualifiers = extractLocalQualifierKeywords(topic)
        val ranked = if (qualifiers.isNotEmpty()) {
            val scored = deduped.map { item ->
                val titleFolded = foldText(item.title)
                val summaryFolded = foldText(item.summary)
                val titleTokens = extractFoldedTokens(item.title)
                val summaryTokens = extractFoldedTokens(item.summary)
                var score = 0
                for (kw in qualifiers) {
                    if (matchesKeyword(titleFolded, titleTokens, kw)) {
                        score += 2
                    } else if (matchesKeyword(summaryFolded, summaryTokens, kw)) {
                        score += 1
                    }
                }
                val combined = "$titleFolded $summaryFolded"
                val hasFocus = focusKeyword != null && combined.contains(focusKeyword)
                Triple(item, score, hasFocus)
            }
            val strictQualifiers = qualifiers.any { it !in BROAD_CATEGORY_KEYWORDS }
            val matching = if (strictQualifiers) scored.filter { it.second > 0 } else emptyList()
            val pool = if (matching.isNotEmpty()) matching else scored
            pool.sortedWith(
                compareByDescending<Triple<NewsHeadlineItem, Int, Boolean>> { it.second }
                    .thenByDescending { it.third }
                    .thenByDescending { it.first.publishedEpochMs },
            ).map { it.first }
        } else if (focusKeyword != null) {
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

    internal fun buildWeatherScript(
        forecast: WeatherForecast,
        alerts: List<NewsHeadlineItem> = emptyList(),
        length: BulletinLength = BulletinLength.STANDARD,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): NewsBulletinScript {
        val locale = Locale.forLanguageTag("pt-BR")
        val calendar = Calendar.getInstance(timeZone, locale).apply {
            timeInMillis = nowMs
        }
        val (currentDate, currentHour, currentMinute) = parseIsoLocalDateTime(
            isoTime = forecast.currentIsoTime,
            fallbackCalendar = calendar,
        )
        val greeting = when (currentHour) {
            in 5..11 -> "Bom dia!"
            in 12..17 -> "Boa tarde!"
            else -> "Boa noite!"
        }
        val shortDateFormat = SimpleDateFormat("dd 'de' MMM, HH:mm", locale).apply {
            this.timeZone = timeZone
        }
        val shortHourLabel = String.format(Locale.US, "%02d:%02d", currentHour, currentMinute)
        val spokenHour = formatSpokenHour(currentHour, currentMinute)
        val city = forecast.location.name
        val cityWithAdmin = if (
            forecast.location.admin1.isNotBlank() &&
            !forecast.location.admin1.equals(city, ignoreCase = true)
        ) {
            "$city, ${forecast.location.admin1}"
        } else {
            city
        }

        val tempNow = forecast.temperatureC.roundToInt()
        val apparentNow = forecast.apparentTemperatureC.roundToInt()
        val windNow = forecast.windSpeedKmh.roundToInt()
        val isNight = currentHour < 6 || currentHour >= 18
        val currentCondition = describeWeatherCode(forecast.weatherCode, isNight = isNight)

        val spoken = StringBuilder()
        val summaryItems = mutableListOf<NewsHeadlineItem>()

        // Abertura curta e direta ao tempo, sem rodeios de outras notícias.
        spoken.append("$greeting Previsão do tempo em $city, atualizada às $spokenHour.\n\n")

        val nowSentence = buildString {
            append("Agora faz ${formatDegrees(tempNow)}")
            if (abs(apparentNow - tempNow) >= 2) {
                append(", com sensação térmica de ${formatDegrees(apparentNow)}")
            }
            append(" e $currentCondition.")
            if (forecast.precipitationMm >= 0.5 && forecast.weatherCode !in RAIN_WEATHER_CODES) {
                append(" Há registro de chuva neste momento.")
            }
            val windLabel = when {
                windNow < 12 -> "vento fraco"
                windNow < 30 -> "vento moderado"
                windNow < 50 -> "vento forte"
                else -> "ventos muito fortes"
            }
            if (forecast.humidityPercent in 0..100) {
                val humiditySpokenNote = when {
                    forecast.humidityPercent <= 30 -> ", ar seco"
                    forecast.humidityPercent >= 85 -> ", ar bem úmido"
                    else -> ""
                }
                append(" A umidade do ar está em ${forecast.humidityPercent} por cento$humiditySpokenNote, com $windLabel de ${formatKmh(windNow)}.")
            } else {
                append(" ${windLabel.replaceFirstChar { it.titlecase(locale) }} de ${formatKmh(windNow)}.")
            }
        }
        spoken.append("$nowSentence\n\n")
        summaryItems.add(
            NewsHeadlineItem(
                title = buildString {
                    append("Agora em $city: ${tempNow}°C")
                    if (abs(apparentNow - tempNow) >= 2) append(" (sensação ${apparentNow}°C)")
                    append(" · ${currentCondition.replaceFirstChar { it.titlecase(locale) }}")
                },
                summary = buildString {
                    if (forecast.humidityPercent in 0..100) {
                        append("Umidade ${forecast.humidityPercent}% · ")
                    }
                    append("Vento ${windNow} km/h")
                },
                source = OPEN_METEO_SOURCE,
                link = OPEN_METEO_ATTRIBUTION_URL,
                publishedEpochMs = nowMs,
            ),
        )

        val today = forecast.daily.firstOrNull { it.isoDate == currentDate } ?: forecast.daily.firstOrNull()
        if (today != null) {
            val minToday = today.tempMinC.roundToInt()
            val maxToday = today.tempMaxC.roundToInt()
            val thermalNote = describeThermalNote(minToday, maxToday)
            val rainSentence = summarizeRemainingRainToday(
                todayDate = currentDate,
                currentHour = currentHour,
                hourlyRainByIsoTime = forecast.hourlyRainByIsoTime,
                today = today,
            )
            spoken.append(
                "Para hoje, a mínima é de ${formatDegrees(minToday)} e a máxima chega a " +
                    "${formatDegrees(maxToday)}$thermalNote. $rainSentence\n\n",
            )
            val todayMm = today.precipitationSumMm.roundToInt()
            summaryItems.add(
                NewsHeadlineItem(
                    title = "Hoje: mínima ${minToday}°C · máxima ${maxToday}°C",
                    summary = buildString {
                        append(describeWeatherCode(today.weatherCode).replaceFirstChar { it.titlecase(locale) })
                        append(" · Chance de chuva ${today.precipitationProbabilityMax}%")
                        if (todayMm >= 1) append(" (~${todayMm} mm)")
                    },
                    source = OPEN_METEO_SOURCE,
                    link = OPEN_METEO_ATTRIBUTION_URL,
                    publishedEpochMs = nowMs,
                ),
            )
        }

        val futureDays = forecast.daily.filter { it.isoDate > currentDate }
        val maxFutureDays = when (length) {
            BulletinLength.QUICK -> 1
            BulletinLength.STANDARD, BulletinLength.FULL -> 2
        }
        futureDays.take(maxFutureDays).forEachIndexed { index, day ->
            val minDay = day.tempMinC.roundToInt()
            val maxDay = day.tempMaxC.roundToInt()
            val weekday = formatIsoDateWeekday(day.isoDate)
            val dayIntro = if (index == 0) {
                if (weekday.isNotEmpty()) "Amanhã, $weekday" else "Amanhã"
            } else {
                formatWeekdayPrefix(weekday)
            }
            val condition = describeWeatherCode(day.weatherCode)
            val thermalNote = describeThermalNote(minDay, maxDay)
            val mm = day.precipitationSumMm.roundToInt()
            val rainClause = when {
                day.precipitationProbabilityMax >= 40 && mm >= 1 ->
                    ", com ${day.precipitationProbabilityMax} por cento de chance de chuva, cerca de ${formatMillimeters(mm)}"
                day.precipitationProbabilityMax >= 40 ->
                    ", com ${day.precipitationProbabilityMax} por cento de chance de chuva"
                day.precipitationProbabilityMax <= 20 && mm < 1 ->
                    ", sem previsão de chuva significativa"
                else ->
                    ", com baixa chance de chuva"
            }
            val tempPhrase = if (index == 0) {
                "a mínima será de ${formatDegrees(minDay)} e a máxima de ${formatDegrees(maxDay)}$thermalNote"
            } else {
                "mínima de ${formatDegrees(minDay)} e máxima de ${formatDegrees(maxDay)}$thermalNote"
            }
            spoken.append("$dayIntro, $tempPhrase, previsão de $condition$rainClause.\n\n")
            val label = if (index == 0) {
                if (weekday.isNotEmpty()) "Amanhã ($weekday)" else "Amanhã"
            } else {
                weekday.replaceFirstChar { it.titlecase(locale) }.ifEmpty { day.isoDate }
            }
            summaryItems.add(
                NewsHeadlineItem(
                    title = "$label: mínima ${minDay}°C · máxima ${maxDay}°C",
                    summary = buildString {
                        append(condition.replaceFirstChar { it.titlecase(locale) })
                        append(" · Chuva ${day.precipitationProbabilityMax}%")
                        if (mm >= 1) append(" (~${mm} mm)")
                    },
                    source = OPEN_METEO_SOURCE,
                    link = OPEN_METEO_ATTRIBUTION_URL,
                    publishedEpochMs = nowMs,
                ),
            )
        }

        alerts.forEach { alert ->
            val sourcePrefix = if (
                alert.source.isNotBlank() &&
                !alert.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)
            ) {
                "Segundo ${alert.source}, "
            } else {
                ""
            }
            spoken.append("Alerta recente: $sourcePrefix${ensureTerminalPunctuation(alert.title)}")
            if (alert.summary.isNotBlank()) {
                spoken.append(" ${ensureTerminalPunctuation(alert.summary)}")
            }
            spoken.append("\n\n")
            summaryItems.add(alert)
        }

        spoken.append("Essa foi a previsão do tempo para $city no OndaCast. Até a próxima!")

        val description = buildString {
            append("Previsão do tempo para $cityWithAdmin, atualizada em ${shortDateFormat.format(nowMs)}.\n")
            append("Dados meteorológicos ao vivo via Open-Meteo (open-meteo.com).")
            if (alerts.isNotEmpty()) {
                append(" Alertas via RSS (G1 e Google Notícias).")
            }
            append("\n\n")
            summaryItems.forEachIndexed { idx, item ->
                append("${idx + 1}. ${item.title}")
                if (
                    item.source.isNotBlank() &&
                    item.source != OPEN_METEO_SOURCE &&
                    !item.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)
                ) {
                    append(" (${item.source})")
                }
                append("\n")
                if (item.summary.isNotBlank()) {
                    append("${item.summary}\n")
                }
                if (idx < summaryItems.lastIndex) append("\n")
            }
        }

        return NewsBulletinScript(
            topic = city,
            episodeTitle = "Tempo $city • $shortHourLabel",
            spokenText = spoken.toString().trim(),
            descriptionText = description.trim(),
            headlines = summaryItems,
            generatedAtMs = nowMs,
        )
    }

    private fun buildWeatherFallbackScript(
        locationLabel: String,
        headlines: List<NewsHeadlineItem>,
        nowMs: Long,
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
        val shortDateFormat = SimpleDateFormat("dd 'de' MMM, HH:mm", locale).apply {
            this.timeZone = timeZone
        }
        val hourFormat = SimpleDateFormat("HH:mm", locale).apply {
            this.timeZone = timeZone
        }
        val shortHourLabel = hourFormat.format(nowMs)
        val spokenHour = formatSpokenHour(hour, minute)

        val spoken = StringBuilder()
        spoken.append("$greeting Atualização do tempo para $locationLabel, às $spokenHour.\n\n")
        headlines.forEach { item ->
            val sourcePrefix = if (
                item.source.isNotBlank() &&
                !item.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)
            ) {
                "Segundo ${item.source}, "
            } else {
                ""
            }
            spoken.append("$sourcePrefix${ensureTerminalPunctuation(item.title)}")
            if (item.summary.isNotBlank()) {
                spoken.append(" ${ensureTerminalPunctuation(item.summary)}")
            }
            spoken.append("\n\n")
        }
        spoken.append("Essa foi a atualização do tempo no OndaCast. Até a próxima!")

        val description = buildString {
            append("Atualização do tempo para $locationLabel em ${shortDateFormat.format(nowMs)}.\n")
            append("Fontes consultadas ao vivo via RSS (G1 e Google Notícias).\n\n")
            headlines.forEachIndexed { idx, item ->
                append("${idx + 1}. ${item.title}")
                if (item.source.isNotBlank() && !item.source.equals(GOOGLE_NEWS_SOURCE, ignoreCase = true)) {
                    append(" (${item.source})")
                }
                append("\n")
                if (item.summary.isNotBlank()) append("${item.summary}\n")
                if (idx < headlines.lastIndex) append("\n")
            }
        }

        return NewsBulletinScript(
            topic = locationLabel,
            episodeTitle = "Tempo $locationLabel • $shortHourLabel",
            spokenText = spoken.toString().trim(),
            descriptionText = description.trim(),
            headlines = headlines,
            generatedAtMs = nowMs,
        )
    }

    internal fun filterWeatherHeadlines(
        items: List<NewsHeadlineItem>,
        locationName: String,
        stateName: String = "",
        alertsOnly: Boolean,
        nowMs: Long,
        maxAgeHours: Long,
        maxItems: Int,
    ): List<NewsHeadlineItem> {
        if (items.isEmpty() || maxItems <= 0) return emptyList()
        val maxAgeMs = maxAgeHours * 3_600_000L
        val cityFolded = foldText(locationName)
        val stateFolded = foldText(stateName)

        val candidates = items.filter { item ->
            if (item.publishedEpochMs > 0L && nowMs > item.publishedEpochMs &&
                (nowMs - item.publishedEpochMs) > maxAgeMs
            ) {
                return@filter false
            }
            val folded = foldText("${item.title} ${item.summary}")
            val tokens = extractFoldedTokens("${item.title} ${item.summary}")
            if (!isWeatherHeadline(folded, tokens)) return@filter false

            val isAlert = isWeatherAlertHeadline(folded, tokens)
            if (alertsOnly && !isAlert) return@filter false
            if (alertsOnly && isWeatherClickbaitTitle(foldText(item.title))) return@filter false

            if (cityFolded.isNotEmpty() && cityFolded != "brasil") {
                val mentionsCity = folded.contains(cityFolded)
                val mentionsStateWithAgency = stateFolded.isNotEmpty() &&
                    folded.contains(stateFolded) &&
                    (folded.contains("inmet") || folded.contains("defesa civil"))
                mentionsCity || mentionsStateWithAgency
            } else {
                true
            }
        }

        val deduped = mutableListOf<NewsHeadlineItem>()
        val sorted = candidates.sortedWith(
            compareByDescending<NewsHeadlineItem> {
                cityFolded.isNotEmpty() && foldText("${it.title} ${it.summary}").contains(cityFolded)
            }.thenByDescending { !isWeatherClickbaitTitle(foldText(it.title)) }
                .thenByDescending { it.summary.isNotBlank() }
                .thenByDescending { it.publishedEpochMs },
        )
        for (candidate in sorted) {
            val existingIdx = deduped.indexOfFirst { isDuplicateText(it.title, candidate.title) }
            if (existingIdx < 0) {
                deduped.add(candidate)
            } else if (deduped[existingIdx].summary.isBlank() && candidate.summary.isNotBlank()) {
                deduped[existingIdx] = candidate
            }
        }
        return deduped.take(maxItems)
    }

    private fun summarizeRemainingRainToday(
        todayDate: String,
        currentHour: Int,
        hourlyRainByIsoTime: List<Pair<String, Int>>,
        today: WeatherDayForecast,
    ): String {
        val remaining = hourlyRainByIsoTime.mapNotNull { (iso, prob) ->
            if (!iso.startsWith(todayDate) || iso.length < 13) return@mapNotNull null
            val h = iso.substring(11, 13).toIntOrNull() ?: return@mapNotNull null
            if (h < currentHour) return@mapNotNull null
            h to prob
        }
        val peakProb = remaining.maxOfOrNull { it.second } ?: today.precipitationProbabilityMax
        val morningPeak = remaining.filter { it.first in 6..11 }.maxOfOrNull { it.second } ?: 0
        val afternoonPeak = remaining.filter { it.first in 12..17 }.maxOfOrNull { it.second } ?: 0
        val nightPeak = remaining.filter { it.first in 18..23 }.maxOfOrNull { it.second } ?: 0
        val dawnPeak = remaining.filter { it.first in 0..5 }.maxOfOrNull { it.second } ?: 0

        val activePeriods = buildList {
            if (currentHour < 6 && dawnPeak >= 40) add("de madrugada")
            if (morningPeak >= 40) add("pela manhã")
            if (afternoonPeak >= 40) add("à tarde")
            if (nightPeak >= 40) add("à noite")
        }

        val mm = today.precipitationSumMm.roundToInt()
        val volumeClause = if (mm >= 1) {
            if (currentHour >= 12) {
                ", com acumulado previsto para o dia de cerca de ${formatMillimeters(mm)}"
            } else {
                ", com acumulado previsto de cerca de ${formatMillimeters(mm)}"
            }
        } else {
            ""
        }
        val heavyNote = if (mm >= 25) " Atenção para risco de chuva forte." else ""

        return when {
            peakProb >= 40 -> {
                val lead = when {
                    currentHour >= 18 && activePeriods == listOf("à noite") ->
                        "Para o restante da noite, a chance de chuva chega a $peakProb por cento"
                    activePeriods.isEmpty() ->
                        "A chance de chuva chega a $peakProb por cento"
                    activePeriods.size == 1 ->
                        "Há chance de chuva ${activePeriods.first()}, chegando a $peakProb por cento"
                    else -> {
                        val joined = activePeriods.dropLast(1).joinToString(", ") + " e " + activePeriods.last()
                        "Há previsão de chuva $joined, com chance de até $peakProb por cento"
                    }
                }
                "$lead$volumeClause.$heavyNote"
            }

            peakProb >= 20 ->
                "Há baixa chance de chuva para o restante do dia, em torno de $peakProb por cento."

            else ->
                "Não há previsão de chuva significativa para o restante do dia."
        }
    }

    private fun describeThermalNote(minC: Int, maxC: Int): String = when {
        maxC >= 33 -> ", com bastante calor"
        maxC >= 29 -> ", dia quente"
        maxC <= 18 -> ", dia frio"
        minC <= 12 -> ", com manhã fria"
        else -> ""
    }

    private fun describeWeatherCode(code: Int, isNight: Boolean = false): String = when (code) {
        0 -> "céu limpo"
        1 -> if (isNight) "céu quase limpo" else "sol com poucas nuvens"
        2 -> "tempo parcialmente nublado"
        3 -> "céu nublado"
        45, 48 -> "nevoeiro"
        51 -> "garoa leve"
        53 -> "garoa moderada"
        55 -> "garoa forte"
        56, 57 -> "garoa gelada"
        61 -> "chuva fraca"
        63 -> "chuva moderada"
        65 -> "chuva forte"
        66, 67 -> "chuva congelante"
        71, 73, 75, 77 -> "neve"
        80 -> "pancadas leves de chuva"
        81 -> "pancadas moderadas de chuva"
        82 -> "pancadas fortes de chuva"
        85, 86 -> "pancadas de neve"
        95 -> "tempestade com trovoadas"
        96, 99 -> "tempestade com trovoadas e chance de granizo"
        else -> "tempo instável"
    }

    private fun parseIsoLocalDateTime(
        isoTime: String,
        fallbackCalendar: Calendar,
    ): Triple<String, Int, Int> {
        val fallbackDate = String.format(
            Locale.US,
            "%04d-%02d-%02d",
            fallbackCalendar.get(Calendar.YEAR),
            fallbackCalendar.get(Calendar.MONTH) + 1,
            fallbackCalendar.get(Calendar.DAY_OF_MONTH),
        )
        val fallbackHour = fallbackCalendar.get(Calendar.HOUR_OF_DAY)
        val fallbackMinute = fallbackCalendar.get(Calendar.MINUTE)
        if (isoTime.length < 16 || isoTime[4] != '-' || isoTime[7] != '-' || isoTime[10] != 'T') {
            return Triple(fallbackDate, fallbackHour, fallbackMinute)
        }
        val date = isoTime.substring(0, 10)
        val hour = isoTime.substring(11, 13).toIntOrNull() ?: return Triple(fallbackDate, fallbackHour, fallbackMinute)
        val minute = isoTime.substring(14, 16).toIntOrNull() ?: return Triple(fallbackDate, fallbackHour, fallbackMinute)
        return Triple(date, hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    private fun formatIsoDateWeekday(isoDate: String): String = try {
        val utc = TimeZone.getTimeZone("UTC")
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }
        val date = parser.parse(isoDate) ?: return ""
        val formatter = SimpleDateFormat("EEEE", Locale.forLanguageTag("pt-BR")).apply { timeZone = utc }
        formatter.format(date).lowercase(Locale.forLanguageTag("pt-BR"))
    } catch (_: Exception) {
        ""
    }

    private fun formatWeekdayPrefix(weekday: String): String {
        val folded = foldText(weekday)
        return when {
            folded.isEmpty() -> "Depois de amanhã"
            folded == "sabado" || folded == "domingo" -> "No $weekday"
            else -> "Na $weekday"
        }
    }

    private fun formatDegrees(value: Int): String = if (abs(value) == 1) "$value grau" else "$value graus"

    private fun formatMillimeters(value: Int): String = if (value == 1) "1 milímetro" else "$value milímetros"

    private fun formatKmh(value: Int): String =
        if (value == 1) "1 quilômetro por hora" else "$value quilômetros por hora"

    private fun resolveTimeZone(timezoneId: String): TimeZone {
        if (timezoneId.isNotBlank() && timezoneId in TimeZone.getAvailableIDs()) {
            return TimeZone.getTimeZone(timezoneId)
        }
        return TimeZone.getDefault()
    }

    private fun isWeatherHeadline(folded: String, tokens: Set<String>): Boolean {
        if (folded.contains("previsao do tempo") ||
            folded.contains("frente fria") ||
            folded.contains("onda de calor") ||
            folded.contains("defesa civil") ||
            folded.contains("tempo seco") ||
            folded.contains("tempo quente") ||
            folded.contains("tempo frio") ||
            folded.contains("tempo instavel") ||
            folded.contains("tempo firme") ||
            folded.contains("tempo chuvoso") ||
            folded.contains("pancadas de chuva") ||
            folded.contains("pancada de chuva")
        ) {
            return true
        }
        return tokens.any { it in WEATHER_HEADLINE_TOKENS }
    }

    private fun isWeatherAlertHeadline(folded: String, tokens: Set<String>): Boolean {
        if (folded.contains("onda de calor") ||
            folded.contains("frente fria") ||
            folded.contains("chuva forte") ||
            folded.contains("chuvas fortes") ||
            folded.contains("chuvas intensas") ||
            folded.contains("defesa civil") ||
            folded.contains("umidade baixa") ||
            folded.contains("baixa umidade") ||
            folded.contains("queda de arvore") ||
            folded.contains("calor extremo") ||
            folded.contains("alerta de") ||
            folded.contains("aviso de")
        ) {
            return true
        }
        return tokens.any { it in WEATHER_ALERT_TOKENS }
    }

    private fun isWeatherClickbaitTitle(foldedTitle: String): Boolean {
        val hasTeaser = foldedTitle.contains("veja como fica") ||
            foldedTitle.contains("saiba como fica") ||
            foldedTitle.contains("confira a previsao") ||
            foldedTitle.contains("veja a previsao") ||
            foldedTitle.contains("confira como fica")
        if (!hasTeaser) return false
        val hasConcreteInfo = foldedTitle.contains("grau") ||
            foldedTitle.contains("chuva") ||
            foldedTitle.contains("temporal") ||
            foldedTitle.contains("alerta") ||
            foldedTitle.contains("pancada") ||
            foldedTitle.contains("calor") ||
            foldedTitle.contains("frio") ||
            foldedTitle.contains("nublado") ||
            foldedTitle.contains("sol ") ||
            foldedTitle.contains("onda ")
        return !hasConcreteInfo
    }

    private fun googleNewsSearchUrl(
        query: String,
        recentOnly: Boolean,
        windowDays: Int = 3,
    ): String {
        val fullQuery = if (recentOnly) "$query when:${windowDays}d" else query
        return GOOGLE_NEWS_SEARCH_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("q", fullQuery)
            .addQueryParameter("hl", "pt-BR")
            .addQueryParameter("gl", "BR")
            .addQueryParameter("ceid", "BR:pt-419")
            .build()
            .toString()
    }

    private fun isLocalRegionName(name: String): Boolean {
        val folded = foldText(name)
        return folded == "araraquara" || folded == "sao carlos"
    }

    internal fun isGeneralLocalTopic(topic: String): Boolean {
        val folded = foldText(topic)
        if (!folded.contains("araraquara") && !folded.contains("sao carlos")) return false
        val cleaned = folded
            .replace("sao carlos", " ")
            .replace("araraquara", " ")
            .replace("regiao central", " ")
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(MULTISPACE_REGEX, " ")
            .trim()
        if (cleaned.isEmpty()) return true
        return cleaned.split(' ').all { it in LOCAL_GENERIC_WORDS }
    }

    internal fun extractLocalQualifierKeywords(topic: String): List<String> {
        val folded = foldText(topic)
        if (!folded.contains("araraquara") && !folded.contains("sao carlos")) return emptyList()
        val cleaned = folded
            .replace("sao carlos", " ")
            .replace("araraquara", " ")
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(MULTISPACE_REGEX, " ")
            .trim()
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split(' ')
            .filter { it.length >= 2 && it !in LOCAL_GENERIC_WORDS && it !in TOPIC_STOPWORDS }
            .distinct()
    }

    private fun matchesKeyword(foldedText: String, tokens: Set<String>, keyword: String): Boolean {
        if (keyword.isBlank()) return false
        if (keyword.contains(' ')) return foldedText.contains(keyword)
        if (keyword in tokens) return true
        if (keyword.length >= 4 && "${keyword}s" in tokens) return true
        if (keyword.length >= 5 && keyword.endsWith("s") && keyword.dropLast(1) in tokens) return true
        return false
    }

    private fun extractFoldedTokens(raw: String): Set<String> {
        val cleaned = foldText(raw).replace(NON_ALNUM_SPACE_REGEX, " ").replace(MULTISPACE_REGEX, " ").trim()
        if (cleaned.isEmpty()) return emptySet()
        return cleaned.split(' ').filter { it.isNotEmpty() }.toSet()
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

    private fun foldText(raw: String): String = foldTextStatic(raw)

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
        private const val OPEN_METEO_GEOCODING_BASE =
            "https://geocoding-api.open-meteo.com/v1/search"
        private const val OPEN_METEO_FORECAST_BASE =
            "https://api.open-meteo.com/v1/forecast"
        internal const val OPEN_METEO_SOURCE = "Open-Meteo"
        private const val OPEN_METEO_ATTRIBUTION_URL = "https://open-meteo.com/"

        private const val MAX_PARSED_ITEMS_PER_FEED = 30
        private const val MAX_SUMMARY_CHARS = 210

        private val RAIN_WEATHER_CODES = setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99)

        private val WEATHER_STRONG_TOKENS = setOf(
            "clima", "climatico", "climatica",
            "chuva", "chuvas", "chove", "chover", "chovendo", "chuvoso", "chuvosa",
            "garoa", "garoando",
            "tempestade", "tempestades", "temporal", "temporais", "granizo",
            "alagamento", "alagamentos",
            "calor", "calorao", "quente", "abafado",
            "frio", "friagem", "geada",
            "temperatura", "temperaturas", "termometro", "termometros",
            "meteorologia", "meteorologico", "meteorologica", "inmet", "climatempo",
            "umidade", "seca", "estiagem",
            "ventania", "vendaval", "vento", "ventos",
            "trovoada", "trovoadas",
            "nublado", "ensolarado",
        )

        private val WEATHER_HEADLINE_TOKENS = WEATHER_STRONG_TOKENS + setOf(
            "chuvosas", "chuvosos", "raios", "relampagos", "enchente", "enchentes",
            "inundacao", "inundacoes", "nevoeiro", "neblina", "ciclone", "rajadas",
        )

        private val WEATHER_ALERT_TOKENS = setOf(
            "alerta", "alertas", "aviso", "avisos", "perigo",
            "inmet", "tempestade", "tempestades", "temporal", "temporais",
            "granizo", "vendaval", "ventania", "alagamento", "alagamentos",
            "enchente", "enchentes", "inundacao", "inundacoes", "raios",
            "ciclone", "estiagem", "recorde", "rajadas",
        )

        private val NON_WEATHER_TEMPO_PHRASES = setOf(
            "primeiro tempo", "segundo tempo", "meio tempo", "meia tempo",
            "tempo real", "tempo integral", "tempo parcial", "tempo livre",
            "tempo limite", "tempo recorde", "ao mesmo tempo", "ha tempo",
            "perda de tempo", "linha do tempo", "passatempo", "contratempo",
            "tempo de espera", "tempo de jogo", "tempo de viagem", "tempo de resposta",
            "tempo de entrega", "tempo de tela", "tempo de servico",
            "tempo de contribuicao", "tempo de prisao", "tempo de fila",
            "tempo de obra", "tempo de parada", "tempo de voo",
            "tempo de atendimento", "tempo de prova", "tempo de duracao",
            "tempo de uso", "tempo de carregamento",
        )

        private val LOCATION_CONNECTOR_TOKENS = setOf(
            "de", "do", "da", "dos", "das", "em", "no", "na", "nos", "nas",
            "para", "pra", "pro", "por", "com", "sobre", "e", "ou", "a", "o", "as", "os",
        )

        private val WEATHER_LOCATION_STRIP_TOKENS = WEATHER_STRONG_TOKENS + setOf(
            "tempo", "previsao", "previsoes", "sol", "frente", "fria", "onda", "seco",
            "pancada", "pancadas",
            "alerta", "alertas", "aviso", "avisos", "defesa", "civil",
            "hoje", "agora", "amanha", "semana", "noite", "tarde", "manha", "dia", "dias",
            "como", "fica", "vai", "pode", "esta", "faz", "fazer", "ter", "dar",
            "sera", "ta", "tem", "ha", "se", "ja", "nao", "sim",
            "qual", "quais", "quanto", "quantos", "onde", "quando",
            "saiba", "veja", "aqui", "regiao", "cidade", "municipio",
            "noticia", "noticias", "boletim", "resumo", "ultima", "ultimas",
            "graus", "grau", "forte", "fortes", "maxima", "minima",
            "nesta", "neste", "nesse", "nessa", "fim", "final",
        )

        private val LOCAL_GENERIC_WORDS = setOf(
            "e", "de", "da", "do", "das", "dos", "em", "no", "na", "para", "pra",
            "sp", "regiao", "cidade", "municipio", "interior", "hoje", "agora",
            "noticia", "noticias", "ultima", "ultimas", "boletim", "resumo", "local", "locais",
        )

        private val TOPIC_STOPWORDS = setOf(
            "de", "da", "do", "das", "dos", "em", "no", "na", "nos", "nas",
            "para", "pra", "pro", "por", "com", "sem", "sobre", "entre", "ate",
            "como", "mais", "menos", "muito", "e", "ou", "a", "o", "as", "os",
            "um", "uma", "que", "vai", "fica", "esta", "hoje", "agora", "ontem",
        )

        private val BROAD_CATEGORY_KEYWORDS = setOf(
            "esporte", "esportes", "politica", "economia", "cultura", "saude",
            "educacao", "policia", "seguranca", "lazer", "turismo", "tecnologia",
            "emprego", "empregos", "servico", "servicos", "agro", "agronegocio",
        )

        private val BR_STATE_NAMES = mapOf(
            "AC" to "Acre", "AL" to "Alagoas", "AP" to "Amapá", "AM" to "Amazonas",
            "BA" to "Bahia", "CE" to "Ceará", "DF" to "Distrito Federal",
            "ES" to "Espírito Santo", "GO" to "Goiás", "MA" to "Maranhão",
            "MT" to "Mato Grosso", "MS" to "Mato Grosso do Sul", "MG" to "Minas Gerais",
            "PA" to "Pará", "PB" to "Paraíba", "PR" to "Paraná", "PE" to "Pernambuco",
            "PI" to "Piauí", "RJ" to "Rio de Janeiro", "RN" to "Rio Grande do Norte",
            "RS" to "Rio Grande do Sul", "RO" to "Rondônia", "RR" to "Roraima",
            "SC" to "Santa Catarina", "SP" to "São Paulo", "SE" to "Sergipe",
            "TO" to "Tocantins",
        )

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

        fun weatherLocationOrNull(rawTopic: String): String? =
            parseWeatherQuery(rawTopic)?.locationQuery

        internal fun parseWeatherQuery(rawTopic: String): WeatherQuery? {
            val cleaned = normalizeTopic(rawTopic)
            val folded = foldTextStatic(cleaned)
                .replace(NON_ALNUM_SPACE_REGEX, " ")
                .replace(MULTISPACE_REGEX, " ")
                .trim()
            if (folded.isEmpty()) return null

            val tokens = folded.split(' ').filter { it.isNotEmpty() }
            val tokenSet = tokens.toSet()
            val hasStrongWeather = tokenSet.any { it in WEATHER_STRONG_TOKENS } ||
                folded.contains("previsao do tempo") ||
                folded.contains("frente fria") ||
                folded.contains("onda de calor") ||
                folded.contains("pancadas de chuva") ||
                folded.contains("pancada de chuva")
            val hasTempo = "tempo" in tokenSet
            val isNonWeatherTempo = hasTempo &&
                !hasStrongWeather &&
                NON_WEATHER_TEMPO_PHRASES.any { folded.contains(it) }

            if (!hasStrongWeather && (!hasTempo || isNonWeatherTempo)) {
                return null
            }

            // Extrai a cidade preservando acentos/maiúsculas e conectores internos (ex.: "Rio de Janeiro"),
            // e separando eventual UF brasileira (ex.: "SP").
            val rawParts = WORD_REGEX.findAll(cleaned).map { it.value }.toList()
            val locationParts = mutableListOf<String>()
            var stateCode: String? = null
            for (index in rawParts.indices) {
                val part = rawParts[index]
                val partFolded = foldTextStatic(part)
                if (partFolded.isEmpty()) continue
                val upper = partFolded.uppercase(Locale.US)
                val nextFolded = rawParts.getOrNull(index + 1)?.let(::foldTextStatic)
                val isStateToken = upper in BR_STATE_NAMES && (
                    upper != "SE" ||
                        part == "SE" ||
                        (locationParts.isNotEmpty() && nextFolded !in setOf("vai", "pode", "tem", "ha", "esta", "chove"))
                    )
                if (isStateToken) {
                    stateCode = upper
                    continue
                }
                if (partFolded in WEATHER_LOCATION_STRIP_TOKENS) continue
                if (partFolded in LOCATION_CONNECTOR_TOKENS && locationParts.isEmpty()) continue
                locationParts.add(part)
            }
            while (locationParts.isNotEmpty() &&
                foldTextStatic(locationParts.last()) in LOCATION_CONNECTOR_TOKENS
            ) {
                locationParts.removeAt(locationParts.lastIndex)
            }

            val rawLocation = locationParts.joinToString(" ").trim()
            val foldedLocation = foldTextStatic(rawLocation)
            val isCountryWide = foldedLocation == "brasil"
            val resolvedLocation = when {
                rawLocation.isEmpty() && stateCode != null -> BR_STATE_NAMES[stateCode] ?: DEFAULT_TOPIC
                rawLocation.isEmpty() -> DEFAULT_TOPIC
                foldedLocation == "araraquara" -> "Araraquara"
                foldedLocation == "sao carlos" -> "São Carlos"
                foldedLocation == "brasil" -> "Brasil"
                else -> rawLocation
            }
            return WeatherQuery(
                rawTopic = cleaned,
                locationQuery = resolvedLocation,
                stateCode = stateCode,
                isCountryWide = isCountryWide,
            )
        }

        private fun foldTextStatic(raw: String): String {
            val normalized = Normalizer.normalize(raw, Normalizer.Form.NFD)
            return DIACRITICS_REGEX.replace(normalized, "").lowercase(Locale.US).trim()
        }

        fun normalizeTopic(raw: String): String {
            val cleaned = raw.replace(MULTISPACE_REGEX, " ").trim().take(60)
            return cleaned.ifBlank { DEFAULT_TOPIC }
        }

        const val MAX_SAVED_TOPICS: Int = 10

        fun topicKey(raw: String): String {
            val cleaned = raw.replace(MULTISPACE_REGEX, " ").trim()
            val normalized = Normalizer.normalize(cleaned, Normalizer.Form.NFD)
            return DIACRITICS_REGEX.replace(normalized, "").lowercase(Locale.US)
        }

        fun canonicalizeTopic(raw: String): String {
            val cleaned = normalizeTopic(raw)
            val key = topicKey(cleaned)
            return SUGGESTED_TOPICS.firstOrNull { topicKey(it) == key } ?: cleaned
        }

        fun isBuiltInTopic(topic: String): Boolean {
            val key = topicKey(topic)
            return SUGGESTED_TOPICS.any { topicKey(it) == key }
        }

        fun recordSavedTopic(
            existing: List<String>,
            rawTopic: String,
            maxSaved: Int = MAX_SAVED_TOPICS,
        ): List<String> {
            val limit = maxSaved.coerceAtLeast(1)
            val canonical = canonicalizeTopic(rawTopic)
            val defaultKey = topicKey(DEFAULT_TOPIC)
            val targetKey = topicKey(canonical)
            if (targetKey == defaultKey) {
                return existing.filter { topicKey(it) != defaultKey }.take(limit)
            }
            val updated = mutableListOf(canonical)
            val seen = hashSetOf(targetKey)
            for (item in existing) {
                val trimmed = item.replace(MULTISPACE_REGEX, " ").trim().take(60)
                if (trimmed.isEmpty()) continue
                val cleanItem = canonicalizeTopic(trimmed)
                val key = topicKey(cleanItem)
                if (key != defaultKey && seen.add(key)) {
                    updated.add(cleanItem)
                    if (updated.size >= limit) break
                }
            }
            return updated
        }

        fun removeSavedTopic(existing: List<String>, targetTopic: String): List<String> {
            val targetKey = topicKey(targetTopic)
            return existing.filterNot { topicKey(it) == targetKey }
        }

        fun buildSuggestedTopics(savedTopics: List<String>): List<String> {
            val result = mutableListOf<String>()
            val seenKeys = HashSet<String>()

            fun addIfNew(raw: String) {
                val trimmed = raw.replace(MULTISPACE_REGEX, " ").trim().take(60)
                if (trimmed.isEmpty()) return
                val canonical = canonicalizeTopic(trimmed)
                if (seenKeys.add(topicKey(canonical))) {
                    result.add(canonical)
                }
            }

            // Mantém Araraquara fixa em primeiro e exibe os assuntos buscados logo ao lado.
            addIfNew(DEFAULT_TOPIC)
            savedTopics.forEach(::addIfNew)
            SUGGESTED_TOPICS.forEach(::addIfNew)
            return result
        }
    }
}
