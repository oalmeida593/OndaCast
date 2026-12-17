package com.example.data.remote

import android.content.Context
import android.net.Uri
import com.example.data.CoverImageOptimizer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class CoverMediaKind {
    AUDIOBOOK,
    MUSIC,
    PODCAST,
}

enum class CoverSource(val displayLabel: String) {
    ITUNES("iTunes"),
    DEEZER("Deezer"),
    GOOGLE_BOOKS("Google Books"),
    OPEN_LIBRARY("Open Library"),
    MUSICBRAINZ("MusicBrainz"),
}

data class CoverArtCandidate(
    val imageUrl: String,
    val thumbnailUrl: String,
    val title: String,
    val subtitle: String,
    val source: CoverSource,
)

@JsonClass(generateAdapter = true)
data class ItunesMediaSearchResponse(
    @Json(name = "resultCount") val resultCount: Int = 0,
    @Json(name = "results") val results: List<ItunesMediaItemDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ItunesMediaItemDto(
    @Json(name = "wrapperType") val wrapperType: String? = null,
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "collectionName") val collectionName: String? = null,
    @Json(name = "trackName") val trackName: String? = null,
    @Json(name = "artistName") val artistName: String? = null,
    @Json(name = "artworkUrl600") val artworkUrl600: String? = null,
    @Json(name = "artworkUrl100") val artworkUrl100: String? = null,
    @Json(name = "artworkUrl60") val artworkUrl60: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenLibrarySearchResponse(
    @Json(name = "docs") val docs: List<OpenLibraryDocDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenLibraryDocDto(
    @Json(name = "title") val title: String? = null,
    @Json(name = "author_name") val authorNames: List<String>? = null,
    @Json(name = "cover_i") val coverId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleBooksResponse(
    @Json(name = "items") val items: List<GoogleBookItemDto>? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleBookItemDto(
    @Json(name = "volumeInfo") val volumeInfo: GoogleBookVolumeInfoDto? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleBookVolumeInfoDto(
    @Json(name = "title") val title: String? = null,
    @Json(name = "authors") val authors: List<String>? = null,
    @Json(name = "imageLinks") val imageLinks: GoogleBookImageLinksDto? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleBookImageLinksDto(
    @Json(name = "thumbnail") val thumbnail: String? = null,
    @Json(name = "smallThumbnail") val smallThumbnail: String? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumSearchResponse(
    @Json(name = "data") val data: List<DeezerAlbumDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumDto(
    @Json(name = "title") val title: String? = null,
    @Json(name = "cover_xl") val coverXl: String? = null,
    @Json(name = "cover_big") val coverBig: String? = null,
    @Json(name = "cover_medium") val coverMedium: String? = null,
    @Json(name = "artist") val artist: DeezerArtistDto? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerTrackSearchResponse(
    @Json(name = "data") val data: List<DeezerTrackDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class DeezerTrackDto(
    @Json(name = "title") val title: String? = null,
    @Json(name = "artist") val artist: DeezerArtistDto? = null,
    @Json(name = "album") val album: DeezerAlbumDto? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerArtistDto(
    @Json(name = "name") val name: String? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzReleaseResponse(
    @Json(name = "releases") val releases: List<MusicBrainzReleaseDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzReleaseDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "artist-credit") val artistCredit: List<MusicBrainzArtistCreditDto>? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzArtistCreditDto(
    @Json(name = "name") val name: String? = null,
)

interface CoverItunesApi {
    @GET("search")
    suspend fun searchMedia(
        @Query("term") term: String,
        @Query("media") media: String? = null,
        @Query("entity") entity: String? = null,
        @Query("limit") limit: Int = 10,
    ): ItunesMediaSearchResponse
}

interface OpenLibraryApi {
    @GET("search.json")
    suspend fun searchBooks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 8,
    ): OpenLibrarySearchResponse
}

interface GoogleBooksApi {
    @GET("books/v1/volumes")
    suspend fun searchVolumes(
        @Query("q") query: String,
        @Query("maxResults") maxResults: Int = 8,
    ): GoogleBooksResponse
}

interface DeezerApi {
    @GET("search/album")
    suspend fun searchAlbums(
        @Query("q") query: String,
        @Query("limit") limit: Int = 8,
    ): DeezerAlbumSearchResponse

    @GET("search/track")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 8,
    ): DeezerTrackSearchResponse
}

interface MusicBrainzApi {
    @GET("ws/2/release/")
    suspend fun searchReleases(
        @Query("query") query: String,
        @Query("fmt") fmt: String = "json",
        @Query("limit") limit: Int = 5,
        @Header("User-Agent") userAgent: String = "OndaCast/1.0 (Android Audio Player)",
    ): MusicBrainzReleaseResponse
}

class CoverArtManager(
    context: Context,
    private val okHttpClient: OkHttpClient,
    moshi: Moshi,
) {
    private val appContext = context.applicationContext

    private val itunesApi: CoverItunesApi = Retrofit.Builder()
        .baseUrl("https://itunes.apple.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(CoverItunesApi::class.java)

    private val openLibraryApi: OpenLibraryApi = Retrofit.Builder()
        .baseUrl("https://openlibrary.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(OpenLibraryApi::class.java)

    private val googleBooksApi: GoogleBooksApi = Retrofit.Builder()
        .baseUrl("https://www.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GoogleBooksApi::class.java)

    private val deezerApi: DeezerApi = Retrofit.Builder()
        .baseUrl("https://api.deezer.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(DeezerApi::class.java)

    private val musicBrainzApi: MusicBrainzApi = Retrofit.Builder()
        .baseUrl("https://musicbrainz.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(MusicBrainzApi::class.java)

    /**
     * Searches iTunes first, then falls back across other providers depending on [mediaKind]
     * if iTunes returns no results or fails.
     */
    suspend fun findBestCoverAndDownload(
        title: String,
        author: String = "",
        mediaKind: CoverMediaKind,
        cacheKey: String,
    ): String? = withContext(Dispatchers.IO) {
        val cleanTitle = normalizeSearchQuery(title)
        val cleanAuthor = normalizeAuthor(author)
        if (cleanTitle.isBlank() && cleanAuthor.isBlank()) return@withContext null

        val primaryQuery = listOf(cleanTitle, cleanAuthor)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        val candidates = mutableListOf<CoverArtCandidate>()

        // 1. iTunes Search (primary source)
        candidates += safeSearchItunes(primaryQuery, mediaKind)
        if (candidates.isEmpty() && cleanTitle.isNotBlank() && cleanAuthor.isNotBlank()) {
            candidates += safeSearchItunes(cleanTitle, mediaKind)
        }
        // Broaden iTunes search without media restriction if specific media yielded nothing
        if (candidates.isEmpty() && mediaKind == CoverMediaKind.AUDIOBOOK) {
            candidates += safeSearchItunes(primaryQuery, CoverMediaKind.MUSIC)
        } else if (candidates.isEmpty() && mediaKind == CoverMediaKind.PODCAST) {
            candidates += safeSearchItunesUnrestricted(primaryQuery)
            if (candidates.isEmpty() && cleanTitle.isNotBlank() && cleanAuthor.isNotBlank()) {
                candidates += safeSearchItunesUnrestricted(cleanTitle)
            }
        }

        // 2. Fallback providers if iTunes missed
        if (candidates.isEmpty()) {
            when (mediaKind) {
                CoverMediaKind.AUDIOBOOK -> {
                    candidates += safeSearchGoogleBooks(primaryQuery)
                    if (candidates.isEmpty() && cleanTitle.isNotBlank()) {
                        candidates += safeSearchGoogleBooks(cleanTitle)
                    }
                    if (candidates.isEmpty()) {
                        candidates += safeSearchOpenLibrary(primaryQuery)
                    }
                    if (candidates.isEmpty() && cleanTitle.isNotBlank()) {
                        candidates += safeSearchOpenLibrary(cleanTitle)
                    }
                    if (candidates.isEmpty()) {
                        candidates += safeSearchDeezer(primaryQuery)
                    }
                }
                CoverMediaKind.MUSIC -> {
                    candidates += safeSearchDeezer(primaryQuery)
                    if (candidates.isEmpty() && cleanTitle.isNotBlank()) {
                        candidates += safeSearchDeezer(cleanTitle)
                    }
                    if (candidates.isEmpty()) {
                        candidates += safeSearchMusicBrainz(primaryQuery)
                    }
                }
                CoverMediaKind.PODCAST -> {
                    candidates += safeSearchDeezer(primaryQuery)
                    if (candidates.isEmpty() && cleanTitle.isNotBlank()) {
                        candidates += safeSearchDeezer(cleanTitle)
                    }
                    if (candidates.isEmpty()) {
                        candidates += safeSearchGoogleBooks(primaryQuery)
                    }
                }
            }
        }

        for (candidate in candidates.take(6)) {
            val savedUri = downloadAndSaveCover(candidate.imageUrl, cacheKey)
            if (!savedUri.isNullOrBlank()) {
                return@withContext savedUri
            }
        }
        null
    }

    /**
     * Queries iTunes and fallback sources in parallel so the user can choose from multiple covers.
     */
    suspend fun searchCandidatesAcrossProviders(
        query: String,
        mediaKind: CoverMediaKind,
    ): List<CoverArtCandidate> = withContext(Dispatchers.IO) {
        val normalized = normalizeSearchQuery(query)
        if (normalized.isBlank()) return@withContext emptyList()

        coroutineScope {
            val itunesDeferred = async { safeSearchItunes(normalized, mediaKind) }
            val secondaryDeferred = when (mediaKind) {
                CoverMediaKind.AUDIOBOOK -> listOf(
                    async { safeSearchGoogleBooks(normalized) },
                    async { safeSearchOpenLibrary(normalized) },
                    async { safeSearchItunes(normalized, CoverMediaKind.PODCAST) },
                )
                CoverMediaKind.MUSIC -> listOf(
                    async { safeSearchDeezer(normalized) },
                    async { safeSearchMusicBrainz(normalized) },
                )
                CoverMediaKind.PODCAST -> listOf(
                    async { safeSearchItunes(normalized, CoverMediaKind.AUDIOBOOK) },
                    async { safeSearchDeezer(normalized) },
                )
            }

            val combined = itunesDeferred.await() + secondaryDeferred.awaitAll().flatten()
            combined.distinctBy { it.imageUrl }
        }
    }

    suspend fun downloadAndSaveCover(
        imageUrl: String,
        cacheKey: String,
    ): String? = withContext(Dispatchers.IO) {
        val normalizedUrl = upgradeToHttps(imageUrl.trim())
        if (normalizedUrl.isBlank()) return@withContext null

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "OndaCast/1.0 (Android Audio Player)")
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                val bytes = body.bytes()
                if (!isValidImagePayload(bytes, contentType)) {
                    return@withContext null
                }

                // Guarda leve e menor (max 512px, WebP q80), nao o original.
                val optimized = CoverImageOptimizer.optimize(bytes)
                val savedBytes = optimized?.bytes ?: bytes
                val ext = optimized?.extension ?: when {
                    contentType.contains("png") || isPng(bytes) -> "png"
                    contentType.contains("webp") || isWebp(bytes) -> "webp"
                    else -> "jpg"
                }
                val coverDir = File(appContext.filesDir, "book_covers").apply { mkdirs() }
                // Clean old extensions for the same cacheKey so stale files don't linger
                listOf("jpg", "png", "webp").forEach { oldExt ->
                    if (oldExt != ext) {
                        File(coverDir, "auto_${sha256Short(cacheKey)}.$oldExt").delete()
                    }
                }
                val outFile = File(coverDir, "auto_${sha256Short(cacheKey)}.$ext")
                outFile.writeBytes(savedBytes)
                // Append cache-busting query? File URI works directly; add timestamp only in memory if needed,
                // wait: Android Uri.fromFile gives clean file:///... path which Coil & Media3 load reliably.
                Uri.fromFile(outFile).toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun savePickedImageUri(
        sourceUri: Uri,
        cacheKey: String,
    ): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: return@withContext null
            if (!isValidImagePayload(bytes, "image/jpeg")) return@withContext null
            val optimized = CoverImageOptimizer.optimize(bytes)
            val savedBytes = optimized?.bytes ?: bytes
            val ext = optimized?.extension ?: when {
                isPng(bytes) -> "png"
                isWebp(bytes) -> "webp"
                else -> "jpg"
            }
            val coverDir = File(appContext.filesDir, "book_covers").apply { mkdirs() }
            val outFile = File(coverDir, "custom_${sha256Short(cacheKey)}_${System.currentTimeMillis()}.$ext")
            outFile.writeBytes(savedBytes)
            Uri.fromFile(outFile).toString()
        } catch (_: Exception) {
            null
        }
    }

    fun getCachedAutoCoverUri(cacheKey: String): String? {
        val coverDir = File(appContext.filesDir, "book_covers")
        if (!coverDir.exists()) return null
        val hash = sha256Short(cacheKey)
        for (ext in listOf("jpg", "png", "webp")) {
            val file = File(coverDir, "auto_$hash.$ext")
            if (file.exists() && file.length() >= MIN_IMAGE_BYTES) {
                return Uri.fromFile(file).toString()
            }
        }
        return null
    }

    fun isLocalCoverMissing(coverUri: String): Boolean {
        if (coverUri.isBlank()) return true
        if (coverUri.startsWith("file://")) {
            val path = Uri.parse(coverUri).path ?: return true
            val file = File(path)
            return !file.exists() || file.length() < MIN_IMAGE_BYTES
        }
        return false
    }

    suspend fun isLocalOrAlbumCoverMissing(coverUri: String): Boolean = withContext(Dispatchers.IO) {
        if (isLocalCoverMissing(coverUri)) return@withContext true
        if (coverUri.startsWith("content://media/external/audio/albumart")) {
            return@withContext try {
                val hasBytes = appContext.contentResolver.openInputStream(Uri.parse(coverUri))?.use { stream ->
                    stream.read(ByteArray(16)) > 0
                } ?: false
                !hasBytes
            } catch (_: Exception) {
                true
            }
        }
        false
    }

    private suspend fun safeSearchItunesUnrestricted(query: String): List<CoverArtCandidate> {
        return try {
            val res = itunesApi.searchMedia(term = query, media = null, entity = null, limit = 10)
            mapItunesResults(res.results)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun safeSearchItunes(
        query: String,
        mediaKind: CoverMediaKind,
    ): List<CoverArtCandidate> {
        return try {
            val (media, entity) = when (mediaKind) {
                CoverMediaKind.AUDIOBOOK -> "audiobook" to "audiobook"
                CoverMediaKind.MUSIC -> "music" to "album"
                CoverMediaKind.PODCAST -> "podcast" to "podcast"
            }
            val primary = itunesApi.searchMedia(term = query, media = media, entity = entity, limit = 10)
            var mapped = mapItunesResults(primary.results)
            // For music, also check song entity if album returned nothing
            if (mapped.isEmpty() && mediaKind == CoverMediaKind.MUSIC) {
                val songRes = itunesApi.searchMedia(term = query, media = "music", entity = "song", limit = 10)
                mapped = mapItunesResults(songRes.results)
            }
            mapped
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun mapItunesResults(items: List<ItunesMediaItemDto>): List<CoverArtCandidate> {
        return items.mapNotNull { item ->
            val rawArt = item.artworkUrl600?.takeIf { it.isNotBlank() }
                ?: item.artworkUrl100?.takeIf { it.isNotBlank() }
                ?: item.artworkUrl60?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val highRes = upgradeItunesArtworkUrl(rawArt)
            val thumb = upgradeToHttps(item.artworkUrl100 ?: rawArt)
            val title = item.collectionName?.takeIf { it.isNotBlank() }
                ?: item.trackName?.takeIf { it.isNotBlank() }
                ?: "Capa iTunes"
            val subtitle = item.artistName?.trim().orEmpty()
            CoverArtCandidate(
                imageUrl = highRes,
                thumbnailUrl = thumb,
                title = title,
                subtitle = subtitle,
                source = CoverSource.ITUNES,
            )
        }
    }

    private suspend fun safeSearchGoogleBooks(query: String): List<CoverArtCandidate> {
        return try {
            val res = googleBooksApi.searchVolumes(query = query, maxResults = 8)
            res.items.orEmpty().mapNotNull { item ->
                val info = item.volumeInfo ?: return@mapNotNull null
                val rawUrl = info.imageLinks?.thumbnail?.takeIf { it.isNotBlank() }
                    ?: info.imageLinks?.smallThumbnail?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val cleanUrl = upgradeGoogleBooksUrl(rawUrl)
                CoverArtCandidate(
                    imageUrl = cleanUrl,
                    thumbnailUrl = upgradeToHttps(rawUrl),
                    title = info.title.orEmpty().ifBlank { "Livro" },
                    subtitle = info.authors.orEmpty().joinToString(", "),
                    source = CoverSource.GOOGLE_BOOKS,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun safeSearchOpenLibrary(query: String): List<CoverArtCandidate> {
        return try {
            val res = openLibraryApi.searchBooks(query = query, limit = 8)
            res.docs.mapNotNull { doc ->
                val coverId = doc.coverId ?: return@mapNotNull null
                if (coverId <= 0L) return@mapNotNull null
                val large = "https://covers.openlibrary.org/b/id/$coverId-L.jpg?default=false"
                val med = "https://covers.openlibrary.org/b/id/$coverId-M.jpg?default=false"
                CoverArtCandidate(
                    imageUrl = large,
                    thumbnailUrl = med,
                    title = doc.title.orEmpty().ifBlank { "Livro" },
                    subtitle = doc.authorNames.orEmpty().joinToString(", "),
                    source = CoverSource.OPEN_LIBRARY,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun safeSearchDeezer(query: String): List<CoverArtCandidate> {
        return try {
            val albumRes = deezerApi.searchAlbums(query = query, limit = 8)
            val fromAlbums = albumRes.data.mapNotNull { album ->
                val big = album.coverBig?.takeIf { it.isNotBlank() }
                    ?: album.coverXl?.takeIf { it.isNotBlank() }
                    ?: album.coverMedium?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                CoverArtCandidate(
                    imageUrl = upgradeToHttps(big),
                    thumbnailUrl = upgradeToHttps(album.coverMedium ?: big),
                    title = album.title.orEmpty().ifBlank { "Álbum" },
                    subtitle = album.artist?.name.orEmpty(),
                    source = CoverSource.DEEZER,
                )
            }
            if (fromAlbums.isNotEmpty()) return fromAlbums

            val trackRes = deezerApi.searchTracks(query = query, limit = 8)
            trackRes.data.mapNotNull { track ->
                val album = track.album ?: return@mapNotNull null
                val big = album.coverBig?.takeIf { it.isNotBlank() }
                    ?: album.coverXl?.takeIf { it.isNotBlank() }
                    ?: album.coverMedium?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                CoverArtCandidate(
                    imageUrl = upgradeToHttps(big),
                    thumbnailUrl = upgradeToHttps(album.coverMedium ?: big),
                    title = album.title ?: track.title.orEmpty().ifBlank { "Faixa" },
                    subtitle = track.artist?.name.orEmpty(),
                    source = CoverSource.DEEZER,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun safeSearchMusicBrainz(query: String): List<CoverArtCandidate> {
        return try {
            val res = musicBrainzApi.searchReleases(query = query, limit = 5)
            res.releases.mapNotNull { rel ->
                val mbid = rel.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val url = "https://coverartarchive.org/release/$mbid/front-500"
                val artist = rel.artistCredit.orEmpty()
                    .mapNotNull { it.name }
                    .joinToString(", ")
                CoverArtCandidate(
                    imageUrl = url,
                    thumbnailUrl = "https://coverartarchive.org/release/$mbid/front-250",
                    title = rel.title.orEmpty().ifBlank { "Álbum" },
                    subtitle = artist,
                    source = CoverSource.MUSICBRAINZ,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val MIN_IMAGE_BYTES = 1024

        internal fun normalizeSearchQuery(raw: String): String {
            var cleaned = raw
                .replace(Regex("\\.[a-zA-Z0-9]{2,4}$"), " ")
                .replace(Regex("\\[[^\\]]*\\]"), " ")
                .replace(Regex("\\((?:audiobook|audiolivro|unabridged|mp3|m4b|m4a|flac|aac|\\d{4}|\\d+\\s*kbps)\\)", RegexOption.IGNORE_CASE), " ")
                .replace('_', ' ')
                .replace(Regex("\\b(?:disc|cd|part|parte|vol|volume|cap|capitulo|capítulo)\\s*\\d+\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("^\\d{1,3}\\s*[-.]\\s*"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length > 80) {
                cleaned = cleaned.take(80).trim()
            }
            return cleaned
        }

        internal fun normalizeAuthor(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            if (trimmed.startsWith("Pasta local", ignoreCase = true) ||
                trimmed.startsWith("Criador independente", ignoreCase = true) ||
                trimmed.startsWith("Autor desconhecido", ignoreCase = true)
            ) {
                return ""
            }
            return trimmed
        }

        internal fun upgradeItunesArtworkUrl(url: String): String {
            val https = upgradeToHttps(url)
            return https
                .replace(Regex("/\\d+x\\d+bb\\.(jpg|png|webp)", RegexOption.IGNORE_CASE), "/512x512bb.$1")
        }

        internal fun upgradeGoogleBooksUrl(url: String): String {
            return upgradeToHttps(url)
                .replace("&edge=curl", "")
                .replace("zoom=1", "zoom=2")
                .replace("zoom=5", "zoom=2")
        }

        internal fun upgradeToHttps(url: String): String {
            return if (url.startsWith("http://", ignoreCase = true)) {
                "https://" + url.substring(7)
            } else {
                url
            }
        }

        internal fun isValidImagePayload(bytes: ByteArray, contentType: String): Boolean {
            if (bytes.size < MIN_IMAGE_BYTES) return false
            if (contentType.isNotBlank() &&
                !contentType.startsWith("image/") &&
                !contentType.contains("octet-stream")
            ) {
                return false
            }
            return isJpeg(bytes) || isPng(bytes) || isWebp(bytes)
        }

        private fun isJpeg(b: ByteArray): Boolean =
            b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

        private fun isPng(b: ByteArray): Boolean =
            b.size >= 4 &&
                b[0] == 0x89.toByte() &&
                b[1] == 0x50.toByte() &&
                b[2] == 0x4E.toByte() &&
                b[3] == 0x47.toByte()

        private fun isWebp(b: ByteArray): Boolean =
            b.size >= 12 &&
                b[0] == 'R'.code.toByte() &&
                b[1] == 'I'.code.toByte() &&
                b[2] == 'F'.code.toByte() &&
                b[3] == 'F'.code.toByte() &&
                b[8] == 'W'.code.toByte() &&
                b[9] == 'E'.code.toByte() &&
                b[10] == 'B'.code.toByte() &&
                b[11] == 'P'.code.toByte()

        private fun sha256Short(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            return bytes.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
