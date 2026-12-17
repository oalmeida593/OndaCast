package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.ui.AudiobooksUiState
import com.example.ui.LocalAudioFilter
import com.example.ui.LocalFolderDetailUiState
import com.example.ui.components.BatchScanProgressBanner
import com.example.ui.components.FolderAutoMonitorCard
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.ThemeModeChip
import com.example.ui.components.formatDurationLabel
import com.example.ui.theme.AppThemeMode

@Composable
fun AudiobooksScreen(
    state: AudiobooksUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    isBatteryOptimizationIgnored: Boolean,
    onPickFolder: () -> Unit,
    onSelectFilter: (LocalAudioFilter) -> Unit,
    onResumeMostRecent: () -> Unit,
    onOpenFolder: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onPlayOrToggleTrack: (EpisodeItem) -> Unit,
    onToggleAutoMonitor: (Boolean) -> Unit,
    onRescanAllFolders: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismissStatus: () -> Unit,
    onDismissError: () -> Unit,
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val audiobookFolders = remember(state.folders) { state.folders.filter { it.audiobookTrackCount > 0 } }
    val showResumeCard = state.mostRecentTrack != null && state.filter != LocalAudioFilter.MUSIC_SHORT

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "audiobooks_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.audiobooks_title),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.audiobooks_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Button(
                    onClick = onPickFolder,
                    shape = CircleShape,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("add_local_folder_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.add_multiple_folders_button),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        item(key = "local_filter_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "chip_audiobooks") {
                    FilterChip(
                        selected = state.filter == LocalAudioFilter.AUDIOBOOKS,
                        onClick = { onSelectFilter(LocalAudioFilter.AUDIOBOOKS) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(text = stringResource(R.string.filter_audiobooks_10m))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filter_chip_audiobooks"),
                    )
                }

                item(key = "chip_music_short") {
                    val countSuffix = if (state.shortTracks.isNotEmpty()) " (${state.shortTracks.size})" else ""
                    FilterChip(
                        selected = state.filter == LocalAudioFilter.MUSIC_SHORT,
                        onClick = { onSelectFilter(LocalAudioFilter.MUSIC_SHORT) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(text = "${stringResource(R.string.filter_music_short)}$countSuffix")
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filter_chip_music_short"),
                    )
                }

                item(key = "chip_all") {
                    FilterChip(
                        selected = state.filter == LocalAudioFilter.ALL,
                        onClick = { onSelectFilter(LocalAudioFilter.ALL) },
                        label = {
                            Text(text = stringResource(R.string.filter_all_local))
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filter_chip_all"),
                    )
                }

                item(key = "chip_theme") {
                    ThemeModeChip(
                        themeMode = themeMode,
                        onSelectThemeMode = onSelectThemeMode,
                    )
                }

                item(key = "chip_battery_protection") {
                    FilterChip(
                        selected = isBatteryOptimizationIgnored,
                        onClick = onOpenBatterySettings,
                        leadingIcon = {
                            Icon(
                                imageVector = if (isBatteryOptimizationIgnored) {
                                    Icons.Rounded.VerifiedUser
                                } else {
                                    Icons.Rounded.BatteryAlert
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    if (isBatteryOptimizationIgnored) {
                                        R.string.battery_protection_chip_ok
                                    } else {
                                        R.string.battery_protection_chip_alert
                                    }
                                )
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("audiobooks_battery_chip"),
                    )
                }
            }
        }

        if (state.isScanning || state.scanError != null || state.importStatusMessage != null) {
            item(key = "batch_scan_banner") {
                BatchScanProgressBanner(
                    isScanning = state.isScanning,
                    batchProgress = state.batchProgress,
                    statusMessage = state.importStatusMessage,
                    errorMessage = state.scanError,
                    onDismissStatus = onDismissStatus,
                    onDismissError = onDismissError,
                )
            }
        }

        if (state.folders.isNotEmpty()) {
            item(key = "folder_auto_monitor_card") {
                FolderAutoMonitorCard(
                    autoMonitorEnabled = state.autoMonitorEnabled,
                    isAutoSyncing = state.isAutoSyncing,
                    isBatchScanning = state.isScanning,
                    onToggleAutoMonitor = onToggleAutoMonitor,
                    onRescanAllFolders = onRescanAllFolders,
                )
            }
        }

        if (showResumeCard) {
            item(key = "resume_hero_card") {
                ResumeAudiobookHeroCard(
                    track = state.mostRecentTrack,
                    isActivePlaying = isPlaying && state.mostRecentTrack.id == currentPlayingId,
                    onResumeClick = onResumeMostRecent,
                )
            }
        }

        if (state.folders.isEmpty() && !state.isScanning) {
            item(key = "audiobooks_empty") {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = CircleShape,
                        ) {
                            Box(modifier = Modifier.padding(18.dp)) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.audiobooks_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.audiobooks_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        FilledTonalButton(
                            onClick = onPickFolder,
                            shape = CircleShape,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("empty_pick_folder_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.add_multiple_folders_button))
                        }
                    }
                }
            }
        } else {
            when (state.filter) {
                LocalAudioFilter.AUDIOBOOKS -> {
                    if (audiobookFolders.isNotEmpty()) {
                        item(key = "folders_section_title") {
                            Text(
                                text = stringResource(R.string.audiobooks_folders_section),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        items(audiobookFolders, key = { it.treeUri }, contentType = { "folder" }) { folder ->
                            LocalFolderCard(
                                folder = folder,
                                onOpen = { onOpenFolder(folder) },
                                onResume = { onResumeFolder(folder) },
                            )
                        }
                    } else if (!state.isScanning) {
                        item(key = "only_short_hint") {
                            Surface(
                                onClick = { onSelectFilter(LocalAudioFilter.MUSIC_SHORT) },
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.only_short_in_audiobooks_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }
                }

                LocalAudioFilter.MUSIC_SHORT -> {
                    item(key = "short_tracks_header") {
                        Text(
                            text = stringResource(R.string.short_tracks_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    if (state.shortTracks.isEmpty()) {
                        item(key = "short_tracks_empty") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.short_tracks_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(state.shortTracks, key = { "short_${it.id}" }, contentType = { "episode" }) { track ->
                            EpisodeRowCard(
                                episode = track,
                                isCurrent = track.id == currentPlayingId,
                                isPlaying = isPlaying && track.id == currentPlayingId,
                                onPlayOrToggle = { onPlayOrToggleTrack(track) },
                                onAddToQueue = null,
                                onRemoveFromQueue = null,
                            )
                        }
                    }
                }

                LocalAudioFilter.ALL -> {
                    item(key = "all_folders_title") {
                        Text(
                            text = stringResource(R.string.audiobooks_folders_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(state.folders, key = { it.treeUri }, contentType = { "folder" }) { folder ->
                        LocalFolderCard(
                            folder = folder,
                            onOpen = { onOpenFolder(folder) },
                            onResume = { onResumeFolder(folder) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumeAudiobookHeroCard(
    track: EpisodeItem,
    isActivePlaying: Boolean,
    onResumeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onResumeClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        ),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("resume_last_audiobook_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.resume_card_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PodcastArtwork(
                    url = track.effectiveArtworkUrl,
                    contentDescription = track.podcastTitle,
                    cornerRadius = 16.dp,
                    modifier = Modifier.size(72.dp),
                targetSizePx = 256,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = track.podcastTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val posText = formatDurationLabel(track.positionMs)
                    val totalText = if (track.durationMs > 0L) " / ${formatDurationLabel(track.durationMs)}" else ""
                    Text(
                        text = "${stringResource(R.string.stopped_at_label, posText)}$totalText",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (track.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { track.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                )
            }

            Button(
                onClick = onResumeClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("resume_last_audiobook_button"),
            ) {
                Icon(
                    imageVector = if (isActivePlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isActivePlaying) "Pausar reprodução" else stringResource(R.string.resume_now_button),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun LocalFolderCard(
    folder: LocalFolderBook,
    onOpen: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("local_folder_${folder.title}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodcastArtwork(
                url = folder.coverUri,
                contentDescription = folder.title,
                cornerRadius = 14.dp,
                modifier = Modifier.size(72.dp),
                targetSizePx = 192,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = folder.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = folder.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val primaryCount = if (folder.audiobookTrackCount > 0) {
                        "${folder.audiobookTrackCount} cap."
                    } else {
                        "${folder.trackCount} faixas"
                    }
                    Text(
                        text = primaryCount,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    if (folder.shortTrackCount > 0) {
                        Text(
                            text = "• ${folder.shortTrackCount} músicas (<10m)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (folder.lastPlayedAt > 0L && !folder.lastTrackTitle.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = folder.lastTrackTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            FilledIconButton(
                onClick = onResume,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("resume_folder_${folder.title}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.resume_now_button),
                )
            }
        }
    }
}

@Composable
fun LocalFolderDetailScreen(
    state: LocalFolderDetailUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onSelectFilter: (LocalAudioFilter) -> Unit,
    onEditCover: (LocalFolderBook) -> Unit,
    onToggleFavoriteFolder: (LocalFolderBook) -> Unit,
    onRescan: (LocalFolderBook) -> Unit,
    onRemove: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onToggleFavoriteTrack: (EpisodeItem) -> Unit,
    onAddToPlaylist: (EpisodeItem) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val folder = state.folder ?: return
    val savedTrack = remember(state.tracks, folder.lastTrackId) {
        state.tracks.firstOrNull { it.id == folder.lastTrackId }
            ?: state.tracks.firstOrNull { !it.isShortAudio }
            ?: state.tracks.firstOrNull()
    }

    val filteredTracks = remember(state.tracks, state.filter) {
        when (state.filter) {
            LocalAudioFilter.AUDIOBOOKS -> state.tracks.filter { !it.isShortAudio }
            LocalAudioFilter.MUSIC_SHORT -> state.tracks.filter { it.isShortAudio }
            LocalAudioFilter.ALL -> state.tracks
        }
    }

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
        item(key = "folder_detail_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("folder_detail_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_cd),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onToggleFavoriteFolder(folder) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("folder_detail_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (folder.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(
                                if (folder.isFavorite) R.string.unfavorite_cd else R.string.favorite_cd
                            ),
                            tint = if (folder.isFavorite) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    IconButton(
                        onClick = { onEditCover(folder) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("folder_detail_cover_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = stringResource(R.string.search_cover_cd),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    IconButton(
                        onClick = { onRescan(folder) },
                        enabled = !state.isScanning,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("folder_detail_rescan_button"),
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.rescan_folder_cd),
                            )
                        }
                    }

                    IconButton(
                        onClick = { onRemove(folder) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("folder_detail_remove_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.remove_folder_cd),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "folder_detail_hero") {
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
                                .clickable { onEditCover(folder) }
                                .testTag("folder_detail_cover_art"),
                        ) {
                            PodcastArtwork(
                                url = folder.coverUri,
                                contentDescription = folder.title,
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
                            Text(
                                text = folder.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = folder.author,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${stringResource(R.string.chapters_count, folder.trackCount)} • ${formatDurationLabel(folder.totalDurationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    if (savedTrack != null) {
                        val resumeText = if (savedTrack.positionMs > 1000L && !savedTrack.isCompleted) {
                            "Continuar: ${savedTrack.title} (${formatDurationLabel(savedTrack.positionMs)})"
                        } else {
                            "Ouvir: ${savedTrack.title}"
                        }
                        Button(
                            onClick = { onResumeFolder(folder) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("folder_detail_resume_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = resumeText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (folder.audiobookTrackCount > 0 && folder.shortTrackCount > 0) {
            item(key = "folder_detail_filter_row") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "detail_chip_audiobooks") {
                        FilterChip(
                            selected = state.filter == LocalAudioFilter.AUDIOBOOKS,
                            onClick = { onSelectFilter(LocalAudioFilter.AUDIOBOOKS) },
                            label = { Text("Capítulos 10+ min (${folder.audiobookTrackCount})") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    item(key = "detail_chip_short") {
                        FilterChip(
                            selected = state.filter == LocalAudioFilter.MUSIC_SHORT,
                            onClick = { onSelectFilter(LocalAudioFilter.MUSIC_SHORT) },
                            label = { Text("Músicas < 10 min (${folder.shortTrackCount})") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                    item(key = "detail_chip_all") {
                        FilterChip(
                            selected = state.filter == LocalAudioFilter.ALL,
                            onClick = { onSelectFilter(LocalAudioFilter.ALL) },
                            label = { Text("Todos (${folder.trackCount})") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }
        }

        items(filteredTracks, key = { it.id }, contentType = { "episode" }) { track ->
            EpisodeRowCard(
                episode = track,
                isCurrent = track.id == currentPlayingId,
                isPlaying = isPlaying && track.id == currentPlayingId,
                onPlayOrToggle = { onPlayOrToggle(track) },
                onAddToQueue = null,
                onRemoveFromQueue = null,
                showArtwork = track.isShortAudio,
                onToggleFavorite = { onToggleFavoriteTrack(track) },
                onAddToPlaylist = { onAddToPlaylist(track) },
            )
        }
    }
}
