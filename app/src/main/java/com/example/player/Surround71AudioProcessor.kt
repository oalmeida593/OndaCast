package com.example.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

/**
 * Lightweight, zero-allocation real-time PCM 16-bit DSP processor plugged into
 * ExoPlayer's audio pipeline. Works identically on headphones, Bluetooth car
 * stereos, and built-in speakers without relying on OEM AudioEffect support.
 *
 * Processing chain:
 * 1. 3-band EQ (Bass boost, Vocal presence/clarity, Treble air) via 1-pole filters
 * 2. 7.1 Virtual Surround (Mid/Side expansion + damped ~11 ms rear crossfeed matrix)
 * 3. Makeup loudness gain + smooth soft-knee limiter (prevents clipping/distortion)
 * 4. Stereo L/R balance
 */
@UnstableApi
class Surround71AudioProcessor(
    private val configProvider: () -> AudioEffectsConfig,
) : BaseAudioProcessor() {

    private var sampleRate = 48_000
    private var channelCount = 2

    // 1-pole crossover filter coefficients
    private var lpLowAlpha = 0.02f
    private var lpHighAlpha = 0.35f
    private var rearLpAlpha = 0.32f

    // Filter state (L/R)
    private var lowL = 0f
    private var lowR = 0f
    private var midHighL = 0f
    private var midHighR = 0f
    private var rearDampL = 0f
    private var rearDampR = 0f

    // Circular delay buffers for 7.1 rear virtual reflections (~11 ms / ~15 ms decorrelated)
    private var delayLeft = FloatArray(1024)
    private var delayRight = FloatArray(1024)
    private var writeIndex = 0
    private var delaySamplesL = 480
    private var delaySamplesR = 640

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            (inputAudioFormat.channelCount != 1 && inputAudioFormat.channelCount != 2)
        ) {
            return AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        channelCount = inputAudioFormat.channelCount
        updateCoefficients(sampleRate)
        // Output stereo when widening mono or stereo sources
        return AudioFormat(sampleRate, channelCount, C.ENCODING_PCM_16BIT)
    }

    private fun updateCoefficients(sr: Int) {
        val srF = sr.toFloat()
        lpLowAlpha = (1f - kotlin.math.exp(-2.0 * PI * 185.0 / srF).toFloat()).coerceIn(0.005f, 0.25f)
        lpHighAlpha = (1f - kotlin.math.exp(-2.0 * PI * 3200.0 / srF).toFloat()).coerceIn(0.10f, 0.85f)
        rearLpAlpha = (1f - kotlin.math.exp(-2.0 * PI * 2800.0 / srF).toFloat()).coerceIn(0.08f, 0.75f)

        // Asymmetric short delays simulate left/right side + rear speaker reflections without echo
        delaySamplesL = (sr * 0.011f).toInt().coerceIn(80, 900)
        delaySamplesR = (sr * 0.015f).toInt().coerceIn(100, 980)
        val neededSize = maxOf(delaySamplesL, delaySamplesR) + 64
        if (delayLeft.size < neededSize) {
            delayLeft = FloatArray(neededSize)
            delayRight = FloatArray(neededSize)
        }
        writeIndex = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val config = configProvider()
        if (config.isBypass()) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameBytes = channelCount * 2
        val frameCount = remaining / frameBytes
        if (frameCount == 0) return

        // Convert UI percentages (0..100) into musical linear gains
        val surround = config.surround71Percent / 100f
        val bassGain = dbToLinear((config.bassBoostPercent / 100f) * 7.5f) - 1f
        val voiceGain = dbToLinear((config.voiceClarityPercent / 100f) * 6.0f) - 1f
        val trebleGain = dbToLinear(((config.treblePercent - 50) / 50f) * 4.5f) - 1f
        val makeupGain = dbToLinear((config.loudnessBoostPercent / 100f) * 6.5f)
        val balance = config.stereoBalance.coerceIn(-1f, 1f)
        val gainL = if (balance > 0f) 1f - balance else 1f
        val gainR = if (balance < 0f) 1f + balance else 1f
        val useLimiter = config.softLimiterEnabled

        val sideWidth = 1f + surround * 0.65f
        val rearCross = surround * 0.16f
        val bufLen = delayLeft.size

        val out = replaceOutputBuffer(frameCount * frameBytes)

        for (i in 0 until frameCount) {
            val rawL: Float
            val rawR: Float
            if (channelCount == 1) {
                val m = inputBuffer.short.toFloat() * INV_SHORT_MAX
                rawL = m
                rawR = m
            } else {
                rawL = inputBuffer.short.toFloat() * INV_SHORT_MAX
                rawR = inputBuffer.short.toFloat() * INV_SHORT_MAX
            }

            // 1. 3-Band crossover (Low < 185 Hz, Mid 185..3200 Hz, High > 3200 Hz)
            lowL += (rawL - lowL) * lpLowAlpha
            midHighL += (rawL - midHighL) * lpHighAlpha
            val midL = midHighL - lowL
            val highL = rawL - midHighL
            var procL = rawL + lowL * bassGain + midL * voiceGain + highL * trebleGain

            var procR: Float
            if (channelCount == 2) {
                lowR += (rawR - lowR) * lpLowAlpha
                midHighR += (rawR - midHighR) * lpHighAlpha
                val midR = midHighR - lowR
                val highR = rawR - midHighR
                procR = rawR + lowR * bassGain + midR * voiceGain + highR * trebleGain
            } else {
                procR = procL
            }

            // 2. Virtual 7.1 surround matrix (anchored front center + widened sides + damped rear reflections)
            var outL = procL
            var outR = procR
            if (channelCount == 2 && surround > 0.01f) {
                val mid = 0.5f * (procL + procR)
                val side = 0.5f * (procL - procR) * sideWidth

                val readL = (writeIndex - delaySamplesL + bufLen) % bufLen
                val readR = (writeIndex - delaySamplesR + bufLen) % bufLen

                // Store side-dominant ambient signal so center dialogue stays razor crisp
                val ambientFeed = side * 0.85f + (procL - procR) * 0.15f
                delayLeft[writeIndex] = ambientFeed
                delayRight[writeIndex] = -ambientFeed
                writeIndex = (writeIndex + 1) % bufLen

                // Low-pass filter rear reflections for warm 7.1 hall feel
                rearDampL += (delayLeft[readL] - rearDampL) * rearLpAlpha
                rearDampR += (delayRight[readR] - rearDampR) * rearLpAlpha

                outL = mid + side + rearDampR * rearCross
                outR = mid - side + rearDampL * rearCross
            }

            // 3. Makeup loudness gain + soft-knee limiter + stereo balance
            outL *= makeupGain * gainL
            outR *= makeupGain * gainR

            if (useLimiter) {
                outL = softLimit(outL)
                outR = softLimit(outR)
            }

            out.putShort(floatToPcm16(outL))
            if (channelCount == 2) {
                out.putShort(floatToPcm16(outR))
            }
        }

        out.flip()
    }

    override fun onFlush() {
        lowL = 0f
        lowR = 0f
        midHighL = 0f
        midHighR = 0f
        rearDampL = 0f
        rearDampR = 0f
        delayLeft.fill(0f)
        delayRight.fill(0f)
        writeIndex = 0
    }

    override fun onReset() {
        onFlush()
    }

    private fun dbToLinear(db: Float): Float {
        return 10.0.pow(db.toDouble() / 20.0).toFloat()
    }

    /**
     * Smooth soft-knee saturator that leaves normal levels nearly linear while
     * gracefully taming peaks above ~0.75 so bass/loudness boosts never clip.
     */
    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= 0.72f) return x
        val excess = ax - 0.72f
        val compressed = 0.72f + excess / (1f + excess * 3.2f)
        val limited = min(compressed, 0.995f)
        return if (x >= 0f) limited else -limited
    }

    private fun floatToPcm16(sample: Float): Short {
        val clamped = sample.coerceIn(-1f, 1f)
        return (clamped * SHORT_MAX).toInt().toShort()
    }

    companion object {
        private const val SHORT_MAX = 32767f
        private const val INV_SHORT_MAX = 1f / 32767f
    }
}
