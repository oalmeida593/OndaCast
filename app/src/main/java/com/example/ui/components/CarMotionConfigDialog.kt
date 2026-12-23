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
import com.example.player.CarMotionConfig
import com.example.player.CarMotionSensitivity
import com.example.player.CarMotionUiState
import com.example.ui.theme.AppIcons
import java.util.Locale

@Composable
fun CarMotionConfigDialog(
    state: CarMotionUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onUpdateConfig: ((CarMotionConfig) -> CarMotionConfig) -> Unit,
    onResetConfig: () -> Unit,
    onDismiss: () -> Unit,
) {
    val config = state.config

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = AppIcons.DirectionsCar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.car_motion_dialog_title),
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
                    text = stringResource(R.string.car_motion_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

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
                                text = stringResource(R.string.car_motion_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = carMotionStatusLabel(state),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isMonitoring) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = onToggleEnabled,
                            enabled = state.sensorAvailable,
                            modifier = Modifier.testTag("car_motion_dialog_enabled_switch"),
                        )
                    }
                }

                if (state.sensorAvailable) {
                    CarMotionMeterCard(
                        acceleration = state.currentAcceleration,
                        threshold = config.sensitivity.thresholdMps2,
                        holdProgress = state.holdProgress,
                        isMonitoring = state.isMonitoring,
                        isPreviewActive = state.isPreviewActive,
                        onTogglePreview = onTogglePreview,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.car_motion_sensitivity_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val options = listOf(
                            CarMotionSensitivity.HIGH to R.string.car_motion_sensitivity_high,
                            CarMotionSensitivity.MEDIUM to R.string.car_motion_sensitivity_medium,
                            CarMotionSensitivity.LOW to R.string.car_motion_sensitivity_low,
                        )
                        options.forEach { (sensitivity, labelRes) ->
                            FilterChip(
                                selected = config.sensitivity == sensitivity,
                                onClick = { onUpdateConfig { it.copy(sensitivity = sensitivity) } },
                                label = { Text(text = stringResource(labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("car_motion_sens_${sensitivity.name}"),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.car_motion_hold_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(2, 4, 6).forEach { seconds ->
                            FilterChip(
                                selected = config.holdSeconds == seconds,
                                onClick = { onUpdateConfig { it.copy(holdSeconds = seconds) } },
                                label = { Text(text = stringResource(R.string.car_motion_hold_seconds, seconds)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("car_motion_hold_$seconds"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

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
                            text = stringResource(R.string.car_motion_bt_only_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.car_motion_bt_only_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = config.requireBluetoothConnected,
                        onCheckedChange = { requireBt ->
                            onUpdateConfig { it.copy(requireBluetoothConnected = requireBt) }
                        },
                        modifier = Modifier.testTag("car_motion_bt_only_switch"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onResetConfig,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("car_motion_reset_button"),
            ) {
                Text(text = stringResource(R.string.car_motion_reset))
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("car_motion_done_button"),
            ) {
                Text(text = stringResource(R.string.car_motion_done))
            }
        },
    )
}

@Composable
private fun CarMotionMeterCard(
    acceleration: Float,
    threshold: Float,
    holdProgress: Float,
    isMonitoring: Boolean,
    isPreviewActive: Boolean,
    onTogglePreview: (Boolean) -> Unit,
) {
    val maxScale = 2.5f
    val accelFraction = (acceleration / maxScale).coerceIn(0f, 1f)
    val thresholdFraction = (threshold / maxScale).coerceIn(0.08f, 0.92f)
    val aboveThreshold = acceleration >= threshold

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(
            1.dp,
            if (isMonitoring) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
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
                Text(
                    text = stringResource(R.string.car_motion_meter_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isMonitoring) {
                        String.format(Locale.US, "%.2f m/s²", acceleration)
                    } else {
                        "--"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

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
                            scaleX = if (isMonitoring) accelFraction else 0f
                        }
                        .clip(CircleShape)
                        .background(
                            if (aboveThreshold) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary,
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(thresholdFraction)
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

            if (holdProgress > 0f && isMonitoring) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = holdProgress.coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary),
                    )
                }
            }

            FilledTonalButton(
                onClick = { onTogglePreview(!isPreviewActive) },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("car_motion_preview_button"),
            ) {
                Icon(
                    imageVector = AppIcons.DirectionsCar,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isPreviewActive) R.string.car_motion_test_stop
                        else R.string.car_motion_test_start,
                    ),
                )
            }
        }
    }
}

@Composable
fun carMotionStatusLabel(state: CarMotionUiState): String = when {
    !state.sensorAvailable -> stringResource(R.string.car_motion_status_no_sensor)
    !state.config.enabled && !state.isPreviewActive -> stringResource(R.string.car_motion_status_off)
    state.isPlaying && !state.isPreviewActive -> stringResource(R.string.car_motion_status_playing)
    state.config.requireBluetoothConnected && !state.isBluetoothConnected && !state.isPreviewActive -> {
        stringResource(R.string.car_motion_status_waiting_bt)
    }
    !state.hasMediaItem && !state.isPreviewActive -> stringResource(R.string.car_motion_status_idle)
    else -> stringResource(R.string.car_motion_status_monitoring)
}
