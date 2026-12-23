package com.example.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.sqrt

enum class CarMotionSensitivity(val thresholdMps2: Float) {
    HIGH(0.45f),
    MEDIUM(0.75f),
    LOW(1.25f),
}

data class CarMotionConfig(
    val enabled: Boolean = false,
    val sensitivity: CarMotionSensitivity = CarMotionSensitivity.MEDIUM,
    val holdSeconds: Int = 3,
    val requireBluetoothConnected: Boolean = true,
) {
    fun normalized(): CarMotionConfig = copy(
        holdSeconds = holdSeconds.coerceIn(2, 8),
    )
}

data class CarMotionUiState(
    val config: CarMotionConfig = CarMotionConfig(),
    val sensorAvailable: Boolean = false,
    val isMonitoring: Boolean = false,
    val isPreviewActive: Boolean = false,
    val isPlaying: Boolean = false,
    val hasMediaItem: Boolean = false,
    val isBluetoothConnected: Boolean = false,
    val currentAcceleration: Float = 0f,
    val holdProgress: Float = 0f,
    val resumeTriggerCount: Int = 0,
)

class CarMotionPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): CarMotionConfig {
        val rawSens = prefs.getString(KEY_SENSITIVITY, CarMotionSensitivity.MEDIUM.name)
        val sensitivity = runCatching {
            CarMotionSensitivity.valueOf(rawSens ?: CarMotionSensitivity.MEDIUM.name)
        }.getOrDefault(CarMotionSensitivity.MEDIUM)

        return CarMotionConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            sensitivity = sensitivity,
            holdSeconds = prefs.getInt(KEY_HOLD_SECONDS, 3),
            requireBluetoothConnected = prefs.getBoolean(KEY_REQUIRE_BT, true),
        ).normalized()
    }

    fun save(config: CarMotionConfig) {
        val normalized = config.normalized()
        prefs.edit()
            .putBoolean(KEY_ENABLED, normalized.enabled)
            .putString(KEY_SENSITIVITY, normalized.sensitivity.name)
            .putInt(KEY_HOLD_SECONDS, normalized.holdSeconds)
            .putBoolean(KEY_REQUIRE_BT, normalized.requireBluetoothConnected)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_car_motion_prefs"
        private const val KEY_ENABLED = "car_motion_enabled"
        private const val KEY_SENSITIVITY = "car_motion_sensitivity"
        private const val KEY_HOLD_SECONDS = "car_motion_hold_seconds"
        private const val KEY_REQUIRE_BT = "car_motion_require_bt"
    }
}

/**
 * Uses the device accelerometer / linear acceleration sensor (zero runtime permissions)
 * at [SensorManager.SENSOR_DELAY_NORMAL] to detect sustained vehicle movement and
 * automatically resume paused playback.
 */
class CarMotionResumeController(
    context: Context,
    private val onResumePlayback: () -> Unit,
) : SensorEventListener {
    private val appContext = context.applicationContext
    private val preferences = CarMotionPreferences(appContext)
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val linearSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val fallbackAccelSensor: Sensor? = if (linearSensor == null) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } else {
        null
    }
    private val activeSensor: Sensor? = linearSensor ?: fallbackAccelSensor

    private var isRegistered: Boolean = false
    private var isPlaying: Boolean = false
    private var hasMediaItem: Boolean = false
    private var isPreviewActive: Boolean = false

    private val gravity = FloatArray(3)
    private var gravityInitialized = false
    private var smoothedAccel = 0f
    private var sustainedMotionMs = 0f
    private var lastEventTimeMs = 0L
    private var lastUiEmitMs = 0L
    private var lastResumeTriggerMs = 0L

    private val _uiState = MutableStateFlow(
        CarMotionUiState(
            config = preferences.load(),
            sensorAvailable = activeSensor != null,
            isBluetoothConnected = isBluetoothAudioConnected(),
        )
    )
    val uiState: StateFlow<CarMotionUiState> = _uiState.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        val updated = _uiState.value.config.copy(enabled = enabled).normalized()
        preferences.save(updated)
        _uiState.update {
            it.copy(
                config = updated,
                isBluetoothConnected = isBluetoothAudioConnected(),
            )
        }
        resetMotionAccumulators()
        evaluateListenerState()
    }

    fun updateConfig(transform: (CarMotionConfig) -> CarMotionConfig) {
        val updated = transform(_uiState.value.config).normalized()
        preferences.save(updated)
        _uiState.update {
            it.copy(
                config = updated,
                isBluetoothConnected = isBluetoothAudioConnected(),
            )
        }
        evaluateListenerState()
    }

    fun resetConfig() {
        val keepEnabled = _uiState.value.config.enabled
        val defaults = CarMotionConfig(enabled = keepEnabled)
        preferences.save(defaults)
        _uiState.update {
            it.copy(
                config = defaults,
                isBluetoothConnected = isBluetoothAudioConnected(),
            )
        }
        resetMotionAccumulators()
        evaluateListenerState()
    }

    fun setPreviewActive(active: Boolean) {
        isPreviewActive = active
        _uiState.update {
            it.copy(
                isPreviewActive = active,
                isBluetoothConnected = isBluetoothAudioConnected(),
            )
        }
        if (!active) {
            resetMotionAccumulators()
        }
        evaluateListenerState()
    }

    fun onPlaybackStateChanged(playing: Boolean, hasLoadedEpisode: Boolean) {
        isPlaying = playing
        hasMediaItem = hasLoadedEpisode
        if (playing) {
            resetMotionAccumulators()
        }
        _uiState.update {
            it.copy(
                isPlaying = playing,
                hasMediaItem = hasLoadedEpisode,
                isBluetoothConnected = isBluetoothAudioConnected(),
            )
        }
        evaluateListenerState()
    }

    fun refreshStatus() {
        _uiState.update {
            it.copy(isBluetoothConnected = isBluetoothAudioConnected())
        }
        evaluateListenerState()
    }

    fun release() {
        unregisterSensor()
    }

    private fun evaluateListenerState() {
        val state = _uiState.value
        val btOk = !state.config.requireBluetoothConnected || isBluetoothAudioConnected()
        val shouldMonitor = activeSensor != null && (
            isPreviewActive ||
                (state.config.enabled && hasMediaItem && !isPlaying && btOk)
            )
        if (shouldMonitor) {
            registerSensor()
        } else {
            unregisterSensor()
        }
    }

    private fun registerSensor() {
        val manager = sensorManager ?: return
        val sensor = activeSensor ?: return
        if (isRegistered) return
        val ok = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        if (ok) {
            isRegistered = true
            lastEventTimeMs = System.currentTimeMillis()
            _uiState.update { it.copy(isMonitoring = true) }
        }
    }

    private fun unregisterSensor() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
        resetMotionAccumulators()
        _uiState.update {
            it.copy(
                isMonitoring = false,
                currentAcceleration = 0f,
                holdProgress = 0f,
            )
        }
    }

    private fun resetMotionAccumulators() {
        smoothedAccel = 0f
        sustainedMotionMs = 0f
        gravityInitialized = false
        lastEventTimeMs = 0L
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val linearMagnitude = if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            sqrt(x * x + y * y + z * z)
        } else {
            // High-pass gravity isolation when hardware linear acceleration isn't present
            if (!gravityInitialized) {
                gravity[0] = event.values[0]
                gravity[1] = event.values[1]
                gravity[2] = event.values[2]
                gravityInitialized = true
                0f
            } else {
                val alpha = 0.8f
                gravity[0] = alpha * gravity[0] + (1f - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1f - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1f - alpha) * event.values[2]
                val lx = event.values[0] - gravity[0]
                val ly = event.values[1] - gravity[1]
                val lz = event.values[2] - gravity[2]
                sqrt(lx * lx + ly * ly + lz * lz)
            }
        }

        val now = System.currentTimeMillis()
        val dtMs = if (lastEventTimeMs > 0L) (now - lastEventTimeMs).coerceIn(10L, 1000L) else 200L
        lastEventTimeMs = now

        smoothedAccel += (linearMagnitude - smoothedAccel) * 0.35f

        val config = _uiState.value.config
        val threshold = config.sensitivity.thresholdMps2
        val requiredHoldMs = config.holdSeconds * 1000f

        if (smoothedAccel >= threshold) {
            sustainedMotionMs = (sustainedMotionMs + dtMs).coerceAtMost(requiredHoldMs)
        } else {
            // Decay gently so momentary pauses/stops don't instantly wipe out sustained motion
            sustainedMotionMs = (sustainedMotionMs - dtMs * 0.65f).coerceAtLeast(0f)
        }

        val progress = (sustainedMotionMs / requiredHoldMs).coerceIn(0f, 1f)

        val shouldTriggerResume = config.enabled &&
            hasMediaItem &&
            !isPlaying &&
            progress >= 1f &&
            (now - lastResumeTriggerMs >= RESUME_COOLDOWN_MS) &&
            (!config.requireBluetoothConnected || isBluetoothAudioConnected())

        if (shouldTriggerResume) {
            lastResumeTriggerMs = now
            sustainedMotionMs = 0f
            _uiState.update {
                it.copy(
                    currentAcceleration = smoothedAccel,
                    holdProgress = 1f,
                    resumeTriggerCount = it.resumeTriggerCount + 1,
                )
            }
            onResumePlayback()
            return
        }

        if (now - lastUiEmitMs >= UI_EMIT_INTERVAL_MS) {
            lastUiEmitMs = now
            _uiState.update {
                it.copy(
                    isMonitoring = true,
                    currentAcceleration = smoothedAccel,
                    holdProgress = progress,
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun isBluetoothAudioConnected(): Boolean {
        val manager = audioManager ?: return false
        val outputs = try {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Exception) {
            return false
        }
        return outputs.any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
    }

    companion object {
        private const val UI_EMIT_INTERVAL_MS = 220L
        private const val RESUME_COOLDOWN_MS = 15_000L
    }
}
