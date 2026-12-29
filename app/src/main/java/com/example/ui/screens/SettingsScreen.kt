package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.theme.AppIcons
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.DeviceMediaOrganizer
import com.example.player.AmbientVolumeUiState
import com.example.player.AudioEffectsUiState
import com.example.player.CarMotionUiState
import com.example.ui.CoverDownloadUiState
import com.example.ui.components.AmbientNoiseMeterCard
import com.example.ui.components.ambientStatusLabel
import com.example.ui.components.audioPresetLabel
import com.example.ui.components.carMotionStatusLabel
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.StateFlow

@Composable
fun SettingsScreen(
    themeMode: AppThemeMode,
    autoMonitorEnabled: Boolean,
    isAutoSyncing: Boolean,
    isBatchScanning: Boolean,
    coverDownloadState: CoverDownloadUiState,
    keepBackgroundSessionEnabled: Boolean,
    isBatteryOptimizationIgnored: Boolean,
    bluetoothAutoResumeEnabled: Boolean,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleAutoMonitor: (Boolean) -> Unit,
    onToggleAutoCoverDownload: (Boolean) -> Unit,
    onDownloadMissingCovers: () -> Unit,
    onRescanAllFolders: () -> Unit,
    onOpenOrganizer: () -> Unit,
    onOpenBatchImport: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggleKeepBackgroundSession: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onToggleBluetoothAutoResume: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    ambientVolumeStateFlow: StateFlow<AmbientVolumeUiState>,
    onToggleAmbientVolume: (Boolean) -> Unit,
    onOpenAmbientVolumeConfig: () -> Unit,
    carMotionStateFlow: StateFlow<CarMotionUiState>,
    onToggleCarMotion: (Boolean) -> Unit,
    onOpenCarMotionConfig: () -> Unit,
    audioEffectsStateFlow: StateFlow<AudioEffectsUiState>,
    onToggleAudioEffects: (Boolean) -> Unit,
    onOpenAudioEffectsConfig: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    val hasAudioScanPermission = DeviceMediaOrganizer.hasAudioScanPermission(context)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = bottomContentPadding + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "settings_header") {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        item(key = "settings_theme_card") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_theme_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                ThemeSegmentedControl(
                    selectedMode = themeMode,
                    onSelectMode = onSelectThemeMode,
                )
            }
        }

        item(key = "settings_library_card") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_library_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsSwitchRow(
                            icon = AppIcons.Sync,
                            title = stringResource(R.string.auto_monitor_folders_title),
                            subtitle = stringResource(R.string.auto_monitor_folders_desc),
                            checked = autoMonitorEnabled,
                            onCheckedChange = onToggleAutoMonitor,
                            testTag = "settings_auto_monitor_switch",
                        )
                        SettingsSwitchRow(
                            icon = AppIcons.AutoAwesome,
                            title = stringResource(R.string.auto_cover_download_title),
                            subtitle = stringResource(R.string.auto_cover_download_desc),
                            checked = coverDownloadState.autoDownloadEnabled,
                            onCheckedChange = onToggleAutoCoverDownload,
                            testTag = "settings_auto_cover_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = AppIcons.ImageSearch,
                            title = stringResource(R.string.download_missing_covers_title),
                            subtitle = if (coverDownloadState.isDownloading && coverDownloadState.progress != null && coverDownloadState.progress.total > 0) {
                                stringResource(
                                    R.string.downloading_covers_progress,
                                    coverDownloadState.progress.completed,
                                    coverDownloadState.progress.total,
                                )
                            } else {
                                stringResource(R.string.download_missing_covers_desc)
                            },
                            badgeText = when {
                                coverDownloadState.isDownloading -> null
                                coverDownloadState.missingCount > 0 -> stringResource(
                                    R.string.covers_missing_badge,
                                    coverDownloadState.missingCount,
                                )
                                else -> stringResource(R.string.covers_complete_badge)
                            },
                            badgeHighlighted = coverDownloadState.missingCount > 0,
                            isLoading = coverDownloadState.isDownloading,
                            enabled = !coverDownloadState.isDownloading,
                            onClick = onDownloadMissingCovers,
                            testTag = "settings_download_missing_covers_row",
                        )
                        coverDownloadState.statusMessage?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("settings_cover_status_message"),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = Icons.Rounded.Refresh,
                            title = stringResource(R.string.settings_rescan_now_title),
                            subtitle = stringResource(
                                if (isAutoSyncing) R.string.auto_monitor_syncing else R.string.settings_rescan_now_desc
                            ),
                            badgeText = if (!hasAudioScanPermission && !isAutoSyncing) {
                                stringResource(R.string.settings_audio_perm_badge)
                            } else {
                                null
                            },
                            badgeHighlighted = !hasAudioScanPermission,
                            isLoading = isAutoSyncing,
                            enabled = !isAutoSyncing && !isBatchScanning,
                            onClick = onRescanAllFolders,
                            testTag = "settings_rescan_row",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = AppIcons.TravelExplore,
                            title = stringResource(R.string.organizer_title),
                            subtitle = stringResource(R.string.organizer_subtitle),
                            onClick = onOpenOrganizer,
                            testTag = "settings_organizer_row",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = AppIcons.CreateNewFolder,
                            title = stringResource(R.string.batch_import_title),
                            subtitle = stringResource(R.string.settings_extra_folder_desc),
                            onClick = onOpenBatchImport,
                            testTag = "settings_batch_import_row",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = AppIcons.QueueMusic,
                            title = stringResource(R.string.settings_open_queue_title),
                            subtitle = stringResource(R.string.tab_queue),
                            onClick = onOpenQueue,
                            testTag = "settings_open_queue_row",
                        )
                    }
                }
            }
        }

        item(key = "settings_playback_card") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_playback_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsSwitchRow(
                            icon = AppIcons.Shield,
                            title = stringResource(R.string.keep_background_session_title),
                            subtitle = stringResource(R.string.keep_background_session_desc),
                            checked = keepBackgroundSessionEnabled,
                            onCheckedChange = { onToggleKeepBackgroundSession() },
                            testTag = "settings_keep_background_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsSwitchRow(
                            icon = AppIcons.BluetoothAudio,
                            title = stringResource(R.string.bluetooth_auto_resume_label),
                            subtitle = null,
                            checked = bluetoothAutoResumeEnabled,
                            onCheckedChange = { onToggleBluetoothAutoResume() },
                            testTag = "settings_bluetooth_resume_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SettingsActionRow(
                            icon = if (isBatteryOptimizationIgnored) {
                                AppIcons.VerifiedUser
                            } else {
                                AppIcons.BatteryAlert
                            },
                            title = stringResource(R.string.battery_protection_title),
                            subtitle = stringResource(
                                if (isBatteryOptimizationIgnored) {
                                    R.string.battery_protection_active
                                } else {
                                    R.string.battery_protection_restricted
                                }
                            ),
                            badgeText = if (isBatteryOptimizationIgnored) {
                                stringResource(R.string.battery_protection_chip_ok)
                            } else {
                                stringResource(R.string.battery_protection_configure)
                            },
                            badgeHighlighted = !isBatteryOptimizationIgnored,
                            onClick = onOpenBatterySettings,
                            testTag = "settings_battery_row",
                        )
                        if (!notificationsGranted) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            SettingsActionRow(
                                icon = AppIcons.NotificationsActive,
                                title = stringResource(R.string.settings_notifications_label),
                                subtitle = stringResource(R.string.settings_notifications_desc),
                                badgeText = stringResource(R.string.settings_notifications_action),
                                badgeHighlighted = true,
                                onClick = onRequestNotificationPermission,
                                testTag = "settings_notifications_row",
                            )
                        }
                    }
                }
            }
        }

        item(key = "settings_audio_effects_card") {
            AudioEffectsSettingsSection(
                stateFlow = audioEffectsStateFlow,
                onToggleEnabled = onToggleAudioEffects,
                onOpenConfig = onOpenAudioEffectsConfig,
            )
        }

        item(key = "settings_ambient_volume_card") {
            AmbientVolumeSettingsSection(
                stateFlow = ambientVolumeStateFlow,
                onToggleEnabled = onToggleAmbientVolume,
                onOpenConfig = onOpenAmbientVolumeConfig,
            )
        }

        item(key = "settings_car_motion_card") {
            CarMotionSettingsSection(
                stateFlow = carMotionStateFlow,
                onToggleEnabled = onToggleCarMotion,
                onOpenConfig = onOpenCarMotionConfig,
            )
        }
    }
}

@Composable
private fun AudioEffectsSettingsSection(
    stateFlow: StateFlow<AudioEffectsUiState>,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenConfig: () -> Unit,
) {
    val state by stateFlow.collectAsStateWithLifecycle()
    val config = state.config
    val presetText = if (config.enabled) {
        audioPresetLabel(config.preset)
    } else {
        stringResource(R.string.sound_fx_status_off)
    }
    val extraText = if (config.skipSilenceEnabled) " • Pula silêncio" else ""

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.sound_fx_section),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    icon = AppIcons.SurroundSound,
                    title = stringResource(R.string.sound_fx_title),
                    subtitle = stringResource(R.string.sound_fx_desc),
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    testTag = "settings_sound_fx_switch",
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = AppIcons.Tune,
                    title = stringResource(R.string.sound_fx_configure),
                    subtitle = "Surround ${config.surround71Percent}% • Voz ${config.voiceClarityPercent}% • Graves ${config.bassBoostPercent}%$extraText",
                    badgeText = presetText,
                    badgeHighlighted = config.enabled || config.skipSilenceEnabled,
                    onClick = onOpenConfig,
                    testTag = "settings_sound_fx_config_row",
                )
            }
        }
    }
}

@Composable
private fun CarMotionSettingsSection(
    stateFlow: StateFlow<CarMotionUiState>,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenConfig: () -> Unit,
) {
    // Isolated collection prevents sensor updates from recomposing the whole Settings screen
    val state by stateFlow.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.car_motion_section),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    icon = AppIcons.DirectionsCar,
                    title = stringResource(R.string.car_motion_title),
                    subtitle = stringResource(R.string.car_motion_desc),
                    checked = state.config.enabled,
                    onCheckedChange = onToggleEnabled,
                    testTag = "settings_car_motion_switch",
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = AppIcons.Tune,
                    title = stringResource(R.string.car_motion_configure),
                    subtitle = buildString {
                        append(
                            when (state.config.sensitivity) {
                                com.example.player.CarMotionSensitivity.HIGH -> stringResource(R.string.car_motion_sensitivity_high)
                                com.example.player.CarMotionSensitivity.MEDIUM -> stringResource(R.string.car_motion_sensitivity_medium)
                                com.example.player.CarMotionSensitivity.LOW -> stringResource(R.string.car_motion_sensitivity_low)
                            },
                        )
                        append(" • ")
                        append(stringResource(R.string.car_motion_hold_seconds, state.config.holdSeconds))
                        if (state.config.requireBluetoothConnected) {
                            append(" • Bluetooth")
                        }
                    },
                    badgeText = carMotionStatusLabel(state),
                    badgeHighlighted = state.config.enabled && state.isMonitoring,
                    onClick = onOpenConfig,
                    testTag = "settings_car_motion_config_row",
                )
            }
        }
    }
}

@Composable
private fun AmbientVolumeSettingsSection(
    stateFlow: StateFlow<AmbientVolumeUiState>,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenConfig: () -> Unit,
) {
    // Isolated collection keeps live dB meter ticks from recomposing the whole Settings screen
    val state by stateFlow.collectAsStateWithLifecycle()
    val isReady = state.config.enabled && state.hasPermission

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ambient_volume_section),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    icon = if (isReady) AppIcons.Mic else AppIcons.MicOff,
                    title = stringResource(R.string.ambient_volume_title),
                    subtitle = stringResource(R.string.ambient_volume_desc),
                    checked = state.config.enabled,
                    onCheckedChange = onToggleEnabled,
                    testTag = "settings_ambient_volume_switch",
                )
                if (state.config.enabled && state.hasPermission) {
                    AmbientNoiseMeterCard(
                        currentDb = state.currentDb,
                        thresholdDb = state.config.noiseThresholdDb,
                        targetVolumePercent = state.targetVolumePercent,
                        appliedVolumePercent = state.appliedVolumePercent,
                        isListening = state.isListening,
                        isPreviewActive = false,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                SettingsActionRow(
                    icon = AppIcons.Tune,
                    title = stringResource(R.string.ambient_volume_configure),
                    subtitle = if (state.isQuietNightActive) {
                        "${stringResource(R.string.ambient_volume_night_active_badge)} • ${state.config.quietNightVolumePercent}%"
                    } else {
                        "${state.config.minVolumePercent}%–${state.config.maxVolumePercent}% • ${state.config.noiseThresholdDb} dB"
                    },
                    badgeText = ambientStatusLabel(state),
                    badgeHighlighted = state.isQuietNightActive || (state.config.enabled && (!state.hasPermission || state.isListening || state.isCalibrating)),
                    onClick = onOpenConfig,
                    testTag = "settings_ambient_volume_config_row",
                )
            }
        }
    }
}

@Composable
private fun ThemeSegmentedControl(
    selectedMode: AppThemeMode,
    onSelectMode: (AppThemeMode) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val items = listOf(
                Triple(AppThemeMode.LIGHT, R.string.theme_mode_light, AppIcons.LightMode),
                Triple(AppThemeMode.DARK, R.string.theme_mode_dark, AppIcons.DarkMode),
                Triple(AppThemeMode.SYSTEM, R.string.settings_theme_auto, AppIcons.BrightnessAuto),
            )
            items.forEach { (mode, labelRes, icon) ->
                val selected = mode == selectedMode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("settings_theme_${mode.name}"),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    badgeText: String? = null,
    badgeHighlighted: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (badgeHighlighted) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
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
        when {
            isLoading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            }
            badgeText != null && badgeHighlighted -> {
                FilledTonalButton(
                    onClick = onClick,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            badgeText != null -> {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = CircleShape,
                ) {
                    Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            else -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
