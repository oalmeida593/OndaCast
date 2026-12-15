package com.example.data

import android.content.Context
import android.net.Uri
import com.example.data.local.FolderInspectionResult
import com.example.data.local.LocalAudiobookScanner
import com.example.data.local.PodcastDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PodcastShow
import com.example.data.remote.ItunesSearchApi
import com.example.data.remote.RssFeedParser
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

data class BatchFolderScanProgress(
    val total: Int,
    val completed: Int,
    val succeeded: Int,
    val failed: Int,
    val lastImported: LocalFolderBook? = null,
    val errors: List<String> = emptyList(),
)

data class AutoSyncFoldersResult(
    val foldersScanned: Int,
    val foldersWithNewFiles: Int,
    val totalNewFiles: Int,
    val totalRemovedFiles: Int,
    val updatedFolderTitles: List<String> = emptyList(),
)

class PodcastRepository(
    context: Context,
    private val dao: PodcastDao,
) {
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val itunesApi: ItunesSearchApi = Retrofit.Builder()
        .baseUrl("https://itunes.apple.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(ItunesSearchApi::class.java)

    private val rssFeedParser = RssFeedParser(okHttpClient)
    private val localScanner = LocalAudiobookScanner(context.applicationContext)

    val featuredShows: List<PodcastShow> = listOf(
        PodcastShow(
            feedUrl = "https://jovemnerd.com.br/feed-nerdcast/",
            title = "NerdCast",
            author = "Jovem Nerd",
            description = "O mundo pop, ciência, história, tecnologia e humor com a bancada mais icônica do Brasil.",
            artworkUrl = "https://uploads.jovemnerd.com.br/wp-content/uploads/2021/07/nerdcast_cover_2021.jpg",
            genre = "Cultura",
        ),
        PodcastShow(
            feedUrl = "https://xadrezverbal.com/feed/podcast/",
            title = "Xadrez Verbal",
            author = "Filipe Figueiredo & Matias Pinto",
            description = "Análise semanal aprofundada de política internacional, geopolítica e história contemporânea.",
            artworkUrl = "https://xadrezverbal.com/wp-content/uploads/2018/05/cropped-xadrez_verbal_logo_quadrado.jpg",
            genre = "Notícias",
        ),
        PodcastShow(
            feedUrl = "https://portalcafebrasil.com.br/feed/podcast/",
            title = "Café Brasil",
            author = "Luciano Pires",
            description = "Reflexões provocativas sobre cultura, comportamento, liderança e repertório.",
            artworkUrl = "https://portalcafebrasil.com.br/wp-content/uploads/2020/02/cafe-brasil-capa-1400.jpg",
            genre = "Cultura",
        ),
        PodcastShow(
            feedUrl = "https://feed.syntax.fm/rss",
            title = "Syntax",
            author = "Wes Bos & Scott Tolinski",
            description = "Episódios diretos ao ponto sobre desenvolvimento web, arquitetura moderna, CSS e TypeScript.",
            artworkUrl = "https://i0.wp.com/syntax.fm/static/logo.png",
            genre = "Tecnologia",
        ),
        PodcastShow(
            feedUrl = "https://feeds.npr.org/500005/podcast.xml",
            title = "NPR News Now",
            author = "NPR",
            description = "As principais manchetes globais atualizadas a cada hora em boletins rápidos de cinco minutos.",
            artworkUrl = "https://media.npr.org/assets/img/2023/03/01/npr-news-now_tile-2023_sq-843769428b0219c6a73eb9f4a99d837692aa5069.jpg",
            genre = "Notícias",
        ),
        PodcastShow(
            feedUrl = "https://feeds.feedburner.com/tedtalks_audio",
            title = "TED Talks Daily",
            author = "TED",
            description = "Ideias transformadoras de cientistas, designers, artistas e pensadores do mundo todo.",
            artworkUrl = "https://pi.tedcdn.com/r/pe.tedcdn.com/images/ted/59315b293572d6e98966e2664683b43281d76818_1600x1200.jpg",
            genre = "Ciência",
        ),
    )

    fun observeSubscribedShows(): Flow<List<PodcastShow>> =
        dao.observeSubscribedPodcasts().map { list -> list.map { it.toDomain() } }

    fun observeEpisodes(feedUrl: String): Flow<List<EpisodeItem>> =
        dao.observeEpisodesForFeed(feedUrl).map { list -> list.map { it.toDomain() } }

    fun observeInProgressEpisodes(): Flow<List<EpisodeItem>> =
        dao.observeInProgressEpisodes().map { list -> list.map { it.toDomain() } }

    fun observeQueuedEpisodes(): Flow<List<EpisodeItem>> =
        dao.observeQueuedEpisodes().map { list -> list.map { it.toDomain() } }

    fun observeLocalFolders(): Flow<List<LocalFolderBook>> =
        dao.observeLocalFolders().map { list -> list.map { it.toDomain() } }

    fun observeMostRecentLocalAudiobookTrack(): Flow<EpisodeItem?> =
        dao.observeMostRecentLocalAudiobookTrack().map { it?.toDomain() }

    fun observeAllLocalShortTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalShortTracks().map { list -> list.map { it.toDomain() } }

    suspend fun getEpisodeById(episodeId: String): EpisodeItem? =
        dao.getEpisodeById(episodeId)?.toDomain()

    suspend fun getMostRecentPlayedEpisode(): EpisodeItem? =
        dao.getMostRecentPlayedEpisode()?.toDomain()

    suspend fun getNextLocalTrack(
        feedUrl: String,
        isShortAudio: Boolean,
        currentTrackNumber: Int,
    ): EpisodeItem? = dao.getNextLocalTrack(feedUrl, isShortAudio, currentTrackNumber)?.toDomain()

    suspend fun getResumeTrackForFolder(folder: LocalFolderBook): EpisodeItem? = withContext(Dispatchers.IO) {
        val lastId = folder.lastTrackId
        if (!lastId.isNullOrBlank()) {
            val saved = dao.getEpisodeById(lastId)?.toDomain()
            if (saved != null) return@withContext saved
        }
        val tracks = dao.getEpisodesForFeed(folder.treeUri).sortedBy { it.trackNumber }
        (tracks.firstOrNull { !it.isShortAudio } ?: tracks.firstOrNull())?.toDomain()
    }

    suspend fun inspectLocalFolder(treeUri: Uri): FolderInspectionResult = withContext(Dispatchers.IO) {
        localScanner.inspectTreeUri(treeUri)
    }

    suspend fun scanAndSaveLocalFolder(treeUri: Uri): LocalFolderBook = withContext(Dispatchers.IO) {
        val treeKey = treeUri.toString()
        val existingFolder = dao.getLocalFolder(treeKey)
        val existingTracks = dao.getEpisodesForFeed(treeKey)
        val existingTracksById = existingTracks.associateBy { it.id }
        val scanned = localScanner.scanTreeUri(
            folderUri = treeUri,
            existingTracksById = existingTracksById,
            existingFolderCoverUri = existingFolder?.coverUri.orEmpty(),
            existingFolderAuthor = existingFolder?.author.orEmpty(),
        )
        saveScannedLocalBook(scanned).folder
    }

    suspend fun syncAllLocalFoldersIncremental(): AutoSyncFoldersResult = withContext(Dispatchers.IO) {
        val folders = dao.getAllLocalFolders()
        if (folders.isEmpty()) {
            return@withContext AutoSyncFoldersResult(
                foldersScanned = 0,
                foldersWithNewFiles = 0,
                totalNewFiles = 0,
                totalRemovedFiles = 0,
            )
        }

        val semaphore = Semaphore(permits = 3)
        val statsMutex = Mutex()
        val dbMutex = Mutex()
        var foldersWithNewFiles = 0
        var totalNewFiles = 0
        var totalRemovedFiles = 0
        val updatedTitles = mutableListOf<String>()

        coroutineScope {
            folders.map { existingFolder ->
                async {
                    try {
                        val existingTracksById = dao.getEpisodesForFeed(existingFolder.treeUri)
                            .associateBy { it.id }
                        val scanned = semaphore.withPermit {
                            localScanner.scanTreeUri(
                                folderUri = Uri.parse(existingFolder.treeUri),
                                existingTracksById = existingTracksById,
                                existingFolderCoverUri = existingFolder.coverUri,
                                existingFolderAuthor = existingFolder.author,
                            )
                        }
                        val saveDiff = dbMutex.withLock {
                            saveScannedLocalBookIfChanged(
                                scanned = scanned,
                                existingFolder = existingFolder,
                                existingTracksById = existingTracksById,
                            )
                        }
                        if (saveDiff.addedCount > 0 || saveDiff.removedCount > 0) {
                            statsMutex.withLock {
                                if (saveDiff.addedCount > 0) {
                                    foldersWithNewFiles++
                                    totalNewFiles += saveDiff.addedCount
                                    updatedTitles.add(saveDiff.folder.title)
                                }
                                totalRemovedFiles += saveDiff.removedCount
                            }
                        }
                    } catch (_: Exception) {
                        // Ignore temporarily unreachable or revoked folders during background auto-sync
                    }
                }
            }.awaitAll()
        }

        AutoSyncFoldersResult(
            foldersScanned = folders.size,
            foldersWithNewFiles = foldersWithNewFiles,
            totalNewFiles = totalNewFiles,
            totalRemovedFiles = totalRemovedFiles,
            updatedFolderTitles = updatedTitles.toList(),
        )
    }

    suspend fun scanAndSaveLocalFoldersBatch(
        folderUris: List<Uri>,
        onProgress: (BatchFolderScanProgress) -> Unit,
    ): BatchFolderScanProgress = withContext(Dispatchers.IO) {
        val distinctUris = folderUris.distinctBy { it.toString() }
        if (distinctUris.isEmpty()) {
            return@withContext BatchFolderScanProgress(total = 0, completed = 0, succeeded = 0, failed = 0)
        }

        val semaphore = Semaphore(permits = 3)
        val progressMutex = Mutex()
        val dbMutex = Mutex()
        var completed = 0
        var succeeded = 0
        var failed = 0
        val errors = mutableListOf<String>()

        onProgress(
            BatchFolderScanProgress(
                total = distinctUris.size,
                completed = 0,
                succeeded = 0,
                failed = 0,
            )
        )

        coroutineScope {
            distinctUris.map { uri ->
                async {
                    var imported: LocalFolderBook? = null
                    var errorMsg: String? = null
                    try {
                        val scanned = semaphore.withPermit {
                            localScanner.scanTreeUri(uri)
                        }
                        imported = dbMutex.withLock {
                            saveScannedLocalBook(scanned).folder
                        }
                    } catch (e: Exception) {
                        errorMsg = e.message ?: "Falha ao ler pasta"
                    }

                    progressMutex.withLock {
                        completed++
                        if (imported != null) {
                            succeeded++
                        } else {
                            failed++
                            if (!errorMsg.isNullOrBlank()) {
                                errors.add(errorMsg)
                            }
                        }
                        onProgress(
                            BatchFolderScanProgress(
                                total = distinctUris.size,
                                completed = completed,
                                succeeded = succeeded,
                                failed = failed,
                                lastImported = imported,
                                errors = errors.toList(),
                            )
                        )
                    }
                }
            }.awaitAll()
        }

        BatchFolderScanProgress(
            total = distinctUris.size,
            completed = completed,
            succeeded = succeeded,
            failed = failed,
            errors = errors.toList(),
        )
    }

    private data class FolderSaveDiff(
        val folder: LocalFolderBook,
        val addedCount: Int,
        val removedCount: Int,
    )

    private suspend fun saveScannedLocalBook(scanned: com.example.data.local.ScannedLocalBook): FolderSaveDiff {
        val treeKey = scanned.folder.treeUri
        val existingFolder = dao.getLocalFolder(treeKey)
        val existingTracksById = dao.getEpisodesForFeed(treeKey).associateBy { it.id }
        return saveScannedLocalBookIfChanged(
            scanned = scanned,
            existingFolder = existingFolder,
            existingTracksById = existingTracksById,
            forceWrite = true,
        )
    }

    private suspend fun saveScannedLocalBookIfChanged(
        scanned: com.example.data.local.ScannedLocalBook,
        existingFolder: com.example.data.local.LocalFolderEntity?,
        existingTracksById: Map<String, com.example.data.local.EpisodeEntity>,
        forceWrite: Boolean = false,
    ): FolderSaveDiff {
        val mergedTracks = scanned.tracks.map { fresh ->
            val existing = existingTracksById[fresh.id]
            if (existing != null) {
                fresh.copy(
                    positionMs = existing.positionMs,
                    isCompleted = existing.isCompleted,
                    queuedOrder = existing.queuedOrder,
                    lastPlayedAt = existing.lastPlayedAt,
                    durationMs = if (fresh.durationMs > 0L) fresh.durationMs else existing.durationMs,
                ).toEntity()
            } else {
                fresh.toEntity()
            }
        }

        val freshIds = mergedTracks.map { it.id }.toSet()
        val oldIds = existingTracksById.keys
        val addedCount = (freshIds - oldIds).size
        val removedCount = (oldIds - freshIds).size

        // Preserve existing resume track if it still exists in the rescanned folder
        val resolvedLastTrackId = existingFolder?.lastTrackId?.takeIf { id ->
            mergedTracks.any { it.id == id }
        } ?: scanned.folder.lastTrackId
        val resolvedLastTrackTitle = mergedTracks.firstOrNull { it.id == resolvedLastTrackId }?.title
            ?: scanned.folder.lastTrackTitle

        val mergedFolder = scanned.folder.copy(
            lastTrackId = resolvedLastTrackId,
            lastTrackTitle = resolvedLastTrackTitle,
            lastPlayedAt = existingFolder?.lastPlayedAt ?: 0L,
            addedAt = existingFolder?.addedAt ?: scanned.folder.addedAt,
        )

        val tracksChanged = addedCount > 0 || removedCount > 0 || mergedTracks.any { fresh ->
            val old = existingTracksById[fresh.id]
            old == null ||
                old.title != fresh.title ||
                old.durationMs != fresh.durationMs ||
                old.trackNumber != fresh.trackNumber ||
                old.isShortAudio != fresh.isShortAudio
        }
        val folderChanged = existingFolder == null ||
            existingFolder.title != mergedFolder.title ||
            existingFolder.trackCount != mergedFolder.trackCount ||
            existingFolder.totalDurationMs != mergedFolder.totalDurationMs

        if (forceWrite || tracksChanged || folderChanged) {
            dao.replaceLocalFolderAndTracks(mergedFolder.toEntity(), mergedTracks)
        }
        return FolderSaveDiff(
            folder = mergedFolder,
            addedCount = addedCount,
            removedCount = removedCount,
        )
    }

    suspend fun removeLocalFolder(treeUri: String) = withContext(Dispatchers.IO) {
        dao.deleteEpisodesForFeed(treeUri)
        dao.deleteLocalFolder(treeUri)
    }

    suspend fun searchPodcasts(query: String): List<PodcastShow> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val response = itunesApi.searchPodcasts(term = trimmed)
        response.results.mapNotNull { dto ->
            val feed = dto.feedUrl?.trim().orEmpty()
            if (feed.isBlank()) return@mapNotNull null
            PodcastShow(
                feedUrl = feed,
                title = dto.collectionName?.trim().orEmpty().ifBlank { "Podcast" },
                author = dto.artistName?.trim().orEmpty().ifBlank { "Autor desconhecido" },
                description = "Toque para carregar os episódios diretamente do feed RSS.",
                artworkUrl = dto.artworkUrl600 ?: dto.artworkUrl100.orEmpty(),
                genre = dto.primaryGenreName ?: "Podcast",
                isSubscribed = dao.getPodcastByFeed(feed)?.isSubscribed ?: false,
            )
        }
    }

    suspend fun refreshFeed(show: PodcastShow): PodcastShow = withContext(Dispatchers.IO) {
        val parsed = rssFeedParser.fetchAndParse(
            feedUrl = show.feedUrl,
            fallbackGenre = show.genre,
            fallbackArtwork = show.artworkUrl,
        )

        val existingShow = dao.getPodcastByFeed(show.feedUrl)
        val resolvedShow = parsed.show.copy(
            artworkUrl = parsed.show.artworkUrl.ifBlank { show.artworkUrl },
            genre = if (show.genre != "Podcast" && parsed.show.genre == "Podcast") show.genre else parsed.show.genre,
            isSubscribed = existingShow?.isSubscribed ?: show.isSubscribed,
        )
        dao.upsertPodcast(resolvedShow.toEntity(subscribed = resolvedShow.isSubscribed))

        val existingEpisodesById = dao.getEpisodesForFeed(show.feedUrl).associateBy { it.id }
        val mergedEpisodes = parsed.episodes.map { fresh ->
            val existing = existingEpisodesById[fresh.id]
            val mergedShowArtwork = resolvedShow.artworkUrl.ifBlank { fresh.podcastArtworkUrl }
            if (existing != null) {
                fresh.copy(
                    podcastArtworkUrl = mergedShowArtwork,
                    positionMs = existing.positionMs,
                    isCompleted = existing.isCompleted,
                    queuedOrder = existing.queuedOrder,
                    lastPlayedAt = existing.lastPlayedAt,
                    durationMs = if (fresh.durationMs > 0L) fresh.durationMs else existing.durationMs,
                ).toEntity()
            } else {
                fresh.copy(podcastArtworkUrl = mergedShowArtwork).toEntity()
            }
        }
        if (mergedEpisodes.isNotEmpty()) {
            dao.upsertEpisodes(mergedEpisodes)
        }
        resolvedShow
    }

    suspend fun subscribeByRssUrl(rawUrl: String): PodcastShow = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        val parsed = rssFeedParser.fetchAndParse(feedUrl = normalized)
        val subscribedShow = parsed.show.copy(isSubscribed = true)
        dao.upsertPodcast(subscribedShow.toEntity(subscribed = true))

        val existingEpisodesById = dao.getEpisodesForFeed(normalized).associateBy { it.id }
        val merged = parsed.episodes.map { fresh ->
            val existing = existingEpisodesById[fresh.id]
            if (existing != null) {
                fresh.copy(
                    positionMs = existing.positionMs,
                    isCompleted = existing.isCompleted,
                    queuedOrder = existing.queuedOrder,
                    lastPlayedAt = existing.lastPlayedAt,
                ).toEntity()
            } else {
                fresh.toEntity()
            }
        }
        if (merged.isNotEmpty()) {
            dao.upsertEpisodes(merged)
        }
        subscribedShow
    }

    suspend fun toggleSubscription(show: PodcastShow): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getPodcastByFeed(show.feedUrl)
        val newStatus = !(existing?.isSubscribed ?: show.isSubscribed)
        if (existing == null) {
            dao.upsertPodcast(show.toEntity(subscribed = newStatus))
        } else {
            dao.updateSubscription(show.feedUrl, newStatus)
        }
        newStatus
    }

    suspend fun savePlaybackProgress(
        episode: EpisodeItem,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = dao.getEpisodeById(episode.id)
        if (existing == null) {
            dao.upsertEpisode(
                episode.copy(
                    positionMs = positionMs,
                    durationMs = if (durationMs > 0L) durationMs else episode.durationMs,
                    isCompleted = completed,
                    lastPlayedAt = now,
                ).toEntity()
            )
        } else {
            dao.updatePlaybackProgress(
                episodeId = episode.id,
                positionMs = positionMs,
                durationMs = durationMs,
                completed = completed,
                lastPlayedAt = now,
            )
        }

        if (episode.isLocal) {
            val folder = dao.getLocalFolder(episode.feedUrl)
            val shouldUpdateResume = !episode.isShortAudio || (folder?.audiobookTrackCount == 0)
            if (shouldUpdateResume) {
                dao.updateFolderResumeState(
                    treeUri = episode.feedUrl,
                    lastTrackId = episode.id,
                    lastTrackTitle = episode.title,
                    lastPlayedAt = now,
                )
            }
        }
    }

    suspend fun addToQueue(episode: EpisodeItem) = withContext(Dispatchers.IO) {
        val existing = dao.getEpisodeById(episode.id)
        val nextOrder = dao.getMaxQueueOrder() + 1
        if (existing == null) {
            dao.upsertEpisode(episode.copy(queuedOrder = nextOrder).toEntity())
        } else if (existing.queuedOrder == null) {
            dao.updateQueueOrder(episode.id, nextOrder)
        }
    }

    suspend fun removeFromQueue(episodeId: String) = withContext(Dispatchers.IO) {
        dao.updateQueueOrder(episodeId, null)
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotBlank()) { "Informe uma URL de feed RSS válida." }
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}
