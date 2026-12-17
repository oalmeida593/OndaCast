package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BatchFolderScanProgress
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import com.example.ui.DetailUiState
import com.example.ui.LibraryFilter
import com.example.ui.components.BatchScanProgressBanner
import com.example.ui.components.CreateOrRenamePlaylistDialog
import com.example.ui.components.FolderAutoMonitorCard
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.ThemeModeMenuButton
import com.example.ui.components.formatDurationLabel
import com.example.ui.theme.AppThemeMode

@Composable
fun LibraryScreen(
    localFolders: List<LocalFolderBook>,
    shortTracks: List<EpisodeItem>,
    localAudiobookTracks: List<EpisodeItem>,
    localPodcastTracks: List<EpisodeItem>,
    subscribedShows: List<PodcastShow>,
    playlists: List<PlaylistItem>,
    favoriteEpisodes: List<EpisodeItem>,
    favoritePodcasts: List<PodcastShow>,
    favoriteFolders: List<LocalFolderBook>,
    inProgressEpisodes: List<EpisodeItem>,
    queuedEpisodes: List<EpisodeItem>,
    libraryFilter: LibraryFilter,
    currentPlayingId: String?,
    isPlaying: Boolean,
    isScanningFolders: Boolean,
    batchProgress: BatchFolderScanProgress?,
    importStatusMessage: String?,
    scanError: String?,
    autoMonitorEnabled: Boolean,
    isAutoSyncingFolders: Boolean,
    onSelectFilter: (LibraryFilter) -> Unit,
    onOpenOrganizer: () -> Unit,
    onOpenFolder: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onPlayOrToggleEpisode: (EpisodeItem) -> Unit,
    onRemoveFromQueue: (String) -> Unit,
    onToggleEpisodeFavorite: (EpisodeItem) -> Unit,
    onAddToPlaylist: (EpisodeItem) -> Unit,
    onMoveTrackToAudiobooks: (EpisodeItem) -> Unit,
    onMoveTrackToPodcasts: (EpisodeItem) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onPlayPlaylist: (PlaylistItem) -> Unit,
    onCreatePlaylist: (name: String, description: String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onToggleAutoMonitor: (Boolean) -> Unit,
    onRescanAllFolders: () -> Unit,
    onDismissImportStatus: () -> Unit,
    onDismissScanError: () -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onToggleSubscribe: (PodcastShow) -> Unit,
    onGoDiscover: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    // Deduplica uma vez por lista nova, e não a cada recomposição/rolagem.
    val dedupedShortTracks = remember(shortTracks) { shortTracks.dedupeLocalTracks() }
    val dedupedAudiobookTracks = remember(localAudiobookTracks) { localAudiobookTracks.dedupeLocalTracks() }
    val dedupedPodcastTracks = remember(localPodcastTracks) { localPodcastTracks.dedupeLocalTracks() }
    val audiobookFolders = remember(localFolders) {
        localFolders.filter { it.audiobookTrackCount > 0 }
    }
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "library_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.tab_library),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onOpenOrganizer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("library_organizer_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = stringResource(R.string.organizer_title),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = onRescanAllFolders,
                        enabled = !isAutoSyncingFolders && !isScanningFolders && localFolders.isNotEmpty(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("library_rescan_button"),
                    ) {
                        if (isAutoSyncingFolders) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.rescan_all_folders_button),
                            )
                        }
                    }

                    FilledIconButton(
                        onClick = onOpenOrganizer,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("library_add_folders_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.add_multiple_folders_button),
                        )
                    }
                }
            }
        }

        item(key = "library_underlined_tabs") {
            Column(modifier = Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    LibraryFilter.AUDIOBOOKS to stringResource(R.string.library_tab_audiobooks),
                    LibraryFilter.PODCASTS to stringResource(R.string.library_tab_podcasts),
                    LibraryFilter.MUSIC to stringResource(R.string.library_tab_music),
                    LibraryFilter.PLAYLISTS to stringResource(R.string.library_tab_playlists),
                    LibraryFilter.FAVORITES to stringResource(R.string.library_tab_favorites),
                    LibraryFilter.QUEUE to stringResource(R.string.library_tab_queue),
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(tabs, key = { it.first.name }) { (filter, label) ->
                        val selected = libraryFilter == filter
                        Column(
                            modifier = Modifier
                                .widthIn(min = 82.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                                .clickable { onSelectFilter(filter) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("library_tab_${filter.name}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.background
                                        }
                                    ),
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
        }

        if (isScanningFolders || scanError != null || importStatusMessage != null) {
            item(key = "library_batch_scan_banner") {
                BatchScanProgressBanner(
                    isScanning = isScanningFolders,
                    batchProgress = batchProgress,
                    statusMessage = importStatusMessage,
                    errorMessage = scanError,
                    onDismissStatus = onDismissImportStatus,
                    onDismissError = onDismissScanError,
                )
            }
        }


        when (libraryFilter) {
            LibraryFilter.AUDIOBOOKS -> {
                if (audiobookFolders.isNotEmpty()) {
                    item(key = "library_folder_auto_monitor") {
                        FolderAutoMonitorCard(
                            autoMonitorEnabled = autoMonitorEnabled,
                            isAutoSyncing = isAutoSyncingFolders,
                            isBatchScanning = isScanningFolders,
                            onToggleAutoMonitor = onToggleAutoMonitor,
                            onRescanAllFolders = onRescanAllFolders,
                        )
                    }
                    items(audiobookFolders, key = { "lib_folder_${it.treeUri}" }, contentType = { "folder" }) { folder ->
                        LocalFolderCard(
                            folder = folder,
                            onOpen = { onOpenFolder(folder) },
                            onResume = { onResumeFolder(folder) },
                        )
                    }
                }

                if (dedupedAudiobookTracks.isNotEmpty()) {
                    item(key = "library_long_audiobooks_header") {
                        Text(
                            text = stringResource(R.string.local_audiobooks_section, dedupedAudiobookTracks.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(dedupedAudiobookTracks, contentType = { "episode" }, key = { "lib_long_book_${it.id}" }) { track ->
                        EpisodeRowCard(
                            episode = track,
                            isCurrent = track.id == currentPlayingId,
                            isPlaying = isPlaying && track.id == currentPlayingId,
                            onPlayOrToggle = { onPlayOrToggleEpisode(track) },
                            onAddToQueue = null,
                            onRemoveFromQueue = null,
                            showArtwork = true,
                            onToggleFavorite = { onToggleEpisodeFavorite(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onMoveToPodcasts = { onMoveTrackToPodcasts(track) },
                        )
                    }
                }

                if (audiobookFolders.isEmpty() && dedupedAudiobookTracks.isEmpty() && !isScanningFolders) {
                    item(key = "library_folders_empty") {
                        EmptyStateCard(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.FolderCopy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp),
                                )
                            },
                            title = stringResource(R.string.audiobooks_empty_title),
                            body = stringResource(R.string.audiobooks_empty_body),
                            actionLabel = stringResource(R.string.scan_device_button),
                            onAction = onOpenOrganizer,
                        )
                    }
                }
            }

            LibraryFilter.PODCASTS -> {
                if (subscribedShows.isNotEmpty()) {
                    item(key = "library_subscribed_podcasts_header") {
                        Text(
                            text = stringResource(R.string.subscribed_podcasts_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(subscribedShows, contentType = { "show" }, key = { "lib_show_${it.feedUrl}" }) { show ->
                        PodcastShowCard(
                            show = show,
                            onClick = { onOpenShow(show) },
                            onToggleSubscribe = { onToggleSubscribe(show) },
                        )
                    }
                }

                if (dedupedPodcastTracks.isNotEmpty()) {
                    item(key = "library_local_podcasts_header") {
                        Text(
                            text = stringResource(R.string.local_podcasts_section, dedupedPodcastTracks.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(dedupedPodcastTracks, contentType = { "episode" }, key = { "lib_podcast_${it.id}" }) { track ->
                        EpisodeRowCard(
                            episode = track,
                            isCurrent = track.id == currentPlayingId,
                            isPlaying = isPlaying && track.id == currentPlayingId,
                            onPlayOrToggle = { onPlayOrToggleEpisode(track) },
                            onAddToQueue = null,
                            onRemoveFromQueue = null,
                            showArtwork = true,
                            onToggleFavorite = { onToggleEpisodeFavorite(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onMoveToAudiobooks = { onMoveTrackToAudiobooks(track) },
                        )
                    }
                }

                if (subscribedShows.isEmpty() && dedupedPodcastTracks.isEmpty()) {
                    item(key = "library_podcasts_empty") {
                        EmptyStateCard(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Podcasts,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp),
                                )
                            },
                            title = stringResource(R.string.podcasts_empty_title),
                            body = stringResource(R.string.podcasts_empty_body),
                            actionLabel = stringResource(R.string.tab_discover),
                            onAction = onGoDiscover,
                        )
                    }
                }
            }

            LibraryFilter.MUSIC -> {
                if (shortTracks.isEmpty()) {
                    item(key = "library_music_empty") {
                        EmptyStateCard(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(44.dp),
                                )
                            },
                            title = stringResource(R.string.short_tracks_section),
                            body = stringResource(R.string.short_tracks_empty),
                            actionLabel = stringResource(R.string.scan_device_button),
                            onAction = onOpenOrganizer,
                        )
                    }
                } else {
                    items(dedupedShortTracks, contentType = { "episode" }, key = { "lib_short_${it.id}" }) { track ->
                        EpisodeRowCard(
                            episode = track,
                            isCurrent = track.id == currentPlayingId,
                            isPlaying = isPlaying && track.id == currentPlayingId,
                            onPlayOrToggle = { onPlayOrToggleEpisode(track) },
                            onAddToQueue = null,
                            onRemoveFromQueue = null,
                            showArtwork = true,
                            onToggleFavorite = { onToggleEpisodeFavorite(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                        )
                    }
                }
            }

            LibraryFilter.PLAYLISTS -> {
                playlistsLibraryItems(
                    playlists = playlists,
                    onOpenCreateDialog = { showCreatePlaylistDialog = true },
                    onOpenPlaylist = onOpenPlaylist,
                    onPlayPlaylist = onPlayPlaylist,
                    onDeletePlaylist = onDeletePlaylist,
                )
            }

            LibraryFilter.FAVORITES -> {
                favoritesLibraryItems(
                    favoriteEpisodes = favoriteEpisodes,
                    favoriteFolders = favoriteFolders,
                    favoritePodcasts = favoritePodcasts,
                    currentPlayingId = currentPlayingId,
                    isPlaying = isPlaying,
                    onPlayOrToggleEpisode = onPlayOrToggleEpisode,
                    onToggleEpisodeFavorite = onToggleEpisodeFavorite,
                    onAddToPlaylist = onAddToPlaylist,
                    onOpenFolder = onOpenFolder,
                    onResumeFolder = onResumeFolder,
                    onOpenShow = onOpenShow,
                    onToggleSubscribe = onToggleSubscribe,
                )
            }

            LibraryFilter.QUEUE -> {
                if (queuedEpisodes.isEmpty() && inProgressEpisodes.isEmpty()) {
                    item(key = "library_queue_empty") {
                        EmptyStateCard(
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(44.dp),
                                )
                            },
                            title = stringResource(R.string.queue_empty_title),
                            body = stringResource(R.string.queue_empty_body),
                            actionLabel = stringResource(R.string.tab_discover),
                            onAction = onGoDiscover,
                        )
                    }
                } else {
                    if (queuedEpisodes.isNotEmpty()) {
                        item(key = "lib_up_next_header") {
                            Text(
                                text = stringResource(R.string.up_next_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        items(queuedEpisodes, key = { "lib_q_${it.id}" }, contentType = { "episode" }) { episode ->
                            EpisodeRowCard(
                                episode = episode,
                                isCurrent = episode.id == currentPlayingId,
                                isPlaying = isPlaying && episode.id == currentPlayingId,
                                onPlayOrToggle = { onPlayOrToggleEpisode(episode) },
                                onAddToQueue = null,
                                onRemoveFromQueue = { onRemoveFromQueue(episode.id) },
                                showArtwork = true,
                                onToggleFavorite = { onToggleEpisodeFavorite(episode) },
                                onAddToPlaylist = { onAddToPlaylist(episode) },
                            )
                        }
                    }

                    if (inProgressEpisodes.isNotEmpty()) {
                        item(key = "lib_continue_header") {
                            Text(
                                text = stringResource(R.string.continue_listening_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        items(inProgressEpisodes, key = { "lib_p_${it.id}" }, contentType = { "episode" }) { episode ->
                            EpisodeRowCard(
                                episode = episode,
                                isCurrent = episode.id == currentPlayingId,
                                isPlaying = isPlaying && episode.id == currentPlayingId,
                                onPlayOrToggle = { onPlayOrToggleEpisode(episode) },
                                onAddToQueue = null,
                                onRemoveFromQueue = null,
                                showArtwork = true,
                                onToggleFavorite = { onToggleEpisodeFavorite(episode) },
                                onAddToPlaylist = { onAddToPlaylist(episode) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreateOrRenamePlaylistDialog(
            onConfirm = { name, desc ->
                onCreatePlaylist(name, desc)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }
}

@Composable
fun QueueScreen(
    inProgressEpisodes: List<EpisodeItem>,
    queuedEpisodes: List<EpisodeItem>,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onRemoveFromQueue: (String) -> Unit,
    onGoDiscover: () -> Unit,
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "queue_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.tab_queue),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                ThemeModeMenuButton(
                    themeMode = themeMode,
                    onSelectThemeMode = onSelectThemeMode,
                )
            }
        }

        if (inProgressEpisodes.isEmpty() && queuedEpisodes.isEmpty()) {
            item(key = "queue_empty") {
                EmptyStateCard(
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(44.dp),
                        )
                    },
                    title = stringResource(R.string.queue_empty_title),
                    body = stringResource(R.string.queue_empty_body),
                    actionLabel = stringResource(R.string.tab_discover),
                    onAction = onGoDiscover,
                )
            }
        } else {
            if (queuedEpisodes.isNotEmpty()) {
                item(key = "up_next_header") {
                    Text(
                        text = stringResource(R.string.up_next_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                items(queuedEpisodes, key = { "q_${it.id}" }, contentType = { "episode" }) { episode ->
                    EpisodeRowCard(
                        episode = episode,
                        isCurrent = episode.id == currentPlayingId,
                        isPlaying = isPlaying && episode.id == currentPlayingId,
                        onPlayOrToggle = { onPlayOrToggle(episode) },
                        onAddToQueue = null,
                        onRemoveFromQueue = { onRemoveFromQueue(episode.id) },
                        showArtwork = true,
                    )
                }
            }

            if (inProgressEpisodes.isNotEmpty()) {
                item(key = "continue_header") {
                    Text(
                        text = stringResource(R.string.continue_listening_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                items(inProgressEpisodes, key = { "p_${it.id}" }, contentType = { "episode" }) { episode ->
                    EpisodeRowCard(
                        episode = episode,
                        isCurrent = episode.id == currentPlayingId,
                        isPlaying = isPlaying && episode.id == currentPlayingId,
                        onPlayOrToggle = { onPlayOrToggle(episode) },
                        onAddToQueue = null,
                        onRemoveFromQueue = null,
                        showArtwork = true,
                    )
                }
            }
        }
    }
}

@Composable
fun PodcastDetailScreen(
    state: DetailUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onEditCover: (PodcastShow) -> Unit,
    onToggleSubscribe: (PodcastShow) -> Unit,
    onToggleFavoriteShow: (PodcastShow) -> Unit,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onAddToQueue: (EpisodeItem) -> Unit,
    onToggleFavoriteEpisode: (EpisodeItem) -> Unit,
    onAddToPlaylist: (EpisodeItem) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val show = state.show ?: return

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = bottomContentPadding + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "detail_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("detail_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_cd),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onToggleFavoriteShow(show) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (show.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(
                                if (show.isFavorite) R.string.unfavorite_cd else R.string.favorite_cd
                            ),
                            tint = if (show.isFavorite) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    IconButton(
                        onClick = { onEditCover(show) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_edit_cover_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = stringResource(R.string.search_cover_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_refresh_button"),
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.refresh_feed_cd),
                            )
                        }
                    }
                }
            }
        }

        item(key = "detail_hero") {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clickable { onEditCover(show) }
                                .testTag("detail_cover_art"),
                        ) {
                            PodcastArtwork(
                                url = show.artworkUrl,
                                contentDescription = show.title,
                                cornerRadius = 18.dp,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                contentColor = MaterialTheme.colorScheme.primary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ImageSearch,
                                    contentDescription = stringResource(R.string.search_cover_cd),
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(14.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = show.genre,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = show.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = show.author,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (show.description.isNotBlank()) {
                        Text(
                            text = show.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (show.isSubscribed) {
                            FilledTonalButton(
                                onClick = { onToggleSubscribe(show) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_subscribe_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdded,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.subscribed))
                            }
                        } else {
                            Button(
                                onClick = { onToggleSubscribe(show) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("detail_subscribe_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.subscribe))
                            }
                        }

                        if (state.episodes.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.episodes_count, state.episodes.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoading && state.episodes.isEmpty()) {
            item(key = "loading_feed") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.loading_episodes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (state.errorMessage != null && state.episodes.isEmpty()) {
            item(key = "feed_error") {
                EmptyStateCard(
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Podcasts,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(40.dp),
                        )
                    },
                    title = state.errorMessage,
                    body = "Verifique sua conexão e tente atualizar o feed RSS novamente.",
                    actionLabel = stringResource(R.string.error_retry),
                    onAction = onRefresh,
                )
            }
        }

        items(state.episodes, key = { it.id }, contentType = { "episode" }) { episode ->
            EpisodeRowCard(
                episode = episode,
                isCurrent = episode.id == currentPlayingId,
                isPlaying = isPlaying && episode.id == currentPlayingId,
                onPlayOrToggle = { onPlayOrToggle(episode) },
                onAddToQueue = { onAddToQueue(episode) },
                onRemoveFromQueue = null,
                onToggleFavorite = { onToggleFavoriteEpisode(episode) },
                onAddToPlaylist = { onAddToPlaylist(episode) },
            )
        }
    }
}


/**
 * Remove duplicatas da biblioteca local (ex.: o mesmo arquivo baixado de novo
 * como "Musica (1).m4a"). Mantem a copia sem o sufixo " (n)" quando existe.
 */
private val COPY_SUFFIX_REGEX = Regex("""\s*\(\d+\)\s*$""")
private val COPY_MARKER_REGEX = Regex("""\(\d+\)""")

private fun List<EpisodeItem>.dedupeLocalTracks(): List<EpisodeItem> {
    fun normalize(value: String): String =
        value.replace(COPY_SUFFIX_REGEX, "")
            .trim().lowercase()
    fun key(track: EpisodeItem): String =
        "${normalize(track.title)}|${normalize(track.podcastTitle)}|${(track.durationMs + 500) / 1000}"
    val seen = LinkedHashMap<String, EpisodeItem>()
    for (track in this) {
        val k = key(track)
        val current = seen[k]
        if (current == null) {
            seen[k] = track
        } else {
            val currentIsCopy = COPY_MARKER_REGEX.containsMatchIn(current.relativePath) ||
                COPY_SUFFIX_REGEX.containsMatchIn(current.title)
            val trackIsCopy = COPY_MARKER_REGEX.containsMatchIn(track.relativePath) ||
                COPY_SUFFIX_REGEX.containsMatchIn(track.title)
            if (currentIsCopy && !trackIsCopy) seen[k] = track
        }
    }
    return seen.values.toList()
}

@Composable
fun EpisodeRowCard(
    episode: EpisodeItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlayOrToggle: () -> Unit,
    onAddToQueue: (() -> Unit)?,
    onRemoveFromQueue: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showArtwork: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onMoveToAudiobooks: (() -> Unit)? = null,
    onMoveToPodcasts: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasMenuActions = onToggleFavorite != null || onAddToPlaylist != null ||
        onAddToQueue != null || onRemoveFromQueue != null ||
        onMoveToAudiobooks != null || onMoveToPodcasts != null

    Card(
        onClick = onPlayOrToggle,
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        // Sem sombra: desenhar elevação em cada linha pesa na rolagem.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("episode_card_${episode.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showArtwork) {
                    PodcastArtwork(
                        url = episode.effectiveArtworkUrl,
                        contentDescription = episode.title,
                        cornerRadius = 6.dp,
                        modifier = Modifier.size(52.dp),
                        targetSizePx = 192,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                        ),
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = episode.podcastTitle.trim()
                    if (subtitle.isNotBlank() || episode.isCompleted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            if (episode.isCompleted) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }

                if (isCurrent) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.pause_cd else R.string.play_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                if (episode.durationMs > 0L) {
                    Text(
                        text = formatDurationLabel(episode.durationMs),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                }

                if (hasMenuActions) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("episode_menu_${episode.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.more_options_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            if (onToggleFavorite != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(
                                                if (episode.isFavorite) R.string.unfavorite_cd else R.string.favorite_cd
                                            ),
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (episode.isFavorite) {
                                                Icons.Rounded.Favorite
                                            } else {
                                                Icons.Rounded.FavoriteBorder
                                            },
                                            contentDescription = null,
                                            tint = if (episode.isFavorite) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onToggleFavorite()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("favorite_episode_${episode.id}"),
                                )
                            }
                            if (onAddToPlaylist != null) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.add_to_playlist_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onAddToPlaylist()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("playlist_add_episode_${episode.id}"),
                                )
                            }
                            if (onAddToQueue != null) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.add_to_queue_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                            contentDescription = null,
                                            tint = if (episode.queuedOrder != null) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onAddToQueue()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("queue_episode_${episode.id}"),
                                )
                            }
                            if (onRemoveFromQueue != null) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.remove_from_queue_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveFromQueue()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_queue_${episode.id}"),
                                )
                            }
                            if (onMoveToAudiobooks != null) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.move_to_audiobooks_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Headphones,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveToAudiobooks()
                                    },
                                )
                            }
                            if (onMoveToPodcasts != null) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.move_to_podcasts_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Podcasts,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveToPodcasts()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (episode.savesPlaybackPosition && episode.positionMs > 2000L && !episode.isCompleted && episode.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { episode.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    icon()
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            FilledTonalButton(
                onClick = onAction,
                shape = CircleShape,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}
