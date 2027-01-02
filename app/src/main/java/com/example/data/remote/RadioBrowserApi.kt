package com.example.data.remote

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.model.EpisodeItem
import com.example.data.model.RADIO_FEED_KEY
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class RadioStationDto(
    @Json(name = "stationuuid") val stationUuid: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "url") val url: String = "",
    @Json(name = "url_resolved") val urlResolved: String = "",
    @Json(name = "favicon") val favicon: String = "",
    @Json(name = "country") val country: String = "",
    @Json(name = "countrycode") val countryCode: String = "",
    @Json(name = "state") val state: String = "",
    @Json(name = "tags") val tags: String = "",
    @Json(name = "codec") val codec: String = "",
    @Json(name = "bitrate") val bitrate: Int = 0,
    @Json(name = "votes") val votes: Int = 0,
    @Json(name = "clickcount") val clickCount: Int = 0,
    @Json(name = "lastcheckok") val lastCheckOk: Int = 1,
)

@Immutable
@JsonClass(generateAdapter = true)
data class RadioStation(
    val stationUuid: String,
    val name: String,
    val streamUrl: String,
    val faviconUrl: String = "",
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val votes: Int = 0,
) {
    val episodeId: String
        get() = "radio_$stationUuid"

    val subtitleLabel: String
        get() {
            val location = listOf(state.trim(), country.trim())
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
            val quality = if (bitrate > 0) "${bitrate} kbps" else codec.uppercase().ifBlank { "" }
            return listOf(location, quality)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .ifBlank { "Rádio ao vivo" }
        }

    fun toEpisodeItem(): EpisodeItem {
        val desc = buildString {
            append("Transmissão ao vivo")
            if (subtitleLabel.isNotBlank()) {
                append(" • ")
                append(subtitleLabel)
            }
            if (tags.isNotBlank()) {
                append("\n")
                append(tags.split(',').take(4).joinToString(" • ") { it.trim() })
            }
        }
        return EpisodeItem(
            id = episodeId,
            feedUrl = RADIO_FEED_KEY,
            podcastTitle = subtitleLabel.ifBlank { "Rádio ao vivo" },
            podcastArtworkUrl = faviconUrl,
            title = name,
            description = desc,
            audioUrl = streamUrl,
            artworkUrl = faviconUrl,
            pubDate = "AO VIVO",
            publishedEpochMs = System.currentTimeMillis(),
            durationMs = 0L,
            isLocal = false,
            isShortAudio = false,
        )
    }
}

interface RadioBrowserRetrofitApi {
    @GET("json/stations/search")
    suspend fun searchStations(
        @Query("name") name: String? = null,
        @Query("tag") tag: String? = null,
        @Query("countrycode") countryCode: String? = null,
        @Query("order") order: String = "votes",
        @Query("reverse") reverse: Boolean = true,
        @Query("hidebroken") hideBroken: Boolean = true,
        @Query("limit") limit: Int = 35,
    ): List<RadioStationDto>

    @GET("json/stations/topvote/35")
    suspend fun getTopWorldStations(
        @Query("hidebroken") hideBroken: Boolean = true,
    ): List<RadioStationDto>
}

/**
 * Fetches live Brazilian and global radio stations from the free, open
 * Radio Browser directory (no API key required) with automatic mirror fallback.
 */
class RadioBrowserClient(
    private val moshi: Moshi = Moshi.Builder().build(),
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", "OndaCast/1.0")
                .build()
            chain.proceed(request)
        }
        .build()

    private val apis: List<RadioBrowserRetrofitApi> = MIRROR_BASES.map { baseUrl ->
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(httpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(RadioBrowserRetrofitApi::class.java)
    }

    suspend fun getBrazilTopStations(): List<RadioStation> = withContext(Dispatchers.IO) {
        callWithFallback { api ->
            api.searchStations(countryCode = "BR", order = "votes", reverse = true, limit = 40)
        }
    }

    suspend fun getWorldTopStations(): List<RadioStation> = withContext(Dispatchers.IO) {
        callWithFallback { api ->
            api.getTopWorldStations(hideBroken = true)
        }
    }

    suspend fun getClassicalStations(): List<RadioStation> = withContext(Dispatchers.IO) {
        callWithFallback { api ->
            api.searchStations(tag = "classical", order = "votes", reverse = true, limit = 45)
        }
    }

    suspend fun getPianoStations(): List<RadioStation> = withContext(Dispatchers.IO) {
        callWithFallback { api ->
            api.searchStations(tag = "piano", order = "votes", reverse = true, limit = 45)
        }
    }

    suspend fun searchStations(query: String): List<RadioStation> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        callWithFallback { api ->
            api.searchStations(name = clean, order = "votes", reverse = true, limit = 40)
        }
    }

    private suspend fun callWithFallback(
        block: suspend (RadioBrowserRetrofitApi) -> List<RadioStationDto>,
    ): List<RadioStation> {
        var lastError: Exception? = null
        for (api in apis) {
            try {
                val raw = block(api)
                val mapped = mapAndClean(raw)
                if (mapped.isNotEmpty()) return mapped
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (lastError != null) throw lastError
        return emptyList()
    }

    private fun mapAndClean(raw: List<RadioStationDto>): List<RadioStation> {
        val seenUrls = HashSet<String>()
        val result = ArrayList<RadioStation>(raw.size)
        for (dto in raw) {
            if (dto.lastCheckOk == 0) continue
            val cleanName = dto.name.trim()
            if (cleanName.isBlank()) continue
            val candidateUrl = dto.urlResolved.trim().ifBlank { dto.url.trim() }
            if (!candidateUrl.startsWith("http://", ignoreCase = true) &&
                !candidateUrl.startsWith("https://", ignoreCase = true)
            ) continue
            val lowerUrl = candidateUrl.lowercase()
            if (lowerUrl.endsWith(".pls") || lowerUrl.endsWith(".asx") || lowerUrl.endsWith(".ram")) continue
            val normalizedKey = lowerUrl.trimEnd('/')
            if (!seenUrls.add(normalizedKey)) continue

            result.add(
                RadioStation(
                    stationUuid = dto.stationUuid.ifBlank { candidateUrl.hashCode().toString() },
                    name = cleanName,
                    streamUrl = candidateUrl,
                    faviconUrl = dto.favicon.trim().takeIf {
                        it.startsWith("http://", ignoreCase = true) ||
                            it.startsWith("https://", ignoreCase = true)
                    }.orEmpty(),
                    country = dto.country.trim(),
                    countryCode = dto.countryCode.trim().uppercase(),
                    state = dto.state.trim(),
                    tags = dto.tags.trim(),
                    codec = dto.codec.trim(),
                    bitrate = dto.bitrate,
                    votes = dto.votes,
                )
            )
            if (result.size >= 30) break
        }
        return result
    }

    companion object {
        private val MIRROR_BASES = listOf(
            "https://de1.api.radio-browser.info/",
            "https://at1.api.radio-browser.info/",
            "https://nl1.api.radio-browser.info/",
        )
    }
}

/**
 * Persists favorite live radio stations in SharedPreferences as JSON via Moshi
 * so no Room database migration is needed.
 */
class RadioFavoritesPreferences(
    context: Context,
    private val moshi: Moshi = Moshi.Builder().build(),
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )
    private val listType = Types.newParameterizedType(List::class.java, RadioStation::class.java)
    private val adapter = moshi.adapter<List<RadioStation>>(listType)

    fun load(): List<RadioStation> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return try {
            adapter.fromJson(raw).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(favorites: List<RadioStation>) {
        val json = try {
            adapter.toJson(favorites)
        } catch (_: Exception) {
            return
        }
        prefs.edit().putString(KEY_FAVORITES, json).apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_radio_favorites_prefs"
        private const val KEY_FAVORITES = "favorite_stations_json"
    }
}
