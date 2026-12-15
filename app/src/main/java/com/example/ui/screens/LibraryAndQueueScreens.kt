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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.example.R
import com.example.data.BatchFolderScanProgress
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PodcastShow
import com.example.ui.DetailUiState
import com.example.ui.LibraryFilter
import com.example.ui.components.BatchScanProgressBanner
import com.example.ui.components.FolderAutoMonitorCard
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.ThemeModeMenuButton
import com.example.ui.components.formatDurationLabel
import com.example.ui.theme.AppThemeMode

@Composable
fun LibraryScreen(
    localFolders: List<LocalFolderBook>,
    shortTracks: List<EpisodeItem>,
    subscribedShows: List<PodcastShow>,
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
    onOpenBatchImport: () -> Unit,
    onOpenFolder: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onPlayOrToggleEpisode: (EpisodeItem) -> Unit,
    onRemoveFromQueue: (String) -> Unit,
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        onClick = onOpenBatchImport,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val tabs = listOf(
                        LibraryFilter.AUDIOBOOKS to stringResource(R.string.library_tab_audiobooks),
                        LibraryFilter.MUSIC to stringResource(R.string.library_tab_music),
                        LibraryFilter.PODCASTS to stringResource(R.string.library_tab_podcasts),
                        LibraryFilter.QUEUE to stringResource(R.string.library_tab_queue),
                    )
                    tabs.forEach { (filter, label) ->
                        val selected = libraryFilter == filter
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                                .clickable { onSelectFilter(filter) }
                                .padding(top = 8.dp)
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
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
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
                if (localFolders.isNotEmpty()) {
                    item(key = "library_folder_auto_monitor") {
                        FolderAutoMonitorCard(
                            autoMonitorEnabled = autoMonitorEnabled,
                            isAutoSyncing = isAutoSyncingFolders,
                            isBatchScanning = isScanningFolders,
                            onToggleAutoMonitor = onToggleAutoMonitor,
                            onRescanAllFolders = onRescanAllFolders,
                        )
                    }
                    items(localFolders, key = { "lib_folder_${it.treeUri}" }) { folder ->
                        LocalFolderCard(
                            folder = folder,
                            onOpen = { onOpenFolder(folder) },
                            onResume = { onResumeFolder(folder) },
                        )
                    }
                } else if (!isScanningFolders) {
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
                            actionLabel = stringResource(R.string.add_multiple_folders_button),
                            onAction = onOpenBatchImport,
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
                            actionLabel = stringResource(R.string.add_multiple_folders_button),
                            onAction = onOpenBatchImport,
                        )
                    }
                } else {
                    items(shortTracks, key = { "lib_short_${it.id}" }) { track ->
                        EpisodeRowCard(
                            episode = track,
                            isCurrent = track.id == currentPlayingId,
                            isPlaying = isPlaying && track.id == currentPlayingId,
                            onPlayOrToggle = { onPlayOrToggleEpisode(track) },
                            onAddToQueue = null,
                            onRemoveFromQueue = null,
                        )
                    }
                }
            }

            LibraryFilter.PODCASTS -> {
                if (subscribedShows.isNotEmpty()) {
                    items(subscribedShows, key = { it.feedUrl }) { show ->
                        PodcastShowCard(
                            show = show,
                            onClick = { onOpenShow(show) },
                            onToggleSubscribe = { onToggleSubscribe(show) },
                        )
                    }
                } else {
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
                            title = stringResource(R.string.library_empty_title),
                            body = stringResource(R.string.library_empty_body),
                            actionLabel = stringResource(R.string.tab_discover),
                            onAction = onGoDiscover,
                        )
                    }
                }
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
                        items(queuedEpisodes, key = { "lib_q_${it.id}" }) { episode ->
                            EpisodeRowCard(
                                episode = episode,
                                isCurrent = episode.id == currentPlayingId,
                                isPlaying = isPlaying && episode.id == currentPlayingId,
                                onPlayOrToggle = { onPlayOrToggleEpisode(episode) },
                                onAddToQueue = null,
                                onRemoveFromQueue = { onRemoveFromQueue(episode.id) },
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
                        items(inProgressEpisodes, key = { "lib_p_${it.id}" }) { episode ->
                            EpisodeRowCard(
                                episode = episode,
                                isCurrent = episode.id == currentPlayingId,
                                isPlaying = isPlaying && episode.id == currentPlayingId,
                                onPlayOrToggle = { onPlayOrToggleEpisode(episode) },
                                onAddToQueue = null,
                                onRemoveFromQueue = null,
                            )
                        }
                    }
                }
            }
        }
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
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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

                items(queuedEpisodes, key = { "q_${it.id}" }) { episode ->
                    EpisodeRowCard(
                        episode = episode,
                        isCurrent = episode.id == currentPlayingId,
                        isPlaying = isPlaying && episode.id == currentPlayingId,
                        onPlayOrToggle = { onPlayOrToggle(episode) },
                        onAddToQueue = null,
                        onRemoveFromQueue = { onRemoveFromQueue(episode.id) },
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

                items(inProgressEpisodes, key = { "p_${it.id}" }) { episode ->
                    EpisodeRowCard(
                        episode = episode,
                        isCurrent = episode.id == currentPlayingId,
                        isPlaying = isPlaying && episode.id == currentPlayingId,
                        onPlayOrToggle = { onPlayOrToggle(episode) },
                        onAddToQueue = null,
                        onRemoveFromQueue = null,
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
    onToggleSubscribe: (PodcastShow) -> Unit,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onAddToQueue: (EpisodeItem) -> Unit,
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
                        PodcastArtwork(
                            url = show.artworkUrl,
                            contentDescription = show.title,
                            cornerRadius = 18.dp,
                            modifier = Modifier.size(96.dp),
                        )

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

        items(state.episodes, key = { it.id }) { episode ->
            EpisodeRowCard(
                episode = episode,
                isCurrent = episode.id == currentPlayingId,
                isPlaying = isPlaying && episode.id == currentPlayingId,
                onPlayOrToggle = { onPlayOrToggle(episode) },
                onAddToQueue = { onAddToQueue(episode) },
                onRemoveFromQueue = null,
            )
        }
    }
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
) {
    Card(
        onClick = onPlayOrToggle,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = onPlayOrToggle,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isCurrent) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("episode_play_${episode.id}"),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.pause_cd else R.string.play_cd),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (episode.pubDate.isNotBlank()) {
                            Text(
                                text = episode.pubDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (episode.durationMs > 0L) {
                            Text(
                                text = "• ${formatDurationLabel(episode.durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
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

                if (onAddToQueue != null) {
                    IconButton(
                        onClick = onAddToQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("queue_episode_${episode.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = stringResource(R.string.add_to_queue_cd),
                            tint = if (episode.queuedOrder != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                if (onRemoveFromQueue != null) {
                    IconButton(
                        onClick = onRemoveFromQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("remove_queue_${episode.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.remove_from_queue_cd),
                        )
                    }
                }
            }

            if (episode.description.isNotBlank()) {
                Text(
                    text = episode.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (episode.positionMs > 2000L && !episode.isCompleted && episode.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { episode.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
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
