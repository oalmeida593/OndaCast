package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.player.AmbientVolumeConfig
import com.example.player.AmbientVolumeUiState
import com.example.ui.theme.AppIcons
import kotlin.math.roundToInt

@Composable
fun AmbientVolumeDialog(
    state: AmbientVolumeUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onCalibrate: () -> Unit,
    onSelectMic: (String) -> Unit,
    onUpdateConfig: ((AmbientVolumeConfig) -> AmbientVolumeConfig) -> Unit,
    onResetConfig: () -> Unit,
    onDismiss: () -> Unit,
) {
    val config = state.config

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = if (config.enabled && state.hasPermission) AppIcons.Mic else AppIcons.MicOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.ambient_volume_dialog_title),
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
                    text = stringResource(R.string.ambient_volume_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Master enable switch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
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
                                text = stringResource(R.string.ambient_volume_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = ambientStatusLabel(state),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isListening) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = onToggleEnabled,
                            modifier = Modifier.testTag("ambient_dialog_enabled_switch"),
                        )
                    }
                }

                // Quiet night / late-night start without Bluetooth (works independently of mic)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (state.isQuietNightActive) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (state.isQuietNightActive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        },
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                    text = stringResource(R.string.ambient_volume_night_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.ambient_volume_night_desc,
                                        config.quietNightStartHour,
                                        config.quietNightEndHour,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (state.isQuietNightActive) {
                                    Text(
                                        text = stringResource(R.string.ambient_volume_night_active_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Switch(
                                checked = config.quietNightStartEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateConfig { it.copy(quietNightStartEnabled = enabled) }
                                },
                                modifier = Modifier.testTag("ambient_night_start_switch"),
                            )
                        }
                        if (config.quietNightStartEnabled) {
                            LabeledSlider(
                                label = stringResource(
                                    R.string.ambient_volume_night_volume_label,
                                    config.quietNightVolumePercent,
                                ),
                                value = config.quietNightVolumePercent.toFloat(),
                                valueRange = 5f..40f,
                                onValueChange = { raw ->
                                    onUpdateConfig { it.copy(quietNightVolumePercent = raw.roundToInt()) }
                                },
                                testTag = "ambient_night_volume_slider",
                            )
                        }
                    }
                }

                if (!state.hasPermission) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ambient_volume_perm_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(R.string.ambient_volume_perm_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Button(
                                onClick = onRequestMicPermission,
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ambient_request_mic_button"),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.ambient_volume_perm_button))
                            }
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    if (state.hasPermission) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                // Live microphone meter & one-tap calibration
                if (state.hasPermission) {
                    AmbientNoiseMeterCard(
                        currentDb = state.currentDb,
                        thresholdDb = config.noiseThresholdDb,
                        targetVolumePercent = state.targetVolumePercent,
                        appliedVolumePercent = state.appliedVolumePercent,
                        isListening = state.isListening,
                        isPreviewActive = state.isPreviewActive,
                        isCalibrating = state.isCalibrating,
                        lastCalibratedThresholdDb = state.lastCalibratedThresholdDb,
                        onTogglePreview = onTogglePreview,
                        onCalibrate = onCalibrate,
                    )
                }

                // Microphone input selector
                if (state.availableMics.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.ambient_volume_mic_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                items = state.availableMics,
                                key = { it.id },
                            ) { mic ->
                                val selected = config.selectedMicId == mic.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectMic(mic.id) },
                                    label = { Text(text = mic.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("ambient_mic_${mic.id}"),
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                // Volume min/max sliders
                LabeledSlider(
                    label = stringResource(R.string.ambient_volume_min_label, config.minVolumePercent),
                    value = config.minVolumePercent.toFloat(),
                    valueRange = 5f..90f,
                    onValueChange = { raw ->
                        val nextMin = raw.roundToInt()
                        onUpdateConfig {
                            it.copy(
                                minVolumePercent = nextMin,
                                maxVolumePercent = maxOf(it.maxVolumePercent, (nextMin + 5).coerceAtMost(100)),
                            )
                        }
                    },
                    testTag = "ambient_min_volume_slider",
                )

                LabeledSlider(
                    label = stringResource(R.string.ambient_volume_max_label, config.maxVolumePercent),
                    value = config.maxVolumePercent.toFloat(),
                    valueRange = 20f..100f,
                    onValueChange = { raw ->
                        val nextMax = raw.roundToInt()
                        onUpdateConfig {
                            it.copy(
                                maxVolumePercent = nextMax,
                                minVolumePercent = minOf(it.minVolumePercent, (nextMax - 5).coerceAtLeast(5)),
                            )
                        }
                    },
                    testTag = "ambient_max_volume_slider",
                )

                LabeledSlider(
                    label = stringResource(R.string.ambient_volume_threshold_label, config.noiseThresholdDb),
                    value = config.noiseThresholdDb.toFloat(),
                    valueRange = 25f..85f,
                    onValueChange = { raw ->
                        onUpdateConfig { it.copy(noiseThresholdDb = raw.roundToInt()) }
                    },
                    testTag = "ambient_threshold_slider",
                )

                LabeledSlider(
                    label = stringResource(
                        R.string.ambient_volume_sensitivity_label,
                        (config.sensitivity * 100f).roundToInt(),
                    ),
                    value = config.sensitivity,
                    valueRange = 0.1f..1.0f,
                    onValueChange = { raw ->
                        onUpdateConfig { it.copy(sensitivity = raw) }
                    },
                    testTag = "ambient_sensitivity_slider",
                )

                // Smoothing selector chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.ambient_volume_smoothing_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val presets = listOf(
                            800 to R.string.ambient_volume_smooth_fast,
                            1200 to R.string.ambient_volume_smooth_normal,
                            2400 to R.string.ambient_volume_smooth_gentle,
                        )
                        presets.forEach { (ms, labelRes) ->
                            val selected = kotlin.math.abs(config.smoothingMs - ms) <= 250
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateConfig { it.copy(smoothingMs = ms) } },
                                label = { Text(text = stringResource(labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ambient_smooth_$ms"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                // Control mode switch (system vs player volume)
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
                            text = stringResource(R.string.ambient_volume_mode_system_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.ambient_volume_mode_system_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.useSystemVolume,
                        onCheckedChange = { useSystem ->
                            onUpdateConfig { it.copy(useSystemVolume = useSystem) }
                        },
                        modifier = Modifier.testTag("ambient_system_mode_switch"),
                    )
                }

                // Speaker bleed compensation switch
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
                            text = stringResource(R.string.ambient_volume_compensate_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.ambient_volume_compensate_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.compensatePlayback,
                        onCheckedChange = { compensate ->
                            onUpdateConfig { it.copy(compensatePlayback = compensate) }
                        },
                        modifier = Modifier.testTag("ambient_compensate_switch"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onResetConfig,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ambient_reset_button"),
            ) {
                Text(text = stringResource(R.string.ambient_volume_reset))
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ambient_done_button"),
            ) {
                Text(text = stringResource(R.string.ambient_volume_done))
            }
        },
    )
}

@Composable
fun AmbientNoiseMeterCard(
    currentDb: Float,
    thresholdDb: Int,
    targetVolumePercent: Int,
    appliedVolumePercent: Int,
    isListening: Boolean,
    isPreviewActive: Boolean,
    isCalibrating: Boolean = false,
    lastCalibratedThresholdDb: Int? = null,
    onTogglePreview: ((Boolean) -> Unit)? = null,
    onCalibrate: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val dbFraction = (currentDb / 100f).coerceIn(0f, 1f)
    val thresholdFraction = (thresholdDb / 100f).coerceIn(0f, 1f)
    val aboveThreshold = currentDb >= thresholdDb

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(
            1.dp,
            if (isListening) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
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
                        imageVector = if (isListening) AppIcons.Mic else AppIcons.VolumeUp,
                        contentDescription = null,
                        tint = if (aboveThreshold && isListening) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.ambient_volume_meter_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = if (isListening) "${currentDb.roundToInt()} dB" else "-- dB",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // GPU-only level meter bar (scaleX avoids layout thrashing per tick)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = if (isListening) dbFraction else 0f
                        }
                        .clip(CircleShape)
                        .background(
                            if (aboveThreshold) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary,
                        ),
                )
                // Threshold marker line
                Box(
                    modifier = Modifier
                        .fillMaxWidth(thresholdFraction.coerceIn(0.05f, 0.95f))
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ambient_volume_target_label, targetVolumePercent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.ambient_volume_applied_label, appliedVolumePercent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (lastCalibratedThresholdDb != null) {
                Text(
                    text = stringResource(R.string.ambient_volume_calibrated_hint, lastCalibratedThresholdDb),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (onTogglePreview != null || onCalibrate != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onTogglePreview != null) {
                        FilledTonalButton(
                            onClick = { onTogglePreview(!isPreviewActive) },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("ambient_preview_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isPreviewActive) AppIcons.MicOff else AppIcons.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isPreviewActive) R.string.ambient_volume_preview_stop
                                    else R.string.ambient_volume_preview_start,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    if (onCalibrate != null) {
                        FilledTonalButton(
                            onClick = onCalibrate,
                            enabled = !isCalibrating,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("ambient_calibrate_button"),
                        ) {
                            Icon(
                                imageVector = AppIcons.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isCalibrating) R.string.ambient_volume_calibrating
                                    else R.string.ambient_volume_calibrate,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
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
fun ambientStatusLabel(state: AmbientVolumeUiState): String = when {
    state.isCalibrating -> stringResource(R.string.ambient_volume_status_calibrating)
    !state.hasPermission && state.config.enabled -> stringResource(R.string.ambient_volume_status_no_perm)
    !state.config.enabled && !state.isPreviewActive -> stringResource(R.string.ambient_volume_status_off)
    state.isPausedByUser -> stringResource(R.string.ambient_volume_status_manual_pause)
    state.isListening -> stringResource(R.string.ambient_volume_status_active)
    else -> stringResource(R.string.ambient_volume_status_waiting)
}
