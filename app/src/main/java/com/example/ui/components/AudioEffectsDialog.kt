package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.player.AudioEffectsConfig
import com.example.player.AudioEffectsUiState
import com.example.player.AudioSoundPreset
import com.example.ui.theme.AppIcons
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun AudioEffectsDialog(
    state: AudioEffectsUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (AudioSoundPreset) -> Unit,
    onUpdateCustom: ((AudioEffectsConfig) -> AudioEffectsConfig) -> Unit,
    onToggleSkipSilence: (Boolean) -> Unit,
    onToggleLimiter: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val config = state.config

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = AppIcons.SurroundSound,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.sound_fx_dialog_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.sound_fx_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Master switch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (config.enabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (config.enabled) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sound_fx_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (config.enabled) audioPresetLabel(config.preset)
                                else stringResource(R.string.sound_fx_status_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (config.enabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = onToggleEnabled,
                            modifier = Modifier.testTag("sound_fx_enabled_switch"),
                        )
                    }
                }

                // Visual 7.1 virtual speaker stage
                Surround71StageCard(
                    enabled = config.enabled,
                    surroundPercent = config.surround71Percent,
                    nativeSpatializerAvailable = state.nativeSpatializerAvailable,
                )

                // Preset chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sound_fx_presets_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val presets = listOf(
                        AudioSoundPreset.OFF,
                        AudioSoundPreset.SURROUND_71,
                        AudioSoundPreset.CAR_71,
                        AudioSoundPreset.VOICE_CLARITY,
                        AudioSoundPreset.BASS_BOOST,
                        AudioSoundPreset.NIGHT_SOFT,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presets, key = { it.name }) { preset ->
                            val selected = if (preset == AudioSoundPreset.OFF) !config.enabled
                            else config.enabled && config.preset == preset
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(text = audioPresetLabel(preset)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sound_fx_preset_${preset.name.lowercase()}"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                // Real-time DSP sliders
                FxSlider(
                    label = stringResource(R.string.sound_fx_surround_label, config.surround71Percent),
                    value = config.surround71Percent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { v -> onUpdateCustom { it.copy(surround71Percent = v.roundToInt()) } },
                    testTag = "sound_fx_surround_slider",
                )

                FxSlider(
                    label = stringResource(R.string.sound_fx_voice_label, config.voiceClarityPercent),
                    value = config.voiceClarityPercent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { v -> onUpdateCustom { it.copy(voiceClarityPercent = v.roundToInt()) } },
                    testTag = "sound_fx_voice_slider",
                )

                FxSlider(
                    label = stringResource(R.string.sound_fx_bass_label, config.bassBoostPercent),
                    value = config.bassBoostPercent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { v -> onUpdateCustom { it.copy(bassBoostPercent = v.roundToInt()) } },
                    testTag = "sound_fx_bass_slider",
                )

                FxSlider(
                    label = stringResource(R.string.sound_fx_treble_label, config.treblePercent),
                    value = config.treblePercent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { v -> onUpdateCustom { it.copy(treblePercent = v.roundToInt()) } },
                    testTag = "sound_fx_treble_slider",
                )

                FxSlider(
                    label = stringResource(R.string.sound_fx_loudness_label, config.loudnessBoostPercent),
                    value = config.loudnessBoostPercent.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { v -> onUpdateCustom { it.copy(loudnessBoostPercent = v.roundToInt()) } },
                    testTag = "sound_fx_loudness_slider",
                )

                val balanceText = when {
                    abs(config.stereoBalance) < 0.04f -> stringResource(R.string.sound_fx_balance_center)
                    config.stereoBalance < 0f -> stringResource(
                        R.string.sound_fx_balance_left,
                        (abs(config.stereoBalance) * 100f).roundToInt(),
                    )
                    else -> stringResource(
                        R.string.sound_fx_balance_right,
                        (config.stereoBalance * 100f).roundToInt(),
                    )
                }
                FxSlider(
                    label = stringResource(R.string.sound_fx_balance_label, balanceText),
                    value = config.stereoBalance,
                    valueRange = -1f..1f,
                    onValueChange = { v ->
                        val snapped = if (abs(v) < 0.06f) 0f else v
                        onUpdateCustom { it.copy(stereoBalance = snapped) }
                    },
                    testTag = "sound_fx_balance_slider",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                // Other playback improvements
                FxSwitchRow(
                    title = stringResource(R.string.sound_fx_skip_silence_title),
                    subtitle = stringResource(R.string.sound_fx_skip_silence_desc),
                    checked = config.skipSilenceEnabled,
                    onCheckedChange = onToggleSkipSilence,
                    testTag = "sound_fx_skip_silence_switch",
                )

                FxSwitchRow(
                    title = stringResource(R.string.sound_fx_limiter_title),
                    subtitle = stringResource(R.string.sound_fx_limiter_desc),
                    checked = config.softLimiterEnabled,
                    onCheckedChange = onToggleLimiter,
                    testTag = "sound_fx_limiter_switch",
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onReset,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sound_fx_reset_button"),
            ) {
                Text(text = stringResource(R.string.sound_fx_reset))
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sound_fx_done_button"),
            ) {
                Text(text = stringResource(R.string.sound_fx_done))
            }
        },
    )
}

@Composable
private fun Surround71StageCard(
    enabled: Boolean,
    surroundPercent: Int,
    nativeSpatializerAvailable: Boolean,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val surfaceColor = MaterialTheme.colorScheme.onSurface
    val intensity = if (enabled) (surroundPercent / 100f).coerceIn(0f, 1f) else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (enabled) activeColor.copy(alpha = 0.35f) else inactiveColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Headphones,
                        contentDescription = null,
                        tint = if (enabled) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.sound_fx_stage_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = if (enabled) "7.1 • $surroundPercent%" else "2.0",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Static geometry canvas reacting smoothly only to user slider changes (zero idle animation)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val maxRx = size.width * (0.28f + intensity * 0.14f)
                val maxRy = size.height * (0.30f + intensity * 0.12f)

                // Outer surround sound field rings
                if (enabled) {
                    drawCircle(
                        color = activeColor.copy(alpha = 0.10f + intensity * 0.14f),
                        radius = minOf(maxRx, maxRy) * 1.15f,
                        center = Offset(cx, cy),
                    )
                }
                drawCircle(
                    color = if (enabled) activeColor.copy(alpha = 0.45f) else inactiveColor,
                    radius = minOf(maxRx, maxRy) * 0.92f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx()),
                )

                // 7 virtual satellite speaker positions: FC, FL, FR, SL, SR, RL, RR
                val speakers = listOf(
                    Offset(cx, cy - maxRy * 0.98f), // Front Center
                    Offset(cx - maxRx * 0.72f, cy - maxRy * 0.72f), // Front Left
                    Offset(cx + maxRx * 0.72f, cy - maxRy * 0.72f), // Front Right
                    Offset(cx - maxRx * 1.0f, cy), // Side Left
                    Offset(cx + maxRx * 1.0f, cy), // Side Right
                    Offset(cx - maxRx * 0.70f, cy + maxRy * 0.74f), // Rear Left
                    Offset(cx + maxRx * 0.70f, cy + maxRy * 0.74f), // Rear Right
                )
                val dotRadius = (4.dp + (intensity * 2.5f).dp).toPx()
                speakers.forEachIndexed { idx, pos ->
                    val isFront = idx <= 2
                    val color = when {
                        enabled && (isFront || intensity > 0.05f) -> activeColor.copy(alpha = if (isFront) 1f else 0.45f + intensity * 0.55f)
                        isFront && idx != 0 -> surfaceColor.copy(alpha = 0.5f)
                        else -> inactiveColor
                    }
                    if (enabled && (!isFront || idx == 0)) {
                        drawLine(
                            color = activeColor.copy(alpha = 0.18f + intensity * 0.16f),
                            start = Offset(cx, cy),
                            end = pos,
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    drawCircle(color = color, radius = dotRadius, center = pos)
                }

                // Listener dot at center
                drawCircle(
                    color = surfaceColor,
                    radius = 5.5.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }

            if (nativeSpatializerAvailable) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.VerifiedUser,
                        contentDescription = null,
                        tint = activeColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.sound_fx_stage_native_spatial),
                        style = MaterialTheme.typography.bodySmall,
                        color = activeColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun FxSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
        )
    }
}

@Composable
private fun FxSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
fun audioPresetLabel(preset: AudioSoundPreset): String = when (preset) {
    AudioSoundPreset.OFF -> stringResource(R.string.sound_fx_preset_off)
    AudioSoundPreset.SURROUND_71 -> stringResource(R.string.sound_fx_preset_cinema)
    AudioSoundPreset.CAR_71 -> stringResource(R.string.sound_fx_preset_car)
    AudioSoundPreset.VOICE_CLARITY -> stringResource(R.string.sound_fx_preset_voice)
    AudioSoundPreset.BASS_BOOST -> stringResource(R.string.sound_fx_preset_bass)
    AudioSoundPreset.NIGHT_SOFT -> stringResource(R.string.sound_fx_preset_night)
    AudioSoundPreset.CUSTOM -> stringResource(R.string.sound_fx_preset_custom)
}
