package com.example.audio

import android.content.Context
import android.media.AudioManager
import android.media.Spatializer
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import com.example.model.AudioEffectsState
import com.example.model.DolbyMode
import com.example.model.EqPreset
import com.example.model.SpatialTelemetry
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object LofiAudioMath {
    const val ACTIVE_THRESHOLD = 0.005f

    fun isSlowActive(slow: Float): Boolean = slow.coerceIn(0f, 1f) > ACTIVE_THRESHOLD
    fun isReverbActive(reverb: Float): Boolean = reverb.coerceIn(0f, 1f) > ACTIVE_THRESHOLD

    fun computePlaybackSpeed(slow: Float): Float {
        val clamped = slow.coerceIn(0f, 1f)
        if (clamped <= ACTIVE_THRESHOLD) return 1.0f
        val raw = 1.0f - clamped * 0.24f
        return ((raw * 100f).roundToInt() / 100f).coerceIn(0.76f, 1.0f)
    }

    fun computePlaybackPitch(slow: Float): Float {
        val clamped = slow.coerceIn(0f, 1f)
        if (clamped <= ACTIVE_THRESHOLD) return 1.0f
        val raw = 1.0f - clamped * 0.16f
        return ((raw * 100f).roundToInt() / 100f).coerceIn(0.84f, 1.0f)
    }

    fun computeReverbWetGain(reverb: Float): Float {
        val clamped = reverb.coerceIn(0f, 1f)
        if (clamped <= ACTIVE_THRESHOLD) return 0f
        // Perceptual curve calibrated for clean headroom with the 8-comb stereo bank
        return (sqrt(clamped.toDouble()).toFloat() * 0.92f).coerceIn(0f, 0.95f)
    }

    fun computeReverbDryGain(reverb: Float): Float {
        val clamped = reverb.coerceIn(0f, 1f)
        if (clamped <= ACTIVE_THRESHOLD) return 1.0f
        return (1.0f - clamped * 0.34f).coerceIn(0.64f, 1.0f)
    }

    fun computeReverbFeedback(reverb: Float): Float {
        val clamped = reverb.coerceIn(0f, 1f)
        if (clamped <= ACTIVE_THRESHOLD) return 0f
        return (0.72f + clamped * 0.18f).coerceIn(0.72f, 0.90f)
    }

    fun computeReverbDamping(reverb: Float): Float {
        val clamped = reverb.coerceIn(0f, 1f)
        return (0.34f + clamped * 0.22f).coerceIn(0.30f, 0.62f)
    }

    /**
     * Mixed 8D/4D spatial pan targets (left = -1, center = 0, right = +1).
     * Smoothly morphs between same-side sweep (music + vocal together) and
     * counter-rotating separate-side sweep (vocal and music on opposite ears).
     */
    fun compute4dPanTargets(orbitPhaseRad: Double, modePhaseRad: Double): Pair<Float, Float> {
        val basePan = sin(orbitPhaseRad).toFloat().coerceIn(-1f, 1f)
        val splitMorph = (0.5 - 0.5 * cos(modePhaseRad)).toFloat().coerceIn(0f, 1f)
        val vocalPan = (basePan * 0.88f).coerceIn(-0.92f, 0.92f)
        val musicPan = (basePan * (1f - 2f * splitMorph) * 0.90f).coerceIn(-0.92f, 0.92f)
        return vocalPan to musicPan
    }

    fun softLimitSample(sample: Float): Float {
        val mag = abs(sample)
        if (mag <= 0.90f) return sample
        val excess = mag - 0.90f
        // Smooth asymptotic soft-knee above -0.9 dBFS prevents harsh clipping distortion
        val limited = (0.90f + 0.092f * (excess / (0.15f + excess))).coerceAtMost(0.992f)
        return if (sample >= 0f) limited else -limited
    }

    fun computeWarmthContour(slow: Float, reverb: Float): List<Float> {
        val s = slow.coerceIn(0f, 1f)
        val r = reverb.coerceIn(0f, 1f)
        val warmth = maxOf(s, r * 0.65f)
        if (warmth <= ACTIVE_THRESHOLD) return List(10) { 0f }
        return listOf(
            0f,
            0.3f * s,
            0.7f * s,
            0.6f * warmth,
            0.2f * warmth,
            0f,
            -0.3f * warmth,
            -0.9f * warmth,
            -1.9f * warmth,
            -3.4f * warmth
        )
    }
}

/**
 * Hardware-backed DSP pipeline attaching directly to ExoPlayer's active audioSessionId.
 * Supports 10-band DynamicsProcessing EQ + MBC + Limiter (API 28+), legacy Equalizer fallback,
 * dedicated Bass & Treble shelving, and Dolby Atmos / Android Spatializer acoustic shaping.
 * Releases all native effects whenever playback pauses/stops so idle background power is zero.
 */
class AudioDspEngine(private val context: Context) {

    private var currentSessionId: Int = 0
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    @Suppress("DEPRECATION")
    private var legacyVirtualizer: android.media.audiofx.Virtualizer? = null

    private var lastState: AudioEffectsState = AudioEffectsState()
    private var usingDynamicsProcessing = false

    fun querySpatialTelemetry(): SpatialTelemetry {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var spatialAvailable = false
        var spatialEnabled = false
        var headTracker = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && audioManager != null) {
            runCatching {
                val spatializer = audioManager.spatializer
                spatialAvailable = spatializer.isAvailable
                spatialEnabled = spatializer.isEnabled &&
                    spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    headTracker = spatializer.isHeadTrackerAvailable
                }
            }
        }

        val dolbyDescriptor = runCatching {
            AudioEffect.queryEffects().firstOrNull { desc ->
                desc.name.contains("dolby", ignoreCase = true) ||
                    desc.name.contains("atmos", ignoreCase = true) ||
                    desc.type == DOLBY_DAP_TYPE_UUID
            }
        }.getOrNull()

        val engineLabel = when {
            currentSessionId == 0 -> "Standby (Zero Idle Power)"
            usingDynamicsProcessing -> "10-Band DynamicsProcessing + Limiter"
            legacyEqualizer != null -> "Hardware Multi-Band Equalizer + BassBoost"
            else -> "Software Pre-Conditioned Output"
        }

        return SpatialTelemetry(
            androidSpatializerAvailable = spatialAvailable,
            androidSpatializerEnabled = spatialEnabled,
            headTrackerAvailable = headTracker,
            systemDolbyDetected = dolbyDescriptor != null,
            systemDolbyName = dolbyDescriptor?.name,
            activeEngineLabel = engineLabel
        )
    }

    fun attachToSession(audioSessionId: Int, state: AudioEffectsState) {
        lastState = state
        if (audioSessionId <= 0) {
            release()
            return
        }
        if (currentSessionId == audioSessionId && (dynamicsProcessing != null || legacyEqualizer != null)) {
            applyState(state)
            return
        }

        release()
        currentSessionId = audioSessionId

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val created = runCatching {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true, 10,
                    true, 3,
                    true, 0,
                    true
                ).setPreferredFrameDuration(10f).build()

                DynamicsProcessing(0, audioSessionId, config).apply {
                    enabled = true
                }
            }.getOrNull()

            if (created != null) {
                dynamicsProcessing = created
                usingDynamicsProcessing = true
            }
        }

        if (!usingDynamicsProcessing) {
            legacyEqualizer = runCatching {
                Equalizer(0, audioSessionId).apply { enabled = true }
            }.getOrNull()
        }

        bassBoost = runCatching {
            BassBoost(0, audioSessionId).apply { enabled = true }
        }.getOrNull()

        loudnessEnhancer = runCatching {
            LoudnessEnhancer(audioSessionId).apply { enabled = false }
        }.getOrNull()

        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            legacyVirtualizer = runCatching {
                android.media.audiofx.Virtualizer(0, audioSessionId).apply { enabled = false }
            }.getOrNull()
        }

        applyState(state)
    }

    fun applyState(state: AudioEffectsState) {
        lastState = state
        if (currentSessionId <= 0) return

        val combinedBands = computeCombinedBands(state)

        if (usingDynamicsProcessing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            applyDynamicsProcessing(state, combinedBands)
        } else {
            applyLegacyEqualizer(state, combinedBands)
        }

        // Hardware BassBoost complements sub-bass shelf cleanly
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    val bassFactor = ((state.bassDb + 2f).coerceIn(0f, 12f) / 12f)
                    val dolbySubBoost = when (state.dolbyMode) {
                        DolbyMode.ATMOS_MOVIE -> 0.22f
                        DolbyMode.ATMOS_MUSIC -> 0.14f
                        else -> 0f
                    }
                    val targetStrength = ((bassFactor * 0.72f + dolbySubBoost).coerceIn(0f, 1f) * 1000f)
                        .roundToInt().toShort()
                    bb.enabled = state.eqEnabled && (state.bassDb > 0.2f || dolbySubBoost > 0f)
                    bb.setStrength(targetStrength)
                }
            }
        }

        // LoudnessEnhancer for Dolby Night Volume Leveler / Voice mode
        runCatching {
            loudnessEnhancer?.let { le ->
                val targetGainMb = when {
                    state.dolbyMode == DolbyMode.ATMOS_NIGHT && state.volumeLeveler -> 420
                    state.dolbyMode == DolbyMode.ATMOS_NIGHT -> 280
                    state.dolbyMode == DolbyMode.ATMOS_VOICE -> (150 + state.dialogueEnhancer * 200).roundToInt()
                    state.volumeLeveler -> 220
                    else -> 0
                }
                le.enabled = targetGainMb > 0
                if (targetGainMb > 0) {
                    le.setTargetGain(targetGainMb)
                }
            }
        }

        // Legacy Virtualizer for older Android versions (< API 35) when Dolby spatial modes active
        @Suppress("DEPRECATION")
        runCatching {
            legacyVirtualizer?.let { virt ->
                if (virt.strengthSupported) {
                    val active = state.dolbyMode != DolbyMode.OFF && state.dolbyMode != DolbyMode.ATMOS_VOICE
                    virt.enabled = active
                    if (active) {
                        val widthScale = when (state.dolbyMode) {
                            DolbyMode.ATMOS_MOVIE -> 1.0f
                            DolbyMode.ATMOS_MUSIC -> 0.85f
                            DolbyMode.ATMOS_NIGHT -> 0.6f
                            else -> 0f
                        }
                        val strength = (state.surroundWidth * widthScale * 1000f).roundToInt().coerceIn(0, 1000).toShort()
                        virt.setStrength(strength)
                    }
                }
            }
        }
    }

    private fun computeCombinedBands(state: AudioEffectsState): List<Float> {
        val base = if (state.eqEnabled) state.bandsDb else List(10) { 0f }
        // Bass shelf weights across 31, 62, 125, 250 Hz
        val bassWeights = listOf(1.0f, 0.9f, 0.55f, 0.2f, 0f, 0f, 0f, 0f, 0f, 0f)
        // Treble shelf weights across 2k, 4k, 8k, 16k Hz
        val trebleWeights = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0.25f, 0.65f, 0.92f, 1.0f)

        val dolbyContour = when (state.dolbyMode) {
            DolbyMode.OFF -> List(10) { 0f }
            DolbyMode.ATMOS_MUSIC -> listOf(
                1.4f * state.surroundWidth, 1.2f * state.surroundWidth, 0.4f, -0.3f, -0.2f,
                0.2f, 0.8f * state.dialogueEnhancer, 1.4f, 1.8f * state.surroundWidth, 1.4f * state.surroundWidth
            )
            DolbyMode.ATMOS_MOVIE -> listOf(
                2.6f * state.surroundWidth, 2.0f * state.surroundWidth, 0.6f, -0.4f, 0.2f,
                1.2f * state.dialogueEnhancer, 2.2f * state.dialogueEnhancer, 2.0f * state.dialogueEnhancer,
                1.4f * state.surroundWidth, 1.0f * state.surroundWidth
            )
            DolbyMode.ATMOS_VOICE -> listOf(
                -2.0f, -1.2f, -0.4f, 0.4f, 1.2f * state.dialogueEnhancer,
                2.2f * state.dialogueEnhancer, 2.8f * state.dialogueEnhancer, 1.8f * state.dialogueEnhancer,
                -0.6f, -1.2f
            )
            DolbyMode.ATMOS_NIGHT -> listOf(
                1.2f, 1.0f, 0.4f, 0.2f, 0.4f,
                1.0f, 1.4f, 1.2f, 0.8f, 0.4f
            )
        }

        return List(10) { i ->
            val b = base.getOrElse(i) { 0f }
            val bass = state.bassDb * bassWeights[i]
            val treble = state.trebleDb * trebleWeights[i]
            (b + bass + treble + dolbyContour[i]).coerceIn(-15f, 15f)
        }
    }

    private fun applyDynamicsProcessing(state: AudioEffectsState, combinedBands: List<Float>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return
        runCatching {
            val anyActive = state.eqEnabled || state.dolbyMode != DolbyMode.OFF ||
                state.bassDb != 0f || state.trebleDb != 0f
            dp.enabled = true

            val inputGain = if (state.eqEnabled) state.preampDb else 0f
            dp.setInputGainAllChannelsTo(inputGain)

            val cutoffs = floatArrayOf(45f, 90f, 180f, 360f, 720f, 1400f, 2800f, 5600f, 11200f, 20000f)
            for (ch in 0 until 2) {
                val eq = dp.getChannelByChannelIndex(ch).preEq
                eq.isEnabled = anyActive
                for (bandIdx in 0 until 10) {
                    val band = eq.getBand(bandIdx)
                    band.isEnabled = anyActive
                    band.cutoffFrequency = cutoffs[bandIdx]
                    band.gain = if (anyActive) combinedBands[bandIdx] else 0f
                    eq.setBand(bandIdx, band)
                }
                dp.setPreEqAllChannelsTo(eq)

                // Multi-Band Compressor for Dolby Atmos Music/Movie/Night dynamics
                val mbc = dp.getChannelByChannelIndex(ch).mbc
                val mbcActive = state.dolbyMode != DolbyMode.OFF || state.volumeLeveler
                mbc.isEnabled = mbcActive
                val mbcCutoffs = floatArrayOf(220f, 3200f, 20000f)
                val ratio = when (state.dolbyMode) {
                    DolbyMode.ATMOS_NIGHT -> 3.4f
                    DolbyMode.ATMOS_VOICE -> 2.4f
                    DolbyMode.ATMOS_MOVIE -> 1.8f
                    DolbyMode.ATMOS_MUSIC -> 1.4f
                    DolbyMode.OFF -> if (state.volumeLeveler) 2.2f else 1.0f
                }
                val threshold = when (state.dolbyMode) {
                    DolbyMode.ATMOS_NIGHT -> -28f
                    DolbyMode.ATMOS_VOICE -> -22f
                    else -> -16f
                }
                for (m in 0 until 3) {
                    val mBand = mbc.getBand(m)
                    mBand.isEnabled = mbcActive
                    mBand.cutoffFrequency = mbcCutoffs[m]
                    mBand.attackTime = 8f
                    mBand.releaseTime = 120f
                    mBand.ratio = ratio
                    mBand.threshold = threshold
                    mBand.kneeWidth = 6f
                    mBand.postGain = if (state.dolbyMode == DolbyMode.ATMOS_NIGHT) 2.5f else 0.8f
                    mbc.setBand(m, mBand)
                }
                dp.setMbcAllChannelsTo(mbc)

                // Safety Limiter to prevent digital clipping on large boosts
                val limiter = dp.getChannelByChannelIndex(ch).limiter
                limiter.isEnabled = true
                limiter.attackTime = 1f
                limiter.releaseTime = 60f
                limiter.ratio = 10f
                limiter.threshold = -0.5f
                limiter.postGain = 0f
                dp.setLimiterAllChannelsTo(limiter)
            }
        }
    }

    private fun applyLegacyEqualizer(state: AudioEffectsState, combinedBands: List<Float>) {
        val eq = legacyEqualizer ?: return
        runCatching {
            val anyActive = state.eqEnabled || state.dolbyMode != DolbyMode.OFF ||
                state.bassDb != 0f || state.trebleDb != 0f
            eq.enabled = anyActive
            if (!anyActive) return

            val bandCount = eq.numberOfBands.toInt()
            val minLevel = eq.bandLevelRange[0].toFloat()
            val maxLevel = eq.bandLevelRange[1].toFloat()

            for (i in 0 until bandCount) {
                val centerHz = eq.getCenterFreq(i.toShort()) / 1000f
                val interpolatedDb = interpolateDbForFrequency(centerHz, combinedBands)
                val millibels = (interpolatedDb * 100f).coerceIn(minLevel, maxLevel).roundToInt().toShort()
                eq.setBandLevel(i.toShort(), millibels)
            }
        }
    }

    private fun interpolateDbForFrequency(freqHz: Float, bandsDb: List<Float>): Float {
        val centers = EqPreset.BAND_FREQUENCIES_HZ
        if (freqHz <= centers.first()) return bandsDb.first()
        if (freqHz >= centers.last()) return bandsDb.last()
        for (i in 0 until centers.lastIndex) {
            val f0 = centers[i].toFloat()
            val f1 = centers[i + 1].toFloat()
            if (freqHz in f0..f1) {
                val t = (freqHz - f0) / (f1 - f0)
                return bandsDb[i] + t * (bandsDb[i + 1] - bandsDb[i])
            }
        }
        return 0f
    }

    fun release() {
        currentSessionId = 0
        usingDynamicsProcessing = false
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        runCatching { legacyEqualizer?.release() }
        legacyEqualizer = null
        runCatching { bassBoost?.release() }
        bassBoost = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        @Suppress("DEPRECATION")
        runCatching { legacyVirtualizer?.release() }
        legacyVirtualizer = null
    }

    companion object {
        private val DOLBY_DAP_TYPE_UUID: UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")
    }
}
