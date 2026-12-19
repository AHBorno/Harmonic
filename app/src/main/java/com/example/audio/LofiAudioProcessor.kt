package com.example.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified pure-Kotlin stereo PCM processor wired inside ExoPlayer's DefaultAudioSink:
 *  1. Mixed 4D / 8D Head-Orbit Spatializer (when enabled): decomposes vocals/center vs.
 *     stereo instrumentation and sweeps them in a wide theatrical left-to-right orbit that
 *     smoothly alternates between same-side sweep and opposite-side split with Haas ITD depth.
 *  2. Distortion-free 8-comb / 4-allpass stereo Freeverb reverberation (calibrated headroom + DC guard).
 *  3. Subtle 1-pole analog Lo-Fi warmth softening when Slow > 0%.
 *
 * Lock-free volatile parameters prevent sink pipeline flushes on slider changes, and all delay
 * buffers are freed automatically when disabled, paused, or stopped.
 */
@OptIn(UnstableApi::class)
class LofiAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var reverbIntensity: Float = 0f

    @Volatile
    var slowWarmthIntensity: Float = 0f

    @Volatile
    var spatial4dEnabled: Boolean = false

    private var activeSampleRate: Int = 44100
    private var activeChannelCount: Int = 2
    private var activeEncoding: Int = C.ENCODING_PCM_16BIT

    private var reverbBank: StereoReverbBank? = null
    private var spatialEngine: Mixed4dSpatialEngine? = null
    private var warmthFilterL: Float = 0f
    private var warmthFilterR: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        activeSampleRate = inputAudioFormat.sampleRate
        activeChannelCount = inputAudioFormat.channelCount
        activeEncoding = encoding
        reverbBank = null
        spatialEngine = null
        warmthFilterL = 0f
        warmthFilterR = 0f
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val intensity = reverbIntensity.coerceIn(0f, 1f)
        val slowWarmth = slowWarmthIntensity.coerceIn(0f, 1f)
        val useReverb = LofiAudioMath.isReverbActive(intensity)
        val use4d = spatial4dEnabled
        val useWarmth = LofiAudioMath.isSlowActive(slowWarmth)

        if (!useReverb && reverbBank != null) {
            reverbBank?.clear()
            reverbBank = null
        }
        if (!use4d && spatialEngine != null) {
            spatialEngine?.clear()
            spatialEngine = null
        }
        if (!useWarmth) {
            warmthFilterL = 0f
            warmthFilterR = 0f
        }

        if (!useReverb && !use4d && !useWarmth) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val bank = if (useReverb) {
            reverbBank ?: StereoReverbBank(activeSampleRate).also { reverbBank = it }
        } else null
        val spatial = if (use4d) {
            spatialEngine ?: Mixed4dSpatialEngine(activeSampleRate).also { spatialEngine = it }
        } else null

        val out = replaceOutputBuffer(remaining)
        val chCount = activeChannelCount.coerceAtLeast(1)

        val wetGain = if (useReverb) LofiAudioMath.computeReverbWetGain(intensity) else 0f
        val dryGain = if (useReverb) LofiAudioMath.computeReverbDryGain(intensity) else 1f
        val feedback = if (useReverb) LofiAudioMath.computeReverbFeedback(intensity) else 0f
        val damp = if (useReverb) LofiAudioMath.computeReverbDamping(intensity) else 0.4f
        val warmthBlend = if (useWarmth) (slowWarmth * 0.34f).coerceIn(0f, 0.36f) else 0f
        val warmthAlpha = computeWarmthAlpha(activeSampleRate, slowWarmth)

        if (activeEncoding == C.ENCODING_PCM_16BIT) {
            val frameBytes = chCount * 2
            val frames = remaining / frameBytes
            for (f in 0 until frames) {
                var l = inputBuffer.short / 32768f
                var r = if (chCount >= 2) inputBuffer.short / 32768f else l

                if (useWarmth) {
                    warmthFilterL += warmthAlpha * (l - warmthFilterL)
                    warmthFilterR += warmthAlpha * (r - warmthFilterR)
                    l = l * (1f - warmthBlend) + warmthFilterL * warmthBlend
                    r = r * (1f - warmthBlend) + warmthFilterR * warmthBlend
                }

                if (spatial != null) {
                    spatial.processFrame(l, r)
                    l = spatial.outL
                    r = spatial.outR
                }

                if (bank != null) {
                    bank.processStereoFrame(l, r, feedback, damp, dryGain, wetGain)
                    l = bank.lastOutL
                    r = bank.lastOutR
                }

                val safeL = LofiAudioMath.softLimitSample(l)
                val safeR = LofiAudioMath.softLimitSample(r)
                out.putShort((safeL * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
                if (chCount >= 2) {
                    out.putShort((safeR * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
                }
                for (extraCh in 2 until chCount) {
                    out.putShort(inputBuffer.short)
                }
            }
        } else {
            val frameBytes = chCount * 4
            val frames = remaining / frameBytes
            for (f in 0 until frames) {
                var l = inputBuffer.float
                var r = if (chCount >= 2) inputBuffer.float else l

                if (useWarmth) {
                    warmthFilterL += warmthAlpha * (l - warmthFilterL)
                    warmthFilterR += warmthAlpha * (r - warmthFilterR)
                    l = l * (1f - warmthBlend) + warmthFilterL * warmthBlend
                    r = r * (1f - warmthBlend) + warmthFilterR * warmthBlend
                }

                if (spatial != null) {
                    spatial.processFrame(l, r)
                    l = spatial.outL
                    r = spatial.outR
                }

                if (bank != null) {
                    bank.processStereoFrame(l, r, feedback, damp, dryGain, wetGain)
                    l = bank.lastOutL
                    r = bank.lastOutR
                }

                out.putFloat(LofiAudioMath.softLimitSample(l))
                if (chCount >= 2) {
                    out.putFloat(LofiAudioMath.softLimitSample(r))
                }
                for (extraCh in 2 until chCount) {
                    out.putFloat(inputBuffer.float)
                }
            }
        }

        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer)
        }
        out.flip()
    }

    override fun onFlush() {
        reverbBank?.clear()
        spatialEngine?.clear()
        warmthFilterL = 0f
        warmthFilterR = 0f
    }

    override fun onReset() {
        releaseIdleBuffers()
    }

    fun releaseIdleBuffers() {
        reverbBank?.clear()
        reverbBank = null
        spatialEngine?.clear()
        spatialEngine = null
        warmthFilterL = 0f
        warmthFilterR = 0f
    }

    private fun computeWarmthAlpha(sampleRate: Int, slow: Float): Float {
        if (slow <= LofiAudioMath.ACTIVE_THRESHOLD) return 1f
        val cutoffHz = 9500f - slow.coerceIn(0f, 1f) * 5200f
        val rc = 1.0 / (2.0 * PI * cutoffHz)
        val dt = 1.0 / sampleRate.coerceAtLeast(8000)
        return (dt / (rc + dt)).toFloat().coerceIn(0.05f, 0.95f)
    }

    /**
     * Dual-LFO mixed 8D/4D spatializer:
     * Splits input into centered Vocal/Lead core vs. wide Stereo Instrumental bed, then sweeps
     * them slowly left-to-right while alternating between Same-Side unison orbit and
     * Opposite-Side split orbit around the head with subtle Haas interaural micro-delay.
     */
    private class Mixed4dSpatialEngine(sampleRateHz: Int) {
        private val sr = sampleRateHz.coerceIn(8000, 192000).toFloat()
        private val orbitPhaseInc = (2.0 * PI * 0.115) / sr  // ~8.7s full left-right-left sweep
        private val modePhaseInc = (2.0 * PI * 0.043) / sr   // ~23.2s morph between same/split

        private var orbitPhase = 0.0
        private var modePhase = 0.0

        private val lowBassAlpha = (1.0 / (1.0 + sr / (2.0 * PI * 170.0))).toFloat()
        private var lowBassAnchor = 0f

        private val decorrDelaySize = ((sr * 0.0038f).roundToInt()).coerceIn(24, 512)
        private val decorrBuf = FloatArray(decorrDelaySize)
        private var decorrIdx = 0

        private val haasMaxSamples = ((sr * 0.00055f).roundToInt()).coerceIn(4, 64)
        private val haasRingL = FloatArray(haasMaxSamples + 4)
        private val haasRingR = FloatArray(haasMaxSamples + 4)
        private var haasIdx = 0

        var outL: Float = 0f
            private set
        var outR: Float = 0f
            private set

        fun processFrame(inL: Float, inR: Float) {
            val mid = (inL + inR) * 0.5f
            val side = (inL - inR) * 0.5f

            // Anchor deep sub-bass smoothly in center while freeing vocal & mid-melody to orbit cleanly
            lowBassAnchor += lowBassAlpha * (mid - lowBassAnchor)
            val centerBass = lowBassAnchor * 0.42f
            val vocalLead = mid - centerBass

            // Build full-bodied stereo music bed from stereo differences + mild decorrelated harmonic body
            val delayedMid = decorrBuf[decorrIdx]
            decorrBuf[decorrIdx] = mid - lowBassAnchor
            decorrIdx++
            if (decorrIdx >= decorrDelaySize) decorrIdx = 0
            val musicBed = side * 1.25f + (mid - delayedMid) * 0.24f

            val (vocalPan, musicPan) = LofiAudioMath.compute4dPanTargets(orbitPhase, modePhase)

            orbitPhase += orbitPhaseInc
            if (orbitPhase >= TWO_PI) orbitPhase -= TWO_PI
            modePhase += modePhaseInc
            if (modePhase >= TWO_PI) modePhase -= TWO_PI

            // Constant-power stereo panning
            val vTheta = ((vocalPan + 1f) * 0.5f) * HALF_PI
            val vGainL = cos(vTheta.toDouble()).toFloat()
            val vGainR = sin(vTheta.toDouble()).toFloat()

            val mTheta = ((musicPan + 1f) * 0.5f) * HALF_PI
            val mGainL = cos(mTheta.toDouble()).toFloat()
            val mGainR = sin(mTheta.toDouble()).toFloat()

            // Combine centered sub anchor + orbiting vocal + orbiting music with clean headroom scaling
            val rawL = (centerBass * 0.72f + vocalLead * vGainL + musicBed * mGainL) * 0.86f
            val rawR = (centerBass * 0.72f + vocalLead * vGainR + musicBed * mGainR) * 0.86f

            // Subtle Haas ITD (~0..0.55 ms) amplifies out-of-head perception cleanly
            val ringLen = haasRingL.size
            haasRingL[haasIdx] = rawL
            haasRingR[haasIdx] = rawR

            val itdDelayL = if (vocalPan > 0f) (vocalPan * haasMaxSamples).roundToInt() else 0
            val itdDelayR = if (vocalPan < 0f) (-vocalPan * haasMaxSamples).roundToInt() else 0

            val readIdxL = (haasIdx - itdDelayL + ringLen) % ringLen
            val readIdxR = (haasIdx - itdDelayR + ringLen) % ringLen

            outL = haasRingL[readIdxL]
            outR = haasRingR[readIdxR]

            haasIdx++
            if (haasIdx >= ringLen) haasIdx = 0
        }

        fun clear() {
            orbitPhase = 0.0
            modePhase = 0.0
            lowBassAnchor = 0f
            decorrBuf.fill(0f)
            decorrIdx = 0
            haasRingL.fill(0f)
            haasRingR.fill(0f)
            haasIdx = 0
            outL = 0f
            outR = 0f
        }

        companion object {
            private const val TWO_PI = 2.0 * PI
            private const val HALF_PI = (PI * 0.5).toFloat()
        }
    }

    /**
     * Calibrated 8-comb / 4-allpass stereo Freeverb network with proper comb input scaling
     * and DC stabilization so deep room & hall tails stay crystal-clean without distortion.
     */
    private class StereoReverbBank(sampleRateHz: Int) {
        private val scale = (sampleRateHz.coerceIn(8000, 192000) / 44100f)

        private val combsL = COMB_LENGTHS.map { len ->
            CombFilter(((len * scale).roundToInt()).coerceAtLeast(32))
        }.toTypedArray()

        private val combsR = COMB_LENGTHS.map { len ->
            CombFilter((((len + STEREO_SPREAD) * scale).roundToInt()).coerceAtLeast(32))
        }.toTypedArray()

        private val allpassesL = ALLPASS_LENGTHS.map { len ->
            AllpassFilter(((len * scale).roundToInt()).coerceAtLeast(16))
        }.toTypedArray()

        private val allpassesR = ALLPASS_LENGTHS.map { len ->
            AllpassFilter((((len + STEREO_SPREAD) * scale).roundToInt()).coerceAtLeast(16))
        }.toTypedArray()

        private var dcPrevInL = 0f
        private var dcPrevOutL = 0f
        private var dcPrevInR = 0f
        private var dcPrevOutR = 0f

        var lastOutL: Float = 0f
            private set
        var lastOutR: Float = 0f
            private set

        fun processStereoFrame(
            dryL: Float,
            dryR: Float,
            feedback: Float,
            damp: Float,
            dryGain: Float,
            wetGain: Float
        ) {
            val mono = (dryL + dryR) * 0.5f
            val feedL = (dryL * 0.35f + mono * 0.65f) * INPUT_GAIN
            val feedR = (dryR * 0.35f + mono * 0.65f) * INPUT_GAIN

            var sumL = 0f
            var sumR = 0f
            for (i in combsL.indices) {
                sumL += combsL[i].process(feedL, feedback, damp)
                sumR += combsR[i].process(feedR, feedback, damp)
            }

            var wetL = sumL * COMB_SUM_NORM
            var wetR = sumR * COMB_SUM_NORM

            for (i in allpassesL.indices) {
                wetL = allpassesL[i].process(wetL)
                wetR = allpassesR[i].process(wetR)
            }

            // DC blocker keeps sub-20Hz accumulation out of the wet bus
            val cleanWetL = wetL - dcPrevInL + 0.995f * dcPrevOutL
            dcPrevInL = wetL
            dcPrevOutL = if (abs(cleanWetL) < 1e-18f) 0f else cleanWetL

            val cleanWetR = wetR - dcPrevInR + 0.995f * dcPrevOutR
            dcPrevInR = wetR
            dcPrevOutR = if (abs(cleanWetR) < 1e-18f) 0f else cleanWetR

            // Natural wide stereo cross-bloom
            val stageL = cleanWetL * 0.78f + cleanWetR * 0.22f
            val stageR = cleanWetR * 0.78f + cleanWetL * 0.22f

            lastOutL = dryL * dryGain + stageL * wetGain
            lastOutR = dryR * dryGain + stageR * wetGain
        }

        fun clear() {
            combsL.forEach { it.clear() }
            combsR.forEach { it.clear() }
            allpassesL.forEach { it.clear() }
            allpassesR.forEach { it.clear() }
            dcPrevInL = 0f
            dcPrevOutL = 0f
            dcPrevInR = 0f
            dcPrevOutR = 0f
        }

        private class CombFilter(size: Int) {
            private val buffer = FloatArray(size)
            private var idx = 0
            private var filterStore = 0f

            fun process(input: Float, feedback: Float, damp: Float): Float {
                val output = buffer[idx]
                filterStore = output * (1f - damp) + filterStore * damp
                if (abs(filterStore) < 1e-18f) filterStore = 0f
                buffer[idx] = input + filterStore * feedback
                idx++
                if (idx >= buffer.size) idx = 0
                return output
            }

            fun clear() {
                buffer.fill(0f)
                idx = 0
                filterStore = 0f
            }
        }

        private class AllpassFilter(size: Int) {
            private val buffer = FloatArray(size)
            private var idx = 0

            fun process(input: Float): Float {
                val bufOut = buffer[idx]
                val out = -input + bufOut
                buffer[idx] = input + bufOut * ALLPASS_FEEDBACK
                idx++
                if (idx >= buffer.size) idx = 0
                return out
            }

            fun clear() {
                buffer.fill(0f)
                idx = 0
            }
        }

        companion object {
            private val COMB_LENGTHS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
            private val ALLPASS_LENGTHS = intArrayOf(556, 441, 341, 225)
            private const val STEREO_SPREAD = 23
            private const val INPUT_GAIN = 0.032f
            private const val COMB_SUM_NORM = 0.55f
            private const val ALLPASS_FEEDBACK = 0.5f
        }
    }
}
