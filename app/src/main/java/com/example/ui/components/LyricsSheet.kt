package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EpisodeItem
import com.example.ui.LyricsUiState

/**
 * Tela de letra sincronizada: linha atual destacada em laranja,
 * rolagem automatica acompanhando a musica, toque na linha pula
 * para aquele tempo. Sem letra sincronizada, mostra a letra simples.
 */
@Composable
fun LyricsSheet(
    episode: EpisodeItem,
    positionMs: Long,
    state: LyricsUiState,
    onClose: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetry: (title: String, artist: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    var showManualSearch by remember(episode.id) { mutableStateOf(false) }
    var manualTitle by remember(episode.id, state.searchTitle) { mutableStateOf(state.searchTitle) }
    var manualArtist by remember(episode.id, state.searchArtist) { mutableStateOf(state.searchArtist) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 620.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_lyrics_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Voltar",
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Letra",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                TextButton(
                    onClick = { showManualSearch = !showManualSearch },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lyrics_manual_search_button"),
                ) {
                    Text("Buscar")
                }
            }

            if (showManualSearch) {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 620.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = manualTitle,
                        onValueChange = { manualTitle = it },
                        label = { Text("Nome da música") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lyrics_title_field"),
                    )
                    OutlinedTextField(
                        value = manualArtist,
                        onValueChange = { manualArtist = it },
                        label = { Text("Artista") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lyrics_artist_field"),
                    )
                    Button(
                        onClick = {
                            showManualSearch = false
                            onRetry(manualTitle, manualArtist)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("lyrics_search_submit"),
                    ) {
                        Text("Buscar letra")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            Box(
                modifier = Modifier.fillMaxSize().widthIn(max = 620.dp),
                contentAlignment = Alignment.Center,
            ) {
                val lyrics = state.lyrics
                when {
                    state.isLoading -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Buscando letra...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    lyrics != null && lyrics.hasSynced -> SyncedLyricsList(
                        lines = lyrics.syncedLines.map { it.timeMs to it.text },
                        positionMs = positionMs,
                        onSeekTo = onSeekTo,
                    )

                    lyrics != null && lyrics.plainLyrics.isNotBlank() -> Column(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = "Letra sem sincronia para esta música.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Text(
                            text = lyrics.plainLyrics,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 24.dp),
                        )
                    }

                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = state.errorMessage ?: "Letra não encontrada",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Nem toda música tem letra cadastrada. " +
                                "Confira o nome e o artista em Buscar.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = { onRetry(state.searchTitle, state.searchArtist) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("lyrics_retry_button"),
                        ) {
                            Text("Tentar de novo")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsList(
    lines: List<Pair<Long, String>>,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
) {
    val currentIndex = remember(lines, positionMs) {
        val idx = lines.indexOfLast { it.first <= positionMs }
        idx.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex) {
        if (lines.isNotEmpty()) {
            // Mantem a linha atual perto do meio, rolando suave.
            listState.animateScrollToItem(
                index = currentIndex,
                scrollOffset = -220,
            )
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("synced_lyrics_list"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "$index-${line.first}" }) { index, line ->
            val isCurrent = index == currentIndex
            val isPast = index < currentIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.background.copy(alpha = 0f)
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onSeekTo(line.first) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = line.second.ifBlank { "♪" },
                    fontSize = if (isCurrent) 24.sp else 19.sp,
                    lineHeight = if (isCurrent) 32.sp else 27.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isCurrent -> MaterialTheme.colorScheme.primary
                        isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.onBackground
                    },
                )
            }
        }
        item { Spacer(modifier = Modifier.height(120.dp)) }
    }
}
