package com.example.player

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class MicInputOption(
    val id: String,
    val label: String,
    val isBuiltIn: Boolean = false,
)

data class AmbientVolumeConfig(
    val enabled: Boolean = false,
    val minVolumePercent: Int = 40,
    val maxVolumePercent: Int = 85,
    val noiseThresholdDb: Int = 50,
    val sensitivity: Float = 0.45f,
    val smoothingMs: Int = 1200,
    val useSystemVolume: Boolean = true,
    val compensatePlayback: Boolean = true,
    val quietNightStartEnabled: Boolean = true,
    val quietNightVolumePercent: Int = 15,
    val quietNightStartHour: Int = 22,
    val quietNightEndHour: Int = 6,
    val selectedMicId: String = AmbientVolumeController.MIC_AUTO,
) {
    fun normalized(): AmbientVolumeConfig {
        val safeMin = minVolumePercent.coerceIn(5, 90)
        val safeMax = maxVolumePercent.coerceIn((safeMin + 5).coerceAtMost(100), 100)
        return copy(
            minVolumePercent = safeMin,
            maxVolumePercent = safeMax,
            noiseThresholdDb = noiseThresholdDb.coerceIn(25, 85),
            sensitivity = sensitivity.coerceIn(0.1f, 1.0f),
            smoothingMs = smoothingMs.coerceIn(600, 3000),
            quietNightVolumePercent = quietNightVolumePercent.coerceIn(5, 40),
            quietNightStartHour = quietNightStartHour.coerceIn(0, 23),
            quietNightEndHour = quietNightEndHour.coerceIn(0, 23),
            selectedMicId = selectedMicId.ifBlank { AmbientVolumeController.MIC_AUTO },
        )
    }

    fun isHourInQuietNightWindow(hourOfDay: Int): Boolean {
        val start = quietNightStartHour
        val end = quietNightEndHour
        return if (start == end) {
            false
        } else if (start > end) {
            // Wraps past midnight (e.g. 22:00 to 06:00)
            hourOfDay >= start || hourOfDay < end
        } else {
            hourOfDay in start until end
        }
    }
}

data class AmbientVolumeUiState(
    val config: AmbientVolumeConfig = AmbientVolumeConfig(),
    val hasPermission: Boolean = false,
    val isListening: Boolean = false,
    val isPreviewActive: Boolean = false,
    val isCalibrating: Boolean = false,
    val isPausedByUser: Boolean = false,
    val isQuietNightActive: Boolean = false,
    val lastCalibratedThresholdDb: Int? = null,
    val currentDb: Float = 0f,
    val targetVolumePercent: Int = 40,
    val appliedVolumePercent: Int = 40,
    val availableMics: List<MicInputOption> = emptyList(),
    val errorMessage: String? = null,
)

class AmbientVolumePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): AmbientVolumeConfig {
        return AmbientVolumeConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            minVolumePercent = prefs.getInt(KEY_MIN_VOL, 40),
            maxVolumePercent = prefs.getInt(KEY_MAX_VOL, 85),
            noiseThresholdDb = prefs.getInt(KEY_THRESHOLD_DB, 50),
            sensitivity = prefs.getFloat(KEY_SENSITIVITY, 0.45f),
            smoothingMs = prefs.getInt(KEY_SMOOTHING_MS, 1200),
            useSystemVolume = prefs.getBoolean(KEY_USE_SYSTEM_VOLUME, true),
            compensatePlayback = prefs.getBoolean(KEY_COMPENSATE_PLAYBACK, true),
            quietNightStartEnabled = prefs.getBoolean(KEY_QUIET_NIGHT_ENABLED, true),
            quietNightVolumePercent = prefs.getInt(KEY_QUIET_NIGHT_VOLUME, 15),
            quietNightStartHour = prefs.getInt(KEY_QUIET_NIGHT_START_HOUR, 22),
            quietNightEndHour = prefs.getInt(KEY_QUIET_NIGHT_END_HOUR, 6),
            selectedMicId = prefs.getString(KEY_SELECTED_MIC_ID, AmbientVolumeController.MIC_AUTO)
                ?: AmbientVolumeController.MIC_AUTO,
        ).normalized()
    }

    fun save(config: AmbientVolumeConfig) {
        val normalized = config.normalized()
        prefs.edit()
            .putBoolean(KEY_ENABLED, normalized.enabled)
            .putInt(KEY_MIN_VOL, normalized.minVolumePercent)
            .putInt(KEY_MAX_VOL, normalized.maxVolumePercent)
            .putInt(KEY_THRESHOLD_DB, normalized.noiseThresholdDb)
            .putFloat(KEY_SENSITIVITY, normalized.sensitivity)
            .putInt(KEY_SMOOTHING_MS, normalized.smoothingMs)
            .putBoolean(KEY_USE_SYSTEM_VOLUME, normalized.useSystemVolume)
            .putBoolean(KEY_COMPENSATE_PLAYBACK, normalized.compensatePlayback)
            .putBoolean(KEY_QUIET_NIGHT_ENABLED, normalized.quietNightStartEnabled)
            .putInt(KEY_QUIET_NIGHT_VOLUME, normalized.quietNightVolumePercent)
            .putInt(KEY_QUIET_NIGHT_START_HOUR, normalized.quietNightStartHour)
            .putInt(KEY_QUIET_NIGHT_END_HOUR, normalized.quietNightEndHour)
            .putString(KEY_SELECTED_MIC_ID, normalized.selectedMicId)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_ambient_volume_prefs"
        private const val KEY_ENABLED = "ambient_enabled"
        private const val KEY_MIN_VOL = "ambient_min_volume_percent"
        private const val KEY_MAX_VOL = "ambient_max_volume_percent"
        private const val KEY_THRESHOLD_DB = "ambient_noise_threshold_db"
        private const val KEY_SENSITIVITY = "ambient_sensitivity"
        private const val KEY_SMOOTHING_MS = "ambient_smoothing_ms"
        private const val KEY_USE_SYSTEM_VOLUME = "ambient_use_system_volume"
        private const val KEY_COMPENSATE_PLAYBACK = "ambient_compensate_playback"
        private const val KEY_QUIET_NIGHT_ENABLED = "ambient_quiet_night_enabled"
        private const val KEY_QUIET_NIGHT_VOLUME = "ambient_quiet_night_volume"
        private const val KEY_QUIET_NIGHT_START_HOUR = "ambient_quiet_night_start_hour"
        private const val KEY_QUIET_NIGHT_END_HOUR = "ambient_quiet_night_end_hour"
        private const val KEY_SELECTED_MIC_ID = "ambient_selected_mic_id"
    }
}

/**
 * Monitors continuous ambient noise via [AudioRecord] using a continuous
 * blocking 8 kHz mono PCM stream (no ring-buffer stalling), DC-offset removal,
 * percentile spike rejection, speaker-bleed compensation, hysteresis,
 * asymmetric attack/release smoothing, single-step slew limiting, and manual
 * hardware-volume override detection.
 *
 * Monitoring only runs while the app is in the foreground (never via a
 * background microphone foreground service), respecting Android 14+ limits.
 */
class AmbientVolumeController(
    context: Context,
    private val onApplyPlayerVolume: (Float) -> Unit,
) {
    private val appContext = context.applicationContext
    private val preferences = AmbientVolumePreferences(appContext)
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var monitoringJob: Job? = null
    private val calibrationLock = Any()
    private var calibrationSamples = mutableListOf<Float>()
    @Volatile
    private var isForeground: Boolean = true
    @Volatile
    private var isPlaying: Boolean = false
    @Volatile
    private var isPreviewing: Boolean = false
    @Volatile
    private var isCalibrating: Boolean = false
    @Volatile
    private var manualOverrideUntilMs: Long = 0L

    private val initialConfig = preferences.load()
    private val _uiState = MutableStateFlow(
        AmbientVolumeUiState(
            config = initialConfig,
            hasPermission = hasRecordAudioPermission(),
            isQuietNightActive = isQuietNightWithoutBluetooth(initialConfig),
            targetVolumePercent = initialConfig.minVolumePercent,
            appliedVolumePercent = currentSystemVolumePercent(),
            availableMics = queryAvailableMics(),
        )
    )
    val uiState: StateFlow<AmbientVolumeUiState> = _uiState.asStateFlow()

    @Volatile
    private var nightStartAppliedForSession: Boolean = false

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshPermission() {
        val granted = hasRecordAudioPermission()
        val nightActive = isQuietNightWithoutBluetooth(_uiState.value.config)
        _uiState.update {
            it.copy(
                hasPermission = granted,
                isQuietNightActive = nightActive,
                availableMics = queryAvailableMics(),
                errorMessage = if (granted) null else it.errorMessage,
            )
        }
        evaluateMonitoringState()
    }

    fun selectMic(micId: String) {
        val previous = _uiState.value.config.selectedMicId
        if (previous == micId) return
        val updated = _uiState.value.config.copy(selectedMicId = micId).normalized()
        preferences.save(updated)
        _uiState.update { it.copy(config = updated, lastCalibratedThresholdDb = null) }
        if (monitoringJob?.isActive == true) {
            stopMonitoring()
            evaluateMonitoringState()
        }
    }

    fun setEnabled(enabled: Boolean) {
        val updated = _uiState.value.config.copy(enabled = enabled).normalized()
        preferences.save(updated)
        manualOverrideUntilMs = 0L
        val granted = hasRecordAudioPermission()
        _uiState.update {
            it.copy(
                config = updated,
                hasPermission = granted,
                isPausedByUser = false,
                errorMessage = if (enabled && !granted) {
                    "Permita o uso do microfone para ativar o volume automático."
                } else {
                    null
                },
            )
        }
        if (!enabled) {
            onApplyPlayerVolume(1.0f)
        }
        evaluateMonitoringState()
    }

    fun updateConfig(transform: (AmbientVolumeConfig) -> AmbientVolumeConfig) {
        val current = _uiState.value.config
        val updated = transform(current).normalized()
        preferences.save(updated)
        val switchedToSystem = !current.useSystemVolume && updated.useSystemVolume
        manualOverrideUntilMs = 0L
        _uiState.update {
            val nightActive = isQuietNightWithoutBluetooth(updated)
            val recomputedTarget = computeTargetVolumePercent(
                ambientDb = it.currentDb,
                config = updated,
                quietNightActive = nightActive,
            )
            it.copy(
                config = updated,
                isPausedByUser = false,
                isQuietNightActive = nightActive,
                targetVolumePercent = recomputedTarget,
                lastCalibratedThresholdDb = if (updated.noiseThresholdDb != current.noiseThresholdDb) {
                    null
                } else {
                    it.lastCalibratedThresholdDb
                },
            )
        }
        if (switchedToSystem) {
            onApplyPlayerVolume(1.0f)
        }
        evaluateMonitoringState()
    }

    fun resetConfig() {
        val keepEnabled = _uiState.value.config.enabled && hasRecordAudioPermission()
        val defaults = AmbientVolumeConfig(enabled = keepEnabled)
        preferences.save(defaults)
        manualOverrideUntilMs = 0L
        _uiState.update {
            it.copy(
                config = defaults,
                isPausedByUser = false,
                lastCalibratedThresholdDb = null,
                targetVolumePercent = defaults.minVolumePercent,
                errorMessage = null,
            )
        }
        evaluateMonitoringState()
    }

    fun setPreviewActive(active: Boolean) {
        isPreviewing = active
        _uiState.update {
            it.copy(
                isPreviewActive = active,
                hasPermission = hasRecordAudioPermission(),
                errorMessage = if (!active) null else it.errorMessage,
            )
        }
        evaluateMonitoringState()
    }

    fun calibrateBaseline() {
        if (!hasRecordAudioPermission() || isCalibrating) return
        synchronized(calibrationLock) {
            calibrationSamples.clear()
        }
        isCalibrating = true
        _uiState.update {
            it.copy(
                isCalibrating = true,
                lastCalibratedThresholdDb = null,
                errorMessage = null,
            )
        }
        evaluateMonitoringState()
    }

    fun onPlaybackStateChanged(playing: Boolean) {
        isPlaying = playing
        if (!playing) {
            // Allow next session start to respect night quiet volume again if hours changed
            nightStartAppliedForSession = false
        }
        evaluateMonitoringState()
    }

    /**
     * When starting playback at night/late night without a Bluetooth output
     * device connected, gently drops volume down to the configured near-minimum
     * level so audio doesn't start loud in a quiet room. Never raises volume if
     * it is already lower.
     */
    fun applyNightQuietStartIfNeeded(forceCheck: Boolean = false) {
        val config = _uiState.value.config
        val nightActive = isQuietNightWithoutBluetooth(config)
        _uiState.update { it.copy(isQuietNightActive = nightActive) }
        if (!nightActive) return
        if (!forceCheck && nightStartAppliedForSession) return
        nightStartAppliedForSession = true

        val targetPercent = config.quietNightVolumePercent.coerceIn(5, 40)
        if (config.useSystemVolume) {
            val manager = audioManager ?: return
            val maxSteps = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val currentStep = manager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxSteps)
            // Pick at least 1 step so it is near-minimum rather than completely muted
            val targetStep = ((targetPercent / 100f) * maxSteps).roundToInt().coerceIn(1, maxSteps)
            if (currentStep > targetStep) {
                try {
                    manager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                    val appliedPct = ((targetStep.toFloat() / maxSteps.toFloat()) * 100f).roundToInt()
                    _uiState.update {
                        it.copy(
                            appliedVolumePercent = appliedPct,
                            targetVolumePercent = minOf(it.targetVolumePercent, appliedPct),
                        )
                    }
                } catch (_: SecurityException) {
                    onApplyPlayerVolume(targetPercent / 100f)
                }
            }
        } else {
            val currentPct = _uiState.value.appliedVolumePercent
            if (currentPct > targetPercent) {
                onApplyPlayerVolume(targetPercent / 100f)
                _uiState.update {
                    it.copy(
                        appliedVolumePercent = targetPercent,
                        targetVolumePercent = targetPercent,
                    )
                }
            }
        }
    }

    fun isQuietNightWithoutBluetooth(config: AmbientVolumeConfig = _uiState.value.config): Boolean {
        if (!config.quietNightStartEnabled) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (!config.isHourInQuietNightWindow(hour)) return false
        return !isBluetoothOutputConnected()
    }

    private fun isBluetoothOutputConnected(): Boolean {
        val manager = audioManager ?: return false
        val devices = try {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Exception) {
            return false
        }
        return devices.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }

    fun onAppForegrounded() {
        isForeground = true
        refreshPermission()
    }

    fun onAppBackgrounded() {
        isForeground = false
        isCalibrating = false
        _uiState.update { it.copy(isCalibrating = false, isPausedByUser = false) }
        stopMonitoring()
    }

    fun release() {
        isCalibrating = false
        stopMonitoring()
        onApplyPlayerVolume(1.0f)
        scope.cancel()
    }

    private fun evaluateMonitoringState() {
        val state = _uiState.value
        val shouldListen = isForeground &&
            hasRecordAudioPermission() &&
            ((state.config.enabled && isPlaying) || isPreviewing || isCalibrating)

        if (shouldListen) {
            startMonitoring()
        } else {
            stopMonitoring()
        }
    }

    private fun startMonitoring() {
        if (monitoringJob?.isActive == true) return
        monitoringJob = scope.launch {
            runMicLoop()
        }
    }

    private fun stopMonitoring() {
        monitoringJob?.cancel()
        monitoringJob = null
        _uiState.update {
            if (!it.isListening && !it.isPausedByUser) it
            else it.copy(isListening = false, isPausedByUser = false)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runMicLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            finishCalibrationWithError("Microfone indisponível neste dispositivo.")
            return
        }

        // Keep buffer generous enough to avoid underruns while reading continuously every 100 ms
        val bufferSize = maxOf(minBuf * 2, CHUNK_SAMPLES * 4)
        val selectedMicId = _uiState.value.config.selectedMicId
        val recorder = createAudioRecord(bufferSize, selectedMicId)
        if (recorder == null) {
            finishCalibrationWithError("Não foi possível abrir o microfone agora.")
            return
        }

        val pcmBuffer = ShortArray(CHUNK_SAMPLES)
        val recentDbWindow = ArrayDeque<Float>(PERCENTILE_WINDOW_SIZE)
        var effectiveDb = _uiState.value.currentDb.takeIf { it > 0f } ?: 38f
        var latchedDb = effectiveDb
        var smoothedVolume = if (_uiState.value.config.useSystemVolume) {
            currentSystemVolumePercent().toFloat()
        } else {
            _uiState.value.appliedVolumePercent.toFloat().coerceIn(5f, 100f)
        }
        var lastWrittenSystemStep = currentSystemVolumeStep()
        var lastAppliedPlayerInt = smoothedVolume.roundToInt()
        var lastVolumeChangeMs = 0L
        var lastUiEmitMs = 0L
        var lastReportedDb = -1f
        var lastReportedPaused = false
        var wasSystemMode = _uiState.value.config.useSystemVolume

        try {
            recorder.startRecording()
            _uiState.update { it.copy(isListening = true, errorMessage = null) }

            while (currentCoroutineContext().isActive) {
                // Blocking read paced by hardware clock (100 ms per chunk, no artificial delay starving buffer)
                val read = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    recorder.read(pcmBuffer, 0, pcmBuffer.size, AudioRecord.READ_BLOCKING)
                } else {
                    recorder.read(pcmBuffer, 0, pcmBuffer.size)
                }
                if (read <= 0) continue

                val rawDb = computeDcRemovedDb(pcmBuffer, read)
                val now = System.currentTimeMillis()
                val config = _uiState.value.config

                // One-tap silence calibration collects clean uncompensated samples
                if (isCalibrating) {
                    collectCalibrationSample(rawDb)
                }

                // Subtract conservative estimated bleed from our own playback so speakers don't feed back
                val bleedDb = if (config.compensatePlayback && isPlaying && !isCalibrating) {
                    estimatePlaybackBleedDb(currentOutputPercent(config.useSystemVolume))
                } else {
                    0f
                }
                val compensatedDb = (rawDb - bleedDb).coerceIn(10f, 100f)

                // Rolling 35th-percentile ignores claps, coughs, bumps, and podcast speech peaks
                if (recentDbWindow.size >= PERCENTILE_WINDOW_SIZE) {
                    recentDbWindow.removeFirst()
                }
                recentDbWindow.addLast(compensatedDb)
                val robustDb = percentile(recentDbWindow, 0.35f)

                // Asymmetric smoothing: rises smoothly, falls ~3x slower to avoid pumping
                val alpha = if (robustDb > effectiveDb) DB_ATTACK_ALPHA else DB_RELEASE_ALPHA
                effectiveDb += (robustDb - effectiveDb) * alpha

                // Hysteresis deadband prevents fluttering right on the threshold edge
                if (abs(effectiveDb - latchedDb) >= HYSTERESIS_DB) {
                    latchedDb = effectiveDb
                }

                val nightActive = isQuietNightWithoutBluetooth(config)
                val targetPercent = computeTargetVolumePercent(
                    ambientDb = latchedDb,
                    config = config,
                    quietNightActive = nightActive,
                )
                val effectiveMinPercent = if (nightActive) {
                    minOf(config.minVolumePercent, config.quietNightVolumePercent)
                } else {
                    config.minVolumePercent
                }

                // Re-sync tracking if user toggled between system and internal player volume
                if (config.useSystemVolume != wasSystemMode) {
                    wasSystemMode = config.useSystemVolume
                    lastWrittenSystemStep = currentSystemVolumeStep()
                    smoothedVolume = currentOutputPercent(config.useSystemVolume).toFloat()
                    lastAppliedPlayerInt = smoothedVolume.roundToInt()
                    manualOverrideUntilMs = 0L
                }

                var isPausedByUserNow = now < manualOverrideUntilMs

                if (config.enabled && isPlaying && !isCalibrating) {
                    if (config.useSystemVolume) {
                        val currentStep = currentSystemVolumeStep()
                        // Detect manual hardware volume button press so we don't fight the user
                        if (currentStep != lastWrittenSystemStep) {
                            lastWrittenSystemStep = currentStep
                            smoothedVolume = currentSystemVolumePercent().toFloat()
                            manualOverrideUntilMs = now + MANUAL_OVERRIDE_PAUSE_MS
                            isPausedByUserNow = true
                        }
                    }

                    if (!isPausedByUserNow) {
                        val rising = targetPercent > smoothedVolume
                        val tauMs = if (rising) {
                            config.smoothingMs.toFloat()
                        } else {
                            config.smoothingMs.toFloat() * RELEASE_SLOWDOWN_FACTOR
                        }
                        val stepFactor = (CHUNK_DURATION_MS.toFloat() / tauMs).coerceIn(0.02f, 0.35f)
                        smoothedVolume += (targetPercent - smoothedVolume) * stepFactor

                        if (config.useSystemVolume) {
                            if (now - lastVolumeChangeMs >= SYSTEM_STEP_INTERVAL_MS) {
                                val applied = applySystemVolumeSlew(
                                    desiredPercent = smoothedVolume.roundToInt(),
                                    minPercent = effectiveMinPercent,
                                    maxPercent = config.maxVolumePercent,
                                )
                                if (applied != null) {
                                    lastWrittenSystemStep = applied.step
                                    lastAppliedPlayerInt = applied.percent
                                    lastVolumeChangeMs = now
                                }
                            }
                        } else if (now - lastVolumeChangeMs >= PLAYER_STEP_INTERVAL_MS) {
                            val clampedTarget = smoothedVolume.roundToInt().coerceIn(
                                effectiveMinPercent,
                                config.maxVolumePercent,
                            )
                            val delta = (clampedTarget - lastAppliedPlayerInt)
                                .coerceIn(-MAX_PLAYER_STEP_PERCENT, MAX_PLAYER_STEP_PERCENT)
                            if (delta != 0) {
                                val nextInt = (lastAppliedPlayerInt + delta).coerceIn(
                                    effectiveMinPercent,
                                    config.maxVolumePercent,
                                )
                                lastAppliedPlayerInt = nextInt
                                lastVolumeChangeMs = now
                                onApplyPlayerVolume(nextInt / 100f)
                            }
                        }
                    }
                }

                val dbChanged = abs(effectiveDb - lastReportedDb) >= 0.6f
                val targetChanged = targetPercent != _uiState.value.targetVolumePercent
                val pausedChanged = isPausedByUserNow != lastReportedPaused
                if (now - lastUiEmitMs >= UI_EMIT_INTERVAL_MS && (dbChanged || targetChanged || pausedChanged)) {
                    lastUiEmitMs = now
                    lastReportedDb = effectiveDb
                    lastReportedPaused = isPausedByUserNow
                    val displayApplied = if (config.useSystemVolume) {
                        currentSystemVolumePercent()
                    } else {
                        lastAppliedPlayerInt
                    }
                    _uiState.update {
                        it.copy(
                            isListening = true,
                            isPausedByUser = isPausedByUserNow,
                            isQuietNightActive = nightActive,
                            currentDb = effectiveDb,
                            targetVolumePercent = targetPercent,
                            appliedVolumePercent = displayApplied,
                        )
                    }
                }
            }
        } catch (_: SecurityException) {
            finishCalibrationWithError("Permissão de microfone revogada.", revoked = true)
        } catch (_: Exception) {
            finishCalibrationWithError("Falha ao ler o nível de ruído ambiente.")
        } finally {
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (_: Exception) {
                // Ignore stop race on release
            }
            try {
                recorder.release()
            } catch (_: Exception) {
                // Ignore release error
            }
            _uiState.update { it.copy(isListening = false, isPausedByUser = false) }
        }
    }

    private fun collectCalibrationSample(rawDb: Float) {
        val resultThreshold: Int? = synchronized(calibrationLock) {
            if (!isCalibrating) return
            calibrationSamples.add(rawDb)
            if (calibrationSamples.size >= CALIBRATION_SAMPLE_COUNT) {
                val sorted = calibrationSamples.sorted()
                // Ignore initial transient samples by taking median of collected window
                val baseline = sorted[sorted.size / 2]
                calibrationSamples.clear()
                isCalibrating = false
                (baseline + CALIBRATION_MARGIN_DB).roundToInt().coerceIn(25, 85)
            } else {
                null
            }
        }
        if (resultThreshold != null) {
            val updated = _uiState.value.config.copy(noiseThresholdDb = resultThreshold).normalized()
            preferences.save(updated)
            manualOverrideUntilMs = 0L
            _uiState.update {
                it.copy(
                    config = updated,
                    isCalibrating = false,
                    isPausedByUser = false,
                    lastCalibratedThresholdDb = resultThreshold,
                    targetVolumePercent = computeTargetVolumePercent(it.currentDb, updated),
                )
            }
            evaluateMonitoringState()
        }
    }

    private fun finishCalibrationWithError(message: String, revoked: Boolean = false) {
        isCalibrating = false
        synchronized(calibrationLock) {
            calibrationSamples.clear()
        }
        _uiState.update {
            it.copy(
                isListening = false,
                isCalibrating = false,
                hasPermission = if (revoked) false else it.hasPermission,
                errorMessage = message,
            )
        }
    }

    private fun computeDcRemovedDb(buffer: ShortArray, count: Int): Float {
        var mean = 0.0
        for (i in 0 until count) {
            mean += buffer[i].toDouble()
        }
        mean /= count.toDouble()

        var sumSquares = 0.0
        for (i in 0 until count) {
            val centered = buffer[i].toDouble() - mean
            sumSquares += centered * centered
        }
        val rms = sqrt(sumSquares / count.toDouble())
        return if (rms > 1.0) {
            val dbfs = 20.0 * log10(rms / 32767.0)
            (dbfs + DBFS_TO_SPL_OFFSET).coerceIn(10.0, 100.0).toFloat()
        } else {
            10f
        }
    }

    private fun percentile(window: ArrayDeque<Float>, q: Float): Float {
        if (window.isEmpty()) return 0f
        val sorted = window.sorted()
        val index = ((sorted.size - 1) * q).roundToInt().coerceIn(0, sorted.lastIndex)
        return sorted[index]
    }

    /**
     * Estimates how much of the microphone reading is likely coming from the
     * app's own playback instead of outside ambient noise.
     */
    private fun estimatePlaybackBleedDb(outputVolumePercent: Int): Float {
        val manager = audioManager ?: return 0f
        val maxBleed = when (detectOutputRoute(manager)) {
            OutputRoute.HEADPHONES -> 0f
            OutputRoute.BLUETOOTH -> 6f
            OutputRoute.SPEAKER -> 14f
        }
        if (maxBleed == 0f) return 0f
        val fraction = (outputVolumePercent / 100f).coerceIn(0f, 1f)
        return maxBleed * fraction * fraction
    }

    private fun detectOutputRoute(manager: AudioManager): OutputRoute {
        val devices = try {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Exception) {
            return OutputRoute.SPEAKER
        }
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLE_HEADSET -> return OutputRoute.HEADPHONES
            }
        }
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> return OutputRoute.BLUETOOTH
            }
        }
        return OutputRoute.SPEAKER
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSize: Int, selectedMicId: String): AudioRecord? {
        val preferredDevice = findInputDeviceById(selectedMicId)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            try {
                val record = AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    if (preferredDevice != null) {
                        record.setPreferredDevice(preferredDevice)
                    }
                    return record
                }
                record.release()
            } catch (_: Exception) {
                // Try fallback audio source
            }
        }
        return null
    }

    private fun queryAvailableMics(): List<MicInputOption> {
        val options = mutableListOf(
            MicInputOption(id = MIC_AUTO, label = "Automático"),
            MicInputOption(id = MIC_SPEAKERPHONE, label = "Viva-voz (celular)", isBuiltIn = true),
        )
        val manager = audioManager ?: return options
        val devices = try {
            manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        } catch (_: Exception) {
            return options
        }
        var builtInIndex = 0
        val seenIds = HashSet<String>()
        for (device in devices) {
            val id = device.id.toString()
            if (!seenIds.add(id)) continue
            when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> {
                    val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        device.address.lowercase()
                    } else {
                        ""
                    }
                    val label = when {
                        address.contains("top") -> "Mic superior"
                        address.contains("back") -> "Mic traseiro (viva-voz)"
                        address.contains("bottom") -> "Mic inferior"
                        address.contains("front") -> "Mic frontal"
                        builtInIndex == 0 -> "Mic do celular"
                        else -> "Mic interno ${builtInIndex + 1}"
                    }
                    builtInIndex++
                    options.add(MicInputOption(id = "dev_$id", label = label, isBuiltIn = true))
                }
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
                    options.add(MicInputOption(id = "dev_$id", label = "Bluetooth"))
                }
                AudioDeviceInfo.TYPE_BLE_HEADSET -> {
                    options.add(MicInputOption(id = "dev_$id", label = "Fone BLE"))
                }
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> {
                    options.add(MicInputOption(id = "dev_$id", label = "Fone com fio"))
                }
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE -> {
                    options.add(MicInputOption(id = "dev_$id", label = "Mic USB"))
                }
            }
        }
        return options
    }

    private fun findInputDeviceById(selectedMicId: String): AudioDeviceInfo? {
        if (selectedMicId == MIC_AUTO) return null
        val manager = audioManager ?: return null
        val devices = try {
            manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        } catch (_: Exception) {
            return null
        }
        if (selectedMicId == MIC_SPEAKERPHONE) {
            val builtIns = devices.filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val speakerCandidate = builtIns.firstOrNull {
                    val addr = it.address.lowercase()
                    addr.contains("back") || addr.contains("top")
                }
                if (speakerCandidate != null) return speakerCandidate
            }
            return builtIns.firstOrNull()
        }
        val targetDeviceId = selectedMicId.removePrefix("dev_").toIntOrNull() ?: return null
        return devices.firstOrNull { it.id == targetDeviceId }
    }

    private data class AppliedStep(val step: Int, val percent: Int)

    private fun applySystemVolumeSlew(
        desiredPercent: Int,
        minPercent: Int,
        maxPercent: Int,
    ): AppliedStep? {
        val manager = audioManager ?: return null
        val maxSteps = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = desiredPercent.coerceIn(minPercent, maxPercent)
        val minStep = ((minPercent / 100f) * maxSteps).roundToInt().coerceIn(0, maxSteps)
        val maxStep = ((maxPercent / 100f) * maxSteps).roundToInt().coerceIn(minStep, maxSteps)
        val targetStep = ((clamped / 100f) * maxSteps).roundToInt().coerceIn(minStep, maxStep)
        val currentStep = manager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxSteps)

        if (currentStep == targetStep) return null
        val nextStep = if (targetStep > currentStep) currentStep + 1 else currentStep - 1
        return try {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, nextStep, 0)
            AppliedStep(
                step = nextStep,
                percent = ((nextStep.toFloat() / maxSteps.toFloat()) * 100f).roundToInt(),
            )
        } catch (_: SecurityException) {
            // Fallback safely if DND blocks stream volume mutation
            onApplyPlayerVolume(clamped / 100f)
            null
        }
    }

    private fun currentOutputPercent(useSystemVolume: Boolean): Int {
        return if (useSystemVolume) currentSystemVolumePercent() else _uiState.value.appliedVolumePercent
    }

    private fun currentSystemVolumeStep(): Int {
        val manager = audioManager ?: return 0
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun currentSystemVolumePercent(): Int {
        val manager = audioManager ?: return 60
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return ((current.toFloat() / max.toFloat()) * 100f).roundToInt()
    }

    private enum class OutputRoute {
        HEADPHONES,
        BLUETOOTH,
        SPEAKER,
    }

    companion object {
        const val MIC_AUTO = "auto"
        const val MIC_SPEAKERPHONE = "speakerphone"
        private const val SAMPLE_RATE_HZ = 8_000
        private const val CHUNK_SAMPLES = 800 // 100 ms continuous blocking read
        private const val CHUNK_DURATION_MS = 100L
        private const val PERCENTILE_WINDOW_SIZE = 8 // 800 ms rolling window
        private const val UI_EMIT_INTERVAL_MS = 250L
        private const val SYSTEM_STEP_INTERVAL_MS = 750L
        private const val PLAYER_STEP_INTERVAL_MS = 250L
        private const val MAX_PLAYER_STEP_PERCENT = 2
        private const val MANUAL_OVERRIDE_PAUSE_MS = 12_000L
        private const val DBFS_TO_SPL_OFFSET = 90.0
        private const val DB_ATTACK_ALPHA = 0.22f
        private const val DB_RELEASE_ALPHA = 0.07f
        private const val HYSTERESIS_DB = 3.0f
        private const val RELEASE_SLOWDOWN_FACTOR = 3.2f
        private const val CALIBRATION_SAMPLE_COUNT = 14 // ~1.4 seconds
        private const val CALIBRATION_MARGIN_DB = 5f

        fun computeTargetVolumePercent(
            ambientDb: Float,
            config: AmbientVolumeConfig,
            quietNightActive: Boolean = false,
        ): Int {
            val safe = config.normalized()
            val effectiveMin = if (quietNightActive) {
                minOf(safe.minVolumePercent, safe.quietNightVolumePercent)
            } else {
                safe.minVolumePercent
            }
            if (ambientDb <= safe.noiseThresholdDb) return effectiveMin
            // Higher sensitivity reaches max volume in a narrower dB span above threshold
            val dynamicSpanDb = (45f - safe.sensitivity * 27f).coerceAtLeast(14f)
            val ratio = ((ambientDb - safe.noiseThresholdDb) / dynamicSpanDb).coerceIn(0f, 1f)
            val mapped = effectiveMin + (safe.maxVolumePercent - effectiveMin) * ratio
            return mapped.roundToInt().coerceIn(effectiveMin, safe.maxVolumePercent)
        }
    }
}
