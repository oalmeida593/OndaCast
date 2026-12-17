package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DeviceMediaOrganizer
import com.example.data.model.EpisodeItem
import com.example.ui.MediaOrganizerUiState
import com.example.ui.OrganizerFilter
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.formatDurationLabel

@Composable
fun OrganizerScreen(
    state: MediaOrganizerUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onScanDevice: () -> Unit,
    onSelectFilter: (OrganizerFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleTrackSelection: (String) -> Unit,
    onSelectAllVisible: (List<String>, Boolean) -> Unit,
    onClearSelection: () -> Unit,
    onSaveAudiobookFolder: (android.net.Uri) -> Unit,
    onSavePodcastFolder: (android.net.Uri) -> Unit,
    onSaveMusicFolder: (android.net.Uri) -> Unit,
    onMoveSelectedToAudiobookFolder: () -> Unit,
    onMoveSelectedToPodcastFolder: () -> Unit,
    onMoveSelectedToMusicFolder: () -> Unit,
    onMoveSelectedToCustomFolder: (android.net.Uri) -> Unit,
    onAutoOrganizeByDuration: () -> Unit,
    onPlayOrToggleTrack: (EpisodeItem) -> Unit,
    onToggleFavorite: (EpisodeItem) -> Unit,
    onAddToPlaylist: (EpisodeItem) -> Unit,
    onReclassifyToAudiobooks: (EpisodeItem) -> Unit,
    onReclassifyToPodcasts: (EpisodeItem) -> Unit,
    onDismissMessages: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var permissionDeniedNotice by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionDeniedNotice = false
            onScanDevice()
        } else {
            permissionDeniedNotice = true
        }
    }

    val audiobookFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onSaveAudiobookFolder(uri)
    }

    val podcastFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onSavePodcastFolder(uri)
    }

    val musicFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onSaveMusicFolder(uri)
    }

    val customMoveFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onMoveSelectedToCustomFolder(uri)
    }

    val triggerDeviceScan = {
        if (DeviceMediaOrganizer.hasAudioScanPermission(context)) {
            permissionDeniedNotice = false
            onScanDevice()
        } else {
            audioPermissionLauncher.launch(DeviceMediaOrganizer.requiredAudioScanPermission())
        }
    }

    val (audiobookCount, podcastCount, musicCount) = remember(state.allTracks) {
        var ab = 0
        var pod = 0
        var mus = 0
        for (t in state.allTracks) {
            when {
                t.isShortAudio -> mus++
                t.isAudiobookTrack -> ab++
                else -> pod++
            }
        }
        Triple(ab, pod, mus)
    }

    val visibleTracks = remember(state.allTracks, state.filter, state.searchQuery) {
        val byFilter = when (state.filter) {
            OrganizerFilter.ALL -> state.allTracks
            OrganizerFilter.AUDIOBOOK_LONG -> state.allTracks.filter { !it.isShortAudio && it.isAudiobookTrack }
            OrganizerFilter.PODCAST_LONG -> state.allTracks.filter { !it.isShortAudio && !it.isAudiobookTrack }
            OrganizerFilter.MUSIC_SHORT -> state.allTracks.filter { it.isShortAudio }
        }
        val query = state.searchQuery.trim().lowercase()
        if (query.isBlank()) {
            byFilter
        } else {
            byFilter.filter { track ->
                track.title.lowercase().contains(query) ||
                    track.podcastTitle.lowercase().contains(query) ||
                    track.description.lowercase().contains(query) ||
                    track.relativePath.lowercase().contains(query)
            }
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
        item(key = "organizer_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("organizer_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.organizer_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.organizer_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "organizer_scan_and_whatsapp_card") {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = triggerDeviceScan,
                        enabled = !state.isScanningDevice && !state.isMovingFiles,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("organizer_scan_device_button"),
                    ) {
                        if (state.isScanningDevice) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.organizer_scanning))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.TravelExplore,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.organizer_scan_device))
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                            val protectionLabel = buildString {
                                append(stringResource(R.string.organizer_whatsapp_hidden))
                                val notes = mutableListOf<String>()
                                if (state.excludedWhatsAppCount > 0) {
                                    notes.add("${state.excludedWhatsAppCount} WhatsApp")
                                }
                                if (state.excludedAppDownloadsCount > 0) {
                                    notes.add("${state.excludedAppDownloadsCount} apps de podcast")
                                }
                                if (notes.isNotEmpty()) {
                                    append(" (${notes.joinToString(", ")} protegidos)")
                                }
                            }
                            Text(
                                text = protectionLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    if (permissionDeniedNotice) {
                        Text(
                            text = stringResource(R.string.organizer_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (state.statusMessage != null || state.errorMessage != null) {
            item(key = "organizer_status_banner") {
                val isError = state.errorMessage != null
                Surface(
                    color = if (isError) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    },
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.errorMessage ?: state.statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismissMessages,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                            )
                        }
                    }
                }
            }
        }

        item(key = "organizer_system_folders_card") {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.organizer_system_folders_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    SystemFolderPickerRow(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        label = stringResource(R.string.organizer_audiobook_folder_label),
                        folderName = state.audiobookTargetFolder?.displayName,
                        onPick = { audiobookFolderPicker.launch(null) },
                        testTag = "organizer_pick_audiobook_folder",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    SystemFolderPickerRow(
                        icon = Icons.Rounded.Podcasts,
                        label = stringResource(R.string.organizer_podcast_folder_label),
                        folderName = state.podcastTargetFolder?.displayName,
                        onPick = { podcastFolderPicker.launch(null) },
                        testTag = "organizer_pick_podcast_folder",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    SystemFolderPickerRow(
                        icon = Icons.Rounded.MusicNote,
                        label = stringResource(R.string.organizer_music_folder_label),
                        folderName = state.musicTargetFolder?.displayName,
                        onPick = { musicFolderPicker.launch(null) },
                        testTag = "organizer_pick_music_folder",
                    )

                    FilledTonalButton(
                        onClick = onAutoOrganizeByDuration,
                        enabled = !state.isMovingFiles && !state.isScanningDevice && state.allTracks.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("organizer_auto_organize_button"),
                    ) {
                        if (state.isMovingFiles) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Movendo arquivos…")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.organizer_auto_organize))
                        }
                    }
                }
            }
        }

        if (state.allTracks.isEmpty()) {
            item(key = "organizer_empty") {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.organizer_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.organizer_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            item(key = "organizer_search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.search_clear_cd),
                                    )
                                }
                            }
                        },
                        placeholder = { Text(stringResource(R.string.organizer_search_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("organizer_search_input"),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "org_filter_all") {
                            FilterChip(
                                selected = state.filter == OrganizerFilter.ALL,
                                onClick = { onSelectFilter(OrganizerFilter.ALL) },
                                label = {
                                    Text("${stringResource(R.string.organizer_filter_all)} (${state.allTracks.size})")
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("organizer_filter_all"),
                            )
                        }
                        item(key = "org_filter_audiobooks") {
                            FilterChip(
                                selected = state.filter == OrganizerFilter.AUDIOBOOK_LONG,
                                onClick = { onSelectFilter(OrganizerFilter.AUDIOBOOK_LONG) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text("${stringResource(R.string.organizer_filter_audiobooks)} ($audiobookCount)")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("organizer_filter_audiobooks"),
                            )
                        }
                        item(key = "org_filter_podcasts") {
                            FilterChip(
                                selected = state.filter == OrganizerFilter.PODCAST_LONG,
                                onClick = { onSelectFilter(OrganizerFilter.PODCAST_LONG) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Podcasts,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text("${stringResource(R.string.organizer_filter_podcasts)} ($podcastCount)")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("organizer_filter_podcasts"),
                            )
                        }
                        item(key = "org_filter_music") {
                            FilterChip(
                                selected = state.filter == OrganizerFilter.MUSIC_SHORT,
                                onClick = { onSelectFilter(OrganizerFilter.MUSIC_SHORT) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text("${stringResource(R.string.organizer_filter_music)} ($musicCount)")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("organizer_filter_music"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val visibleIds = visibleTracks.map { it.id }
                        val allVisibleSelected = visibleIds.isNotEmpty() &&
                            visibleIds.all { it in state.selectedTrackIds }

                        Text(
                            text = if (state.selectedTrackIds.isNotEmpty()) {
                                "${state.selectedTrackIds.size} selecionado(s)"
                            } else {
                                "${visibleTracks.size} áudio(s)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { onSelectAllVisible(visibleIds, !allVisibleSelected) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Text(
                                    if (allVisibleSelected) {
                                        stringResource(R.string.batch_clear_all)
                                    } else {
                                        stringResource(R.string.batch_select_all)
                                    }
                                )
                            }
                            if (state.selectedTrackIds.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearSelection,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text(stringResource(R.string.cancel))
                                }
                            }
                        }
                    }
                }
            }

            if (state.selectedTrackIds.isNotEmpty()) {
                item(key = "organizer_move_actions") {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item(key = "move_btn_audiobooks") {
                                FilledTonalButton(
                                    onClick = onMoveSelectedToAudiobookFolder,
                                    enabled = !state.isMovingFiles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("organizer_move_audiobooks_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.organizer_move_audiobooks))
                                }
                            }
                            item(key = "move_btn_podcasts") {
                                FilledTonalButton(
                                    onClick = onMoveSelectedToPodcastFolder,
                                    enabled = !state.isMovingFiles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("organizer_move_podcasts_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.organizer_move_podcasts))
                                }
                            }
                            item(key = "move_btn_music") {
                                FilledTonalButton(
                                    onClick = onMoveSelectedToMusicFolder,
                                    enabled = !state.isMovingFiles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("organizer_move_music_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.organizer_move_music))
                                }
                            }
                            item(key = "move_btn_custom") {
                                OutlinedButton(
                                    onClick = { customMoveFolderPicker.launch(null) },
                                    enabled = !state.isMovingFiles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("organizer_move_custom_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.organizer_move_to_custom))
                                }
                            }
                        }
                    }
                }
            }

            items(
                items = visibleTracks,
                key = { "org_${it.id}" },
                contentType = { "org_track" },
            ) { track ->
                val reclassifyLabel = if (!track.isShortAudio) {
                    if (track.isAudiobookTrack) {
                        stringResource(R.string.move_to_podcasts_cd)
                    } else {
                        stringResource(R.string.move_to_audiobooks_cd)
                    }
                } else {
                    null
                }
                OrganizerTrackRow(
                    track = track,
                    isSelected = track.id in state.selectedTrackIds,
                    isCurrent = track.id == currentPlayingId,
                    isPlaying = isPlaying && track.id == currentPlayingId,
                    onToggleSelect = { onToggleTrackSelection(track.id) },
                    onPlayOrToggle = { onPlayOrToggleTrack(track) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onReclassifyLabel = reclassifyLabel,
                    onReclassify = if (!track.isShortAudio) {
                        {
                            if (track.isAudiobookTrack) {
                                onReclassifyToPodcasts(track)
                            } else {
                                onReclassifyToAudiobooks(track)
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun SystemFolderPickerRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    folderName: String?,
    onPick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = folderName ?: stringResource(R.string.organizer_folder_not_set),
                style = MaterialTheme.typography.bodySmall,
                color = if (folderName != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(
            onClick = onPick,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag),
        ) {
            Text(
                text = stringResource(R.string.organizer_pick_folder),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun OrganizerTrackRow(
    track: EpisodeItem,
    isSelected: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onToggleSelect: () -> Unit,
    onPlayOrToggle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onReclassifyLabel: String?,
    onReclassify: (() -> Unit)?,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val formattedDuration = remember(track.durationMs) {
        if (track.durationMs > 0L) formatDurationLabel(track.durationMs) else null
    }
    Card(
        onClick = onToggleSelect,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                isCurrent -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.24f)
                else -> MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = if (isSelected || isCurrent) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("organizer_track_${track.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.minimumInteractiveComponentSize(),
            )

            PodcastArtwork(
                url = track.effectiveArtworkUrl,
                contentDescription = track.title,
                cornerRadius = 10.dp,
                modifier = Modifier.size(44.dp),
                targetSizePx = 128,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val badgeContainer = when {
                        track.isShortAudio -> MaterialTheme.colorScheme.secondaryContainer
                        track.isAudiobookTrack -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                    val badgeTextColor = when {
                        track.isShortAudio -> MaterialTheme.colorScheme.onSecondaryContainer
                        track.isAudiobookTrack -> MaterialTheme.colorScheme.onTertiaryContainer
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    }
                    val badgeLabel = when {
                        track.isShortAudio -> "Música"
                        track.isAudiobookTrack -> "Audiolivro"
                        else -> "Podcast"
                    }
                    Surface(
                        color = badgeContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeTextColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (formattedDuration != null) {
                        Text(
                            text = formattedDuration,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val pathLabel = track.relativePath.ifBlank { track.podcastTitle }
                if (pathLabel.isNotBlank()) {
                    Text(
                        text = pathLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more_options_cd),
                        tint = if (track.isFavorite) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (menuExpanded) {
                    DropdownMenu(
                        expanded = true,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (track.isFavorite) R.string.unfavorite_cd else R.string.favorite_cd
                                    )
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (track.isFavorite) {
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
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_to_playlist_cd)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onAddToPlaylist()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                        if (onReclassifyLabel != null && onReclassify != null) {
                            DropdownMenuItem(
                                text = { Text(onReclassifyLabel) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onReclassify()
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                }
            }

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
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (isPlaying) R.string.pause_cd else R.string.play_cd),
                )
            }
        }
    }
}
