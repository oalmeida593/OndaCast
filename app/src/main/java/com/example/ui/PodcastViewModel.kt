package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BatchFolderScanProgress
import com.example.data.PodcastRepository
import com.example.data.local.PodcastDatabase
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PodcastShow
import com.example.player.AppBehaviorPreferences
import com.example.player.BackgroundProtectionHelper
import com.example.player.PlaybackController
import com.example.player.PlaybackUiState
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ThemePreferenceStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    MUSIC,
    PODCASTS,
    QUEUE,
}

data class PendingFolderCandidate(
    val uri: Uri,
    val displayName: String,
    val estimatedAudioCount: Int,
    val isSelected: Boolean = true,
    val parentLabel: String? = null,
)

data class BatchFolderImportUiState(
    val isOpen: Boolean = false,
    val isInspecting: Boolean = false,
    val candidates: List<PendingFolderCandidate> = emptyList(),
    val inspectionMessage: String? = null,
)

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

data class LocalFolderDetailUiState(
    val folder: LocalFolderBook? = null,
    val tracks: List<EpisodeItem> = emptyList(),
    val filter: LocalAudioFilter = LocalAudioFilter.AUDIOBOOKS,
    val isScanning: Boolean = false,
    val errorMessage: String? = null,
)

class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val database = PodcastDatabase.getInstance(application)
    private val repository = PodcastRepository(application, database.podcastDao())
    private val themeStore = ThemePreferenceStore(application)
    private val behaviorPrefs = AppBehaviorPreferences(application)
    val playbackController = PlaybackController(application, repository)

    private val _themeMode = MutableStateFlow(themeStore.getThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _selectedTab = MutableStateFlow(PodcastTab.HOME)
    val selectedTab: StateFlow<PodcastTab> = _selectedTab.asStateFlow()

    private val _isNowPlayingOpen = MutableStateFlow(false)
    val isNowPlayingOpen: StateFlow<Boolean> = _isNowPlayingOpen.asStateFlow()

    private val _discoverState = MutableStateFlow(
        DiscoverUiState(featuredShows = repository.featuredShows)
    )

    private val _selectedShow = MutableStateFlow<PodcastShow?>(null)
    private val _isDetailLoading = MutableStateFlow(false)
    private val _detailError = MutableStateFlow<String?>(null)

    private val _selectedFolderUri = MutableStateFlow<String?>(null)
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
    private val _batchImportState = MutableStateFlow(BatchFolderImportUiState())
    val batchImportState: StateFlow<BatchFolderImportUiState> = _batchImportState.asStateFlow()

    private var searchJob: Job? = null
    private var autoSyncJob: Job? = null
    private var lastAutoSyncAtMs: Long = 0L

    val subscribedShows: StateFlow<List<PodcastShow>> =
        repository.observeSubscribedShows()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val discoverState: StateFlow<DiscoverUiState> = combine(
        _discoverState,
        subscribedShows,
    ) { state, subscribed ->
        val subscribedUrls = subscribed.map { it.feedUrl }.toSet()
        state.copy(
            featuredShows = state.featuredShows.map {
                it.copy(isSubscribed = it.feedUrl in subscribedUrls)
            },
            searchResults = state.searchResults.map {
                it.copy(isSubscribed = it.feedUrl in subscribedUrls)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _discoverState.value)

    private val localFoldersFlow: StateFlow<List<LocalFolderBook>> =
        repository.observeLocalFolders()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mostRecentLocalTrackFlow: StateFlow<EpisodeItem?> =
        repository.observeMostRecentLocalAudiobookTrack()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val localShortTracksFlow: StateFlow<List<EpisodeItem>> =
        repository.observeAllLocalShortTracks()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudiobooksUiState())

    @Suppress("OPT_IN_USAGE")
    private val selectedFolderTracks: StateFlow<List<EpisodeItem>> =
        _selectedFolderUri.flatMapLatest { uri ->
            if (uri == null) flowOf(emptyList()) else repository.observeEpisodes(uri)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalFolderDetailUiState())

    @Suppress("OPT_IN_USAGE")
    private val selectedShowEpisodes: StateFlow<List<EpisodeItem>> =
        _selectedShow.flatMapLatest { show ->
            if (show == null) flowOf(emptyList()) else repository.observeEpisodes(show.feedUrl)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val detailState: StateFlow<DetailUiState> = combine(
        _selectedShow,
        selectedShowEpisodes,
        _isDetailLoading,
        _detailError,
        subscribedShows,
    ) { show, episodes, loading, error, subscribed ->
        val syncedShow = show?.let { s ->
            val isSub = subscribed.any { it.feedUrl == s.feedUrl }
            s.copy(isSubscribed = isSub)
        }
        DetailUiState(
            show = syncedShow,
            episodes = episodes,
            isLoading = loading,
            errorMessage = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUiState())

    val inProgressEpisodes: StateFlow<List<EpisodeItem>> =
        repository.observeInProgressEpisodes()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queuedEpisodes: StateFlow<List<EpisodeItem>> =
        repository.observeQueuedEpisodes()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playbackController.playbackState

    init {
        playbackController.connect()
    }

    fun selectTab(tab: PodcastTab) {
        _selectedTab.value = tab
        _selectedShow.value = null
        _selectedFolderUri.value = null
    }

    fun openLibrarySection(filter: LibraryFilter) {
        _libraryFilter.value = filter
        _selectedTab.value = PodcastTab.LIBRARY
        _selectedShow.value = null
        _selectedFolderUri.value = null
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

    fun onAppForegrounded() {
        playbackController.refreshBatteryOptimizationStatus()
        if (!_autoMonitorEnabled.value) return
        launchLocalFoldersSync(showNoChangeNotice = false, bypassCooldown = false)
    }

    fun rescanAllLocalFoldersNow() {
        launchLocalFoldersSync(showNoChangeNotice = true, bypassCooldown = true)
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
    ) {
        if (_isScanningFolder.value || autoSyncJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!bypassCooldown && now - lastAutoSyncAtMs < AUTO_SYNC_COOLDOWN_MS) return

        autoSyncJob = viewModelScope.launch {
            _isAutoSyncing.value = true
            try {
                val result = repository.syncAllLocalFoldersIncremental()
                lastAutoSyncAtMs = System.currentTimeMillis()
                if (result.totalNewFiles > 0) {
                    val folderNote = if (result.foldersWithNewFiles == 1 && result.updatedFolderTitles.size == 1) {
                        "\"${result.updatedFolderTitles.first()}\""
                    } else {
                        "${result.foldersWithNewFiles} pastas"
                    }
                    _importStatusMessage.value =
                        "Monitoramento: ${result.totalNewFiles} novo(s) arquivo(s) detectado(s) em $folderNote."
                } else if (result.totalRemovedFiles > 0 && showNoChangeNotice) {
                    _importStatusMessage.value =
                        "Pastas atualizadas: ${result.totalRemovedFiles} arquivo(s) removido(s)."
                } else if (showNoChangeNotice && result.foldersScanned > 0) {
                    _importStatusMessage.value =
                        "Todas as ${result.foldersScanned} pastas já estão atualizadas."
                }
            } catch (_: Exception) {
                if (showNoChangeNotice) {
                    _folderScanError.value = "Não foi possível verificar as pastas locais agora."
                }
            } finally {
                _isAutoSyncing.value = false
            }
        }
    }

    fun importLocalFolder(treeUri: Uri) {
        addFolderToBatchQueue(treeUri)
    }

    fun openLocalFolder(folder: LocalFolderBook) {
        _folderScanError.value = null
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

    fun onSearchQueryChange(query: String) {
        _discoverState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _discoverState.update {
                it.copy(searchResults = emptyList(), isSearching = false, searchError = null)
            }
            return
        }
        searchJob = viewModelScope.launch {
            delay(450L)
            executeSearch(query)
        }
    }

    fun submitSearch() {
        val query = _discoverState.value.searchQuery
        if (query.isBlank()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(query)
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

    fun openNowPlaying() {
        _isNowPlayingOpen.value = true
    }

    fun closeNowPlaying() {
        _isNowPlayingOpen.value = false
    }

    fun flushPlaybackProgress() {
        playbackController.flushProgressSnapshot()
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }

    companion object {
        private const val AUTO_SYNC_COOLDOWN_MS = 20_000L
    }
}
