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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import com.example.ui.PlaylistDetailUiState
import com.example.ui.components.CreateOrRenamePlaylistDialog
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.formatDurationLabel

fun LazyListScope.playlistsLibraryItems(
    playlists: List<PlaylistItem>,
    onOpenCreateDialog: () -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onPlayPlaylist: (PlaylistItem) -> Unit,
    onDeletePlaylist: (String) -> Unit,
) {
    item(key = "playlists_top_action") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library_tab_playlists),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            FilledTonalButton(
                onClick = onOpenCreateDialog,
                shape = CircleShape,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("library_create_playlist_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.playlist_create_button))
            }
        }
    }

    if (playlists.isEmpty()) {
        item(key = "playlists_empty_card") {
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
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.playlist_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.playlist_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalButton(
                        onClick = onOpenCreateDialog,
                        shape = CircleShape,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text(text = stringResource(R.string.playlist_create_button))
                    }
                }
            }
        }
    } else {
        items(playlists, key = { "pl_${it.id}" }, contentType = { "playlist_summary" }) { playlist ->
            PlaylistSummaryCard(
                playlist = playlist,
                onOpen = { onOpenPlaylist(playlist) },
                onPlay = { onPlayPlaylist(playlist) },
                onDelete = { onDeletePlaylist(playlist.id) },
            )
        }
    }
}

@Composable
private fun PlaylistSummaryCard(
    playlist: PlaylistItem,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val durText = remember(playlist.totalDurationMs) {
        if (playlist.totalDurationMs > 0L) " • ${formatDurationLabel(playlist.totalDurationMs)}" else ""
    }
    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist_card_${playlist.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PodcastArtwork(
                url = playlist.coverUri,
                contentDescription = playlist.name,
                cornerRadius = 14.dp,
                modifier = Modifier.size(64.dp),
                targetSizePx = 192,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playlist.description.isNotBlank()) {
                    Text(
                        text = playlist.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${playlist.trackCount} faixas$durText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Excluir playlist",
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            if (playlist.trackCount > 0) {
                FilledIconButton(
                    onClick = onPlay,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.playlist_play_all),
                    )
                }
            }
        }
    }
}

fun LazyListScope.favoritesLibraryItems(
    favoriteEpisodes: List<EpisodeItem>,
    favoriteFolders: List<LocalFolderBook>,
    favoritePodcasts: List<PodcastShow>,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onPlayOrToggleEpisode: (EpisodeItem) -> Unit,
    onToggleEpisodeFavorite: (EpisodeItem) -> Unit,
    onAddToPlaylist: (EpisodeItem) -> Unit,
    onOpenFolder: (LocalFolderBook) -> Unit,
    onResumeFolder: (LocalFolderBook) -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onToggleSubscribe: (PodcastShow) -> Unit,
) {
    if (favoriteEpisodes.isEmpty() && favoriteFolders.isEmpty() && favoritePodcasts.isEmpty()) {
        item(key = "favorites_empty_card") {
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
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        shape = CircleShape,
                    ) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.favorites_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.favorites_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    if (favoriteEpisodes.isNotEmpty()) {
        item(key = "fav_episodes_header") {
            Text(
                text = "Faixas & episódios favoritos (${favoriteEpisodes.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        items(favoriteEpisodes, key = { "fav_ep_${it.id}" }, contentType = { "episode" }) { episode ->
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

    if (favoriteFolders.isNotEmpty()) {
        item(key = "fav_folders_header") {
            Text(
                text = "Pastas favoritas (${favoriteFolders.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        items(favoriteFolders, key = { "fav_fold_${it.treeUri}" }, contentType = { "folder" }) { folder ->
            LocalFolderCard(
                folder = folder,
                onOpen = { onOpenFolder(folder) },
                onResume = { onResumeFolder(folder) },
            )
        }
    }

    if (favoritePodcasts.isNotEmpty()) {
        item(key = "fav_podcasts_header") {
            Text(
                text = "Podcasts favoritos (${favoritePodcasts.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        items(favoritePodcasts, key = { "fav_pod_${it.feedUrl}" }, contentType = { "podcast_show" }) { show ->
            PodcastShowCard(
                show = show,
                onClick = { onOpenShow(show) },
                onToggleSubscribe = { onToggleSubscribe(show) },
            )
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    state: PlaylistDetailUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlayAll: (PlaylistItem) -> Unit,
    onRenamePlaylist: (playlistId: String, name: String, description: String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onPlayOrToggle: (EpisodeItem) -> Unit,
    onRemoveFromPlaylist: (playlistId: String, episodeId: String) -> Unit,
    onToggleFavorite: (EpisodeItem) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val playlist = state.playlist ?: return
    var showRenameDialog by remember { mutableStateOf(false) }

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
        item(key = "playlist_detail_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("playlist_detail_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_cd),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.playlist_rename_title),
                        )
                    }
                    IconButton(
                        onClick = { onDeletePlaylist(playlist.id) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Excluir playlist",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "playlist_detail_hero") {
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
                            url = playlist.coverUri,
                            contentDescription = playlist.name,
                            cornerRadius = 18.dp,
                            modifier = Modifier.size(84.dp),
                        targetSizePx = 288,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (playlist.description.isNotBlank()) {
                                Text(
                                    text = playlist.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${state.tracks.size} faixas • ${formatDurationLabel(playlist.totalDurationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    if (state.tracks.isNotEmpty()) {
                        Button(
                            onClick = { onPlayAll(playlist) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("playlist_play_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.playlist_play_all))
                        }
                    }
                }
            }
        }

        if (state.tracks.isEmpty()) {
            item(key = "playlist_tracks_empty") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.playlist_tracks_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(state.tracks, key = { "pl_track_${it.id}" }, contentType = { "episode" }) { track ->
                EpisodeRowCard(
                    episode = track,
                    isCurrent = track.id == currentPlayingId,
                    isPlaying = isPlaying && track.id == currentPlayingId,
                    onPlayOrToggle = { onPlayOrToggle(track) },
                    onAddToQueue = null,
                    onRemoveFromQueue = { onRemoveFromPlaylist(playlist.id, track.id) },
                    showArtwork = true,
                    onToggleFavorite = { onToggleFavorite(track) },
                )
            }
        }
    }

    if (showRenameDialog) {
        CreateOrRenamePlaylistDialog(
            initialPlaylist = playlist,
            onConfirm = { name, desc ->
                onRenamePlaylist(playlist.id, name, desc)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }
}
