package com.example.player

import android.content.Context
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AudioSoundPreset {
    OFF,
    SURROUND_71,
    CAR_71,
    VOICE_CLARITY,
    BASS_BOOST,
    NIGHT_SOFT,
    CUSTOM,
}

data class AudioEffectsConfig(
    val enabled: Boolean = false,
    val preset: AudioSoundPreset = AudioSoundPreset.OFF,
    val surround71Percent: Int = 75,
    val voiceClarityPercent: Int = 35,
    val bassBoostPercent: Int = 40,
    val treblePercent: Int = 55,
    val loudnessBoostPercent: Int = 25,
    val stereoBalance: Float = 0f,
    val skipSilenceEnabled: Boolean = false,
    val softLimiterEnabled: Boolean = true,
) {
    fun normalized(): AudioEffectsConfig {
        return copy(
            surround71Percent = surround71Percent.coerceIn(0, 100),
            voiceClarityPercent = voiceClarityPercent.coerceIn(0, 100),
            bassBoostPercent = bassBoostPercent.coerceIn(0, 100),
            treblePercent = treblePercent.coerceIn(0, 100),
            loudnessBoostPercent = loudnessBoostPercent.coerceIn(0, 100),
            stereoBalance = stereoBalance.coerceIn(-1f, 1f),
        )
    }

    fun isBypass(): Boolean {
        if (!enabled) return true
        val balanceCentered = kotlin.math.abs(stereoBalance) < 0.02f
        return surround71Percent == 0 &&
            voiceClarityPercent == 0 &&
            bassBoostPercent == 0 &&
            treblePercent in 47..53 &&
            loudnessBoostPercent == 0 &&
            balanceCentered
    }

    companion object {
        fun fromPreset(preset: AudioSoundPreset, keepSkipSilence: Boolean, keepLimiter: Boolean): AudioEffectsConfig {
            return when (preset) {
                AudioSoundPreset.OFF -> AudioEffectsConfig(
                    enabled = false,
                    preset = AudioSoundPreset.OFF,
                    surround71Percent = 0,
                    voiceClarityPercent = 0,
                    bassBoostPercent = 0,
                    treblePercent = 50,
                    loudnessBoostPercent = 0,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = keepLimiter,
                )
                AudioSoundPreset.SURROUND_71 -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.SURROUND_71,
                    surround71Percent = 82,
                    voiceClarityPercent = 30,
                    bassBoostPercent = 52,
                    treblePercent = 66,
                    loudnessBoostPercent = 28,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = true,
                )
                AudioSoundPreset.CAR_71 -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.CAR_71,
                    surround71Percent = 65,
                    voiceClarityPercent = 72,
                    bassBoostPercent = 35,
                    treblePercent = 68,
                    loudnessBoostPercent = 55,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = true,
                )
                AudioSoundPreset.VOICE_CLARITY -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.VOICE_CLARITY,
                    surround71Percent = 20,
                    voiceClarityPercent = 85,
                    bassBoostPercent = 12,
                    treblePercent = 62,
                    loudnessBoostPercent = 40,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = true,
                )
                AudioSoundPreset.BASS_BOOST -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.BASS_BOOST,
                    surround71Percent = 55,
                    voiceClarityPercent = 22,
                    bassBoostPercent = 90,
                    treblePercent = 56,
                    loudnessBoostPercent = 30,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = true,
                )
                AudioSoundPreset.NIGHT_SOFT -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.NIGHT_SOFT,
                    surround71Percent = 30,
                    voiceClarityPercent = 50,
                    bassBoostPercent = 15,
                    treblePercent = 38,
                    loudnessBoostPercent = 35,
                    stereoBalance = 0f,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = true,
                )
                AudioSoundPreset.CUSTOM -> AudioEffectsConfig(
                    enabled = true,
                    preset = AudioSoundPreset.CUSTOM,
                    skipSilenceEnabled = keepSkipSilence,
                    softLimiterEnabled = keepLimiter,
                )
            }
        }
    }
}

data class AudioEffectsUiState(
    val config: AudioEffectsConfig = AudioEffectsConfig(),
    val nativeSpatializerAvailable: Boolean = false,
)

class AudioEffectsPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): AudioEffectsConfig {
        val presetName = prefs.getString(KEY_PRESET, AudioSoundPreset.OFF.name)
            ?: AudioSoundPreset.OFF.name
        val preset = AudioSoundPreset.entries.firstOrNull { it.name == presetName }
            ?: AudioSoundPreset.OFF
        return AudioEffectsConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            preset = preset,
            surround71Percent = prefs.getInt(KEY_SURROUND_71, 75),
            voiceClarityPercent = prefs.getInt(KEY_VOICE, 35),
            bassBoostPercent = prefs.getInt(KEY_BASS, 40),
            treblePercent = prefs.getInt(KEY_TREBLE, 55),
            loudnessBoostPercent = prefs.getInt(KEY_LOUDNESS, 25),
            stereoBalance = prefs.getFloat(KEY_BALANCE, 0f),
            skipSilenceEnabled = prefs.getBoolean(KEY_SKIP_SILENCE, false),
            softLimiterEnabled = prefs.getBoolean(KEY_LIMITER, true),
        ).normalized()
    }

    fun save(config: AudioEffectsConfig) {
        val safe = config.normalized()
        prefs.edit()
            .putBoolean(KEY_ENABLED, safe.enabled)
            .putString(KEY_PRESET, safe.preset.name)
            .putInt(KEY_SURROUND_71, safe.surround71Percent)
            .putInt(KEY_VOICE, safe.voiceClarityPercent)
            .putInt(KEY_BASS, safe.bassBoostPercent)
            .putInt(KEY_TREBLE, safe.treblePercent)
            .putInt(KEY_LOUDNESS, safe.loudnessBoostPercent)
            .putFloat(KEY_BALANCE, safe.stereoBalance)
            .putBoolean(KEY_SKIP_SILENCE, safe.skipSilenceEnabled)
            .putBoolean(KEY_LIMITER, safe.softLimiterEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_audio_effects_prefs"
        private const val KEY_ENABLED = "fx_enabled"
        private const val KEY_PRESET = "fx_preset"
        private const val KEY_SURROUND_71 = "fx_surround_71"
        private const val KEY_VOICE = "fx_voice"
        private const val KEY_BASS = "fx_bass"
        private const val KEY_TREBLE = "fx_treble"
        private const val KEY_LOUDNESS = "fx_loudness"
        private const val KEY_BALANCE = "fx_balance"
        private const val KEY_SKIP_SILENCE = "fx_skip_silence"
        private const val KEY_LIMITER = "fx_limiter"
    }
}

/**
 * Shared reactive holder syncing 7.1 surround/DSP settings instantaneously
 * between the Compose UI and [PodcastPlaybackService]'s ExoPlayer pipeline.
 */
class AudioEffectsManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = AudioEffectsPreferences(appContext)

    private val _uiState = MutableStateFlow(
        AudioEffectsUiState(
            config = prefs.load(),
            nativeSpatializerAvailable = checkNativeSpatializer(appContext),
        )
    )
    val uiState: StateFlow<AudioEffectsUiState> = _uiState.asStateFlow()

    @Volatile
    var currentConfig: AudioEffectsConfig = _uiState.value.config
        private set

    fun setEnabled(enabled: Boolean) {
        val current = _uiState.value.config
        val updated = if (enabled && current.preset == AudioSoundPreset.OFF) {
            AudioEffectsConfig.fromPreset(
                preset = AudioSoundPreset.SURROUND_71,
                keepSkipSilence = current.skipSilenceEnabled,
                keepLimiter = current.softLimiterEnabled,
            )
        } else {
            current.copy(enabled = enabled)
        }.normalized()
        commit(updated)
    }

    fun applyPreset(preset: AudioSoundPreset) {
        val current = _uiState.value.config
        val updated = AudioEffectsConfig.fromPreset(
            preset = preset,
            keepSkipSilence = current.skipSilenceEnabled,
            keepLimiter = current.softLimiterEnabled,
        ).normalized()
        commit(updated)
    }

    fun updateCustom(transform: (AudioEffectsConfig) -> AudioEffectsConfig) {
        val current = _uiState.value.config
        val updated = transform(current).copy(
            enabled = true,
            preset = AudioSoundPreset.CUSTOM,
        ).normalized()
        commit(updated)
    }

    fun setSkipSilence(enabled: Boolean) {
        commit(_uiState.value.config.copy(skipSilenceEnabled = enabled).normalized())
    }

    fun setSoftLimiter(enabled: Boolean) {
        commit(_uiState.value.config.copy(softLimiterEnabled = enabled).normalized())
    }

    fun reset() {
        commit(AudioEffectsConfig())
    }

    private fun commit(config: AudioEffectsConfig) {
        currentConfig = config
        prefs.save(config)
        _uiState.update { it.copy(config = config) }
    }

    companion object {
        @Volatile
        private var instance: AudioEffectsManager? = null

        fun getInstance(context: Context): AudioEffectsManager {
            return instance ?: synchronized(this) {
                instance ?: AudioEffectsManager(context.applicationContext).also { instance = it }
            }
        }

        private fun checkNativeSpatializer(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) return false
            return try {
                val manager = context.getSystemService(AudioManager::class.java) ?: return false
                manager.spatializer.immersiveAudioLevel != android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
            } catch (_: Exception) {
                false
            }
        }
    }
}
