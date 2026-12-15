package com.example.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothResumeTrackerTest {

    private class FakeResumeFlagStore(
        var autoResume: Boolean = true,
        var interrupted: Boolean = false,
    ) : BluetoothResumeTracker.ResumeFlagStore {
        override fun isAutoResumeEnabled(): Boolean = autoResume
        override fun setAutoResumeEnabled(enabled: Boolean) {
            autoResume = enabled
        }
        override fun wasInterruptedByDisconnect(): Boolean = interrupted
        override fun setWasInterruptedByDisconnect(interrupted: Boolean) {
            this.interrupted = interrupted
        }
    }

    @Test
    fun `resumes on bluetooth reconnect when playback was interrupted by disconnect`() {
        val tracker = BluetoothResumeTracker(FakeResumeFlagStore())

        tracker.onPlaybackStarted(nowMs = 1_000L)
        tracker.onPausedByAudioBecomingNoisy(nowMs = 10_000L)

        assertTrue(tracker.shouldResumeOnBluetoothConnect)
        assertTrue(
            tracker.consumeResumeIfEligible(
                hasMediaItem = true,
                isCurrentlyPlaying = false,
                isEnded = false,
            )
        )
        // Consumed once, should not fire again without another disconnect while playing
        assertFalse(tracker.shouldResumeOnBluetoothConnect)
    }

    @Test
    fun `does not resume on bluetooth reconnect if user paused manually`() {
        val tracker = BluetoothResumeTracker(FakeResumeFlagStore())

        tracker.onPlaybackStarted(nowMs = 1_000L)
        tracker.onPausedByUser()
        tracker.onBluetoothAudioDisconnected(isCurrentlyPlaying = false, nowMs = 5_000L)

        assertFalse(tracker.shouldResumeOnBluetoothConnect)
        assertFalse(
            tracker.consumeResumeIfEligible(
                hasMediaItem = true,
                isCurrentlyPlaying = false,
                isEnded = false,
            )
        )
    }

    @Test
    fun `does not resume if playback was never active before bluetooth connected`() {
        val tracker = BluetoothResumeTracker(FakeResumeFlagStore())

        assertFalse(tracker.shouldResumeOnBluetoothConnect)
        assertFalse(
            tracker.consumeResumeIfEligible(
                hasMediaItem = true,
                isCurrentlyPlaying = false,
                isEnded = false,
            )
        )
    }

    @Test
    fun `does not resume if episode already ended or feature is disabled`() {
        val store = FakeResumeFlagStore()
        val tracker = BluetoothResumeTracker(store)

        tracker.onPlaybackStarted(nowMs = 1_000L)
        tracker.onPlaybackEnded()
        tracker.onBluetoothAudioDisconnected(isCurrentlyPlaying = false, nowMs = 2_000L)
        assertFalse(tracker.shouldResumeOnBluetoothConnect)

        tracker.onPlaybackStarted(nowMs = 3_000L)
        tracker.onBluetoothAudioDisconnected(isCurrentlyPlaying = true, nowMs = 4_000L)
        tracker.isAutoResumeEnabled = false
        assertFalse(tracker.shouldResumeOnBluetoothConnect)
    }
}
