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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import com.example.ui.theme.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.LocalFolderBook
import com.example.data.model.PodcastShow
import com.example.data.remote.RadioStation
import com.example.ui.DiscoverUiState
import com.example.ui.RadioUiState
import com.example.ui.components.DiscoverContentMode
import com.example.ui.components.DiscoverModeSelector
import com.example.ui.components.PodcastArtwork
import com.example.ui.components.RadioCompactCarouselCard
import com.example.ui.components.RadioScope
import com.example.ui.components.RadioStationCard
import com.example.ui.theme.HeroOverlayBottom
import com.example.ui.theme.LightInkOnDarkHero

private val discoverGenres = listOf("Todos", "Cultura", "Tecnologia", "Notícias", "Ciência")

@Composable
fun DiscoverScreen(
    state: DiscoverUiState,
    radioState: RadioUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    localFolders: List<LocalFolderBook>,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectGenre: (String) -> Unit,
    onSelectDiscoverMode: (DiscoverContentMode) -> Unit,
    onSelectRadioScope: (RadioScope) -> Unit,
    onPlayRadioStation: (RadioStation) -> Unit,
    onToggleRadioFavorite: (RadioStation) -> Unit,
    onRetryRadio: () -> Unit,
    onEnsureRadioLoaded: () -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onOpenLocalFolder: (LocalFolderBook) -> Unit,
    onResumeLocalFolder: (LocalFolderBook) -> Unit,
    onToggleSubscribe: (PodcastShow) -> Unit,
    onPlayHighlight: () -> Unit,
    onOpenAddRss: () -> Unit,
    onDismissAddRss: () -> Unit,
    onConfirmAddRss: (String) -> Unit,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        onEnsureRadioLoaded()
    }
    val focusManager = LocalFocusManager.current
    val showingSearchResults = state.searchQuery.isNotBlank()
    val isRadioMode = radioState.mode == DiscoverContentMode.RADIO
    val radioFavoriteIds = remember(radioState.favorites) {
        radioState.favorites.map { it.stationUuid }.toHashSet()
    }
    val previewRadios = remember(radioState.brazilStations, radioState.worldStations) {
        val br = radioState.brazilStations.take(6)
        val world = radioState.worldStations.filter { w -> br.none { it.stationUuid == w.stationUuid } }.take(4)
        br + world
    }
    val previewClassicalPiano = remember(radioState.classicalStations, radioState.pianoStations) {
        val classical = radioState.classicalStations.take(5)
        val piano = radioState.pianoStations.filter { p -> classical.none { it.stationUuid == p.stationUuid } }.take(5)
        classical + piano
    }
    val matchingLocalFolders = remember(showingSearchResults, state.searchQuery, localFolders) {
        if (showingSearchResults) {
            val q = state.searchQuery.trim()
            localFolders.filter {
                it.title.contains(q, ignoreCase = true) || it.author.contains(q, ignoreCase = true)
            }
        } else {
            emptyList()
        }
    }
    val visibleShows = remember(showingSearchResults, state.searchResults, state.selectedGenre, state.featuredShows) {
        if (showingSearchResults) {
            state.searchResults
        } else if (state.selectedGenre == "Todos") {
            state.featuredShows
        } else {
            state.featuredShows.filter { it.genre.equals(state.selectedGenre, ignoreCase = true) }
        }
    }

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
        item(key = "header_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_screen_title),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                FilledTonalButton(
                    onClick = onOpenAddRss,
                    shape = CircleShape,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_add_rss_button"),
                ) {
                    Icon(
                        imageVector = AppIcons.RssFeed,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.add_rss_button),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        item(key = "search_bar") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(
                            if (isRadioMode) R.string.radio_search_placeholder else R.string.search_placeholder
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.search_clear_cd),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onSubmitSearch()
                    },
                ),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("podcast_search_input"),
            )
        }

        item(key = "discover_mode_selector") {
            DiscoverModeSelector(
                selectedMode = radioState.mode,
                onSelectMode = onSelectDiscoverMode,
            )
        }

        if (isRadioMode) {
            if (!showingSearchResults) {
                item(key = "radio_scope_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val scopes = listOf(
                            RadioScope.BRAZIL to R.string.radio_scope_brazil,
                            RadioScope.WORLD to R.string.radio_scope_world,
                            RadioScope.CLASSICAL to R.string.radio_scope_classical,
                            RadioScope.PIANO to R.string.radio_scope_piano,
                            RadioScope.FAVORITES to R.string.radio_scope_favorites,
                        )
                        items(scopes, key = { it.first.name }) { (scope, labelRes) ->
                            val selected = radioState.scope == scope
                            val suffix = if (scope == RadioScope.FAVORITES && radioState.favorites.isNotEmpty()) {
                                " (${radioState.favorites.size})"
                            } else {
                                ""
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectRadioScope(scope) },
                                label = {
                                    Text(
                                        text = "${stringResource(labelRes)}$suffix",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("radio_scope_${scope.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            val visibleRadios = when {
                showingSearchResults -> radioState.searchResults
                radioState.scope == RadioScope.BRAZIL -> radioState.brazilStations
                radioState.scope == RadioScope.WORLD -> radioState.worldStations
                radioState.scope == RadioScope.CLASSICAL -> radioState.classicalStations
                radioState.scope == RadioScope.PIANO -> radioState.pianoStations
                else -> radioState.favorites
            }
            val radioBusy = radioState.isLoading || radioState.isSearching

            item(key = "radio_list_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            showingSearchResults -> stringResource(R.string.radio_search_results)
                            radioState.scope == RadioScope.BRAZIL -> stringResource(R.string.radio_scope_brazil)
                            radioState.scope == RadioScope.WORLD -> stringResource(R.string.radio_scope_world)
                            radioState.scope == RadioScope.CLASSICAL -> stringResource(R.string.radio_scope_classical)
                            radioState.scope == RadioScope.PIANO -> stringResource(R.string.radio_scope_piano)
                            else -> stringResource(R.string.radio_scope_favorites)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (radioBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }

            if (radioState.errorMessage != null && !radioBusy && visibleRadios.isEmpty()) {
                item(key = "radio_error") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = radioState.errorMessage,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FilledTonalButton(
                                onClick = onRetryRadio,
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("radio_retry_button"),
                            ) {
                                Text(text = stringResource(R.string.radio_retry))
                            }
                        }
                    }
                }
            } else if (!radioBusy && visibleRadios.isEmpty()) {
                item(key = "radio_empty") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                if (radioState.scope == RadioScope.FAVORITES && !showingSearchResults) {
                                    R.string.radio_empty_favorites
                                } else {
                                    R.string.radio_empty_results
                                }
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            items(visibleRadios, key = { "radio_${it.stationUuid}" }, contentType = { "radio_station" }) { station ->
                RadioStationCard(
                    station = station,
                    isCurrentStation = currentPlayingId == station.episodeId,
                    isPlaying = isPlaying && currentPlayingId == station.episodeId,
                    isFavorite = station.stationUuid in radioFavoriteIds,
                    onPlayOrToggle = { onPlayRadioStation(station) },
                    onToggleFavorite = { onToggleRadioFavorite(station) },
                )
            }
        } else {
            if (!showingSearchResults) {
                item(key = "studio_hero") {
                    StudioHeroCard(onPlayHighlight = onPlayHighlight)
                }

                if (previewRadios.isNotEmpty()) {
                    item(key = "discover_radios_carousel") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.radio_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { onSelectDiscoverMode(DiscoverContentMode.RADIO) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("radio_see_all_button"),
                                ) {
                                    Text(text = stringResource(R.string.radio_see_all))
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(
                                    items = previewRadios,
                                    key = { "preview_radio_${it.stationUuid}" },
                                    contentType = { "radio_preview" },
                                ) { station ->
                                    RadioCompactCarouselCard(
                                        station = station,
                                        isPlaying = isPlaying && currentPlayingId == station.episodeId,
                                        onClick = { onPlayRadioStation(station) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (previewClassicalPiano.isNotEmpty()) {
                    item(key = "discover_classical_piano_carousel") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.radio_classical_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        onSelectRadioScope(RadioScope.CLASSICAL)
                                        onSelectDiscoverMode(DiscoverContentMode.RADIO)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("radio_classical_see_all_button"),
                                ) {
                                    Text(text = stringResource(R.string.radio_see_all))
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(
                                    items = previewClassicalPiano,
                                    key = { "preview_classical_${it.stationUuid}" },
                                    contentType = { "radio_preview" },
                                ) { station ->
                                    RadioCompactCarouselCard(
                                        station = station,
                                        isPlaying = isPlaying && currentPlayingId == station.episodeId,
                                        onClick = { onPlayRadioStation(station) },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "genre_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(discoverGenres, key = { it }, contentType = { "genre_chip" }) { genre ->
                            val selected = state.selectedGenre == genre
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectGenre(genre) },
                                label = {
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("genre_chip_$genre"),
                            )
                        }
                    }
                }
            }

            item(key = "section_title") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (showingSearchResults) R.string.search_results_section else R.string.featured_section
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (state.isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }

            if (matchingLocalFolders.isNotEmpty()) {
                item(key = "local_search_header") {
                    Text(
                        text = stringResource(R.string.audiobooks_folders_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                items(matchingLocalFolders, key = { "search_local_${it.treeUri}" }, contentType = { "folder" }) { folder ->
                    LocalFolderCard(
                        folder = folder,
                        onOpen = { onOpenLocalFolder(folder) },
                        onResume = { onResumeLocalFolder(folder) },
                    )
                }
            }

            if (state.searchError != null && showingSearchResults && !state.isSearching && matchingLocalFolders.isEmpty()) {
                item(key = "search_error") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.searchError,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            items(visibleShows, key = { it.feedUrl }, contentType = { "podcast_show" }) { show ->
                PodcastShowCard(
                    show = show,
                    onClick = { onOpenShow(show) },
                    onToggleSubscribe = { onToggleSubscribe(show) },
                )
            }
        }
    }

    if (state.showAddRssDialog) {
        AddRssDialog(
            isLoading = state.isAddingRss,
            errorMessage = state.rssDialogError,
            onDismiss = onDismissAddRss,
            onConfirm = onConfirmAddRss,
        )
    }
}

@Composable
private fun StudioHeroCard(
    onPlayHighlight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlayHighlight)
            .testTag("studio_hero_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_podcast_studio_1797188983461),
                contentDescription = stringResource(R.string.hero_studio_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                HeroOverlayBottom,
                            ),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.hero_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = LightInkOnDarkHero,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Ouvir destaque",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastShowCard(
    show: PodcastShow,
    onClick: () -> Unit,
    onToggleSubscribe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("podcast_card_${show.title}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodcastArtwork(
                url = show.artworkUrl,
                contentDescription = show.title,
                cornerRadius = 14.dp,
                modifier = Modifier.size(72.dp),
                targetSizePx = 192,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = show.genre,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = show.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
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

            IconButton(
                onClick = onToggleSubscribe,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("subscribe_icon_${show.title}"),
            ) {
                Icon(
                    imageVector = if (show.isSubscribed) {
                        AppIcons.BookmarkAdded
                    } else {
                        AppIcons.BookmarkBorder
                    },
                    contentDescription = stringResource(
                        if (show.isSubscribed) R.string.subscribed else R.string.subscribe
                    ),
                    tint = if (show.isSubscribed) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun AddRssDialog(
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var urlText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        icon = {
            Icon(
                imageVector = AppIcons.RssFeed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.add_rss_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    singleLine = true,
                    enabled = !isLoading,
                    placeholder = {
                        Text(text = stringResource(R.string.add_rss_hint))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rss_url_input"),
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(urlText) },
                enabled = urlText.isNotBlank() && !isLoading,
                modifier = Modifier.testTag("rss_confirm_button"),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(text = stringResource(R.string.add_rss_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isLoading,
            ) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}
