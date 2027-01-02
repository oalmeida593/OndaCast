package com.example.ui

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BatchFolderScanProgress
import com.example.data.MissingCoverDownloadProgress
import com.example.data.PodcastRepository
import com.example.data.local.DeviceMediaOrganizer
import com.example.data.local.PodcastDatabase
import com.example.data.model.DEVICE_AUDIOBOOK_FEED_KEY
import com.example.data.model.DEVICE_PODCAST_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import com.example.data.model.SystemTargetFolder
import com.example.data.remote.CoverArtCandidate
import com.example.data.remote.CoverMediaKind
import com.example.data.remote.LyricsManager
import com.example.data.remote.LyricsOutcome
import com.example.data.remote.LyricsResult
import com.example.data.remote.RadioBrowserClient
import com.example.data.remote.RadioFavoritesPreferences
import com.example.data.remote.RadioStation
import com.example.player.AppBehaviorPreferences
import com.example.player.BackgroundProtectionHelper
import com.example.player.PlaybackController
import com.example.player.PlaybackUiState
import com.example.ui.components.DiscoverContentMode
import com.example.ui.components.RadioScope
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ThemePreferenceStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PodcastTab {
    HOME,
    LIBRARY,
    DISCOVER,
    SETTINGS,
}

@Immutable
data class DiscoverUiState(
    val searchQuery: String = "",
    val selectedGenre: String = "Todos",
    val featuredShows: List<PodcastShow> = emptyList(),
    val searchResults: List<PodcastShow> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val showAddRssDialog: Boolean = false,
    val isAddingRss: Boolean = false,
    val rssDialogError: String? = null,
)

@Immutable
data class DetailUiState(
    val show: PodcastShow? = null,
    val episodes: List<EpisodeItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

enum class LocalAudioFilter {
    AUDIOBOOKS,
    MUSIC_SHORT,
    ALL,
}

enum class LibraryFilter {
    AUDIOBOOKS,
    PODCASTS,
    MUSIC,
    PLAYLISTS,
    FAVORITES,
    QUEUE,
}

enum class OrganizerFilter {
    ALL,
    AUDIOBOOK_LONG,
    PODCAST_LONG,
    MUSIC_SHORT,
}

@Immutable
data class RadioUiState(
    val mode: DiscoverContentMode = DiscoverContentMode.PODCASTS,
    val scope: RadioScope = RadioScope.BRAZIL,
    val brazilStations: List<RadioStation> = emptyList(),
    val worldStations: List<RadioStation> = emptyList(),
    val classicalStations: List<RadioStation> = emptyList(),
    val pianoStations: List<RadioStation> = emptyList(),
    val searchResults: List<RadioStation> = emptyList(),
    val favorites: List<RadioStation> = emptyList(),
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
    val hasLoadedBrazil: Boolean = false,
    val hasLoadedWorld: Boolean = false,
    val hasLoadedClassical: Boolean = false,
    val hasLoadedPiano: Boolean = false,
)

@Immutable
data class MediaOrganizerUiState(
    val isOpen: Boolean = false,
    val isScanningDevice: Boolean = false,
    val isMovingFiles: Boolean = false,
    val allTracks: List<EpisodeItem> = emptyList(),
    val selectedTrackIds: Set<String> = emptySet(),
    val filter: OrganizerFilter = OrganizerFilter.ALL,
    val searchQuery: String = "",
    val audiobookTargetFolder: SystemTargetFolder? = null,
    val podcastTargetFolder: SystemTargetFolder? = null,
    val musicTargetFolder: SystemTargetFolder? = null,
    val excludedWhatsAppCount: Int = 0,
    val excludedAppDownloadsCount: Int = 0,
    val pendingDeleteIntentSender: IntentSender? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Immutable
data class PlaylistDetailUiState(
    val playlist: PlaylistItem? = null,
    val tracks: List<EpisodeItem> = emptyList(),
)

@Immutable
data class PendingFolderCandidate(
    val uri: Uri,
    val displayName: String,
    val estimatedAudioCount: Int,
    val isSelected: Boolean = true,
    val parentLabel: String? = null,
)

@Immutable
data class BatchFolderImportUiState(
    val isOpen: Boolean = false,
    val isInspecting: Boolean = false,
    val candidates: List<PendingFolderCandidate> = emptyList(),
    val inspectionMessage: String? = null,
)

@Immutable
data class AudiobooksUiState(
    val folders: List<LocalFolderBook> = emptyList(),
    val mostRecentTrack: EpisodeItem? = null,
    val shortTracks: List<EpisodeItem> = emptyList(),
    val filter: LocalAudioFilter = LocalAudioFilter.AUDIOBOOKS,
    val isScanning: Boolean = false,
    val batchProgress: BatchFolderScanProgress? = null,
    val scanError: String? = null,
    val importStatusMessage: String? = null,
    val autoMonitorEnabled: Boolean = true,
    val isAutoSyncing: Boolean = false,
)

@Immutable
data class LocalFolderDetailUiState(
    val folder: LocalFolderBook? = null,
    val tracks: List<EpisodeItem> = emptyList(),
    val filter: LocalAudioFilter = LocalAudioFilter.AUDIOBOOKS,
    val isScanning: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface CoverPickerTarget {
    data class Folder(val treeUri: String, val title: String, val author: String) : CoverPickerTarget
    data class Podcast(val feedUrl: String, val title: String, val author: String) : CoverPickerTarget
}

@Immutable
data class CoverPickerUiState(
    val target: CoverPickerTarget? = null,
    val query: String = "",
    val mediaKind: CoverMediaKind = CoverMediaKind.AUDIOBOOK,
    val candidates: List<CoverArtCandidate> = emptyList(),
    val isSearching: Boolean = false,
    val isApplying: Boolean = false,
    val errorMessage: String? = null,
) {
    val isOpen: Boolean get() = target != null
}

@Immutable
data class CoverDownloadUiState(
    val autoDownloadEnabled: Boolean = true,
    val isDownloading: Boolean = false,
    val progress: MissingCoverDownloadProgress? = null,
    val missingCount: Int = 0,
    val statusMessage: String? = null,
)

@Immutable
data class LyricsUiState(
    val episodeId: String? = null,
    val isLoading: Boolean = false,
    val lyrics: LyricsResult? = null,
    val notFound: Boolean = false,
    val errorMessage: String? = null,
    val searchTitle: String = "",
    val searchArtist: String = "",
)

class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val database = PodcastDatabase.getInstance(application)
    private val repository = PodcastRepository(application, database.podcastDao())
    private val themeStore = ThemePreferenceStore(application)
    private val behaviorPrefs = AppBehaviorPreferences(application)
    val playbackController = PlaybackController(application, repository)
    private val lyricsManager = LyricsManager(application)

    private val _themeMode = MutableStateFlow(themeStore.getThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _selectedTab = MutableStateFlow(PodcastTab.HOME)
    val selectedTab: StateFlow<PodcastTab> = _selectedTab.asStateFlow()

    private val _isNowPlayingOpen = MutableStateFlow(false)
    val isNowPlayingOpen: StateFlow<Boolean> = _isNowPlayingOpen.asStateFlow()
    private val _isLyricsOpen = MutableStateFlow(false)
    val isLyricsOpen: StateFlow<Boolean> = _isLyricsOpen.asStateFlow()
    private val _isAmbientVolumeDialogOpen = MutableStateFlow(false)
    val isAmbientVolumeDialogOpen: StateFlow<Boolean> = _isAmbientVolumeDialogOpen.asStateFlow()

    fun openAmbientVolumeDialog() {
        playbackController.ambientVolumeController.refreshPermission()
        _isAmbientVolumeDialogOpen.value = true
    }

    fun closeAmbientVolumeDialog() {
        playbackController.ambientVolumeController.setPreviewActive(false)
        _isAmbientVolumeDialogOpen.value = false
    }

    private val _isCarMotionDialogOpen = MutableStateFlow(false)
    val isCarMotionDialogOpen: StateFlow<Boolean> = _isCarMotionDialogOpen.asStateFlow()

    fun openCarMotionDialog() {
        playbackController.carMotionController.refreshStatus()
        _isCarMotionDialogOpen.value = true
    }

    fun closeCarMotionDialog() {
        playbackController.carMotionController.setPreviewActive(false)
        _isCarMotionDialogOpen.value = false
    }

    private val _isAudioEffectsDialogOpen = MutableStateFlow(false)
    val isAudioEffectsDialogOpen: StateFlow<Boolean> = _isAudioEffectsDialogOpen.asStateFlow()

    fun openAudioEffectsDialog() {
        _isAudioEffectsDialogOpen.value = true
    }

    fun closeAudioEffectsDialog() {
        _isAudioEffectsDialogOpen.value = false
    }

    private val _discoverState = MutableStateFlow(
        DiscoverUiState(featuredShows = repository.featuredShows)
    )

    private val radioClient = RadioBrowserClient()
    private val radioFavoritesPrefs = RadioFavoritesPreferences(application)
    private var radioLoadJob: Job? = null
    private var radioSearchJob: Job? = null
    private val _radioState = MutableStateFlow(
        RadioUiState(favorites = radioFavoritesPrefs.load())
    )
    val radioState: StateFlow<RadioUiState> = _radioState.asStateFlow()

    private val _selectedShow = MutableStateFlow<PodcastShow?>(null)
    private val _isDetailLoading = MutableStateFlow(false)
    private val _detailError = MutableStateFlow<String?>(null)

    private val _selectedFolderUri = MutableStateFlow<String?>(null)
    private val _selectedPlaylistId = MutableStateFlow<String?>(null)
    private val _playlistPickerEpisode = MutableStateFlow<EpisodeItem?>(null)
    val playlistPickerEpisode: StateFlow<EpisodeItem?> = _playlistPickerEpisode.asStateFlow()

    private val _localFilter = MutableStateFlow(LocalAudioFilter.AUDIOBOOKS)
    private val _libraryFilter = MutableStateFlow(LibraryFilter.AUDIOBOOKS)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()
    private val _folderDetailFilter = MutableStateFlow(LocalAudioFilter.AUDIOBOOKS)
    private val _isScanningFolder = MutableStateFlow(false)
    private val _batchProgress = MutableStateFlow<BatchFolderScanProgress?>(null)
    private val _folderScanError = MutableStateFlow<String?>(null)
    private val _importStatusMessage = MutableStateFlow<String?>(null)
    private val _autoMonitorEnabled = MutableStateFlow(behaviorPrefs.isAutoMonitorFoldersEnabled())
    private val _isAutoSyncing = MutableStateFlow(false)
    private val _autoCoverDownloadEnabled = MutableStateFlow(behaviorPrefs.isAutoCoverDownloadEnabled())
    private val _isDownloadingCovers = MutableStateFlow(false)
    private val _coverDownloadProgress = MutableStateFlow<MissingCoverDownloadProgress?>(null)
    private val _coverStatusMessage = MutableStateFlow<String?>(null)
    private val _coverPickerState = MutableStateFlow(CoverPickerUiState())
    val coverPickerState: StateFlow<CoverPickerUiState> = _coverPickerState.asStateFlow()
    private val _batchImportState = MutableStateFlow(BatchFolderImportUiState())
    val batchImportState: StateFlow<BatchFolderImportUiState> = _batchImportState.asStateFlow()

    private val _organizerInternal = MutableStateFlow(
        MediaOrganizerUiState(
            audiobookTargetFolder = repository.getAudiobookTargetFolder(),
            podcastTargetFolder = repository.getPodcastTargetFolder(),
            musicTargetFolder = repository.getMusicTargetFolder(),
        )
    )

    private var searchJob: Job? = null
    private var coverSearchJob: Job? = null
    private var autoSyncJob: Job? = null
    private var coverDownloadJob: Job? = null
    private var lyricsJob: Job? = null
    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()
    private var lastAutoSyncAtMs: Long = 0L
    private var lastAutoCoverAtMs: Long = 0L

    val subscribedShows: StateFlow<List<PodcastShow>> =
        repository.observeSubscribedShows()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val discoverState: StateFlow<DiscoverUiState> = combine(
        _discoverState,
        subscribedShows,
    ) { state, subscribed ->
        val subscribedUrls = subscribed.mapTo(HashSet(subscribed.size)) { it.feedUrl }
        state.copy(
            featuredShows = state.featuredShows.map {
                val sub = it.feedUrl in subscribedUrls
                if (it.isSubscribed == sub) it else it.copy(isSubscribed = sub)
            },
            searchResults = state.searchResults.map {
                val sub = it.feedUrl in subscribedUrls
                if (it.isSubscribed == sub) it else it.copy(isSubscribed = sub)
            },
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _discoverState.value)

    private val localFoldersFlow: StateFlow<List<LocalFolderBook>> =
        repository.observeLocalFolders()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mostRecentLocalTrackFlow: StateFlow<EpisodeItem?> =
        repository.observeMostRecentLocalAudiobookTrack()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val localShortTracksFlow: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalShortTracks()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localAudiobookTracks: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalAudiobookTracks()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localPodcastTracks: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalPodcastTracks()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localLongTracks: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalLongTracks()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val allLocalTracksFlow: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalTracks()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteEpisodes: StateFlow<List<EpisodeItem>> =
        repository.observeFavoriteEpisodes()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoritePodcasts: StateFlow<List<PodcastShow>> =
        repository.observeFavoritePodcasts()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteFolders: StateFlow<List<LocalFolderBook>> =
        repository.observeFavoriteFolders()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistItem>> =
        repository.observePlaylists()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @Suppress("OPT_IN_USAGE")
    private val selectedPlaylistTracks: StateFlow<List<EpisodeItem>> =
        _selectedPlaylistId.flatMapLatest { playlistId ->
            if (playlistId == null) flowOf(emptyList()) else repository.observePlaylistTracks(playlistId)
        }.distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistDetailState: StateFlow<PlaylistDetailUiState> = combine(
        _selectedPlaylistId,
        playlists,
        selectedPlaylistTracks,
    ) { playlistId, allPlaylists, tracks ->
        val playlist = playlistId?.let { target -> allPlaylists.firstOrNull { it.id == target } }
        PlaylistDetailUiState(
            playlist = playlist,
            tracks = tracks,
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistDetailUiState())

    val organizerState: StateFlow<MediaOrganizerUiState> = combine(
        _organizerInternal,
        allLocalTracksFlow,
    ) { state, tracks ->
        val validIds = tracks.mapTo(HashSet(tracks.size)) { it.id }
        state.copy(
            allTracks = tracks,
            selectedTrackIds = state.selectedTrackIds.intersect(validIds),
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaOrganizerUiState())

    val audiobooksState: StateFlow<AudiobooksUiState> = combine(
        localFoldersFlow,
        mostRecentLocalTrackFlow,
        localShortTracksFlow,
        _localFilter,
        _isScanningFolder,
        _batchProgress,
        _folderScanError,
        _importStatusMessage,
        _autoMonitorEnabled,
        _isAutoSyncing,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val folders = values[0] as List<LocalFolderBook>
        val recentTrack = values[1] as EpisodeItem?
        @Suppress("UNCHECKED_CAST")
        val shortTracks = values[2] as List<EpisodeItem>
        val filter = values[3] as LocalAudioFilter
        val scanning = values[4] as Boolean
        val batchProgress = values[5] as BatchFolderScanProgress?
        val error = values[6] as String?
        val statusMsg = values[7] as String?
        val autoMonitor = values[8] as Boolean
        val autoSyncing = values[9] as Boolean
        AudiobooksUiState(
            folders = folders,
            mostRecentTrack = recentTrack,
            shortTracks = shortTracks,
            filter = filter,
            isScanning = scanning,
            batchProgress = batchProgress,
            scanError = error,
            importStatusMessage = statusMsg,
            autoMonitorEnabled = autoMonitor,
            isAutoSyncing = autoSyncing,
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudiobooksUiState())

    @Suppress("OPT_IN_USAGE")
    private val selectedFolderTracks: StateFlow<List<EpisodeItem>> =
        _selectedFolderUri.flatMapLatest { uri ->
            if (uri == null) flowOf(emptyList()) else repository.observeEpisodes(uri)
        }.distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localFolderDetailState: StateFlow<LocalFolderDetailUiState> = combine(
        _selectedFolderUri,
        localFoldersFlow,
        selectedFolderTracks,
        _folderDetailFilter,
        _isScanningFolder,
        _folderScanError,
    ) { values ->
        val uri = values[0] as String?
        @Suppress("UNCHECKED_CAST")
        val folders = values[1] as List<LocalFolderBook>
        @Suppress("UNCHECKED_CAST")
        val tracks = values[2] as List<EpisodeItem>
        val filter = values[3] as LocalAudioFilter
        val scanning = values[4] as Boolean
        val error = values[5] as String?
        val folder = uri?.let { target -> folders.firstOrNull { it.treeUri == target } }
        LocalFolderDetailUiState(
            folder = folder,
            tracks = tracks,
            filter = filter,
            isScanning = scanning,
            errorMessage = error,
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalFolderDetailUiState())

    @Suppress("OPT_IN_USAGE")
    private val selectedShowEpisodes: StateFlow<List<EpisodeItem>> =
        _selectedShow.flatMapLatest { show ->
            if (show == null) flowOf(emptyList()) else repository.observeEpisodes(show.feedUrl)
        }.distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val detailState: StateFlow<DetailUiState> = combine(
        _selectedShow,
        selectedShowEpisodes,
        _isDetailLoading,
        _detailError,
        subscribedShows,
        favoritePodcasts,
    ) { values ->
        val show = values[0] as PodcastShow?
        @Suppress("UNCHECKED_CAST")
        val episodes = values[1] as List<EpisodeItem>
        val loading = values[2] as Boolean
        val error = values[3] as String?
        @Suppress("UNCHECKED_CAST")
        val subscribed = values[4] as List<PodcastShow>
        @Suppress("UNCHECKED_CAST")
        val favorites = values[5] as List<PodcastShow>
        val syncedShow = show?.let { s ->
            val isSub = subscribed.any { it.feedUrl == s.feedUrl }
            val isFav = favorites.any { it.feedUrl == s.feedUrl }
            if (s.isSubscribed == isSub && s.isFavorite == isFav) s else s.copy(isSubscribed = isSub, isFavorite = isFav)
        }
        DetailUiState(
            show = syncedShow,
            episodes = episodes,
            isLoading = loading,
            errorMessage = error,
        )
    }.flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUiState())

    val inProgressEpisodes: StateFlow<List<EpisodeItem>> =
        repository.observeInProgressEpisodes()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queuedEpisodes: StateFlow<List<EpisodeItem>> =
        repository.observeQueuedEpisodes()
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Estado estrutural: ignora os ticks de posição para não recompor a tela inteira.
    val playbackState: StateFlow<PlaybackUiState> = playbackController.playbackState
        .map { it.copy(positionMs = 0L) }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            playbackController.playbackState.value.copy(positionMs = 0L),
        )

    val coverDownloadState: StateFlow<CoverDownloadUiState> = combine(
        _autoCoverDownloadEnabled,
        _isDownloadingCovers,
        _coverDownloadProgress,
        _coverStatusMessage,
        localFoldersFlow,
        allLocalTracksFlow,
        subscribedShows,
    ) { values ->
        val autoEnabled = values[0] as Boolean
        val isDownloading = values[1] as Boolean
        val progress = values[2] as MissingCoverDownloadProgress?
        val statusMsg = values[3] as String?
        @Suppress("UNCHECKED_CAST")
        val folders = values[4] as List<LocalFolderBook>
        @Suppress("UNCHECKED_CAST")
        val allLocalTracks = values[5] as List<EpisodeItem>
        @Suppress("UNCHECKED_CAST")
        val podcasts = values[6] as List<PodcastShow>

        val missingFolders = folders.count { repository.isCoverMissing(it.coverUri) }
        val missingTracks = allLocalTracks.count { repository.isCoverMissing(it.artworkUrl) }
        val missingPodcasts = podcasts.count { repository.isCoverMissing(it.artworkUrl) }

        CoverDownloadUiState(
            autoDownloadEnabled = autoEnabled,
            isDownloading = isDownloading,
            progress = progress,
            missingCount = missingFolders + missingTracks + missingPodcasts,
            statusMessage = statusMsg,
        )
        // isCoverMissing le arquivo (exists/length) para cada faixa:
        // fora da thread principal para nao travar a rolagem.
    }.flowOn(Dispatchers.IO)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoverDownloadUiState())

    init {
        playbackController.connect()
        // Letra automatica: ao trocar para uma musica, busca a letra
        // sincronizada (cache primeiro, rede fora da thread principal).
        // Podcast/audiolivro nao busca sozinho.
        viewModelScope.launch {
            playbackController.playbackState
                .map { it.currentEpisode }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { episode ->
                    if (episode != null && LyricsManager.looksLikeMusic(episode)) {
                        loadLyrics(episode)
                    } else {
                        lyricsJob?.cancel()
                        _lyricsState.value = LyricsUiState(episodeId = episode?.id)
                    }
                }
        }
    }

    private var deferredAutomaticWorkJob: Job? = null
    private var featuredCoversJob: Job? = null
    private var featuredCoversResolved = false
    private var autoSyncWasAutomatic = false
    private var coverDownloadWasAutomatic = false

    private fun scheduleDeferredAutomaticWork() {
        deferredAutomaticWorkJob?.cancel()
        deferredAutomaticWorkJob = viewModelScope.launch {
            delay(AUTO_TASK_IDLE_DELAY_MS)
            if (_autoMonitorEnabled.value) {
                launchLocalFoldersSync(
                    showNoChangeNotice = false,
                    bypassCooldown = false,
                    automatic = true,
                )
            }
            if (_autoCoverDownloadEnabled.value) {
                launchMissingCoversDownload(
                    showNoChangeNotice = false,
                    bypassCooldown = false,
                    automatic = true,
                )
            }
            if (!featuredCoversResolved && featuredCoversJob?.isActive != true) {
                featuredCoversJob = viewModelScope.launch {
                    try {
                        val resolved = repository.resolveFeaturedShowCovers()
                        _discoverState.update { it.copy(featuredShows = resolved) }
                        featuredCoversResolved = true
                    } catch (_: Exception) {
                        // Pode tentar novamente na próxima janela de inatividade.
                    }
                }
            }
        }
    }

    fun onUserInteraction() {
        // Interrompe apenas tarefas iniciadas automaticamente. Ações manuais
        // solicitadas pelo usuário continuam normalmente.
        if (autoSyncWasAutomatic) {
            autoSyncJob?.cancel()
            autoSyncWasAutomatic = false
        }
        if (coverDownloadWasAutomatic) {
            coverDownloadJob?.cancel()
            coverDownloadWasAutomatic = false
        }
        featuredCoversJob?.cancel()
        scheduleDeferredAutomaticWork()
    }

    fun onAppBackgrounded() {
        playbackController.onAppBackgrounded()
        deferredAutomaticWorkJob?.cancel()
        featuredCoversJob?.cancel()
        if (autoSyncWasAutomatic) {
            autoSyncJob?.cancel()
            autoSyncWasAutomatic = false
        }
        if (coverDownloadWasAutomatic) {
            coverDownloadJob?.cancel()
            coverDownloadWasAutomatic = false
        }
    }

    fun selectTab(tab: PodcastTab) {
        _selectedTab.value = tab
        _selectedShow.value = null
        _selectedFolderUri.value = null
        _selectedPlaylistId.value = null
        _organizerInternal.update { it.copy(isOpen = false) }
    }

    fun openLibrarySection(filter: LibraryFilter) {
        _libraryFilter.value = filter
        _selectedTab.value = PodcastTab.LIBRARY
        _selectedShow.value = null
        _selectedFolderUri.value = null
        _selectedPlaylistId.value = null
        _organizerInternal.update { it.copy(isOpen = false) }
    }

    fun openOrganizer() {
        _selectedShow.value = null
        _selectedFolderUri.value = null
        _selectedPlaylistId.value = null
        _organizerInternal.update {
            it.copy(
                isOpen = true,
                audiobookTargetFolder = repository.getAudiobookTargetFolder(),
                podcastTargetFolder = repository.getPodcastTargetFolder(),
                musicTargetFolder = repository.getMusicTargetFolder(),
                errorMessage = null,
            )
        }
    }

    fun closeOrganizer() {
        _organizerInternal.update { it.copy(isOpen = false, errorMessage = null, statusMessage = null) }
    }

    fun scanAllDeviceAudio() {
        viewModelScope.launch {
            _organizerInternal.update {
                it.copy(isScanningDevice = true, errorMessage = null, statusMessage = null)
            }
            try {
                val summary = repository.scanAllDeviceAudio()
                val whatsappNote = if (summary.excludedWhatsAppCount > 0) {
                    " ${summary.excludedWhatsAppCount} áudios do WhatsApp ocultos."
                } else {
                    " Áudios do WhatsApp ignorados automaticamente."
                }
                val appDownloadNote = if (summary.excludedAppDownloadsCount > 0) {
                    " ${summary.excludedAppDownloadsCount} downloads de apps de podcast protegidos."
                } else {
                    " Downloads de apps de podcast não são misturados."
                }
                _organizerInternal.update {
                    it.copy(
                        isScanningDevice = false,
                        excludedWhatsAppCount = summary.excludedWhatsAppCount,
                        excludedAppDownloadsCount = summary.excludedAppDownloadsCount,
                        statusMessage = "${summary.totalTracks} áudios (${summary.audiobookCount} audiolivros, ${summary.podcastCount} podcasts, ${summary.musicCount} músicas).$whatsappNote$appDownloadNote",
                    )
                }
                if (_autoCoverDownloadEnabled.value && summary.totalTracks > 0) {
                    launchMissingCoversDownload(showNoChangeNotice = false, bypassCooldown = true)
                }
            } catch (e: Exception) {
                _organizerInternal.update {
                    it.copy(
                        isScanningDevice = false,
                        errorMessage = e.message ?: "Não foi possível escanear os áudios do aparelho.",
                    )
                }
            }
        }
    }

    fun setOrganizerFilter(filter: OrganizerFilter) {
        _organizerInternal.update { it.copy(filter = filter) }
    }

    fun setOrganizerSearchQuery(query: String) {
        _organizerInternal.update { it.copy(searchQuery = query) }
    }

    fun toggleOrganizerTrackSelection(episodeId: String) {
        _organizerInternal.update { state ->
            val updated = if (episodeId in state.selectedTrackIds) {
                state.selectedTrackIds - episodeId
            } else {
                state.selectedTrackIds + episodeId
            }
            state.copy(selectedTrackIds = updated)
        }
    }

    fun selectAllOrganizerVisible(visibleIds: List<String>, select: Boolean) {
        _organizerInternal.update { state ->
            val updated = if (select) {
                state.selectedTrackIds + visibleIds
            } else {
                state.selectedTrackIds - visibleIds.toSet()
            }
            state.copy(selectedTrackIds = updated)
        }
    }

    fun clearOrganizerSelection() {
        _organizerInternal.update { it.copy(selectedTrackIds = emptySet()) }
    }

    private fun takeReadWriteUriPermission(treeUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            try {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
            }
        }
    }

    fun saveAudiobookTargetFolder(treeUri: Uri) {
        takeReadWriteUriPermission(treeUri)
        val saved = repository.saveAudiobookTargetFolder(treeUri)
        _organizerInternal.update {
            it.copy(
                audiobookTargetFolder = saved,
                statusMessage = "Pasta padrão de Audiolivros: \"${saved.displayName}\".",
                errorMessage = null,
            )
        }
    }

    fun savePodcastTargetFolder(treeUri: Uri) {
        takeReadWriteUriPermission(treeUri)
        val saved = repository.savePodcastTargetFolder(treeUri)
        _organizerInternal.update {
            it.copy(
                podcastTargetFolder = saved,
                statusMessage = "Pasta padrão de Podcasts (10+ min): \"${saved.displayName}\".",
                errorMessage = null,
            )
        }
    }

    fun saveMusicTargetFolder(treeUri: Uri) {
        takeReadWriteUriPermission(treeUri)
        val saved = repository.saveMusicTargetFolder(treeUri)
        _organizerInternal.update {
            it.copy(
                musicTargetFolder = saved,
                statusMessage = "Pasta padrão de Músicas (< 10 min): \"${saved.displayName}\".",
                errorMessage = null,
            )
        }
    }

    fun moveSelectedToAudiobookFolder() {
        val target = _organizerInternal.value.audiobookTargetFolder
        if (target == null) {
            _organizerInternal.update {
                it.copy(errorMessage = "Escolha primeiro a pasta do sistema para Audiolivros.")
            }
            return
        }
        val tracks = resolveSelectedTracks()
        moveTracksToFolderInternal(
            tracks = tracks,
            targetTreeUri = Uri.parse(target.treeUri),
            targetDisplayName = target.displayName,
            targetFeedUrlOverride = DEVICE_AUDIOBOOK_FEED_KEY,
        )
    }

    fun moveSelectedToPodcastFolder() {
        val target = _organizerInternal.value.podcastTargetFolder
        if (target == null) {
            _organizerInternal.update {
                it.copy(errorMessage = "Escolha primeiro a pasta do sistema para Podcasts (10+ min).")
            }
            return
        }
        val tracks = resolveSelectedTracks()
        moveTracksToFolderInternal(
            tracks = tracks,
            targetTreeUri = Uri.parse(target.treeUri),
            targetDisplayName = target.displayName,
            targetFeedUrlOverride = DEVICE_PODCAST_FEED_KEY,
        )
    }

    fun moveSelectedToMusicFolder() {
        val target = _organizerInternal.value.musicTargetFolder
        if (target == null) {
            _organizerInternal.update {
                it.copy(errorMessage = "Escolha primeiro a pasta do sistema para Músicas (< 10 min).")
            }
            return
        }
        val tracks = resolveSelectedTracks()
        moveTracksToFolderInternal(
            tracks = tracks,
            targetTreeUri = Uri.parse(target.treeUri),
            targetDisplayName = target.displayName,
        )
    }

    fun moveSelectedToCustomFolder(treeUri: Uri) {
        takeReadWriteUriPermission(treeUri)
        val displayName = repository.resolveTreeDisplayName(treeUri)
        val tracks = resolveSelectedTracks()
        moveTracksToFolderInternal(tracks, treeUri, displayName)
    }

    fun reclassifyTrackToAudiobooks(episode: EpisodeItem) {
        viewModelScope.launch {
            repository.reclassifyLocalTrack(episode, DEVICE_AUDIOBOOK_FEED_KEY)
            _organizerInternal.update {
                it.copy(statusMessage = "\"${episode.title}\" enviado para Audiolivros.", errorMessage = null)
            }
        }
    }

    fun reclassifyTrackToPodcasts(episode: EpisodeItem) {
        viewModelScope.launch {
            repository.reclassifyLocalTrack(episode, DEVICE_PODCAST_FEED_KEY)
            _organizerInternal.update {
                it.copy(statusMessage = "\"${episode.title}\" enviado para Podcasts.", errorMessage = null)
            }
        }
    }

    fun autoOrganizeByDuration() {
        val audiobookFolder = _organizerInternal.value.audiobookTargetFolder
        val podcastFolder = _organizerInternal.value.podcastTargetFolder
        val musicFolder = _organizerInternal.value.musicTargetFolder
        if (audiobookFolder == null && podcastFolder == null && musicFolder == null) {
            _organizerInternal.update {
                it.copy(errorMessage = "Defina ao menos uma pasta do sistema (Audiolivros, Podcasts ou Músicas) antes de auto-organizar.")
            }
            return
        }

        val rawPool = resolveSelectedTracks().ifEmpty { allLocalTracksFlow.value }
        if (rawPool.isEmpty()) {
            _organizerInternal.update {
                it.copy(errorMessage = "Escaneie os áudios do celular primeiro.")
            }
            return
        }

        val protectedSkipped = rawPool.count { DeviceMediaOrganizer.isProtectedFromAutoOrganize(it) }
        val pool = rawPool.filterNot { DeviceMediaOrganizer.isProtectedFromAutoOrganize(it) }
        if (pool.isEmpty()) {
            _organizerInternal.update {
                it.copy(
                    statusMessage = "Nenhum arquivo livre para mover (downloads de podcast e pastas já organizadas foram preservados).",
                    errorMessage = null,
                )
            }
            return
        }

        val audiobookTracks = if (audiobookFolder != null) {
            pool.filter { !it.isShortAudio && it.isAudiobookTrack }
        } else {
            emptyList()
        }
        val podcastTracks = if (podcastFolder != null) {
            pool.filter { !it.isShortAudio && (audiobookFolder == null || !it.isAudiobookTrack) }
        } else {
            emptyList()
        }
        val shortTracks = if (musicFolder != null) pool.filter { it.isShortAudio } else emptyList()
        if (audiobookTracks.isEmpty() && podcastTracks.isEmpty() && shortTracks.isEmpty()) {
            _organizerInternal.update {
                it.copy(errorMessage = "Nenhum áudio correspondente às pastas configuradas foi encontrado.")
            }
            return
        }

        viewModelScope.launch {
            _organizerInternal.update { it.copy(isMovingFiles = true, errorMessage = null, statusMessage = null) }
            try {
                var movedTotal = 0
                var skippedAlreadyThereTotal = 0
                var failedTotal = 0
                var protectedFromMove = protectedSkipped
                val allPendingDeleteUris = mutableListOf<Uri>()

                if (audiobookTracks.isNotEmpty() && audiobookFolder != null) {
                    val res = repository.moveTracksToSystemFolder(
                        tracks = audiobookTracks,
                        targetTreeUri = Uri.parse(audiobookFolder.treeUri),
                        targetDisplayName = audiobookFolder.displayName,
                        targetFeedUrlOverride = DEVICE_AUDIOBOOK_FEED_KEY,
                        buildDeleteIntentSender = false,
                    )
                    movedTotal += res.movedTracks.size
                    skippedAlreadyThereTotal += res.skippedAlreadyThereCount
                    failedTotal += res.failedCount
                    protectedFromMove += res.skippedProtectedCount
                    allPendingDeleteUris.addAll(res.pendingDeleteUris)
                }

                if (podcastTracks.isNotEmpty() && podcastFolder != null) {
                    val res = repository.moveTracksToSystemFolder(
                        tracks = podcastTracks,
                        targetTreeUri = Uri.parse(podcastFolder.treeUri),
                        targetDisplayName = podcastFolder.displayName,
                        targetFeedUrlOverride = DEVICE_PODCAST_FEED_KEY,
                        buildDeleteIntentSender = false,
                    )
                    movedTotal += res.movedTracks.size
                    skippedAlreadyThereTotal += res.skippedAlreadyThereCount
                    failedTotal += res.failedCount
                    protectedFromMove += res.skippedProtectedCount
                    allPendingDeleteUris.addAll(res.pendingDeleteUris)
                }

                if (shortTracks.isNotEmpty() && musicFolder != null) {
                    val res = repository.moveTracksToSystemFolder(
                        tracks = shortTracks,
                        targetTreeUri = Uri.parse(musicFolder.treeUri),
                        targetDisplayName = musicFolder.displayName,
                        buildDeleteIntentSender = false,
                    )
                    movedTotal += res.movedTracks.size
                    skippedAlreadyThereTotal += res.skippedAlreadyThereCount
                    failedTotal += res.failedCount
                    protectedFromMove += res.skippedProtectedCount
                    allPendingDeleteUris.addAll(res.pendingDeleteUris)
                }

                val pendingSender = if (allPendingDeleteUris.isNotEmpty()) {
                    repository.createBatchDeleteIntentSender(allPendingDeleteUris)
                } else {
                    null
                }

                val summary = buildString {
                    append("$movedTotal arquivo(s) organizados por duração.")
                    if (skippedAlreadyThereTotal > 0) {
                        append(" $skippedAlreadyThereTotal já estavam na pasta.")
                    }
                    if (protectedFromMove > 0) {
                        append(" $protectedFromMove download(s) de podcast/pasta protegidos.")
                    }
                    if (failedTotal > 0) append(" $failedTotal falha(s).")
                }
                _organizerInternal.update {
                    it.copy(
                        isMovingFiles = false,
                        selectedTrackIds = emptySet(),
                        pendingDeleteIntentSender = pendingSender,
                        statusMessage = summary,
                    )
                }
            } catch (e: Exception) {
                _organizerInternal.update {
                    it.copy(
                        isMovingFiles = false,
                        errorMessage = e.message ?: "Erro ao organizar arquivos.",
                    )
                }
            }
        }
    }

    private fun resolveSelectedTracks(): List<EpisodeItem> {
        val selected = _organizerInternal.value.selectedTrackIds
        if (selected.isEmpty()) return emptyList()
        return allLocalTracksFlow.value.filter { it.id in selected }
    }

    private fun moveTracksToFolderInternal(
        tracks: List<EpisodeItem>,
        targetTreeUri: Uri,
        targetDisplayName: String,
        targetFeedUrlOverride: String? = null,
    ) {
        if (tracks.isEmpty()) {
            _organizerInternal.update {
                it.copy(errorMessage = "Selecione ao menos 1 áudio para mover.")
            }
            return
        }
        viewModelScope.launch {
            _organizerInternal.update { it.copy(isMovingFiles = true, errorMessage = null, statusMessage = null) }
            try {
                val res = repository.moveTracksToSystemFolder(
                    tracks = tracks,
                    targetTreeUri = targetTreeUri,
                    targetDisplayName = targetDisplayName,
                    targetFeedUrlOverride = targetFeedUrlOverride,
                )
                val msg = buildString {
                    append("${res.movedTracks.size} arquivo(s) movido(s) para \"$targetDisplayName\".")
                    if (res.skippedAlreadyThereCount > 0) {
                        append(" ${res.skippedAlreadyThereCount} já estavam na pasta.")
                    }
                    if (res.skippedProtectedCount > 0) {
                        append(" ${res.skippedProtectedCount} download(s) de app de podcast mantido(s) no lugar.")
                    }
                    if (res.failedCount > 0) {
                        append(" ${res.failedCount} não puderam ser movidos.")
                    }
                }
                _organizerInternal.update {
                    it.copy(
                        isMovingFiles = false,
                        selectedTrackIds = emptySet(),
                        pendingDeleteIntentSender = res.pendingDeleteIntentSender,
                        statusMessage = msg,
                    )
                }
            } catch (e: Exception) {
                _organizerInternal.update {
                    it.copy(
                        isMovingFiles = false,
                        errorMessage = e.message ?: "Não foi possível mover os arquivos selecionados.",
                    )
                }
            }
        }
    }

    fun consumePendingDeleteIntentSender() {
        _organizerInternal.update { it.copy(pendingDeleteIntentSender = null) }
    }

    fun onMediaStoreDeleteResult(deleted: Boolean) {
        _organizerInternal.update {
            it.copy(
                pendingDeleteIntentSender = null,
                statusMessage = if (deleted) {
                    "Arquivos movidos e originais removidos da pasta anterior."
                } else {
                    "Arquivos copiados para a pasta de destino; originais mantidos."
                },
            )
        }
    }

    fun clearOrganizerMessages() {
        _organizerInternal.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    // Favorites
    fun toggleEpisodeFavorite(episode: EpisodeItem) {
        viewModelScope.launch {
            repository.toggleEpisodeFavorite(episode)
        }
    }

    fun togglePodcastFavorite(show: PodcastShow) {
        viewModelScope.launch {
            repository.togglePodcastFavorite(show)
        }
    }

    fun toggleFolderFavorite(folder: LocalFolderBook) {
        viewModelScope.launch {
            repository.toggleFolderFavorite(folder)
        }
    }

    // Playlists
    fun openPlaylist(playlist: PlaylistItem) {
        _selectedShow.value = null
        _selectedFolderUri.value = null
        _organizerInternal.update { it.copy(isOpen = false) }
        _selectedPlaylistId.value = playlist.id
    }

    fun closePlaylist() {
        _selectedPlaylistId.value = null
    }

    fun openAddToPlaylistDialog(episode: EpisodeItem) {
        _playlistPickerEpisode.value = episode
    }

    fun dismissAddToPlaylistDialog() {
        _playlistPickerEpisode.value = null
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        initialEpisode: EpisodeItem? = null,
    ) {
        viewModelScope.launch {
            repository.createPlaylist(name, description, initialEpisode)
            if (initialEpisode != null) {
                _playlistPickerEpisode.value = null
            }
        }
    }

    fun renamePlaylist(playlistId: String, name: String, description: String = "") {
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, name, description)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            if (_selectedPlaylistId.value == playlistId) {
                _selectedPlaylistId.value = null
            }
        }
    }

    fun addEpisodeToPlaylist(playlistId: String, episode: EpisodeItem) {
        viewModelScope.launch {
            repository.addEpisodeToPlaylist(playlistId, episode)
            _playlistPickerEpisode.value = null
        }
    }

    fun removeEpisodeFromPlaylist(playlistId: String, episodeId: String) {
        viewModelScope.launch {
            repository.removeEpisodeFromPlaylist(playlistId, episodeId)
        }
    }

    fun playPlaylist(playlist: PlaylistItem) {
        viewModelScope.launch {
            val tracks = repository.getTracksForPlaylist(playlist.id)
            if (tracks.isEmpty()) return@launch
            playbackController.playEpisode(tracks.first())
            tracks.drop(1).forEach { track ->
                repository.addToQueue(track)
            }
        }
    }

    fun selectLocalFilter(filter: LocalAudioFilter) {
        _localFilter.value = filter
    }

    fun selectLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun selectFolderDetailFilter(filter: LocalAudioFilter) {
        _folderDetailFilter.value = filter
    }

    fun openBatchFolderImport() {
        _batchImportState.update {
            it.copy(isOpen = true, inspectionMessage = null)
        }
    }

    fun dismissBatchFolderImport() {
        _batchImportState.value = BatchFolderImportUiState()
    }

    fun addFolderToBatchQueue(treeUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Some virtual document providers do not require persistable grants
        }

        viewModelScope.launch {
            _batchImportState.update {
                it.copy(isOpen = true, isInspecting = true, inspectionMessage = null)
            }
            try {
                val inspection = repository.inspectLocalFolder(treeUri)
                val newCandidates = if (inspection.subfolders.isNotEmpty()) {
                    inspection.subfolders.map { sub ->
                        PendingFolderCandidate(
                            uri = sub.folderUri,
                            displayName = sub.displayName,
                            estimatedAudioCount = sub.estimatedAudioCount,
                            isSelected = true,
                            parentLabel = inspection.rootName,
                        )
                    }
                } else if (inspection.rootTotalAudioCount > 0) {
                    listOf(
                        PendingFolderCandidate(
                            uri = inspection.rootUri,
                            displayName = inspection.rootName,
                            estimatedAudioCount = inspection.rootTotalAudioCount,
                            isSelected = true,
                        )
                    )
                } else {
                    emptyList()
                }

                _batchImportState.update { current ->
                    if (newCandidates.isEmpty()) {
                        current.copy(
                            isInspecting = false,
                            inspectionMessage = "Nenhum arquivo de áudio encontrado em \"${inspection.rootName}\".",
                        )
                    } else {
                        val existingKeys = current.candidates.map { it.uri.toString() }.toSet()
                        val merged = current.candidates + newCandidates.filter {
                            it.uri.toString() !in existingKeys
                        }
                        val note = if (inspection.subfolders.size > 1) {
                            "${inspection.subfolders.size} subpastas detectadas em \"${inspection.rootName}\"."
                        } else {
                            null
                        }
                        current.copy(
                            isInspecting = false,
                            candidates = merged,
                            inspectionMessage = note,
                        )
                    }
                }
            } catch (e: Exception) {
                _batchImportState.update {
                    it.copy(
                        isInspecting = false,
                        inspectionMessage = e.message ?: "Não foi possível ler a pasta selecionada.",
                    )
                }
            }
        }
    }

    fun toggleBatchCandidate(uriString: String) {
        _batchImportState.update { state ->
            state.copy(
                candidates = state.candidates.map { candidate ->
                    if (candidate.uri.toString() == uriString) {
                        candidate.copy(isSelected = !candidate.isSelected)
                    } else {
                        candidate
                    }
                }
            )
        }
    }

    fun setAllBatchCandidatesSelected(selected: Boolean) {
        _batchImportState.update { state ->
            state.copy(
                candidates = state.candidates.map { it.copy(isSelected = selected) }
            )
        }
    }

    fun removeBatchCandidate(uriString: String) {
        _batchImportState.update { state ->
            state.copy(
                candidates = state.candidates.filterNot { it.uri.toString() == uriString }
            )
        }
    }

    fun confirmBatchFolderImport() {
        val selectedUris = _batchImportState.value.candidates
            .filter { it.isSelected }
            .map { it.uri }
        if (selectedUris.isEmpty()) return

        _batchImportState.value = BatchFolderImportUiState()

        viewModelScope.launch {
            _isScanningFolder.value = true
            _folderScanError.value = null
            _importStatusMessage.value = null
            try {
                val result = repository.scanAndSaveLocalFoldersBatch(selectedUris) { progress ->
                    _batchProgress.value = progress
                }
                if (result.errors.isNotEmpty()) {
                    _folderScanError.value = result.errors.take(2).joinToString(" • ")
                }
                if (result.succeeded > 0) {
                    _importStatusMessage.value = if (result.succeeded == 1) {
                        "1 pasta importada para a biblioteca."
                    } else {
                        "${result.succeeded} pastas importadas simultaneamente para a biblioteca."
                    }
                }
            } catch (e: Exception) {
                _folderScanError.value = e.message ?: "Não foi possível importar as pastas selecionadas."
            } finally {
                _isScanningFolder.value = false
                _batchProgress.value = null
            }
        }
    }

    fun clearImportStatusMessage() {
        _importStatusMessage.value = null
    }

    fun setAutoMonitorFoldersEnabled(enabled: Boolean) {
        behaviorPrefs.setAutoMonitorFoldersEnabled(enabled)
        _autoMonitorEnabled.value = enabled
        if (enabled) {
            launchLocalFoldersSync(showNoChangeNotice = false, bypassCooldown = true)
        }
    }

    fun setAutoCoverDownloadEnabled(enabled: Boolean) {
        behaviorPrefs.setAutoCoverDownloadEnabled(enabled)
        _autoCoverDownloadEnabled.value = enabled
        if (enabled) {
            launchMissingCoversDownload(showNoChangeNotice = false, bypassCooldown = true)
        }
    }

    fun downloadMissingCoversNow() {
        launchMissingCoversDownload(showNoChangeNotice = true, bypassCooldown = true)
    }

    fun clearCoverStatusMessage() {
        _coverStatusMessage.value = null
    }

    fun onAppForegrounded() {
        playbackController.refreshBatteryOptimizationStatus()
        playbackController.onAppForegrounded()
        scheduleDeferredAutomaticWork()
    }

    fun rescanAllLocalFoldersNow() {
        launchLocalFoldersSync(showNoChangeNotice = true, bypassCooldown = true)
    }

    private fun launchMissingCoversDownload(
        showNoChangeNotice: Boolean,
        bypassCooldown: Boolean,
        automatic: Boolean = false,
    ) {
        if (_isDownloadingCovers.value || coverDownloadJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!bypassCooldown && now - lastAutoCoverAtMs < AUTO_SYNC_COOLDOWN_MS) return

        coverDownloadWasAutomatic = automatic
        coverDownloadJob = viewModelScope.launch {
            _isDownloadingCovers.value = true
            _coverDownloadProgress.value = null
            _coverStatusMessage.value = null
            try {
                val result = repository.downloadMissingCovers { progress ->
                    _coverDownloadProgress.value = progress
                }
                lastAutoCoverAtMs = System.currentTimeMillis()
                if (result.downloadedCount > 0) {
                    val msg = if (result.downloadedCount == 1) {
                        "1 capa baixada automaticamente."
                    } else {
                        "${result.downloadedCount} capas baixadas automaticamente."
                    }
                    _coverStatusMessage.value = msg
                } else if (showNoChangeNotice) {
                    val msg = if (result.totalChecked == 0) {
                        "Todas as capas já estão preenchidas."
                    } else {
                        if (result.totalChecked == 1) {
                            "Nenhuma nova capa encontrada para o 1 item faltante."
                        } else {
                            "Nenhuma nova capa encontrada para os ${result.totalChecked} itens faltantes."
                        }
                    }
                    _coverStatusMessage.value = msg
                }
            } catch (_: Exception) {
                if (showNoChangeNotice) {
                    _coverStatusMessage.value = "Não foi possível baixar capas agora. Verifique a internet."
                }
            } finally {
                _isDownloadingCovers.value = false
                _coverDownloadProgress.value = null
                coverDownloadWasAutomatic = false
            }
        }
    }

    fun openCoverPickerForFolder(folder: LocalFolderBook) {
        val kind = if (folder.audiobookTrackCount > 0) {
            CoverMediaKind.AUDIOBOOK
        } else {
            CoverMediaKind.MUSIC
        }
        val cleanAuthor = folder.author
            .takeIf { !it.startsWith("Pasta local", ignoreCase = true) }
            .orEmpty()
        val initialQuery = listOf(folder.title, cleanAuthor)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        _coverPickerState.value = CoverPickerUiState(
            target = CoverPickerTarget.Folder(folder.treeUri, folder.title, folder.author),
            query = initialQuery,
            mediaKind = kind,
            isSearching = true,
        )
        executeCoverCandidateSearch(initialQuery, kind)
    }

    fun openCoverPickerForPodcast(show: PodcastShow) {
        val initialQuery = listOf(show.title, show.author)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        _coverPickerState.value = CoverPickerUiState(
            target = CoverPickerTarget.Podcast(show.feedUrl, show.title, show.author),
            query = initialQuery,
            mediaKind = CoverMediaKind.PODCAST,
            isSearching = true,
        )
        executeCoverCandidateSearch(initialQuery, CoverMediaKind.PODCAST)
    }

    fun updateCoverSearchQuery(query: String) {
        _coverPickerState.update { it.copy(query = query, errorMessage = null) }
        coverSearchJob?.cancel()
        if (query.isBlank()) {
            _coverPickerState.update { it.copy(candidates = emptyList(), isSearching = false) }
            return
        }
        val kind = _coverPickerState.value.mediaKind
        coverSearchJob = viewModelScope.launch {
            delay(450L)
            executeCoverCandidateSearch(query, kind)
        }
    }

    fun selectCoverMediaKind(kind: CoverMediaKind) {
        val query = _coverPickerState.value.query
        _coverPickerState.update { it.copy(mediaKind = kind, errorMessage = null) }
        if (query.isNotBlank()) {
            executeCoverCandidateSearch(query, kind)
        }
    }

    fun submitCoverSearch() {
        val state = _coverPickerState.value
        if (state.query.isBlank()) return
        executeCoverCandidateSearch(state.query, state.mediaKind)
    }

    private fun executeCoverCandidateSearch(query: String, mediaKind: CoverMediaKind) {
        coverSearchJob?.cancel()
        coverSearchJob = viewModelScope.launch {
            _coverPickerState.update { it.copy(isSearching = true, errorMessage = null) }
            try {
                val results = repository.searchCoverCandidates(query, mediaKind)
                _coverPickerState.update {
                    it.copy(
                        candidates = results,
                        isSearching = false,
                        errorMessage = if (results.isEmpty()) {
                            "Nenhuma capa encontrada para \"$query\"."
                        } else {
                            null
                        },
                    )
                }
            } catch (_: Exception) {
                _coverPickerState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = "Erro ao buscar capas. Verifique sua conexão.",
                    )
                }
            }
        }
    }

    fun applyCoverCandidate(candidate: CoverArtCandidate) {
        val target = _coverPickerState.value.target ?: return
        viewModelScope.launch {
            _coverPickerState.update { it.copy(isApplying = true, errorMessage = null) }
            val success = when (target) {
                is CoverPickerTarget.Folder -> repository.applyCoverToFolder(target.treeUri, candidate.imageUrl)
                is CoverPickerTarget.Podcast -> {
                    val savedUri = repository.applyCoverToPodcast(target.feedUrl, candidate.imageUrl)
                    if (savedUri != null) {
                        val updated = _selectedShow.value
                        if (updated != null && updated.feedUrl == target.feedUrl) {
                            _selectedShow.value = updated.copy(artworkUrl = savedUri)
                        }
                        true
                    } else {
                        false
                    }
                }
            }
            if (success) {
                _coverPickerState.value = CoverPickerUiState()
                _coverStatusMessage.value = "Capa aplicada (${candidate.source.displayLabel})."
            } else {
                _coverPickerState.update {
                    it.copy(
                        isApplying = false,
                        errorMessage = "Não foi possível baixar esta imagem. Tente outra opção.",
                    )
                }
            }
        }
    }

    fun applyPickedCoverFromDevice(pickedUri: Uri) {
        val target = _coverPickerState.value.target ?: return
        viewModelScope.launch {
            _coverPickerState.update { it.copy(isApplying = true, errorMessage = null) }
            val success = when (target) {
                is CoverPickerTarget.Folder -> repository.applyCustomCoverToFolder(target.treeUri, pickedUri)
                is CoverPickerTarget.Podcast -> {
                    val savedUri = repository.applyCustomCoverToPodcast(target.feedUrl, pickedUri)
                    if (savedUri != null) {
                        val updated = _selectedShow.value
                        if (updated != null && updated.feedUrl == target.feedUrl) {
                            _selectedShow.value = updated.copy(artworkUrl = savedUri)
                        }
                        true
                    } else {
                        false
                    }
                }
            }
            if (success) {
                _coverPickerState.value = CoverPickerUiState()
                _coverStatusMessage.value = "Capa personalizada aplicada."
            } else {
                _coverPickerState.update {
                    it.copy(
                        isApplying = false,
                        errorMessage = "Não foi possível ler a imagem selecionada.",
                    )
                }
            }
        }
    }

    fun dismissCoverPicker() {
        coverSearchJob?.cancel()
        _coverPickerState.value = CoverPickerUiState()
    }

    fun refreshBatteryOptimizationStatus() {
        playbackController.refreshBatteryOptimizationStatus()
    }

    fun openBatteryOptimizationSettings() {
        BackgroundProtectionHelper.openBatteryOptimizationSettings(getApplication())
    }

    private fun launchLocalFoldersSync(
        showNoChangeNotice: Boolean,
        bypassCooldown: Boolean,
        automatic: Boolean = false,
    ) {
        if (_isScanningFolder.value || autoSyncJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!bypassCooldown && now - lastAutoSyncAtMs < AUTO_SYNC_COOLDOWN_MS) return

        autoSyncWasAutomatic = automatic
        autoSyncJob = viewModelScope.launch {
            _isAutoSyncing.value = true
            try {
                val hasAudioPerm = DeviceMediaOrganizer.hasAudioScanPermission(getApplication())
                val folderResult = repository.syncAllLocalFoldersIncremental()
                val deviceSummary = if (hasAudioPerm) {
                    repository.scanAllDeviceAudio()
                } else {
                    null
                }
                lastAutoSyncAtMs = System.currentTimeMillis()
                if (folderResult.totalNewFiles > 0) {
                    val folderNote = if (folderResult.foldersWithNewFiles == 1 && folderResult.updatedFolderTitles.size == 1) {
                        "\"${folderResult.updatedFolderTitles.first()}\""
                    } else {
                        "${folderResult.foldersWithNewFiles} pastas"
                    }
                    _importStatusMessage.value =
                        "Atualizado: ${folderResult.totalNewFiles} novo(s) arquivo(s) em $folderNote."
                } else if (showNoChangeNotice && deviceSummary != null) {
                    _importStatusMessage.value =
                        "Atualizado: ${deviceSummary.musicCount} música(s), ${deviceSummary.audiobookCount} audiolivro(s) e ${deviceSummary.podcastCount} podcast(s)."
                } else if (folderResult.totalRemovedFiles > 0 && showNoChangeNotice) {
                    _importStatusMessage.value =
                        "Pastas atualizadas: ${folderResult.totalRemovedFiles} arquivo(s) removido(s)."
                } else if (showNoChangeNotice && folderResult.foldersScanned > 0) {
                    _importStatusMessage.value =
                        "Todas as ${folderResult.foldersScanned} pastas já estão atualizadas."
                } else if (showNoChangeNotice && !hasAudioPerm) {
                    _importStatusMessage.value =
                        "Permita acesso aos áudios para escanear a pasta Music automaticamente."
                }
            } catch (_: Exception) {
                if (showNoChangeNotice) {
                    _folderScanError.value = "Não foi possível atualizar os áudios locais agora."
                }
            } finally {
                _isAutoSyncing.value = false
                autoSyncWasAutomatic = false
            }
        }
    }

    fun importLocalFolder(treeUri: Uri) {
        addFolderToBatchQueue(treeUri)
    }

    fun openLocalFolder(folder: LocalFolderBook) {
        _folderScanError.value = null
        _selectedPlaylistId.value = null
        _organizerInternal.update { it.copy(isOpen = false) }
        _folderDetailFilter.value = if (folder.audiobookTrackCount > 0) {
            LocalAudioFilter.AUDIOBOOKS
        } else {
            LocalAudioFilter.MUSIC_SHORT
        }
        _selectedFolderUri.value = folder.treeUri
    }

    fun closeLocalFolder() {
        _selectedFolderUri.value = null
        _folderScanError.value = null
    }

    fun rescanLocalFolder(folder: LocalFolderBook) {
        viewModelScope.launch {
            _isScanningFolder.value = true
            _folderScanError.value = null
            try {
                repository.scanAndSaveLocalFolder(Uri.parse(folder.treeUri))
            } catch (e: Exception) {
                _folderScanError.value = e.message ?: "Não foi possível atualizar esta pasta."
            } finally {
                _isScanningFolder.value = false
            }
        }
    }

    fun removeLocalFolder(folder: LocalFolderBook) {
        viewModelScope.launch {
            repository.removeLocalFolder(folder.treeUri)
            if (_selectedFolderUri.value == folder.treeUri) {
                _selectedFolderUri.value = null
            }
        }
    }

    fun resumeLocalFolder(folder: LocalFolderBook) {
        viewModelScope.launch {
            val track = repository.getResumeTrackForFolder(folder) ?: return@launch
            playOrToggleEpisode(track)
        }
    }

    fun resumeMostRecentLocalTrack() {
        val recent = audiobooksState.value.mostRecentTrack ?: return
        playOrToggleEpisode(recent)
    }

    fun clearFolderScanError() {
        _folderScanError.value = null
    }

    fun selectGenre(genre: String) {
        _discoverState.update { it.copy(selectedGenre = genre) }
    }

    fun selectDiscoverMode(mode: DiscoverContentMode) {
        _radioState.update { it.copy(mode = mode) }
        if (mode == DiscoverContentMode.RADIO) {
            ensureRadioLoaded()
            val query = _discoverState.value.searchQuery
            if (query.isNotBlank()) {
                launchRadioSearch(query)
            }
        }
    }

    fun selectRadioScope(scope: RadioScope) {
        _radioState.update { it.copy(scope = scope, errorMessage = null) }
        when (scope) {
            RadioScope.BRAZIL -> if (!_radioState.value.hasLoadedBrazil) loadRadioScope(RadioScope.BRAZIL)
            RadioScope.WORLD -> if (!_radioState.value.hasLoadedWorld) loadRadioScope(RadioScope.WORLD)
            RadioScope.CLASSICAL -> if (!_radioState.value.hasLoadedClassical) loadRadioScope(RadioScope.CLASSICAL)
            RadioScope.PIANO -> if (!_radioState.value.hasLoadedPiano) loadRadioScope(RadioScope.PIANO)
            RadioScope.FAVORITES -> Unit
        }
    }

    fun ensureRadioLoaded() {
        val st = _radioState.value
        if (!st.hasLoadedBrazil) {
            loadRadioScope(RadioScope.BRAZIL)
        }
        if (!st.hasLoadedWorld && st.worldStations.isEmpty()) {
            viewModelScope.launch {
                try {
                    val world = radioClient.getWorldTopStations()
                    _radioState.update {
                        it.copy(worldStations = world, hasLoadedWorld = true)
                    }
                } catch (_: Exception) {
                    // Silent background preload; user can retry on World tab
                }
            }
        }
        if (!st.hasLoadedClassical && st.classicalStations.isEmpty()) {
            viewModelScope.launch {
                try {
                    val classical = radioClient.getClassicalStations()
                    _radioState.update {
                        it.copy(classicalStations = classical, hasLoadedClassical = true)
                    }
                } catch (_: Exception) {
                    // Silent background preload; user can retry on Classical tab
                }
            }
        }
        if (!st.hasLoadedPiano && st.pianoStations.isEmpty()) {
            viewModelScope.launch {
                try {
                    val piano = radioClient.getPianoStations()
                    _radioState.update {
                        it.copy(pianoStations = piano, hasLoadedPiano = true)
                    }
                } catch (_: Exception) {
                    // Silent background preload; user can retry on Piano tab
                }
            }
        }
    }

    fun retryRadioLoad() {
        val query = _discoverState.value.searchQuery
        if (_radioState.value.mode == DiscoverContentMode.RADIO && query.isNotBlank()) {
            launchRadioSearch(query)
        } else {
            loadRadioScope(_radioState.value.scope)
        }
    }

    private fun loadRadioScope(scope: RadioScope) {
        if (scope == RadioScope.FAVORITES) return
        radioLoadJob?.cancel()
        radioLoadJob = viewModelScope.launch {
            _radioState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                when (scope) {
                    RadioScope.BRAZIL -> {
                        val stations = radioClient.getBrazilTopStations()
                        _radioState.update {
                            it.copy(
                                brazilStations = stations,
                                hasLoadedBrazil = true,
                                isLoading = false,
                                errorMessage = if (stations.isEmpty()) "Nenhuma rádio brasileira retornada agora." else null,
                            )
                        }
                    }
                    RadioScope.WORLD -> {
                        val stations = radioClient.getWorldTopStations()
                        _radioState.update {
                            it.copy(
                                worldStations = stations,
                                hasLoadedWorld = true,
                                isLoading = false,
                                errorMessage = if (stations.isEmpty()) "Nenhuma rádio mundial retornada agora." else null,
                            )
                        }
                    }
                    RadioScope.CLASSICAL -> {
                        val stations = radioClient.getClassicalStations()
                        _radioState.update {
                            it.copy(
                                classicalStations = stations,
                                hasLoadedClassical = true,
                                isLoading = false,
                                errorMessage = if (stations.isEmpty()) "Nenhuma rádio clássica retornada agora." else null,
                            )
                        }
                    }
                    RadioScope.PIANO -> {
                        val stations = radioClient.getPianoStations()
                        _radioState.update {
                            it.copy(
                                pianoStations = stations,
                                hasLoadedPiano = true,
                                isLoading = false,
                                errorMessage = if (stations.isEmpty()) "Nenhuma rádio de piano retornada agora." else null,
                            )
                        }
                    }
                    RadioScope.FAVORITES -> Unit
                }
            } catch (_: Exception) {
                _radioState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível carregar as rádios agora. Verifique a internet.",
                    )
                }
            }
        }
    }

    private fun launchRadioSearch(query: String) {
        val clean = query.trim()
        radioSearchJob?.cancel()
        if (clean.isBlank()) {
            _radioState.update { it.copy(searchResults = emptyList(), isSearching = false, errorMessage = null) }
            return
        }
        radioSearchJob = viewModelScope.launch {
            _radioState.update { it.copy(isSearching = true, errorMessage = null) }
            try {
                val results = radioClient.searchStations(clean)
                _radioState.update {
                    it.copy(
                        searchResults = results,
                        isSearching = false,
                        errorMessage = if (results.isEmpty()) "Nenhuma rádio encontrada para \"$clean\"." else null,
                    )
                }
            } catch (_: Exception) {
                _radioState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = "Não foi possível buscar rádios agora. Verifique a internet.",
                    )
                }
            }
        }
    }

    fun playOrToggleRadioStation(station: RadioStation) {
        val current = playbackController.playbackState.value.currentEpisode
        if (current?.id == station.episodeId) {
            playbackController.togglePlayPause()
        } else {
            playbackController.playEpisode(station.toEpisodeItem())
        }
    }

    fun toggleRadioFavorite(station: RadioStation) {
        _radioState.update { state ->
            val exists = state.favorites.any { it.stationUuid == station.stationUuid }
            val updated = if (exists) {
                state.favorites.filterNot { it.stationUuid == station.stationUuid }
            } else {
                listOf(station) + state.favorites
            }
            radioFavoritesPrefs.save(updated)
            state.copy(favorites = updated)
        }
    }

    fun onSearchQueryChange(query: String) {
        _discoverState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        radioSearchJob?.cancel()
        if (query.isBlank()) {
            _discoverState.update {
                it.copy(searchResults = emptyList(), isSearching = false, searchError = null)
            }
            _radioState.update {
                it.copy(searchResults = emptyList(), isSearching = false, errorMessage = null)
            }
            return
        }
        if (_radioState.value.mode == DiscoverContentMode.RADIO) {
            radioSearchJob = viewModelScope.launch {
                delay(450L)
                launchRadioSearch(query)
            }
        } else {
            searchJob = viewModelScope.launch {
                delay(450L)
                executeSearch(query)
            }
        }
    }

    fun submitSearch() {
        val query = _discoverState.value.searchQuery
        if (query.isBlank()) return
        searchJob?.cancel()
        radioSearchJob?.cancel()
        if (_radioState.value.mode == DiscoverContentMode.RADIO) {
            launchRadioSearch(query)
        } else {
            searchJob = viewModelScope.launch {
                executeSearch(query)
            }
        }
    }

    private suspend fun executeSearch(query: String) {
        _discoverState.update { it.copy(isSearching = true, searchError = null) }
        try {
            val results = repository.searchPodcasts(query)
            _discoverState.update {
                it.copy(
                    searchResults = results,
                    isSearching = false,
                    searchError = if (results.isEmpty()) "Nenhum podcast encontrado para \"$query\"." else null,
                )
            }
        } catch (_: Exception) {
            _discoverState.update {
                it.copy(
                    isSearching = false,
                    searchError = "Não foi possível buscar agora. Verifique sua internet.",
                )
            }
        }
    }

    fun openShow(show: PodcastShow) {
        _selectedFolderUri.value = null
        _selectedPlaylistId.value = null
        _organizerInternal.update { it.copy(isOpen = false) }
        _selectedShow.value = show
        _detailError.value = null
        refreshSelectedShow()
    }

    fun refreshSelectedShow() {
        val show = _selectedShow.value ?: return
        viewModelScope.launch {
            _isDetailLoading.value = true
            _detailError.value = null
            try {
                val refreshed = repository.refreshFeed(show)
                _selectedShow.value = refreshed
            } catch (_: Exception) {
                if (selectedShowEpisodes.value.isEmpty()) {
                    _detailError.value = "Não foi possível carregar os episódios deste feed RSS."
                }
            } finally {
                _isDetailLoading.value = false
            }
        }
    }

    fun closeDetail() {
        _selectedShow.value = null
        _detailError.value = null
    }

    fun toggleSubscription(show: PodcastShow) {
        viewModelScope.launch {
            repository.toggleSubscription(show)
        }
    }

    fun openAddRssDialog() {
        _discoverState.update { it.copy(showAddRssDialog = true, rssDialogError = null) }
    }

    fun dismissAddRssDialog() {
        _discoverState.update {
            it.copy(showAddRssDialog = false, isAddingRss = false, rssDialogError = null)
        }
    }

    fun addRssFeed(url: String) {
        viewModelScope.launch {
            _discoverState.update { it.copy(isAddingRss = true, rssDialogError = null) }
            try {
                val addedShow = repository.subscribeByRssUrl(url)
                _discoverState.update {
                    it.copy(showAddRssDialog = false, isAddingRss = false, rssDialogError = null)
                }
                _selectedShow.value = addedShow
            } catch (_: Exception) {
                _discoverState.update {
                    it.copy(
                        isAddingRss = false,
                        rssDialogError = "Feed RSS inválido ou inacessível. Confira o endereço.",
                    )
                }
            }
        }
    }

    fun playFeaturedHighlight() {
        val highlight = discoverState.value.featuredShows.firstOrNull() ?: return
        _selectedShow.value = highlight
        viewModelScope.launch {
            _isDetailLoading.value = true
            _detailError.value = null
            try {
                val refreshed = repository.refreshFeed(highlight)
                _selectedShow.value = refreshed
                val latest = selectedShowEpisodes.value.firstOrNull()
                if (latest != null) {
                    playbackController.playEpisode(latest)
                }
            } catch (_: Exception) {
                _detailError.value = "Não foi possível carregar o destaque agora."
            } finally {
                _isDetailLoading.value = false
            }
        }
    }

    fun playOrToggleEpisode(episode: EpisodeItem) {
        val current = playbackState.value.currentEpisode
        if (current?.id == episode.id) {
            playbackController.togglePlayPause()
        } else {
            playbackController.playEpisode(episode)
        }
    }

    fun addToQueue(episode: EpisodeItem) {
        viewModelScope.launch {
            repository.addToQueue(episode)
        }
    }

    fun removeFromQueue(episodeId: String) {
        viewModelScope.launch {
            repository.removeFromQueue(episodeId)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        themeStore.setThemeMode(mode)
        _themeMode.value = mode
    }

    fun loadLyrics(
        episode: EpisodeItem,
        forceRefresh: Boolean = false,
        overrideTitle: String? = null,
        overrideArtist: String? = null,
    ) {
        val (parsedTitle, parsedArtist) = LyricsManager.parseTitleArtist(episode)
        _lyricsState.value = LyricsUiState(
            episodeId = episode.id,
            isLoading = true,
            searchTitle = overrideTitle ?: parsedTitle,
            searchArtist = overrideArtist ?: parsedArtist,
        )
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            when (val outcome = lyricsManager.fetchForEpisode(
                episode, forceRefresh, overrideTitle, overrideArtist,
            )) {
                is LyricsOutcome.Found -> _lyricsState.update {
                    if (it.episodeId != episode.id) it else it.copy(
                        isLoading = false, lyrics = outcome.lyrics,
                        notFound = false, errorMessage = null,
                    )
                }
                LyricsOutcome.NotFound -> _lyricsState.update {
                    if (it.episodeId != episode.id) it else it.copy(
                        isLoading = false, lyrics = null,
                        notFound = true, errorMessage = null,
                    )
                }
                is LyricsOutcome.Failed -> _lyricsState.update {
                    if (it.episodeId != episode.id) it else it.copy(
                        isLoading = false, lyrics = null,
                        notFound = false, errorMessage = outcome.message,
                    )
                }
            }
        }
    }

    fun retryLyrics(episode: EpisodeItem, title: String, artist: String) {
        loadLyrics(episode, forceRefresh = true, overrideTitle = title, overrideArtist = artist)
    }

    fun openNowPlaying() {
        _isNowPlayingOpen.value = true
    }

    fun closeNowPlaying() {
        _isNowPlayingOpen.value = false
        _isLyricsOpen.value = false
    }

    fun openLyrics() {
        _isLyricsOpen.value = true
        // Se ainda nao buscou (ex.: podcast longo ou cache vazio), busca agora.
        val episode = playbackController.playbackState.value.currentEpisode ?: return
        val state = _lyricsState.value
        if (state.episodeId != episode.id || (!state.isLoading && state.lyrics == null &&
                !state.notFound && state.errorMessage == null)
        ) {
            loadLyrics(episode)
        }
    }

    fun closeLyrics() {
        _isLyricsOpen.value = false
    }

    fun flushPlaybackProgress() {
        playbackController.flushProgressSnapshot()
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }

    companion object {
        private const val AUTO_SYNC_COOLDOWN_MS = 300_000L // 5 min: rescan automatico a cada 20s travava o app
        private const val AUTO_TASK_IDLE_DELAY_MS = 2_000L
    }
}
