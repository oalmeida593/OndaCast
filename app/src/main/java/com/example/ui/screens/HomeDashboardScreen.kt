package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PodcastShow
import com.example.ui.AudiobooksUiState
import com.example.ui.LibraryFilter
import com.example.ui.components.BatchScanProgressBanner
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.formatDurationLabel
import com.example.ui.theme.TileAudiobooksEnd
import com.example.ui.theme.TileAudiobooksStart
import com.example.ui.theme.TileContentColor
import com.example.ui.theme.TileFavoritesEnd
import com.example.ui.theme.TileFavoritesStart
import com.example.ui.theme.TileMusicEnd
import com.example.ui.theme.TileMusicStart
import com.example.ui.theme.TilePlaylistsEnd
import com.example.ui.theme.TilePlaylistsStart
import com.example.ui.theme.TilePodcastsEnd
import com.example.ui.theme.TilePodcastsStart
import com.example.ui.theme.TileQueueEnd
import com.example.ui.theme.TileQueueStart

@Composable
fun HomeDashboardScreen(
    audiobooksState: AudiobooksUiState,
    featuredShows: List<PodcastShow>,
    audiobooksCount: Int,
    podcastsCount: Int,
    playlistsCount: Int,
    favoritesCount: Int,
    queueCount: Int,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOrganizer: () -> Unit,
    onOpenBatchImport: () -> Unit,
    onOpenLibrarySection: (LibraryFilter) -> Unit,
    onResumeMostRecent: () -> Unit,
    onPlayHighlight: () -> Unit,
    onOpenFolder: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onDismissStatus: () -> Unit,
    onDismissError: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val audiobookFolders = remember(audiobooksState.folders) {
        audiobooksState.folders.filter { it.audiobookTrackCount > 0 }
    }
    val recentTrack = audiobooksState.mostRecentTrack
    val topFolder = remember(audiobookFolders, audiobooksState.folders) {
        audiobookFolders.firstOrNull() ?: audiobooksState.folders.firstOrNull()
    }
    val highlightShow = remember(featuredShows) { featuredShows.firstOrNull() }
    val previewFolders = remember(audiobooksState.folders) { audiobooksState.folders.take(10) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "home_top_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.tab_settings),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        item(key = "home_search_pill") {
            Surface(
                onClick = onOpenSearch,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("home_search_pill"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.home_search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (audiobooksState.isScanning ||
            audiobooksState.scanError != null ||
            audiobooksState.importStatusMessage != null
        ) {
            item(key = "home_scan_banner") {
                BatchScanProgressBanner(
                    isScanning = audiobooksState.isScanning,
                    batchProgress = audiobooksState.batchProgress,
                    statusMessage = audiobooksState.importStatusMessage,
                    errorMessage = audiobooksState.scanError,
                    onDismissStatus = onDismissStatus,
                    onDismissError = onDismissError,
                )
            }
        }

        item(key = "home_collections") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.home_collections_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CollectionTileCard(
                        title = stringResource(R.string.collection_audiobooks),
                        count = audiobookFolders.size + audiobooksCount,
                        icon = Icons.Rounded.Headphones,
                        gradientColors = listOf(TileAudiobooksStart, TileAudiobooksEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.AUDIOBOOKS) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_audiobooks"),
                    )
                    CollectionTileCard(
                        title = stringResource(R.string.collection_music),
                        count = audiobooksState.shortTracks.size,
                        icon = Icons.Rounded.MusicNote,
                        gradientColors = listOf(TileMusicStart, TileMusicEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.MUSIC) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_music"),
                    )
                    CollectionTileCard(
                        title = stringResource(R.string.collection_podcasts),
                        count = podcastsCount,
                        icon = Icons.Rounded.Podcasts,
                        gradientColors = listOf(TilePodcastsStart, TilePodcastsEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.PODCASTS) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_podcasts"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CollectionTileCard(
                        title = stringResource(R.string.collection_playlists),
                        count = playlistsCount,
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        gradientColors = listOf(TilePlaylistsStart, TilePlaylistsEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.PLAYLISTS) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_playlists"),
                    )
                    CollectionTileCard(
                        title = stringResource(R.string.collection_favorites),
                        count = favoritesCount,
                        icon = Icons.Rounded.Favorite,
                        gradientColors = listOf(TileFavoritesStart, TileFavoritesEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.FAVORITES) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_favorites"),
                    )
                    CollectionTileCard(
                        title = stringResource(R.string.collection_queue),
                        count = queueCount,
                        icon = Icons.Rounded.Star,
                        gradientColors = listOf(TileQueueStart, TileQueueEnd),
                        onClick = { onOpenLibrarySection(LibraryFilter.QUEUE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("collection_tile_queue"),
                    )
                }
            }
        }

        item(key = "home_featured_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val isLocalFeatured = recentTrack != null || topFolder != null
                SectionHeaderRow(
                    title = stringResource(
                        when {
                            recentTrack != null -> R.string.continue_listening_title
                            topFolder != null -> R.string.home_featured_title
                            else -> R.string.featured_section
                        }
                    ),
                    actionLabel = stringResource(R.string.home_see_all),
                    onAction = {
                        onOpenLibrarySection(
                            if (isLocalFeatured) LibraryFilter.AUDIOBOOKS else LibraryFilter.PODCASTS
                        )
                    },
                )

                when {
                    recentTrack != null -> {
                        FeaturedListenCard(
                            artworkUrl = recentTrack.effectiveArtworkUrl,
                            title = recentTrack.podcastTitle,
                            subtitle = recentTrack.title,
                            metaLabel = if (recentTrack.durationMs > 0L) {
                                stringResource(R.string.stopped_at_label, formatDurationLabel(recentTrack.positionMs))
                            } else {
                                null
                            },
                            progressFraction = if (recentTrack.durationMs > 0L) recentTrack.progressFraction else null,
                            isPlayingNow = isPlaying && recentTrack.id == currentPlayingId,
                            onAction = onResumeMostRecent,
                            onCardClick = onResumeMostRecent,
                        )
                    }

                    topFolder != null -> {
                        FeaturedListenCard(
                            artworkUrl = topFolder.coverUri,
                            title = topFolder.title,
                            subtitle = topFolder.author,
                            metaLabel = stringResource(R.string.chapters_count, topFolder.trackCount),
                            progressFraction = null,
                            isPlayingNow = false,
                            onAction = { onResumeFolder(topFolder) },
                            onCardClick = { onOpenFolder(topFolder) },
                        )
                    }

                    highlightShow != null -> {
                        FeaturedListenCard(
                            artworkUrl = highlightShow.artworkUrl,
                            title = highlightShow.title,
                            subtitle = highlightShow.author,
                            metaLabel = highlightShow.genre,
                            progressFraction = null,
                            isPlayingNow = false,
                            onAction = onPlayHighlight,
                            onCardClick = { onOpenShow(highlightShow) },
                        )
                    }
                }
            }
        }

        item(key = "home_organizer_card") {
            Card(
                onClick = onOpenOrganizer,
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_organizer_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = CircleShape,
                    ) {
                        Box(modifier = Modifier.padding(10.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.TravelExplore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_organizer_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.home_organizer_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.home_organizer_title),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (audiobooksState.folders.isNotEmpty()) {
            item(key = "home_local_folders_carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeaderRow(
                        title = stringResource(R.string.audiobooks_folders_section),
                        actionLabel = stringResource(R.string.add_multiple_folders_button),
                        onAction = onOpenBatchImport,
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(
                            items = previewFolders,
                            key = { "home_folder_${it.treeUri}" },
                            contentType = { "home_folder" },
                        ) { folder ->
                            CompactSquareCoverCard(
                                title = folder.title,
                                subtitle = if (folder.audiobookTrackCount > 0) {
                                    "${folder.audiobookTrackCount} cap."
                                } else {
                                    "${folder.trackCount} faixas"
                                },
                                artworkUrl = folder.coverUri,
                                onClick = { onOpenFolder(folder) },
                            )
                        }
                    }
                }
            }
        }

        if (featuredShows.isNotEmpty()) {
            item(key = "home_podcasts_carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeaderRow(
                        title = stringResource(R.string.home_radios_podcasts_title),
                        actionLabel = stringResource(R.string.home_see_all),
                        onAction = onOpenSearch,
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(
                            items = featuredShows,
                            key = { "home_show_${it.feedUrl}" },
                            contentType = { "home_show" },
                        ) { show ->
                            CompactSquareCoverCard(
                                title = show.title,
                                subtitle = show.genre,
                                artworkUrl = show.artworkUrl,
                                onClick = { onOpenShow(show) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun FeaturedListenCard(
    artworkUrl: String,
    title: String,
    subtitle: String,
    metaLabel: String?,
    progressFraction: Float?,
    isPlayingNow: Boolean,
    onAction: () -> Unit,
    onCardClick: () -> Unit,
) {
    Card(
        onClick = onCardClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_featured_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PodcastArtwork(
                    url = artworkUrl,
                    contentDescription = title,
                    cornerRadius = 16.dp,
                    modifier = Modifier.size(106.dp),
                targetSizePx = 384,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!metaLabel.isNullOrBlank()) {
                        Text(
                            text = metaLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onAction,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_featured_play_button"),
                    ) {
                        Icon(
                            imageVector = if (isPlayingNow) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPlayingNow) {
                                stringResource(R.string.pause_cd)
                            } else {
                                stringResource(R.string.home_listen_now)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            if (progressFraction != null && progressFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                )
            }
        }
    }
}

@Composable
private fun CollectionTileCard(
    title: String,
    count: Int,
    icon: ImageVector,
    gradientColors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(gradientColors))
            .clickable(onClick = onClick)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Surface(
                color = TileContentColor.copy(alpha = 0.2f),
                shape = CircleShape,
            ) {
                Box(modifier = Modifier.padding(8.dp)) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = TileContentColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TileContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "($count)",
                style = MaterialTheme.typography.labelSmall,
                color = TileContentColor.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
private fun CompactSquareCoverCard(
    title: String,
    subtitle: String,
    artworkUrl: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(114.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PodcastArtwork(
            url = artworkUrl,
            contentDescription = title,
            cornerRadius = 16.dp,
            modifier = Modifier.size(114.dp),
            targetSizePx = 224,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
