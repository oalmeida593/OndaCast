package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EpisodeItem
import com.example.data.remote.BulletinLength
import com.example.data.remote.LiveNewsBulletinFetcher
import com.example.ui.LiveNewsBulletinUiState
import com.example.ui.theme.HeroOverlayBottom
import com.example.ui.theme.LightInkOnDarkHero

/**
 * Card exibido em "Destaques para você" com a mesma presença visual de um
 * podcast real. Ao tocar, o player pergunta se o usuário deseja gerar um novo
 * boletim de notícias em áudio na hora.
 */
@Composable
fun LiveNewsPodcastCard(
    state: LiveNewsBulletinUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onOpenDialog: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardTestTag: String = "live_news_podcast_card",
) {
    val latest = state.latestBulletin
    val isLatestPlaying = latest != null && isPlaying && latest.id == currentPlayingId
    val subtitle = when {
        state.isGenerating -> state.stageMessage.ifBlank { stringResource(R.string.live_news_card_subtitle_idle) }
        isLatestPlaying -> stringResource(R.string.live_news_card_subtitle_playing, latest?.pubDate.orEmpty())
        latest != null -> stringResource(R.string.live_news_card_subtitle_ready, latest.pubDate)
        else -> stringResource(R.string.live_news_card_subtitle_idle)
    }

    Card(
        onClick = onOpenDialog,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag(cardTestTag),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_live_news_cover),
                        contentDescription = stringResource(R.string.live_news_cover_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        color = HeroOverlayBottom,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = stringResource(R.string.live_news_live_chip),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = LightInkOnDarkHero,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = stringResource(R.string.live_news_badge),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.live_news_card_title, state.savedTopic),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.isGenerating || isLatestPlaying) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FilledIconButton(
                    onClick = if (state.isGenerating) onOpenDialog else onActionClick,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("${cardTestTag}_action"),
                ) {
                    when {
                        state.isGenerating -> {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        isLatestPlaying -> {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = stringResource(R.string.pause_cd),
                            )
                        }

                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.live_news_card_action_cd),
                            )
                        }
                    }
                }
            }

            if (state.isGenerating) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

@Composable
fun LiveNewsBulletinDialog(
    state: LiveNewsBulletinUiState,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onTopicChange: (String) -> Unit,
    onRemoveSavedTopic: (String) -> Unit,
    onSelectLength: (BulletinLength) -> Unit,
    onConfirmGenerate: () -> Unit,
    onCancelGeneration: () -> Unit,
    onPlayBulletin: (EpisodeItem) -> Unit,
    onDeleteBulletin: (EpisodeItem) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.isDialogOpen) return

    val focusManager = LocalFocusManager.current
    var showLatestSummary by remember(state.latestBulletin?.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!state.isGenerating) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_live_news_cover),
                    contentDescription = stringResource(R.string.live_news_cover_cd),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.live_news_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.live_news_dialog_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_news_dialog_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                OutlinedTextField(
                    value = state.topicInput,
                    onValueChange = onTopicChange,
                    singleLine = true,
                    enabled = !state.isGenerating,
                    label = { Text(text = stringResource(R.string.live_news_topic_label)) },
                    placeholder = { Text(text = stringResource(R.string.live_news_topic_placeholder)) },
                    trailingIcon = {
                        if (state.topicInput.isNotEmpty() && !state.isGenerating) {
                            IconButton(
                                onClick = { onTopicChange("") },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.search_clear_cd),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (state.topicInput.isNotBlank() && !state.isGenerating) {
                                onConfirmGenerate()
                            }
                        },
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_news_topic_input"),
                )

                val suggestedTopics = remember(state.savedTopics) {
                    LiveNewsBulletinFetcher.buildSuggestedTopics(state.savedTopics)
                }
                val savedTopicKeys = remember(state.savedTopics) {
                    state.savedTopics.map(LiveNewsBulletinFetcher::topicKey).toSet()
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = suggestedTopics,
                        key = { LiveNewsBulletinFetcher.topicKey(it) },
                    ) { suggestion ->
                        val suggestionKey = LiveNewsBulletinFetcher.topicKey(suggestion)
                        val selected = LiveNewsBulletinFetcher.topicKey(state.topicInput) == suggestionKey
                        val isRemovable = suggestionKey in savedTopicKeys &&
                            !LiveNewsBulletinFetcher.isBuiltInTopic(suggestion)
                        FilterChip(
                            selected = selected,
                            enabled = !state.isGenerating,
                            onClick = {
                                focusManager.clearFocus()
                                onTopicChange(suggestion)
                            },
                            label = {
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            },
                            trailingIcon = if (isRemovable) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                enabled = !state.isGenerating,
                                                onClick = { onRemoveSavedTopic(suggestion) },
                                            )
                                            .testTag("live_news_remove_topic_$suggestion"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(
                                                R.string.live_news_remove_topic_cd,
                                                suggestion,
                                            ),
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            shape = CircleShape,
                            modifier = Modifier.testTag("live_news_topic_chip_$suggestion"),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.live_news_length_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(BulletinLength.entries, key = { it.name }) { length ->
                            val selected = state.selectedLength == length
                            FilterChip(
                                selected = selected,
                                enabled = !state.isGenerating,
                                onClick = { onSelectLength(length) },
                                label = {
                                    Text(
                                        text = stringResource(
                                            R.string.live_news_length_chip,
                                            length.label,
                                            length.maxItems,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                shape = CircleShape,
                                modifier = Modifier.testTag("live_news_length_chip_${length.name}"),
                            )
                        }
                    }
                }

                if (state.isGenerating) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = state.stageMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            LinearProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                            )
                        }
                    }
                }

                if (state.errorMessage != null && !state.isGenerating) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_news_error_banner"),
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (state.recentBulletins.isNotEmpty() && !state.isGenerating) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Text(
                        text = stringResource(R.string.live_news_recent_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.recentBulletins.take(3).forEach { bulletin ->
                            val isCurrent = bulletin.id == currentPlayingId
                            val isBulletinPlaying = isCurrent && isPlaying
                            RecentBulletinRow(
                                bulletin = bulletin,
                                isCurrent = isCurrent,
                                isPlaying = isBulletinPlaying,
                                onPlay = { onPlayBulletin(bulletin) },
                                onDelete = { onDeleteBulletin(bulletin) },
                            )
                        }
                    }

                    val latestDescription = state.latestBulletin?.description.orEmpty()
                    if (latestDescription.isNotBlank()) {
                        TextButton(
                            onClick = { showLatestSummary = !showLatestSummary },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (showLatestSummary) {
                                        R.string.live_news_hide_summary
                                    } else {
                                        R.string.live_news_show_summary
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showLatestSummary) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (showLatestSummary) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = latestDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.live_news_source_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onConfirmGenerate()
                },
                enabled = state.topicInput.isNotBlank() && !state.isGenerating,
                shape = CircleShape,
                modifier = Modifier.testTag("live_news_confirm_button"),
            ) {
                Icon(
                    imageVector = if (state.errorMessage != null) {
                        Icons.Rounded.Refresh
                    } else {
                        Icons.Rounded.GraphicEq
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (state.errorMessage != null) {
                            R.string.error_retry
                        } else {
                            R.string.live_news_generate_button
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = if (state.isGenerating) onCancelGeneration else onDismiss,
                modifier = Modifier.testTag("live_news_dismiss_button"),
            ) {
                Text(
                    text = stringResource(
                        if (state.isGenerating) R.string.cancel else R.string.live_news_not_now_button,
                    ),
                )
            }
        },
    )
}

@Composable
private fun RecentBulletinRow(
    bulletin: EpisodeItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onPlay,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.pause_cd else R.string.play_cd,
                ),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bulletin.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val durationLabel = if (bulletin.durationMs > 0L) {
                    " · ${formatDurationLabel(bulletin.durationMs)}"
                } else {
                    ""
                }
                Text(
                    text = "${bulletin.pubDate}$durationLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isCurrent) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.live_news_delete_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
