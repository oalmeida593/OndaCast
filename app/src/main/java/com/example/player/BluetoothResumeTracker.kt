package com.example.player

import android.content.Context

/**
 * Tracks whether playback was interrupted by a Bluetooth disconnect (or audio becoming noisy)
 * so that reconnecting Bluetooth resumes playback ONLY when it was actively playing before.
 */
class BluetoothResumeTracker(
    private val store: ResumeFlagStore,
) {
    private var isActivelyPlaying: Boolean = false
    private var lastPlayingTimestampMs: Long = 0L

    var isAutoResumeEnabled: Boolean
        get() = store.isAutoResumeEnabled()
        set(value) {
            store.setAutoResumeEnabled(value)
            if (!value) {
                store.setWasInterruptedByDisconnect(false)
            }
        }

    val shouldResumeOnBluetoothConnect: Boolean
        get() = isAutoResumeEnabled && store.wasInterruptedByDisconnect()

    fun onPlaybackStarted(nowMs: Long = System.currentTimeMillis()) {
        isActivelyPlaying = true
        lastPlayingTimestampMs = nowMs
        store.setWasInterruptedByDisconnect(false)
    }

    fun onPlaybackStoppedMomentarily(nowMs: Long = System.currentTimeMillis()) {
        if (isActivelyPlaying) {
            lastPlayingTimestampMs = nowMs
        }
    }

    fun onPausedByUser() {
        isActivelyPlaying = false
        lastPlayingTimestampMs = 0L
        store.setWasInterruptedByDisconnect(false)
    }

    fun onPausedByAudioBecomingNoisy(nowMs: Long = System.currentTimeMillis()) {
        if (!isAutoResumeEnabled) return
        val wasPlaying = isActivelyPlaying ||
            (lastPlayingTimestampMs > 0L && nowMs - lastPlayingTimestampMs <= RECENT_PLAYING_WINDOW_MS)
        isActivelyPlaying = false
        if (wasPlaying) {
            store.setWasInterruptedByDisconnect(true)
        }
    }

    fun onBluetoothAudioDisconnected(isCurrentlyPlaying: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (!isAutoResumeEnabled) return
        val wasPlaying = isCurrentlyPlaying ||
            isActivelyPlaying ||
            (lastPlayingTimestampMs > 0L && nowMs - lastPlayingTimestampMs <= RECENT_PLAYING_WINDOW_MS)
        isActivelyPlaying = false
        if (wasPlaying) {
            store.setWasInterruptedByDisconnect(true)
        }
    }

    fun onPlaybackEnded() {
        isActivelyPlaying = false
        lastPlayingTimestampMs = 0L
        store.setWasInterruptedByDisconnect(false)
    }

    fun consumeResumeIfEligible(hasMediaItem: Boolean, isCurrentlyPlaying: Boolean, isEnded: Boolean): Boolean {
        if (!isAutoResumeEnabled || !hasMediaItem || isEnded) {
            store.setWasInterruptedByDisconnect(false)
            return false
        }
        if (isCurrentlyPlaying) {
            store.setWasInterruptedByDisconnect(false)
            return false
        }
        val shouldResume = store.wasInterruptedByDisconnect()
        if (shouldResume) {
            store.setWasInterruptedByDisconnect(false)
        }
        return shouldResume
    }

    interface ResumeFlagStore {
        fun isAutoResumeEnabled(): Boolean
        fun setAutoResumeEnabled(enabled: Boolean)
        fun wasInterruptedByDisconnect(): Boolean
        fun setWasInterruptedByDisconnect(interrupted: Boolean)
    }

    class PrefsResumeFlagStore(context: Context) : ResumeFlagStore {
        private val prefs = context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )

        override fun isAutoResumeEnabled(): Boolean =
            prefs.getBoolean(KEY_AUTO_RESUME_BT, true)

        override fun setAutoResumeEnabled(enabled: Boolean) {
            prefs.edit().putBoolean(KEY_AUTO_RESUME_BT, enabled).apply()
        }

        override fun wasInterruptedByDisconnect(): Boolean =
            prefs.getBoolean(KEY_WAS_INTERRUPTED_BT, false)

        override fun setWasInterruptedByDisconnect(interrupted: Boolean) {
            prefs.edit().putBoolean(KEY_WAS_INTERRUPTED_BT, interrupted).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "ondacast_playback_prefs"
        private const val KEY_AUTO_RESUME_BT = "bluetooth_auto_resume_enabled"
        private const val KEY_WAS_INTERRUPTED_BT = "bluetooth_was_interrupted"
        private const val RECENT_PLAYING_WINDOW_MS = 3_000L
    }
}
