package com.example.ui

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.theme.AppIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.DeviceMediaOrganizer
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AmbientVolumeDialog
import com.example.ui.components.AudioEffectsDialog
import com.example.ui.components.BatchFolderImportDialog
import com.example.ui.components.CarMotionConfigDialog
import com.example.ui.components.CoverPickerDialog
import com.example.ui.components.LyricsSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.NowPlayingSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LocalFolderDetailScreen
import com.example.ui.screens.OrganizerScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PodcastDetailScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppThemeMode

private val speedOptions = listOf(0.8f, 1.0f, 1.2f, 1.5f, 2.0f)
private val sleepTimerOptions = listOf<Int?>(null, 15, 30, 60)

@Composable
fun OndaCastApp(
    viewModel: PodcastViewModel,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val audiobooksState by viewModel.audiobooksState.collectAsStateWithLifecycle()
    val batchImportState by viewModel.batchImportState.collectAsStateWithLifecycle()
    val libraryFilter by viewModel.libraryFilter.collectAsStateWithLifecycle()
    val localFolderDetailState by viewModel.localFolderDetailState.collectAsStateWithLifecycle()
    val discoverState by viewModel.discoverState.collectAsStateWithLifecycle()
    val subscribedShows by viewModel.subscribedShows.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val inProgressEpisodes by viewModel.inProgressEpisodes.collectAsStateWithLifecycle()
    val queuedEpisodes by viewModel.queuedEpisodes.collectAsStateWithLifecycle()
    val playbackOverview by viewModel.playbackController.playbackOverviewState.collectAsStateWithLifecycle()
    val isNowPlayingOpen by viewModel.isNowPlayingOpen.collectAsStateWithLifecycle()
    val isLyricsOpen by viewModel.isLyricsOpen.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val coverDownloadState by viewModel.coverDownloadState.collectAsStateWithLifecycle()
    val coverPickerState by viewModel.coverPickerState.collectAsStateWithLifecycle()
    val localAudiobookTracks by viewModel.localAudiobookTracks.collectAsStateWithLifecycle()
    val localPodcastTracks by viewModel.localPodcastTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistDetailState by viewModel.playlistDetailState.collectAsStateWithLifecycle()
    val playlistPickerEpisode by viewModel.playlistPickerEpisode.collectAsStateWithLifecycle()
    val favoriteEpisodes by viewModel.favoriteEpisodes.collectAsStateWithLifecycle()
    val favoritePodcasts by viewModel.favoritePodcasts.collectAsStateWithLifecycle()
    val favoriteFolders by viewModel.favoriteFolders.collectAsStateWithLifecycle()
    val organizerState by viewModel.organizerState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.addFolderToBatchQueue(treeUri)
        }
    }

    val mediaStoreDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onMediaStoreDeleteResult(result.resultCode == Activity.RESULT_OK)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val ambientController = viewModel.playbackController.ambientVolumeController
        ambientController.refreshPermission()
        if (granted) {
            ambientController.setEnabled(true)
        }
    }

    val requestMicPermission: () -> Unit = remember(micPermissionLauncher) {
        { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }

    val toggleAmbientVolume: (Boolean) -> Unit = remember(viewModel, requestMicPermission) {
        { enabled ->
            val ambientController = viewModel.playbackController.ambientVolumeController
            if (enabled && !ambientController.hasRecordAudioPermission()) {
                ambientController.setEnabled(true)
                requestMicPermission()
            } else {
                ambientController.setEnabled(enabled)
            }
        }
    }

    val context = LocalContext.current
    val audioScanPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.rescanAllLocalFoldersNow()
        }
    }

    val rescanAudioWithPermission: () -> Unit = remember(context, viewModel, audioScanPermissionLauncher) {
        {
            if (DeviceMediaOrganizer.hasAudioScanPermission(context)) {
                viewModel.rescanAllLocalFoldersNow()
            } else {
                audioScanPermissionLauncher.launch(DeviceMediaOrganizer.requiredAudioScanPermission())
            }
        }
    }

    val toggleAutoMonitorWithPermission: (Boolean) -> Unit = remember(context, viewModel, audioScanPermissionLauncher) {
        { enabled ->
            viewModel.setAutoMonitorFoldersEnabled(enabled)
            if (enabled && !DeviceMediaOrganizer.hasAudioScanPermission(context)) {
                audioScanPermissionLauncher.launch(DeviceMediaOrganizer.requiredAudioScanPermission())
            }
        }
    }

    LaunchedEffect(organizerState.pendingDeleteIntentSender) {
        val sender = organizerState.pendingDeleteIntentSender
        if (sender != null) {
            viewModel.consumePendingDeleteIntentSender()
            try {
                mediaStoreDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (_: Exception) {
                viewModel.onMediaStoreDeleteResult(false)
            }
        }
    }

    LaunchedEffect(playbackOverview.errorMessage) {
        val error = playbackOverview.errorMessage
        if (error != null) {
            snackbarHostState.showSnackbar(error)
            viewModel.playbackController.clearError()
        }
    }


    // Lambdas lembradas: recriar a cada recomposicao (ex.: tick de posicao
    // do player) impede o Compose de pular a tela e trava a rolagem.
    val playEpisodeWithPermission: (EpisodeItem) -> Unit = remember(viewModel, onRequestNotificationPermission) {
        { episode ->
            onRequestNotificationPermission()
            viewModel.playOrToggleEpisode(episode)
        }
    }

    val resumeFolderWithPermission: (LocalFolderBook) -> Unit = remember(viewModel, onRequestNotificationPermission) {
        { folder ->
            onRequestNotificationPermission()
            viewModel.resumeLocalFolder(folder)
        }
    }
    val resumeMostRecentWithPermission: () -> Unit = remember(viewModel, onRequestNotificationPermission) {
        {
            onRequestNotificationPermission()
            viewModel.resumeMostRecentLocalTrack()
        }
    }
    val playHighlightWithPermission: () -> Unit = remember(viewModel, onRequestNotificationPermission) {
        {
            onRequestNotificationPermission()
            viewModel.playFeaturedHighlight()
        }
    }
    val playPlaylistWithPermission: (PlaylistItem) -> Unit = remember(viewModel, onRequestNotificationPermission) {
        { pl ->
            onRequestNotificationPermission()
            viewModel.playPlaylist(pl)
        }
    }
    val openBatchImport: () -> Unit = remember(viewModel) { viewModel::openBatchFolderImport }

    val hasMiniPlayer = playbackOverview.currentEpisode != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(viewModel) {
                awaitPointerEventScope {
                    var wasPressed = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val isPressed = event.changes.any { it.pressed }
                        if (isPressed != wasPressed) {
                            viewModel.onUserInteraction()
                        }
                        wasPressed = isPressed
                    }
                }
            },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 720.dp

            val navItemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val railItemColors = NavigationRailItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (useRail) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            PodcastTab.entries.forEach { tab ->
                                val selected = selectedTab == tab &&
                                    detailState.show == null &&
                                    localFolderDetailState.folder == null &&
                                    playlistDetailState.playlist == null &&
                                    !organizerState.isOpen
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { TabIcon(tab = tab, selected = selected) },
                                    label = { Text(text = tabLabel(tab)) },
                                    colors = railItemColors,
                                    modifier = Modifier.testTag("nav_tab_${tab.name}"),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 900.dp)
                                    .fillMaxSize(),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    MainTabOrDetailContent(
                                        selectedTab = selectedTab,
                                        themeMode = themeMode,
                                        audiobooksState = audiobooksState,
                                        libraryFilter = libraryFilter,
                                        localFolderDetailState = localFolderDetailState,
                                        discoverState = discoverState,
                                        subscribedShows = subscribedShows,
                                        detailState = detailState,
                                        inProgressEpisodes = inProgressEpisodes,
                                        queuedEpisodes = queuedEpisodes,
                                        currentPlayingId = playbackOverview.currentEpisode?.id,
                                        isPlaying = playbackOverview.isPlaying,
                                        keepBackgroundSessionEnabled = playbackOverview.keepBackgroundSessionEnabled,
                                        isBatteryOptimizationIgnored = playbackOverview.isBatteryOptimizationIgnored,
                                        bluetoothAutoResumeEnabled = playbackOverview.bluetoothAutoResumeEnabled,
                                        coverDownloadState = coverDownloadState,
                                        localAudiobookTracks = localAudiobookTracks,
                                        localPodcastTracks = localPodcastTracks,
                                        playlists = playlists,
                                        playlistDetailState = playlistDetailState,
                                        favoriteEpisodes = favoriteEpisodes,
                                        favoritePodcasts = favoritePodcasts,
                                        favoriteFolders = favoriteFolders,
                                        organizerState = organizerState,
                                        bottomContentPadding = if (hasMiniPlayer) 88.dp else 12.dp,
                                        viewModel = viewModel,
                                        onOpenBatchImport = openBatchImport,
                                        onPlayOrToggle = playEpisodeWithPermission,
                                        onResumeFolder = resumeFolderWithPermission,
                                        onResumeMostRecentLocal = resumeMostRecentWithPermission,
                                        onPlayHighlight = playHighlightWithPermission,
                                        onPlayPlaylist = playPlaylistWithPermission,
                                        onRequestNotificationPermission = onRequestNotificationPermission,
                                        onToggleAmbientVolume = toggleAmbientVolume,
                                        onToggleAutoMonitor = toggleAutoMonitorWithPermission,
                                        onRescanAllFolders = rescanAudioWithPermission,
                                    )
                                }
                                if (hasMiniPlayer) {
                                    PlaybackProgressMiniPlayer(
                                        viewModel = viewModel,
                                        onOpenNowPlaying = viewModel::openNowPlaying,
                                        onTogglePlayPause = {
                                            onRequestNotificationPermission()
                                            viewModel.playbackController.togglePlayPause()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            if (hasMiniPlayer) {
                                PlaybackProgressMiniPlayer(
                                    viewModel = viewModel,
                                    onOpenNowPlaying = viewModel::openNowPlaying,
                                    onTogglePlayPause = {
                                        onRequestNotificationPermission()
                                        viewModel.playbackController.togglePlayPause()
                                    },
                                )
                            }
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets(0, 0, 0, 0),
                            ) {
                                PodcastTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { TabIcon(tab = tab, selected = selected) },
                                        label = {
                                            Text(
                                                text = tabLabel(tab),
                                                maxLines = 1,
                                            )
                                        },
                                        colors = navItemColors,
                                        modifier = Modifier.testTag("nav_tab_${tab.name}"),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        MainTabOrDetailContent(
                            selectedTab = selectedTab,
                            themeMode = themeMode,
                            audiobooksState = audiobooksState,
                            libraryFilter = libraryFilter,
                            localFolderDetailState = localFolderDetailState,
                            discoverState = discoverState,
                            subscribedShows = subscribedShows,
                            detailState = detailState,
                            inProgressEpisodes = inProgressEpisodes,
                            queuedEpisodes = queuedEpisodes,
                            currentPlayingId = playbackOverview.currentEpisode?.id,
                            isPlaying = playbackOverview.isPlaying,
                            keepBackgroundSessionEnabled = playbackOverview.keepBackgroundSessionEnabled,
                            isBatteryOptimizationIgnored = playbackOverview.isBatteryOptimizationIgnored,
                            bluetoothAutoResumeEnabled = playbackOverview.bluetoothAutoResumeEnabled,
                            coverDownloadState = coverDownloadState,
                            localAudiobookTracks = localAudiobookTracks,
                            localPodcastTracks = localPodcastTracks,
                            playlists = playlists,
                            playlistDetailState = playlistDetailState,
                            favoriteEpisodes = favoriteEpisodes,
                            favoritePodcasts = favoritePodcasts,
                            favoriteFolders = favoriteFolders,
                            organizerState = organizerState,
                            bottomContentPadding = 8.dp,
                            viewModel = viewModel,
                            onOpenBatchImport = openBatchImport,
                            onPlayOrToggle = playEpisodeWithPermission,
                            onResumeFolder = resumeFolderWithPermission,
                            onResumeMostRecentLocal = resumeMostRecentWithPermission,
                            onPlayHighlight = playHighlightWithPermission,
                            onPlayPlaylist = playPlaylistWithPermission,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onToggleAmbientVolume = toggleAmbientVolume,
                            onToggleAutoMonitor = toggleAutoMonitorWithPermission,
                            onRescanAllFolders = rescanAudioWithPermission,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isNowPlayingOpen && playbackOverview.currentEpisode != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            val currentEp = playbackOverview.currentEpisode
            val isCurrentFav = currentEp != null && favoriteEpisodes.any { it.id == currentEp.id }
            PlaybackProgressNowPlaying(
                viewModel = viewModel,
                onClose = viewModel::closeNowPlaying,
                onTogglePlayPause = {
                    onRequestNotificationPermission()
                    viewModel.playbackController.togglePlayPause()
                },
                onSeekTo = viewModel.playbackController::seekTo,
                onSkipBackward = { viewModel.playbackController.skipBackward() },
                onSkipForward = { viewModel.playbackController.skipForward() },
                onCycleSpeed = {
                    val idx = speedOptions.indexOf(playbackOverview.playbackSpeed)
                    val next = speedOptions[(idx + 1) % speedOptions.size]
                    viewModel.playbackController.setPlaybackSpeed(next)
                },
                onCycleSleepTimer = {
                    val idx = sleepTimerOptions.indexOf(playbackOverview.sleepTimerMinutes)
                    val next = sleepTimerOptions[(idx + 1) % sleepTimerOptions.size]
                    viewModel.playbackController.setSleepTimer(next)
                },
                onToggleBluetoothAutoResume = viewModel.playbackController::toggleBluetoothAutoResume,
                onToggleKeepBackgroundSession = viewModel.playbackController::toggleKeepBackgroundSession,
                onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                onOpenQueue = {
                    viewModel.closeNowPlaying()
                    viewModel.openLibrarySection(LibraryFilter.QUEUE)
                },
                isFavorite = isCurrentFav,
                onToggleFavorite = currentEp?.let { ep -> { viewModel.toggleEpisodeFavorite(ep) } },
                onAddToPlaylist = currentEp?.let { ep -> { viewModel.openAddToPlaylistDialog(ep) } },
                onOpenLyrics = viewModel::openLyrics,
            )
        }

        AnimatedVisibility(
            visible = isLyricsOpen && playbackOverview.currentEpisode != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            val lyricsEpisode = playbackOverview.currentEpisode
            if (lyricsEpisode != null) {
                PlaybackProgressLyrics(
                    viewModel = viewModel,
                    episode = lyricsEpisode,
                    state = lyricsState,
                    onClose = viewModel::closeLyrics,
                    onSeekTo = viewModel.playbackController::seekTo,
                    onRetry = { title, artist ->
                        viewModel.retryLyrics(lyricsEpisode, title, artist)
                    },
                )
            }
        }

        BatchFolderImportDialog(
            state = batchImportState,
            onPickFolder = { folderPickerLauncher.launch(null) },
            onToggleCandidate = viewModel::toggleBatchCandidate,
            onSelectAll = viewModel::setAllBatchCandidatesSelected,
            onRemoveCandidate = viewModel::removeBatchCandidate,
            onConfirmImport = viewModel::confirmBatchFolderImport,
            onDismiss = viewModel::dismissBatchFolderImport,
        )

        CoverPickerDialog(
            state = coverPickerState,
            onQueryChange = viewModel::updateCoverSearchQuery,
            onSelectKind = viewModel::selectCoverMediaKind,
            onSubmitSearch = viewModel::submitCoverSearch,
            onSelectCandidate = viewModel::applyCoverCandidate,
            onPickDeviceImage = viewModel::applyPickedCoverFromDevice,
            onDismiss = viewModel::dismissCoverPicker,
        )

        AddToPlaylistDialog(
            episode = playlistPickerEpisode,
            playlists = playlists,
            onSelectPlaylist = { playlist, episode ->
                viewModel.addEpisodeToPlaylist(playlist.id, episode)
            },
            onCreatePlaylistWithEpisode = { name, desc, episode ->
                viewModel.createPlaylist(name, desc, initialEpisode = episode)
            },
            onDismiss = viewModel::dismissAddToPlaylistDialog,
        )

        AmbientVolumeDialogHost(
            viewModel = viewModel,
            onToggleEnabled = toggleAmbientVolume,
            onRequestMicPermission = requestMicPermission,
        )

        CarMotionDialogHost(viewModel = viewModel)

        AudioEffectsDialogHost(viewModel = viewModel)
    }
}

@Composable
private fun MainTabOrDetailContent(
    selectedTab: PodcastTab,
    themeMode: AppThemeMode,
    audiobooksState: AudiobooksUiState,
    libraryFilter: LibraryFilter,
    localFolderDetailState: LocalFolderDetailUiState,
    discoverState: DiscoverUiState,
    subscribedShows: List<PodcastShow>,
    detailState: DetailUiState,
    inProgressEpisodes: List<EpisodeItem>,
    queuedEpisodes: List<EpisodeItem>,
    // So primitivos estaveis do player: passar o PlaybackUiState inteiro
    // fazia a tela recompor a cada tick de posicao enquanto tocava.
    currentPlayingId: String?,
    isPlaying: Boolean,
    keepBackgroundSessionEnabled: Boolean,
    isBatteryOptimizationIgnored: Boolean,
    bluetoothAutoResumeEnabled: Boolean,
    coverDownloadState: CoverDownloadUiState,
    localAudiobookTracks: List<EpisodeItem>,
    localPodcastTracks: List<EpisodeItem>,
    playlists: List<PlaylistItem>,
    playlistDetailState: PlaylistDetailUiState,
    favoriteEpisodes: List<EpisodeItem>,
    favoritePodcasts: List<PodcastShow>,
    favoriteFolders: List<LocalFolderBook>,
    organizerState: MediaOrganizerUiState,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    viewModel: PodcastViewModel,
    onOpenBatchImport: () -> Unit,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onResumeMostRecentLocal: () -> Unit,
    onPlayHighlight: () -> Unit,
    onPlayPlaylist: (PlaylistItem) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleAmbientVolume: (Boolean) -> Unit,
    onToggleAutoMonitor: (Boolean) -> Unit,
    onRescanAllFolders: () -> Unit,
) {
    when {
        organizerState.isOpen -> {
            OrganizerScreen(
                state = organizerState,
                currentPlayingId = currentPlayingId,
                isPlaying = isPlaying,
                onBack = viewModel::closeOrganizer,
                onScanDevice = {
                    onRequestNotificationPermission()
                    viewModel.scanAllDeviceAudio()
                },
                onSelectFilter = viewModel::setOrganizerFilter,
                onSearchQueryChange = viewModel::setOrganizerSearchQuery,
                onToggleTrackSelection = viewModel::toggleOrganizerTrackSelection,
                onSelectAllVisible = viewModel::selectAllOrganizerVisible,
                onClearSelection = viewModel::clearOrganizerSelection,
                onSaveAudiobookFolder = viewModel::saveAudiobookTargetFolder,
                onSavePodcastFolder = viewModel::savePodcastTargetFolder,
                onSaveMusicFolder = viewModel::saveMusicTargetFolder,
                onMoveSelectedToAudiobookFolder = viewModel::moveSelectedToAudiobookFolder,
                onMoveSelectedToPodcastFolder = viewModel::moveSelectedToPodcastFolder,
                onMoveSelectedToMusicFolder = viewModel::moveSelectedToMusicFolder,
                onMoveSelectedToCustomFolder = viewModel::moveSelectedToCustomFolder,
                onAutoOrganizeByDuration = viewModel::autoOrganizeByDuration,
                onPlayOrToggleTrack = onPlayOrToggle,
                onToggleFavorite = viewModel::toggleEpisodeFavorite,
                onAddToPlaylist = viewModel::openAddToPlaylistDialog,
                onReclassifyToAudiobooks = viewModel::reclassifyTrackToAudiobooks,
                onReclassifyToPodcasts = viewModel::reclassifyTrackToPodcasts,
                onDismissMessages = viewModel::clearOrganizerMessages,
                bottomContentPadding = bottomContentPadding,
            )
        }

        playlistDetailState.playlist != null -> {
            PlaylistDetailScreen(
                state = playlistDetailState,
                currentPlayingId = currentPlayingId,
                isPlaying = isPlaying,
                onBack = viewModel::closePlaylist,
                onPlayAll = onPlayPlaylist,
                onRenamePlaylist = viewModel::renamePlaylist,
                onDeletePlaylist = viewModel::deletePlaylist,
                onPlayOrToggle = onPlayOrToggle,
                onRemoveFromPlaylist = viewModel::removeEpisodeFromPlaylist,
                onToggleFavorite = viewModel::toggleEpisodeFavorite,
                bottomContentPadding = bottomContentPadding,
            )
        }

        localFolderDetailState.folder != null -> {
            LocalFolderDetailScreen(
                state = localFolderDetailState,
                currentPlayingId = currentPlayingId,
                isPlaying = isPlaying,
                onBack = viewModel::closeLocalFolder,
                onSelectFilter = viewModel::selectFolderDetailFilter,
                onEditCover = viewModel::openCoverPickerForFolder,
                onToggleFavoriteFolder = viewModel::toggleFolderFavorite,
                onRescan = viewModel::rescanLocalFolder,
                onRemove = viewModel::removeLocalFolder,
                onResumeFolder = onResumeFolder,
                onPlayOrToggle = onPlayOrToggle,
                onToggleFavoriteTrack = viewModel::toggleEpisodeFavorite,
                onAddToPlaylist = viewModel::openAddToPlaylistDialog,
                bottomContentPadding = bottomContentPadding,
            )
        }

        detailState.show != null -> {
            PodcastDetailScreen(
                state = detailState,
                currentPlayingId = currentPlayingId,
                isPlaying = isPlaying,
                onBack = viewModel::closeDetail,
                onRefresh = viewModel::refreshSelectedShow,
                onEditCover = viewModel::openCoverPickerForPodcast,
                onToggleSubscribe = viewModel::toggleSubscription,
                onToggleFavoriteShow = viewModel::togglePodcastFavorite,
                onPlayOrToggle = onPlayOrToggle,
                onAddToQueue = viewModel::addToQueue,
                onToggleFavoriteEpisode = viewModel::toggleEpisodeFavorite,
                onAddToPlaylist = viewModel::openAddToPlaylistDialog,
                bottomContentPadding = bottomContentPadding,
            )
        }

        else -> {
            when (selectedTab) {
                PodcastTab.HOME -> HomeDashboardScreen(
                    audiobooksState = audiobooksState,
                    featuredShows = discoverState.featuredShows,
                    audiobooksCount = localAudiobookTracks.size,
                    podcastsCount = localPodcastTracks.size + subscribedShows.size,
                    playlistsCount = playlists.size,
                    favoritesCount = favoriteEpisodes.size + favoriteFolders.size + favoritePodcasts.size,
                    queueCount = queuedEpisodes.size + inProgressEpisodes.size,
                    currentPlayingId = currentPlayingId,
                    isPlaying = isPlaying,
                    onOpenSearch = { viewModel.selectTab(PodcastTab.DISCOVER) },
                    onOpenSettings = { viewModel.selectTab(PodcastTab.SETTINGS) },
                    onOpenBatchImport = onOpenBatchImport,
                    onOpenLibrarySection = viewModel::openLibrarySection,
                    onResumeMostRecent = onResumeMostRecentLocal,
                    onPlayHighlight = onPlayHighlight,
                    onOpenFolder = viewModel::openLocalFolder,
                    onResumeFolder = onResumeFolder,
                    onOpenShow = viewModel::openShow,
                    onDismissStatus = viewModel::clearImportStatusMessage,
                    onDismissError = viewModel::clearFolderScanError,
                    bottomContentPadding = bottomContentPadding,
                )

                PodcastTab.LIBRARY -> LibraryScreen(
                    localFolders = audiobooksState.folders,
                    shortTracks = audiobooksState.shortTracks,
                    localAudiobookTracks = localAudiobookTracks,
                    localPodcastTracks = localPodcastTracks,
                    subscribedShows = subscribedShows,
                    playlists = playlists,
                    favoriteEpisodes = favoriteEpisodes,
                    favoritePodcasts = favoritePodcasts,
                    favoriteFolders = favoriteFolders,
                    inProgressEpisodes = inProgressEpisodes,
                    queuedEpisodes = queuedEpisodes,
                    libraryFilter = libraryFilter,
                    currentPlayingId = currentPlayingId,
                    isPlaying = isPlaying,
                    isScanningFolders = audiobooksState.isScanning,
                    batchProgress = audiobooksState.batchProgress,
                    importStatusMessage = audiobooksState.importStatusMessage,
                    scanError = audiobooksState.scanError,
                    autoMonitorEnabled = audiobooksState.autoMonitorEnabled,
                    isAutoSyncingFolders = audiobooksState.isAutoSyncing,
                    onSelectFilter = viewModel::selectLibraryFilter,
                    onOpenOrganizer = viewModel::openOrganizer,
                    onOpenFolder = viewModel::openLocalFolder,
                    onResumeFolder = onResumeFolder,
                    onPlayOrToggleEpisode = onPlayOrToggle,
                    onRemoveFromQueue = viewModel::removeFromQueue,
                    onToggleEpisodeFavorite = viewModel::toggleEpisodeFavorite,
                    onAddToPlaylist = viewModel::openAddToPlaylistDialog,
                    onMoveTrackToAudiobooks = viewModel::reclassifyTrackToAudiobooks,
                    onMoveTrackToPodcasts = viewModel::reclassifyTrackToPodcasts,
                    onOpenPlaylist = viewModel::openPlaylist,
                    onPlayPlaylist = onPlayPlaylist,
                    onCreatePlaylist = { name, desc -> viewModel.createPlaylist(name, desc) },
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onToggleAutoMonitor = onToggleAutoMonitor,
                    onRescanAllFolders = onRescanAllFolders,
                    onDismissImportStatus = viewModel::clearImportStatusMessage,
                    onDismissScanError = viewModel::clearFolderScanError,
                    onOpenShow = viewModel::openShow,
                    onToggleSubscribe = viewModel::toggleSubscription,
                    onGoDiscover = { viewModel.selectTab(PodcastTab.DISCOVER) },
                    bottomContentPadding = bottomContentPadding,
                )

                PodcastTab.DISCOVER -> {
                    val radioState by viewModel.radioState.collectAsStateWithLifecycle()
                    DiscoverScreen(
                        state = discoverState,
                        radioState = radioState,
                        currentPlayingId = currentPlayingId,
                        isPlaying = isPlaying,
                        localFolders = audiobooksState.folders,
                        onSearchQueryChange = viewModel::onSearchQueryChange,
                        onSubmitSearch = viewModel::submitSearch,
                        onSelectGenre = viewModel::selectGenre,
                        onSelectDiscoverMode = viewModel::selectDiscoverMode,
                        onSelectRadioScope = viewModel::selectRadioScope,
                        onPlayRadioStation = { station ->
                            onRequestNotificationPermission()
                            viewModel.playOrToggleRadioStation(station)
                        },
                        onToggleRadioFavorite = viewModel::toggleRadioFavorite,
                        onRetryRadio = viewModel::retryRadioLoad,
                        onEnsureRadioLoaded = viewModel::ensureRadioLoaded,
                        onOpenShow = viewModel::openShow,
                        onOpenLocalFolder = viewModel::openLocalFolder,
                        onResumeLocalFolder = onResumeFolder,
                        onToggleSubscribe = viewModel::toggleSubscription,
                        onPlayHighlight = onPlayHighlight,
                        onOpenAddRss = viewModel::openAddRssDialog,
                        onDismissAddRss = viewModel::dismissAddRssDialog,
                        onConfirmAddRss = viewModel::addRssFeed,
                        bottomContentPadding = bottomContentPadding,
                    )
                }

                PodcastTab.SETTINGS -> SettingsScreen(
                    themeMode = themeMode,
                    autoMonitorEnabled = audiobooksState.autoMonitorEnabled,
                    isAutoSyncing = audiobooksState.isAutoSyncing,
                    isBatchScanning = audiobooksState.isScanning,
                    coverDownloadState = coverDownloadState,
                    keepBackgroundSessionEnabled = keepBackgroundSessionEnabled,
                    isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
                    bluetoothAutoResumeEnabled = bluetoothAutoResumeEnabled,
                    onSelectThemeMode = viewModel::setThemeMode,
                    onToggleAutoMonitor = onToggleAutoMonitor,
                    onToggleAutoCoverDownload = viewModel::setAutoCoverDownloadEnabled,
                    onDownloadMissingCovers = viewModel::downloadMissingCoversNow,
                    onRescanAllFolders = onRescanAllFolders,
                    onOpenOrganizer = viewModel::openOrganizer,
                    onOpenBatchImport = onOpenBatchImport,
                    onOpenQueue = { viewModel.openLibrarySection(LibraryFilter.QUEUE) },
                    onToggleKeepBackgroundSession = viewModel.playbackController::toggleKeepBackgroundSession,
                    onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                    onToggleBluetoothAutoResume = viewModel.playbackController::toggleBluetoothAutoResume,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    ambientVolumeStateFlow = viewModel.playbackController.ambientVolumeController.uiState,
                    onToggleAmbientVolume = onToggleAmbientVolume,
                    onOpenAmbientVolumeConfig = viewModel::openAmbientVolumeDialog,
                    carMotionStateFlow = viewModel.playbackController.carMotionController.uiState,
                    onToggleCarMotion = viewModel.playbackController.carMotionController::setEnabled,
                    onOpenCarMotionConfig = viewModel::openCarMotionDialog,
                    audioEffectsStateFlow = viewModel.playbackController.audioEffectsManager.uiState,
                    onToggleAudioEffects = viewModel.playbackController.audioEffectsManager::setEnabled,
                    onOpenAudioEffectsConfig = viewModel::openAudioEffectsDialog,
                    bottomContentPadding = bottomContentPadding,
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: PodcastTab, selected: Boolean) {
    val vector = when (tab) {
        PodcastTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
        PodcastTab.LIBRARY -> if (selected) AppIcons.MenuBook else AppIcons.MenuBookOutlined
        PodcastTab.DISCOVER -> if (selected) Icons.Rounded.Search else Icons.Outlined.Search
        PodcastTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
    }
    Icon(imageVector = vector, contentDescription = null)
}

@Composable
private fun tabLabel(tab: PodcastTab): String = when (tab) {
    PodcastTab.HOME -> stringResource(R.string.tab_home)
    PodcastTab.LIBRARY -> stringResource(R.string.tab_library)
    PodcastTab.DISCOVER -> stringResource(R.string.tab_discover)
    PodcastTab.SETTINGS -> stringResource(R.string.tab_settings)
}


/**
 * Os componentes abaixo coletam o progresso do player em escopos isolados.
 * Assim, os ticks de posição não invalidam a tela da Biblioteca.
 */
@Composable
private fun PlaybackProgressMiniPlayer(
    viewModel: PodcastViewModel,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    MiniPlayerBar(
        playbackState = playbackState,
        onOpenNowPlaying = onOpenNowPlaying,
        onTogglePlayPause = onTogglePlayPause,
    )
}

@Composable
private fun PlaybackProgressNowPlaying(
    viewModel: PodcastViewModel,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleBluetoothAutoResume: () -> Unit,
    onToggleKeepBackgroundSession: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenQueue: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: (() -> Unit)?,
    onAddToPlaylist: (() -> Unit)?,
    onOpenLyrics: (() -> Unit)?,
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    val audioFxState by viewModel.playbackController.audioEffectsManager.uiState.collectAsStateWithLifecycle()
    NowPlayingSheet(
        playbackState = playbackState,
        onClose = onClose,
        onTogglePlayPause = onTogglePlayPause,
        onSeekTo = onSeekTo,
        onSkipBackward = onSkipBackward,
        onSkipForward = onSkipForward,
        onCycleSpeed = onCycleSpeed,
        onCycleSleepTimer = onCycleSleepTimer,
        onToggleBluetoothAutoResume = onToggleBluetoothAutoResume,
        onToggleKeepBackgroundSession = onToggleKeepBackgroundSession,
        onOpenBatterySettings = onOpenBatterySettings,
        onOpenQueue = onOpenQueue,
        isFavorite = isFavorite,
        onToggleFavorite = onToggleFavorite,
        onAddToPlaylist = onAddToPlaylist,
        onOpenLyrics = onOpenLyrics,
        audioEffectsEnabled = audioFxState.config.enabled,
        onOpenAudioEffects = viewModel::openAudioEffectsDialog,
    )
}

@Composable
private fun PlaybackProgressLyrics(
    viewModel: PodcastViewModel,
    episode: EpisodeItem,
    state: LyricsUiState,
    onClose: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetry: (title: String, artist: String) -> Unit,
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    LyricsSheet(
        episode = episode,
        positionMs = playbackState.positionMs,
        state = state,
        onClose = onClose,
        onSeekTo = onSeekTo,
        onRetry = onRetry,
    )
}

@Composable
private fun AmbientVolumeDialogHost(
    viewModel: PodcastViewModel,
    onToggleEnabled: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
) {
    val isOpen by viewModel.isAmbientVolumeDialogOpen.collectAsStateWithLifecycle()
    if (!isOpen) return
    val ambientController = viewModel.playbackController.ambientVolumeController
    val ambientState by ambientController.uiState.collectAsStateWithLifecycle()
    AmbientVolumeDialog(
        state = ambientState,
        onToggleEnabled = onToggleEnabled,
        onRequestMicPermission = onRequestMicPermission,
        onTogglePreview = { preview ->
            if (preview && !ambientController.hasRecordAudioPermission()) {
                onRequestMicPermission()
            } else {
                ambientController.setPreviewActive(preview)
            }
        },
        onCalibrate = {
            if (!ambientController.hasRecordAudioPermission()) {
                onRequestMicPermission()
            } else {
                ambientController.calibrateBaseline()
            }
        },
        onSelectMic = ambientController::selectMic,
        onUpdateConfig = ambientController::updateConfig,
        onResetConfig = ambientController::resetConfig,
        onDismiss = {
            ambientController.setPreviewActive(false)
            viewModel.closeAmbientVolumeDialog()
        },
    )
}

@Composable
private fun CarMotionDialogHost(viewModel: PodcastViewModel) {
    val isOpen by viewModel.isCarMotionDialogOpen.collectAsStateWithLifecycle()
    if (!isOpen) return
    val controller = viewModel.playbackController.carMotionController
    val state by controller.uiState.collectAsStateWithLifecycle()
    CarMotionConfigDialog(
        state = state,
        onToggleEnabled = controller::setEnabled,
        onTogglePreview = controller::setPreviewActive,
        onUpdateConfig = controller::updateConfig,
        onResetConfig = controller::resetConfig,
        onDismiss = viewModel::closeCarMotionDialog,
    )
}

@Composable
private fun AudioEffectsDialogHost(viewModel: PodcastViewModel) {
    val isOpen by viewModel.isAudioEffectsDialogOpen.collectAsStateWithLifecycle()
    if (!isOpen) return
    val manager = viewModel.playbackController.audioEffectsManager
    val state by manager.uiState.collectAsStateWithLifecycle()
    AudioEffectsDialog(
        state = state,
        onToggleEnabled = manager::setEnabled,
        onSelectPreset = manager::applyPreset,
        onUpdateCustom = manager::updateCustom,
        onToggleSkipSilence = manager::setSkipSilence,
        onToggleLimiter = manager::setSoftLimiter,
        onReset = manager::reset,
        onDismiss = viewModel::closeAudioEffectsDialog,
    )
}
