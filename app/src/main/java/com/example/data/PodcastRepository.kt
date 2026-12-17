package com.example.data

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import com.example.data.local.DeviceMediaOrganizer
import com.example.data.local.FolderInspectionResult
import com.example.data.local.LocalAudiobookScanner
import com.example.data.local.MoveFilesResult
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.PodcastDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.DEVICE_AUDIOBOOK_FEED_KEY
import com.example.data.model.DEVICE_MUSIC_FEED_KEY
import com.example.data.model.DEVICE_PODCAST_FEED_KEY
import com.example.data.model.LIVE_NEWS_BULLETIN_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import com.example.data.model.SystemTargetFolder
import com.example.data.remote.BulletinLength
import com.example.data.remote.CoverArtCandidate
import com.example.data.remote.CoverArtManager
import com.example.data.remote.CoverMediaKind
import com.example.data.remote.ItunesSearchApi
import com.example.data.remote.LiveNewsBulletinFetcher
import com.example.data.remote.RssFeedParser
import com.example.player.AppBehaviorPreferences
import com.example.player.LocalNewsSpeechSynthesizer
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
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

data class MissingCoverDownloadProgress(
    val total: Int,
    val completed: Int,
    val downloaded: Int,
)

data class MissingCoverDownloadResult(
    val totalChecked: Int,
    val downloadedCount: Int,
)

data class DeviceScanSummary(
    val totalTracks: Int,
    val audiobookCount: Int,
    val podcastCount: Int,
    val musicCount: Int,
    val excludedWhatsAppCount: Int,
    val excludedAppDownloadsCount: Int = 0,
)

class PodcastRepository(
    context: Context,
    private val dao: PodcastDao,
) {
    private val appContext = context.applicationContext
    private val behaviorPrefs = AppBehaviorPreferences(appContext)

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
    private val localScanner = LocalAudiobookScanner(appContext)
    private val deviceMediaOrganizer = DeviceMediaOrganizer(appContext)
    private val coverArtManager = CoverArtManager(appContext, okHttpClient, moshi)
    private val liveNewsFetcher = LiveNewsBulletinFetcher(okHttpClient)
    private val liveNewsSynthesizer = LocalNewsSpeechSynthesizer(appContext)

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
        dao.observeSubscribedPodcasts().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeEpisodes(feedUrl: String): Flow<List<EpisodeItem>> =
        dao.observeEpisodesForFeed(feedUrl).map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeInProgressEpisodes(): Flow<List<EpisodeItem>> =
        dao.observeInProgressEpisodes().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeQueuedEpisodes(): Flow<List<EpisodeItem>> =
        dao.observeQueuedEpisodes().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeLocalFolders(): Flow<List<LocalFolderBook>> =
        dao.observeLocalFolders().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeMostRecentLocalAudiobookTrack(): Flow<EpisodeItem?> =
        dao.observeMostRecentLocalAudiobookTrack().map { it?.toDomain() }.flowOn(Dispatchers.Default)

    fun observeAllLocalShortTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalShortTracks()
            .map { list -> dedupeLocalTracks(list.map { it.toDomain() }) }
            .flowOn(Dispatchers.Default)

    fun observeAllLocalAudiobookTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalAudiobookTracks()
            .map { list -> dedupeLocalTracks(list.map { it.toDomain() }) }
            .flowOn(Dispatchers.Default)

    fun observeAllLocalPodcastTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalPodcastTracks()
            .map { list -> dedupeLocalTracks(list.map { it.toDomain() }) }
            .flowOn(Dispatchers.Default)

    fun observeAllLocalLongTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalLongTracks()
            .map { list -> dedupeLocalTracks(list.map { it.toDomain() }) }
            .flowOn(Dispatchers.Default)

    fun observeAllLocalTracks(): Flow<List<EpisodeItem>> =
        dao.observeAllLocalTracks()
            .map { list -> dedupeLocalTracks(list.map { it.toDomain() }) }
            .flowOn(Dispatchers.Default)

    fun observeFavoriteEpisodes(): Flow<List<EpisodeItem>> =
        dao.observeFavoriteEpisodes().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeFavoritePodcasts(): Flow<List<PodcastShow>> =
        dao.observeFavoritePodcasts().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeFavoriteFolders(): Flow<List<LocalFolderBook>> =
        dao.observeFavoriteFolders().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observePlaylists(): Flow<List<PlaylistItem>> =
        dao.observePlaylists().map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun observeLiveNewsBulletins(): Flow<List<EpisodeItem>> =
        dao.observeEpisodesForFeed(LIVE_NEWS_BULLETIN_FEED_KEY)
            .map { list ->
                list.map { it.toDomain() }
                    .filter { isBulletinAudioAvailable(it.audioUrl) }
            }
            .flowOn(Dispatchers.IO)

    fun getLiveNewsTopic(): String =
        behaviorPrefs.getLiveNewsTopic(LiveNewsBulletinFetcher.DEFAULT_TOPIC)

    fun getSavedLiveNewsTopics(): List<String> =
        behaviorPrefs.getSavedLiveNewsTopics()

    fun recordSavedLiveNewsTopic(rawTopic: String): List<String> {
        val canonical = LiveNewsBulletinFetcher.canonicalizeTopic(rawTopic)
        behaviorPrefs.setLiveNewsTopic(canonical)
        val updated = LiveNewsBulletinFetcher.recordSavedTopic(
            existing = behaviorPrefs.getSavedLiveNewsTopics(),
            rawTopic = canonical,
        )
        behaviorPrefs.setSavedLiveNewsTopics(updated)
        return updated
    }

    fun removeSavedLiveNewsTopic(topic: String): List<String> {
        val updated = LiveNewsBulletinFetcher.removeSavedTopic(
            existing = behaviorPrefs.getSavedLiveNewsTopics(),
            targetTopic = topic,
        )
        behaviorPrefs.setSavedLiveNewsTopics(updated)
        return updated
    }

    suspend fun generateLiveNewsBulletin(
        rawTopic: String,
        length: BulletinLength,
        protectedEpisodeId: String? = null,
        onStageChanged: (String) -> Unit,
    ): EpisodeItem {
        val topic = LiveNewsBulletinFetcher.canonicalizeTopic(rawTopic)
        recordSavedLiveNewsTopic(topic)
        val weatherLocation = LiveNewsBulletinFetcher.weatherLocationOrNull(topic)
        val isWeather = weatherLocation != null

        onStageChanged(
            if (weatherLocation != null) {
                "Buscando previsão do tempo para $weatherLocation…"
            } else {
                "Buscando notícias recentes de $topic…"
            },
        )
        val nowMs = System.currentTimeMillis()
        val script = liveNewsFetcher.fetchLatestBulletin(
            rawTopic = topic,
            length = length,
            nowMs = nowMs,
        )

        onStageChanged("Gravando o áudio em português…")
        val audio = liveNewsSynthesizer.synthesizeToWav(
            text = script.spokenText,
            outputFileName = "boletim_$nowMs.wav",
            onChunkProgress = { completed, total ->
                if (total > 1) {
                    val part = (completed + 1).coerceAtMost(total)
                    onStageChanged("Gravando áudio em português (parte $part de $total)…")
                }
            },
        )

        val coverUri = withContext(Dispatchers.IO) {
            liveNewsSynthesizer.ensureCoverFileUri()
        }
        val pubDate = SimpleDateFormat("dd MMM · HH:mm", Locale.forLanguageTag("pt-BR")).format(nowMs)
        val episode = EpisodeItem(
            id = "live_news_$nowMs",
            feedUrl = LIVE_NEWS_BULLETIN_FEED_KEY,
            podcastTitle = if (isWeather) {
                "OndaCast Tempo · ${script.topic}"
            } else {
                "OndaCast Notícias · ${script.topic}"
            },
            podcastArtworkUrl = coverUri,
            title = script.episodeTitle,
            description = script.descriptionText,
            audioUrl = audio.audioUri,
            artworkUrl = coverUri,
            pubDate = pubDate,
            publishedEpochMs = nowMs,
            durationMs = audio.durationMs,
            positionMs = 0L,
            isCompleted = false,
            queuedOrder = null,
            lastPlayedAt = nowMs,
            isLocal = false,
            trackNumber = 0,
            isShortAudio = false,
            isFavorite = false,
        )

        withContext(Dispatchers.IO) {
            dao.upsertEpisode(episode.toEntity())
            pruneOldLiveNewsBulletins(
                maxStored = MAX_STORED_NEWS_BULLETINS,
                protectedEpisodeIds = setOfNotNull(episode.id, protectedEpisodeId),
            )
        }
        return episode
    }

    suspend fun deleteLiveNewsBulletin(episode: EpisodeItem) = withContext(Dispatchers.IO) {
        if (!episode.isLiveNewsBulletin) return@withContext
        deleteBulletinFileSafely(episode.audioUrl)
        dao.deleteEpisodeById(episode.id)
    }

    private suspend fun pruneOldLiveNewsBulletins(
        maxStored: Int,
        protectedEpisodeIds: Set<String>,
    ) {
        val all = dao.getEpisodesForFeed(LIVE_NEWS_BULLETIN_FEED_KEY)
            .sortedByDescending { it.publishedEpochMs }
        var keptUnpinned = 0
        for (entity in all) {
            if (entity.isFavorite) continue
            keptUnpinned++
            if (keptUnpinned > maxStored && entity.id !in protectedEpisodeIds) {
                deleteBulletinFileSafely(entity.audioUrl)
                dao.deleteEpisodeById(entity.id)
            }
        }
    }

    private fun isBulletinAudioAvailable(audioUrl: String): Boolean {
        if (!audioUrl.startsWith("file://")) return false
        val path = Uri.parse(audioUrl).path ?: return false
        val file = File(path)
        return file.exists() && file.length() > 44L
    }

    private fun deleteBulletinFileSafely(audioUrl: String) {
        try {
            if (!audioUrl.startsWith("file://")) return
            val path = Uri.parse(audioUrl).path ?: return
            val target = File(path).canonicalFile
            val root = liveNewsSynthesizer.bulletinsDir.canonicalFile
            if (target.parentFile == root && target.name != LocalNewsSpeechSynthesizer.COVER_FILE_NAME) {
                target.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun observePlaylistTracks(playlistId: String): Flow<List<EpisodeItem>> =
        dao.observeTracksForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    suspend fun getTracksForPlaylist(playlistId: String): List<EpisodeItem> =
        dao.getTracksForPlaylist(playlistId).map { it.toDomain() }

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
        val saved = saveScannedLocalBook(scanned).folder
        if (behaviorPrefs.isAutoCoverDownloadEnabled()) {
            ensureFolderCoverIfMissing(saved)
        }
        dao.getLocalFolder(treeKey)?.toDomain() ?: saved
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
                        if (behaviorPrefs.isAutoCoverDownloadEnabled() &&
                            coverArtManager.isLocalCoverMissing(saveDiff.folder.coverUri)
                        ) {
                            ensureFolderCoverIfMissing(saveDiff.folder)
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
                        if (behaviorPrefs.isAutoCoverDownloadEnabled()) {
                            ensureFolderCoverIfMissing(imported)
                            imported = dao.getLocalFolder(imported.treeUri)?.toDomain() ?: imported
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
                val keptArt = fresh.artworkUrl.ifBlank { existing.artworkUrl }
                val keptPodcastArt = fresh.podcastArtworkUrl.ifBlank { existing.podcastArtworkUrl }
                fresh.copy(
                    artworkUrl = keptArt,
                    podcastArtworkUrl = keptPodcastArt,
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
        val resolvedCoverUri = scanned.folder.coverUri.ifBlank { existingFolder?.coverUri.orEmpty() }

        val mergedFolder = scanned.folder.copy(
            coverUri = resolvedCoverUri,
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
                old.isShortAudio != fresh.isShortAudio ||
                old.artworkUrl != fresh.artworkUrl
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

    suspend fun scanAllDeviceAudio(): DeviceScanSummary = withContext(Dispatchers.IO) {
        val existingAll = dao.getAllLocalTracksList()
        val existingById = existingAll.associateBy { it.id }

        // Index SAF imported folder tracks by filename + rounded-second bucket (+-1s tolerance)
        // so MediaStore scan never duplicates tracks already inside imported folders.
        val importedFolderFileKeys = HashSet<String>()
        for (entity in existingAll) {
            if (entity.feedUrl != DEVICE_AUDIOBOOK_FEED_KEY &&
                entity.feedUrl != DEVICE_PODCAST_FEED_KEY &&
                entity.feedUrl != DEVICE_MUSIC_FEED_KEY &&
                entity.relativePath.isNotBlank()
            ) {
                val cleanFile = stripCopySuffix(
                    entity.relativePath.substringAfterLast('/').substringBeforeLast('.')
                ).lowercase()
                val sec = (entity.durationMs + 500L) / 1000L
                for (delta in -1L..1L) {
                    importedFolderFileKeys.add("$cleanFile|${sec + delta}")
                }
            }
        }

        // Match previously moved MediaStore tracks so re-scans preserve playlists/favorites/progress
        val previousDeviceByFileDur = HashMap<String, com.example.data.local.EpisodeEntity>()
        for (entity in existingAll) {
            if (entity.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY ||
                entity.feedUrl == DEVICE_PODCAST_FEED_KEY ||
                entity.feedUrl == DEVICE_MUSIC_FEED_KEY
            ) {
                val cleanFile = stripCopySuffix(
                    entity.relativePath.substringAfterLast('/').substringBeforeLast('.')
                ).lowercase()
                val sec = (entity.durationMs + 500L) / 1000L
                for (delta in -1L..1L) {
                    previousDeviceByFileDur.putIfAbsent("$cleanFile|${sec + delta}", entity)
                }
            }
        }

        val manualOverrides = behaviorPrefs.getManualTrackCategoryMap()
        val scanResult = deviceMediaOrganizer.scanDeviceAudio(existingById, manualOverrides)
        val filteredTracks = scanResult.tracks.filter { track ->
            val cleanFile = stripCopySuffix(
                track.relativePath.substringAfterLast('/').substringBeforeLast('.')
            ).lowercase()
            val sec = (track.durationMs + 500L) / 1000L
            "$cleanFile|$sec" !in importedFolderFileKeys
        }

        val freshIds = filteredTracks.map { it.id }.toSet()
        val entitiesToUpsert = filteredTracks.map { fresh ->
            val directOld = existingById[fresh.id]
            val movedOld = if (directOld == null) {
                val cleanFile = stripCopySuffix(
                    fresh.relativePath.substringAfterLast('/').substringBeforeLast('.')
                ).lowercase()
                val sec = (fresh.durationMs + 500L) / 1000L
                previousDeviceByFileDur["$cleanFile|$sec"]
            } else {
                null
            }
            val old = directOld ?: movedOld
            if (old != null) {
                if (movedOld != null && movedOld.id != fresh.id) {
                    dao.rebindPlaylistEpisodeId(movedOld.id, fresh.id)
                }
                val preservedFeed = if (
                    !fresh.isShortAudio &&
                    manualOverrides[fresh.id] == null &&
                    movedOld != null &&
                    (movedOld.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY || movedOld.feedUrl == DEVICE_PODCAST_FEED_KEY)
                ) {
                    movedOld.feedUrl
                } else {
                    fresh.feedUrl
                }
                fresh.copy(
                    feedUrl = preservedFeed,
                    artworkUrl = fresh.artworkUrl.ifBlank { old.artworkUrl },
                    podcastArtworkUrl = fresh.podcastArtworkUrl.ifBlank { old.podcastArtworkUrl },
                    positionMs = old.positionMs,
                    isCompleted = old.isCompleted,
                    queuedOrder = old.queuedOrder,
                    lastPlayedAt = old.lastPlayedAt,
                    isFavorite = old.isFavorite,
                ).toEntity()
            } else {
                fresh.toEntity()
            }
        }

        val freshCleanFileBuckets = entitiesToUpsert.map { fresh ->
            val cleanFile = stripCopySuffix(
                fresh.relativePath.substringAfterLast('/').substringBeforeLast('.')
            ).lowercase()
            val sec = (fresh.durationMs + 500L) / 1000L
            "$cleanFile|$sec"
        }.toSet()

        val oldDeviceTracks = existingAll.filter {
            it.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY ||
                it.feedUrl == DEVICE_PODCAST_FEED_KEY ||
                it.feedUrl == DEVICE_MUSIC_FEED_KEY
        }
        for (oldTrack in oldDeviceTracks) {
            if (oldTrack.id !in freshIds) {
                val oldCleanFile = stripCopySuffix(
                    oldTrack.relativePath.substringAfterLast('/').substringBeforeLast('.')
                ).lowercase()
                val oldSec = (oldTrack.durationMs + 500L) / 1000L
                val replacedByMove = (-1L..1L).any { delta ->
                    "$oldCleanFile|${oldSec + delta}" in freshCleanFileBuckets
                }
                val alreadyInImportedFolder = "$oldCleanFile|$oldSec" in importedFolderFileKeys
                val isSafUri = oldTrack.audioUrl.startsWith("content://com.android.externalstorage")
                if (replacedByMove || alreadyInImportedFolder || !isSafUri) {
                    dao.deleteEpisodeById(oldTrack.id)
                }
            }
        }

        if (entitiesToUpsert.isNotEmpty()) {
            dao.upsertEpisodes(entitiesToUpsert)
        }

        val audiobookCount = entitiesToUpsert.count { !it.isShortAudio && it.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY }
        val podcastCount = entitiesToUpsert.count { !it.isShortAudio && it.feedUrl == DEVICE_PODCAST_FEED_KEY }
        val musicCount = entitiesToUpsert.count { it.isShortAudio }
        DeviceScanSummary(
            totalTracks = entitiesToUpsert.size,
            audiobookCount = audiobookCount,
            podcastCount = podcastCount,
            musicCount = musicCount,
            excludedWhatsAppCount = scanResult.excludedWhatsAppCount,
            excludedAppDownloadsCount = scanResult.excludedAppDownloadsCount,
        )
    }

    fun getAudiobookTargetFolder(): SystemTargetFolder? {
        val (uri, name) = behaviorPrefs.getAudiobookTargetFolder()
        return if (uri.isNotBlank()) SystemTargetFolder(uri, name.ifBlank { "Pasta de Audiolivros" }) else null
    }

    fun getPodcastTargetFolder(): SystemTargetFolder? {
        val (uri, name) = behaviorPrefs.getPodcastTargetFolder()
        return if (uri.isNotBlank()) SystemTargetFolder(uri, name.ifBlank { "Pasta de Podcasts" }) else null
    }

    fun getMusicTargetFolder(): SystemTargetFolder? {
        val (uri, name) = behaviorPrefs.getMusicTargetFolder()
        return if (uri.isNotBlank()) SystemTargetFolder(uri, name.ifBlank { "Pasta de Músicas" }) else null
    }

    fun saveAudiobookTargetFolder(treeUri: Uri): SystemTargetFolder {
        val name = deviceMediaOrganizer.resolveTreeDisplayName(treeUri)
        behaviorPrefs.setAudiobookTargetFolder(treeUri.toString(), name)
        return SystemTargetFolder(treeUri.toString(), name)
    }

    fun savePodcastTargetFolder(treeUri: Uri): SystemTargetFolder {
        val name = deviceMediaOrganizer.resolveTreeDisplayName(treeUri)
        behaviorPrefs.setPodcastTargetFolder(treeUri.toString(), name)
        return SystemTargetFolder(treeUri.toString(), name)
    }

    fun saveMusicTargetFolder(treeUri: Uri): SystemTargetFolder {
        val name = deviceMediaOrganizer.resolveTreeDisplayName(treeUri)
        behaviorPrefs.setMusicTargetFolder(treeUri.toString(), name)
        return SystemTargetFolder(treeUri.toString(), name)
    }

    fun resolveTreeDisplayName(treeUri: Uri): String =
        deviceMediaOrganizer.resolveTreeDisplayName(treeUri)

    suspend fun reclassifyLocalTrack(
        episode: EpisodeItem,
        targetFeedKey: String,
    ) = withContext(Dispatchers.IO) {
        if (episode.isShortAudio) return@withContext
        behaviorPrefs.setManualTrackCategory(episode.id, targetFeedKey)
        dao.updateEpisodeFeedUrl(episode.id, targetFeedKey)
    }

    suspend fun moveTracksToSystemFolder(
        tracks: List<EpisodeItem>,
        targetTreeUri: Uri,
        targetDisplayName: String,
        targetFeedUrlOverride: String? = null,
        buildDeleteIntentSender: Boolean = true,
    ): MoveFilesResult = withContext(Dispatchers.IO) {
        val result = deviceMediaOrganizer.moveAudioFilesToSystemFolder(
            tracks = tracks,
            targetTreeUri = targetTreeUri,
            targetDisplayName = targetDisplayName,
            buildDeleteIntentSender = buildDeleteIntentSender,
        )
        val trackMap = tracks.associateBy { it.id }
        for (movedInfo in result.movedTracks) {
            val track = trackMap[movedInfo.episodeId]
            val targetFeedUrl = when {
                track?.isShortAudio == true -> DEVICE_MUSIC_FEED_KEY
                targetFeedUrlOverride != null -> targetFeedUrlOverride
                track?.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY -> DEVICE_AUDIOBOOK_FEED_KEY
                else -> DEVICE_PODCAST_FEED_KEY
            }
            if (targetFeedUrlOverride == DEVICE_AUDIOBOOK_FEED_KEY || targetFeedUrlOverride == DEVICE_PODCAST_FEED_KEY) {
                behaviorPrefs.setManualTrackCategory(movedInfo.episodeId, targetFeedUrl)
            }
            dao.updateMovedEpisodeLocation(
                episodeId = movedInfo.episodeId,
                newAudioUrl = movedInfo.newAudioUri,
                newFeedUrl = targetFeedUrl,
                newRelativePath = movedInfo.newRelativePath,
                newPodcastTitle = movedInfo.newFolderDisplayName,
            )
        }
        result
    }

    fun createBatchDeleteIntentSender(uris: List<Uri>): IntentSender? =
        deviceMediaOrganizer.createMediaStoreDeleteIntentSender(uris)

    suspend fun toggleEpisodeFavorite(episode: EpisodeItem): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getEpisodeById(episode.id)
        val newFav = !(existing?.isFavorite ?: episode.isFavorite)
        if (existing == null) {
            dao.upsertEpisode(episode.copy(isFavorite = newFav).toEntity())
        } else {
            dao.updateEpisodeFavorite(episode.id, newFav)
        }
        newFav
    }

    suspend fun togglePodcastFavorite(show: PodcastShow): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getPodcastByFeed(show.feedUrl)
        val newFav = !(existing?.isFavorite ?: show.isFavorite)
        if (existing == null) {
            dao.upsertPodcast(show.copy(isFavorite = newFav).toEntity(subscribed = show.isSubscribed))
        } else {
            dao.updatePodcastFavorite(show.feedUrl, newFav)
        }
        newFav
    }

    suspend fun toggleFolderFavorite(folder: LocalFolderBook): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getLocalFolder(folder.treeUri)
        val newFav = !(existing?.isFavorite ?: folder.isFavorite)
        dao.updateLocalFolderFavorite(folder.treeUri, newFav)
        newFav
    }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        initialEpisode: EpisodeItem? = null,
    ): PlaylistItem = withContext(Dispatchers.IO) {
        val trimmed = name.trim().ifBlank { "Nova Playlist" }
        val now = System.currentTimeMillis()
        val id = "pl_${now}_${trimmed.hashCode()}"
        val cover = initialEpisode?.effectiveArtworkUrl.orEmpty()
        dao.upsertPlaylist(
            PlaylistEntity(
                id = id,
                name = trimmed,
                description = description.trim(),
                coverUri = cover,
                createdAt = now,
                updatedAt = now,
            )
        )
        if (initialEpisode != null) {
            if (dao.getEpisodeById(initialEpisode.id) == null) {
                dao.upsertEpisode(initialEpisode.toEntity())
            }
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = id,
                    episodeId = initialEpisode.id,
                    sortOrder = 1,
                    addedAt = now,
                )
            )
        }
        PlaylistItem(
            id = id,
            name = trimmed,
            description = description.trim(),
            coverUri = cover,
            trackCount = if (initialEpisode != null) 1 else 0,
            totalDurationMs = initialEpisode?.durationMs ?: 0L,
            createdAt = now,
            updatedAt = now,
        )
    }

    suspend fun renamePlaylist(
        playlistId: String,
        name: String,
        description: String = "",
    ) = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isNotBlank()) {
            dao.renamePlaylist(playlistId, trimmed, description.trim())
        }
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        dao.deleteTracksForPlaylist(playlistId)
        dao.deletePlaylist(playlistId)
    }

    suspend fun addEpisodeToPlaylist(
        playlistId: String,
        episode: EpisodeItem,
    ) = withContext(Dispatchers.IO) {
        if (dao.getEpisodeById(episode.id) == null) {
            dao.upsertEpisode(episode.toEntity())
        }
        val nextOrder = dao.getMaxPlaylistSortOrder(playlistId) + 1
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                episodeId = episode.id,
                sortOrder = nextOrder,
                addedAt = System.currentTimeMillis(),
            )
        )
        val art = episode.effectiveArtworkUrl
        if (art.isNotBlank()) {
            dao.setPlaylistCoverIfBlank(playlistId, art)
        }
    }

    suspend fun removeEpisodeFromPlaylist(
        playlistId: String,
        episodeId: String,
    ) = withContext(Dispatchers.IO) {
        dao.removeTrackFromPlaylist(playlistId, episodeId)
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

    suspend fun resolveFeaturedShowCovers(): List<PodcastShow> = withContext(Dispatchers.IO) {
        coroutineScope {
            featuredShows.map { show ->
                async {
                    val cacheKey = "featured|${show.feedUrl}"
                    val cached = coverArtManager.getCachedAutoCoverUri(cacheKey)
                    if (!cached.isNullOrBlank()) {
                        return@async show.copy(artworkUrl = cached)
                    }
                    // Prefer iTunes Podcast search first or validate existing URL so stale URLs are replaced
                    val downloadedPrimary = if (show.artworkUrl.isNotBlank()) {
                        coverArtManager.downloadAndSaveCover(show.artworkUrl, cacheKey)
                    } else {
                        null
                    }
                    val resolvedUri = downloadedPrimary
                        ?: coverArtManager.findBestCoverAndDownload(
                            title = show.title,
                            author = show.author,
                            mediaKind = CoverMediaKind.PODCAST,
                            cacheKey = cacheKey,
                        )
                    if (!resolvedUri.isNullOrBlank()) {
                        val existing = dao.getPodcastByFeed(show.feedUrl)
                        if (existing != null && existing.artworkUrl.isBlank()) {
                            dao.updatePodcastArtwork(show.feedUrl, resolvedUri)
                        }
                        show.copy(artworkUrl = resolvedUri)
                    } else {
                        show
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun refreshFeed(show: PodcastShow): PodcastShow = withContext(Dispatchers.IO) {
        val parsed = rssFeedParser.fetchAndParse(
            feedUrl = show.feedUrl,
            fallbackGenre = show.genre,
            fallbackArtwork = show.artworkUrl,
        )

        val existingShow = dao.getPodcastByFeed(show.feedUrl)
        var resolvedArtwork = parsed.show.artworkUrl.ifBlank { show.artworkUrl }
        val cacheKey = "podcast|${show.feedUrl}"
        if (resolvedArtwork.startsWith("http", ignoreCase = true)) {
            val cached = coverArtManager.getCachedAutoCoverUri(cacheKey)
                ?: coverArtManager.downloadAndSaveCover(resolvedArtwork, cacheKey)
            if (!cached.isNullOrBlank()) {
                resolvedArtwork = cached
            } else {
                resolvedArtwork = ""
            }
        }
        if (coverArtManager.isLocalCoverMissing(resolvedArtwork) && behaviorPrefs.isAutoCoverDownloadEnabled()) {
            resolvedArtwork = coverArtManager.findBestCoverAndDownload(
                title = parsed.show.title.ifBlank { show.title },
                author = parsed.show.author.ifBlank { show.author },
                mediaKind = CoverMediaKind.PODCAST,
                cacheKey = cacheKey,
            ).orEmpty()
        }

        val resolvedShow = parsed.show.copy(
            artworkUrl = resolvedArtwork,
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
        var resolvedArtwork = parsed.show.artworkUrl
        val cacheKey = "podcast|$normalized"
        if (resolvedArtwork.startsWith("http", ignoreCase = true)) {
            val cached = coverArtManager.getCachedAutoCoverUri(cacheKey)
                ?: coverArtManager.downloadAndSaveCover(resolvedArtwork, cacheKey)
            resolvedArtwork = cached.orEmpty()
        }
        if (coverArtManager.isLocalCoverMissing(resolvedArtwork) && behaviorPrefs.isAutoCoverDownloadEnabled()) {
            resolvedArtwork = coverArtManager.findBestCoverAndDownload(
                title = parsed.show.title,
                author = parsed.show.author,
                mediaKind = CoverMediaKind.PODCAST,
                cacheKey = cacheKey,
            ).orEmpty()
        }
        val subscribedShow = parsed.show.copy(
            artworkUrl = resolvedArtwork,
            isSubscribed = true,
        )
        dao.upsertPodcast(subscribedShow.toEntity(subscribed = true))

        val existingEpisodesById = dao.getEpisodesForFeed(normalized).associateBy { it.id }
        val merged = parsed.episodes.map { fresh ->
            val existing = existingEpisodesById[fresh.id]
            val mergedShowArtwork = resolvedArtwork.ifBlank { fresh.podcastArtworkUrl }
            if (existing != null) {
                fresh.copy(
                    podcastArtworkUrl = mergedShowArtwork,
                    positionMs = existing.positionMs,
                    isCompleted = existing.isCompleted,
                    queuedOrder = existing.queuedOrder,
                    lastPlayedAt = existing.lastPlayedAt,
                ).toEntity()
            } else {
                fresh.copy(podcastArtworkUrl = mergedShowArtwork).toEntity()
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
        // Audio menor que 10 min nao salva posicao (apaga tambem posicao antiga).
        val effectiveDurationMs = if (durationMs > 0L) durationMs else episode.durationMs
        val effectivePositionMs = if (effectiveDurationMs in 1L until 600_000L) 0L else positionMs
        val existing = dao.getEpisodeById(episode.id)
        if (existing == null) {
            dao.upsertEpisode(
                episode.copy(
                    positionMs = effectivePositionMs,
                    durationMs = if (durationMs > 0L) durationMs else episode.durationMs,
                    isCompleted = completed,
                    lastPlayedAt = now,
                ).toEntity()
            )
        } else {
            dao.updatePlaybackProgress(
                episodeId = episode.id,
                positionMs = effectivePositionMs,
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

    fun isCoverMissing(coverUri: String): Boolean = coverArtManager.isLocalCoverMissing(coverUri)

    suspend fun ensureFolderCoverIfMissing(folder: LocalFolderBook): Boolean = withContext(Dispatchers.IO) {
        var downloadedAny = false
        if (coverArtManager.isLocalCoverMissing(folder.coverUri)) {
            val mediaKind = if (folder.audiobookTrackCount > 0) {
                CoverMediaKind.AUDIOBOOK
            } else {
                CoverMediaKind.MUSIC
            }
            val savedCover = coverArtManager.findBestCoverAndDownload(
                title = folder.title,
                author = folder.author,
                mediaKind = mediaKind,
                cacheKey = "folder|${folder.treeUri}",
            )
            if (!savedCover.isNullOrBlank()) {
                dao.updateLocalFolderCover(folder.treeUri, savedCover)
                dao.updateEpisodesArtworkForFeed(folder.treeUri, savedCover)
                downloadedAny = true
            }
        }

        // Also try per-track covers for short music tracks that still lack artwork
        if (folder.shortTrackCount > 0) {
            val tracks = dao.getEpisodesForFeed(folder.treeUri)
                .filter { it.isShortAudio && coverArtManager.isLocalCoverMissing(it.artworkUrl) }
                .take(25)
            for (track in tracks) {
                val trackAuthor = track.description
                    .substringBefore(" • ")
                    .takeIf { !it.startsWith("Arquivo local") && !it.contains("/") }
                    .orEmpty()
                val savedTrackCover = coverArtManager.findBestCoverAndDownload(
                    title = track.title,
                    author = trackAuthor.ifBlank { folder.author },
                    mediaKind = CoverMediaKind.MUSIC,
                    cacheKey = "track|${track.id}",
                )
                if (!savedTrackCover.isNullOrBlank()) {
                    dao.updateEpisodeArtwork(track.id, savedTrackCover)
                    downloadedAny = true
                }
            }
        }
        downloadedAny
    }

    suspend fun downloadMissingCovers(
        onProgress: (MissingCoverDownloadProgress) -> Unit = {},
    ): MissingCoverDownloadResult = withContext(Dispatchers.IO) {
        val missingFolders = dao.getAllLocalFolders()
            .map { it.toDomain() }
            .filter { coverArtManager.isLocalCoverMissing(it.coverUri) }
        val missingTracks = dao.getAllLocalTracksList()
            .filter { coverArtManager.isLocalOrAlbumCoverMissing(it.artworkUrl) }
            .take(50)
        val missingPodcasts = dao.getSubscribedPodcastsList()
            .map { it.toDomain() }
            .filter { coverArtManager.isLocalCoverMissing(it.artworkUrl) }

        val total = missingFolders.size + missingTracks.size + missingPodcasts.size
        if (total == 0) {
            return@withContext MissingCoverDownloadResult(totalChecked = 0, downloadedCount = 0)
        }

        val semaphore = Semaphore(permits = 3)
        val mutex = Mutex()
        var completed = 0
        var downloaded = 0

        onProgress(MissingCoverDownloadProgress(total = total, completed = 0, downloaded = 0))

        coroutineScope {
            val folderJobs = missingFolders.map { folder ->
                async {
                    val ok = semaphore.withPermit {
                        val mediaKind = if (folder.audiobookTrackCount > 0) {
                            CoverMediaKind.AUDIOBOOK
                        } else {
                            CoverMediaKind.MUSIC
                        }
                        val saved = coverArtManager.findBestCoverAndDownload(
                            title = folder.title,
                            author = folder.author,
                            mediaKind = mediaKind,
                            cacheKey = "folder|${folder.treeUri}",
                        )
                        if (!saved.isNullOrBlank()) {
                            dao.updateLocalFolderCover(folder.treeUri, saved)
                            dao.updateEpisodesArtworkForFeed(folder.treeUri, saved)
                            true
                        } else {
                            false
                        }
                    }
                    mutex.withLock {
                        completed++
                        if (ok) downloaded++
                        onProgress(MissingCoverDownloadProgress(total, completed, downloaded))
                    }
                }
            }

            val trackJobs = missingTracks.map { track ->
                async {
                    val ok = semaphore.withPermit {
                        val trackAuthor = track.description
                            .substringBefore(" • ")
                            .takeIf { !it.startsWith("Arquivo local") && !it.contains("/") }
                            .orEmpty()
                        val trackMediaKind = when {
                            track.isShortAudio -> CoverMediaKind.MUSIC
                            track.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY -> CoverMediaKind.AUDIOBOOK
                            else -> CoverMediaKind.PODCAST
                        }
                        val saved = coverArtManager.findBestCoverAndDownload(
                            title = track.title,
                            author = trackAuthor,
                            mediaKind = trackMediaKind,
                            cacheKey = "track|${track.id}",
                        )
                        if (!saved.isNullOrBlank()) {
                            dao.updateEpisodeArtwork(track.id, saved)
                            true
                        } else {
                            false
                        }
                    }
                    mutex.withLock {
                        completed++
                        if (ok) downloaded++
                        onProgress(MissingCoverDownloadProgress(total, completed, downloaded))
                    }
                }
            }

            val podcastJobs = missingPodcasts.map { show ->
                async {
                    val ok = semaphore.withPermit {
                        val saved = coverArtManager.findBestCoverAndDownload(
                            title = show.title,
                            author = show.author,
                            mediaKind = CoverMediaKind.PODCAST,
                            cacheKey = "podcast|${show.feedUrl}",
                        )
                        if (!saved.isNullOrBlank()) {
                            dao.updatePodcastArtwork(show.feedUrl, saved)
                            dao.updateEpisodesArtworkForFeed(show.feedUrl, saved)
                            true
                        } else {
                            false
                        }
                    }
                    mutex.withLock {
                        completed++
                        if (ok) downloaded++
                        onProgress(MissingCoverDownloadProgress(total, completed, downloaded))
                    }
                }
            }

            (folderJobs + trackJobs + podcastJobs).awaitAll()
        }

        MissingCoverDownloadResult(
            totalChecked = total,
            downloadedCount = downloaded,
        )
    }

    suspend fun searchCoverCandidates(
        query: String,
        mediaKind: CoverMediaKind,
    ): List<CoverArtCandidate> = coverArtManager.searchCandidatesAcrossProviders(query, mediaKind)

    suspend fun applyCoverToFolder(
        treeUri: String,
        imageUrl: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val savedUri = coverArtManager.downloadAndSaveCover(
            imageUrl = imageUrl,
            cacheKey = "folder|$treeUri|${System.currentTimeMillis()}",
        ) ?: return@withContext false
        dao.updateLocalFolderCover(treeUri, savedUri)
        dao.overrideEpisodesArtworkForFeed(treeUri, savedUri)
        true
    }

    suspend fun applyCustomCoverToFolder(
        treeUri: String,
        pickedUri: Uri,
    ): Boolean = withContext(Dispatchers.IO) {
        val savedUri = coverArtManager.savePickedImageUri(
            sourceUri = pickedUri,
            cacheKey = "folder|$treeUri",
        ) ?: return@withContext false
        dao.updateLocalFolderCover(treeUri, savedUri)
        dao.overrideEpisodesArtworkForFeed(treeUri, savedUri)
        true
    }

    suspend fun applyCoverToPodcast(
        feedUrl: String,
        imageUrl: String,
    ): String? = withContext(Dispatchers.IO) {
        val savedUri = coverArtManager.downloadAndSaveCover(
            imageUrl = imageUrl,
            cacheKey = "podcast|$feedUrl|${System.currentTimeMillis()}",
        ) ?: return@withContext null
        dao.updatePodcastArtwork(feedUrl, savedUri)
        dao.overrideEpisodesArtworkForFeed(feedUrl, savedUri)
        savedUri
    }

    suspend fun applyCustomCoverToPodcast(
        feedUrl: String,
        pickedUri: Uri,
    ): String? = withContext(Dispatchers.IO) {
        val savedUri = coverArtManager.savePickedImageUri(
            sourceUri = pickedUri,
            cacheKey = "podcast|$feedUrl",
        ) ?: return@withContext null
        dao.updatePodcastArtwork(feedUrl, savedUri)
        dao.overrideEpisodesArtworkForFeed(feedUrl, savedUri)
        savedUri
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

    private fun dedupeLocalTracks(tracks: List<EpisodeItem>): List<EpisodeItem> =
        Companion.dedupeLocalTracks(tracks)

    companion object {
        private const val MAX_STORED_NEWS_BULLETINS = 5
        private val PAREN_COPY_SUFFIX_REGEX = Regex("""(?:\s*\(\d+\))+\s*$""")
        private val COPY_SUFFIX_REGEX = Regex("""(?:(?:\s*\(\d+\)|_\d+))+\s*$""")
        private val UNDERSCORE_COPY_SUFFIX_REGEX = Regex("""_\d+\s*$""")
        private val COPY_MARKER_REGEX = Regex("""(?:\(\d+\)|_\d+(?=\.[^.]+$|$))""")

        internal fun dedupeLocalTracks(tracks: List<EpisodeItem>): List<EpisodeItem> {
            if (tracks.size <= 1) return tracks
            val result = ArrayList<EpisodeItem>(tracks.size)
            val indexByKey = HashMap<String, Int>(tracks.size * 2)

            for (track in tracks) {
                val cleanTitle = stripCopySuffix(track.title).lowercase()
                val rawFileStem = track.relativePath.substringAfterLast('/').substringBeforeLast('.')
                val cleanFileStem = stripCopySuffix(rawFileStem).lowercase()
                val cleanSub = stripCopySuffix(track.podcastTitle).lowercase()
                val sec = (track.durationMs + 500L) / 1000L

                val sameFolderKey = "$cleanTitle|$cleanSub|$sec"
                val crossCopyKey = if (cleanFileStem.isNotBlank()) "file|$cleanFileStem|$sec" else null

                val sameFolderIdx = indexByKey[sameFolderKey]?.takeIf {
                    shouldCollapseSameFolderPair(result[it], track)
                }
                val crossFolderIdx = if (sameFolderIdx == null && cleanFileStem.isNotBlank()) {
                    listOf(0L, -1L, 1L).firstNotNullOfOrNull { delta ->
                        indexByKey["file|$cleanFileStem|${sec + delta}"]?.takeIf {
                            shouldCollapseCrossFolderPair(result[it], track)
                        }
                    }
                } else {
                    null
                }
                val matchedIdx = sameFolderIdx ?: crossFolderIdx

                if (matchedIdx == null) {
                    val newIdx = result.size
                    result.add(track)
                    indexByKey.putIfAbsent(sameFolderKey, newIdx)
                    if (crossCopyKey != null) {
                        indexByKey.putIfAbsent(crossCopyKey, newIdx)
                    }
                } else {
                    val existing = result[matchedIdx]
                    if (isPreferredDuplicate(existing = existing, candidate = track)) {
                        result[matchedIdx] = track
                    }
                    indexByKey[sameFolderKey] = matchedIdx
                    if (crossCopyKey != null) {
                        indexByKey.putIfAbsent(crossCopyKey, matchedIdx)
                    }
                }
            }
            return result
        }

        private fun shouldCollapseSameFolderPair(a: EpisodeItem, b: EpisodeItem): Boolean {
            if (a.title.trim().equals(b.title.trim(), ignoreCase = true)) return true
            val aParen = PAREN_COPY_SUFFIX_REGEX.containsMatchIn(a.title) ||
                PAREN_COPY_SUFFIX_REGEX.containsMatchIn(a.relativePath.substringAfterLast('/').substringBeforeLast('.'))
            val bParen = PAREN_COPY_SUFFIX_REGEX.containsMatchIn(b.title) ||
                PAREN_COPY_SUFFIX_REGEX.containsMatchIn(b.relativePath.substringAfterLast('/').substringBeforeLast('.'))
            if (aParen || bParen) return true

            val aStem = a.relativePath.substringAfterLast('/').substringBeforeLast('.')
            val bStem = b.relativePath.substringAfterLast('/').substringBeforeLast('.')
            val aHasUnderscoreCopy = UNDERSCORE_COPY_SUFFIX_REGEX.containsMatchIn(aStem) ||
                UNDERSCORE_COPY_SUFFIX_REGEX.containsMatchIn(a.title)
            val bHasUnderscoreCopy = UNDERSCORE_COPY_SUFFIX_REGEX.containsMatchIn(bStem) ||
                UNDERSCORE_COPY_SUFFIX_REGEX.containsMatchIn(b.title)
            // Collapse base + _1 copy in the same folder, but don't collapse distinct Part_1 and Part_2 files
            return aHasUnderscoreCopy != bHasUnderscoreCopy
        }

        private fun shouldCollapseCrossFolderPair(a: EpisodeItem, b: EpisodeItem): Boolean {
            val sameFeedAndSub = a.feedUrl == b.feedUrl &&
                stripCopySuffix(a.podcastTitle).equals(stripCopySuffix(b.podcastTitle), ignoreCase = true)
            if (sameFeedAndSub) {
                return shouldCollapseSameFolderPair(a, b)
            }
            if (isCopyTrack(a) || isCopyTrack(b)) return true
            val aIsSaf = !a.feedUrl.startsWith("device://")
            val bIsSaf = !b.feedUrl.startsWith("device://")
            if (aIsSaf != bIsSaf) return true
            val aFolder = a.podcastTitle.trim().lowercase()
            val bFolder = b.podcastTitle.trim().lowercase()
            return aFolder == "download" || aFolder == "downloads" ||
                bFolder == "download" || bFolder == "downloads"
        }

        private fun isCopyTrack(track: EpisodeItem): Boolean {
            val fileStem = track.relativePath.substringAfterLast('/').substringBeforeLast('.')
            return COPY_MARKER_REGEX.containsMatchIn(track.relativePath) ||
                COPY_SUFFIX_REGEX.containsMatchIn(track.title) ||
                COPY_SUFFIX_REGEX.containsMatchIn(fileStem)
        }

        private fun isPreferredDuplicate(existing: EpisodeItem, candidate: EpisodeItem): Boolean {
            val existingSaf = !existing.feedUrl.startsWith("device://")
            val candidateSaf = !candidate.feedUrl.startsWith("device://")
            if (candidateSaf != existingSaf) return candidateSaf

            val existingCopy = isCopyTrack(existing)
            val candidateCopy = isCopyTrack(candidate)
            if (existingCopy != candidateCopy) return !candidateCopy

            val existingDownload = existing.podcastTitle.equals("download", ignoreCase = true) ||
                existing.podcastTitle.equals("downloads", ignoreCase = true)
            val candidateDownload = candidate.podcastTitle.equals("download", ignoreCase = true) ||
                candidate.podcastTitle.equals("downloads", ignoreCase = true)
            if (existingDownload != candidateDownload) return !candidateDownload

            return candidate.positionMs > existing.positionMs
        }

        internal fun stripCopySuffix(value: String): String {
            val trimmed = value.trim()
            return trimmed.replace(COPY_SUFFIX_REGEX, "").trim()
        }
    }
}
