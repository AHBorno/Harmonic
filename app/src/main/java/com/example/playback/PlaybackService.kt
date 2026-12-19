package com.example.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.BackgroundExecutor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.audio.AudioDspEngine
import com.example.audio.AutoDolbyInput
import com.example.audio.AutoDolbySelector
import com.example.audio.AutoEqInput
import com.example.audio.AutoEqSelector
import com.example.audio.LofiAudioMath
import com.example.audio.LofiAudioProcessor
import com.example.data.SettingsRepository
import com.example.model.AudioEffectsState
import com.example.model.DolbyMode
import com.example.model.GestureSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService(), PlaybackGestureBridge.ServiceHost {

    companion object {
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV_VOLUME_STREAM_VALUE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var dspEngine: AudioDspEngine
    private val lofiAudioProcessor = LofiAudioProcessor()
    private lateinit var audioManager: AudioManager
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var trackSelector: DefaultTrackSelector
    private lateinit var headphoneDetector: HeadphoneButtonDetector
    private lateinit var volumeDetector: VolumeGestureDetector

    private var mediaSession: MediaSession? = null
    private var effectsState = AudioEffectsState()
    private var gestureSettings = GestureSettings()
    private var lastAppliedDolbyMode: DolbyMode? = null
    private var lastDspConfigSignature: Int? = null
    private var lofiSpeedJob: Job? = null
    private var speedWatchdogJob: Job? = null
    private var transitionSafetyJob: Job? = null
    private var isSpeedTransitionInProgress = false
    private var recoveringLofiError = false

    private var volumeReceiverRegistered = false
    private var audioDeviceCallbackRegistered = false
    private var lastObservedMusicVolume = -1
    private var positionCheckpointJob: Job? = null
    private var keyHoldWakeLock: PowerManager.WakeLock? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            maybeEvaluateAutoEffects()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            maybeEvaluateAutoEffects()
        }
    }

    private val volumeChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_VOLUME_CHANGED) return
            if (!exoPlayer.isPlaying || !gestureSettings.volumeGestureEnabled) return

            val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
            if (streamType != AudioManager.STREAM_MUSIC) return

            val newVol = intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1)
            if (newVol < 0) return

            val rawPrev = intent.getIntExtra(EXTRA_PREV_VOLUME_STREAM_VALUE, -1)
            val prevVol = if (rawPrev >= 0) rawPrev else lastObservedMusicVolume.takeIf { it >= 0 } ?: newVol
            lastObservedMusicVolume = newVol

            volumeDetector.onSystemVolumeChanged(streamType, newVol, prevVol)
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        dspEngine = AudioDspEngine(applicationContext)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        trackSelector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setConstrainAudioChannelCountToDeviceCapabilities(false)
                .build()
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParameters: Boolean
            ): AudioSink {
                // Keep output-level AudioTrack.setPlaybackParams disabled so Media3 SonicAudioProcessor
                // consistently handles Slow speed + pitch without HAL freezes/stalls.
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(false)
                    .setAudioProcessors(arrayOf(lofiAudioProcessor))
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        headphoneDetector = HeadphoneButtonDetector(
            scope = serviceScope,
            onPlayPause = {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                } else {
                    playOrRecoverPlayback()
                }
            },
            onNext = { skipToNextLooping() },
            onPrevious = { skipToPreviousLooping() }
        )

        volumeDetector = VolumeGestureDetector(
            context = this,
            scope = serviceScope,
            onNextTrack = { skipToNextLooping() },
            onPreviousTrack = { skipToPreviousLooping() },
            shouldIgnoreSystemVolumeChange = {
                PlaybackGestureBridge.wasVolumeHandledByAccessibilityRecently()
            },
            allowVolumeBroadcastGesturesProvider = {
                !PlaybackGestureBridge.isAccessibilityConnected &&
                    !PlaybackGestureBridge.isForegroundActivityActive
            },
            onActiveKeyPressChanged = { pressed ->
                updateKeyHoldWakeLock(pressed)
            }
        )

        PlaybackGestureBridge.attachService(this)

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (exoPlayer.isPlaying && audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
                    dspEngine.attachToSession(audioSessionId, effectsState)
                    lastDspConfigSignature = computeDspSignature(effectsState)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    isSpeedTransitionInProgress = false
                    transitionSafetyJob?.cancel()
                    recoveringLofiError = false
                    maybeEvaluateAutoEffects()
                    syncPcmProcessorParams(effectsState)
                    val targetParams = resolvePlaybackParameters(effectsState)
                    if (exoPlayer.playbackParameters != targetParams) {
                        exoPlayer.setPlaybackParameters(targetParams)
                    }
                    val sessionId = exoPlayer.audioSessionId
                    if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
                        dspEngine.attachToSession(sessionId, effectsState)
                        lastDspConfigSignature = computeDspSignature(effectsState)
                    }
                    startPositionCheckpointing()
                } else {
                    stopPositionCheckpointing()
                    persistPlaybackPosition(synchronous = false)
                    val keepWatchdogAlive = isSpeedTransitionInProgress || exoPlayer.playWhenReady
                    if (!keepWatchdogAlive) {
                        // Release native DSP effects, Lo-Fi/8D buffers & gesture timers when paused/stopped for zero idle resource usage
                        lofiSpeedJob?.cancel()
                        speedWatchdogJob?.cancel()
                        lofiAudioProcessor.releaseIdleBuffers()
                        dspEngine.release()
                        lastDspConfigSignature = null
                        volumeDetector.cancel()
                    }
                }
                refreshGestureAndAutoHooks()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && !isSpeedTransitionInProgress && !exoPlayer.isPlaying) {
                    lofiSpeedJob?.cancel()
                    speedWatchdogJob?.cancel()
                    lofiAudioProcessor.releaseIdleBuffers()
                    dspEngine.release()
                    lastDspConfigSignature = null
                    volumeDetector.cancel()
                    refreshGestureAndAutoHooks()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val hasLofiSpeed = LofiAudioMath.isSlowActive(effectsState.lofiSlow) ||
                    exoPlayer.playbackParameters != PlaybackParameters.DEFAULT ||
                    isSpeedTransitionInProgress
                if (hasLofiSpeed && !recoveringLofiError && exoPlayer.currentMediaItem != null) {
                    recoverFromSlowStallOrError(
                        resetSlowToZero = LofiAudioMath.isSlowActive(effectsState.lofiSlow)
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                persistPlaybackPosition(synchronous = false)
                if (effectsState.autoDolbyEnabled || effectsState.autoEqEnabled) {
                    maybeEvaluateAutoEffects()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    persistPlaybackPosition(synchronous = false)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (effectsState.autoDolbyEnabled || effectsState.autoEqEnabled) {
                    maybeEvaluateAutoEffects()
                }
            }
        })

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Always keep PLAYBACK_TYPE_LOCAL so Android never displays a second Cast/Streaming volume bar
        // and continues routing wired/Bluetooth headset media buttons directly to our local session.
        mediaSession = buildMediaSessionSafely(sessionActivity)

        serviceScope.launch {
            settingsRepository.audioEffectsState.collectLatest { state ->
                val prevState = effectsState
                val autoDolbyToggledOn = state.autoDolbyEnabled &&
                    (!prevState.autoDolbyEnabled || state.autoDolbyNightEnabled != prevState.autoDolbyNightEnabled)
                val autoEqToggledOn = state.autoEqEnabled && !prevState.autoEqEnabled
                effectsState = state

                // Lock-free PCM reverb, warmth & 4D spatial updates — zero sink drain or AudioEffect churn
                syncPcmProcessorParams(state)

                if (state.dolbyMode != lastAppliedDolbyMode) {
                    applyDolbyAudioAttributes(state.dolbyMode)
                }
                scheduleLofiPlaybackParameters(state)

                val newDspSig = computeDspSignature(state)
                if (exoPlayer.isPlaying && newDspSig != lastDspConfigSignature) {
                    val sid = exoPlayer.audioSessionId
                    if (sid != C.AUDIO_SESSION_ID_UNSET && sid > 0) {
                        dspEngine.attachToSession(sid, state)
                        lastDspConfigSignature = newDspSig
                    }
                }
                if (state.autoDolbyEnabled != prevState.autoDolbyEnabled ||
                    state.autoEqEnabled != prevState.autoEqEnabled
                ) {
                    refreshGestureAndAutoHooks()
                }
                if ((autoDolbyToggledOn || autoEqToggledOn) && exoPlayer.currentMediaItem != null) {
                    maybeEvaluateAutoEffects()
                }
            }
        }

        serviceScope.launch {
            settingsRepository.gestureSettings.collectLatest { settings ->
                gestureSettings = settings
                headphoneDetector.windowMs = settings.headphoneMultiClickWindowMs
                volumeDetector.holdThresholdMs = settings.volumeHoldThresholdMs
                refreshGestureAndAutoHooks()
            }
        }
    }

    private fun maybeEvaluateAutoEffects() {
        val currentEffects = effectsState
        if (!currentEffects.autoDolbyEnabled && !currentEffects.autoEqEnabled) return

        val mediaItem = exoPlayer.currentMediaItem ?: return
        val metadata = mediaItem.mediaMetadata

        var detectedChannels = 2
        var detectedSampleRate = 44100
        var detectedBitrate = 0
        var detectedMimeType = ""
        exoPlayer.currentTracks.groups.forEach { group ->
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        val fmt = group.getTrackFormat(i)
                        if (fmt.channelCount > 0) detectedChannels = fmt.channelCount
                        if (fmt.sampleRate > 0) detectedSampleRate = fmt.sampleRate
                        if (fmt.bitrate > 0) detectedBitrate = fmt.bitrate
                        if (!fmt.sampleMimeType.isNullOrBlank()) {
                            detectedMimeType = fmt.sampleMimeType.orEmpty()
                        }
                    }
                }
            }
        }

        val title = metadata.title?.toString().orEmpty()
        val artist = metadata.artist?.toString().orEmpty()
        val album = metadata.albumTitle?.toString().orEmpty()
        val genre = metadata.genre?.toString().orEmpty()
        val durationMs = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        val outputKind = AutoDolbySelector.detectCurrentOutputKind(this)
        val hourOfDay = AutoDolbySelector.currentHourOfDay()
        val volumeRatio = AutoDolbySelector.currentMusicVolumeRatio(this)

        var updated = currentEffects
        var anyChanged = false

        if (currentEffects.autoDolbyEnabled) {
            val decision = AutoDolbySelector.select(
                AutoDolbyInput(
                    title = title,
                    artist = artist,
                    album = album,
                    genre = genre,
                    durationMs = durationMs,
                    channelCount = detectedChannels,
                    sampleRateHz = detectedSampleRate,
                    outputKind = outputKind,
                    hourOfDay = hourOfDay,
                    volumeRatio = volumeRatio,
                    nightDetectionEnabled = currentEffects.autoDolbyNightEnabled
                )
            )
            val dolbyChanged = decision.mode != updated.dolbyMode ||
                abs(decision.surroundWidth - updated.surroundWidth) > 0.01f ||
                abs(decision.dialogueEnhancer - updated.dialogueEnhancer) > 0.01f ||
                decision.volumeLeveler != updated.volumeLeveler ||
                decision.reason != updated.autoDolbyReason

            if (dolbyChanged) {
                updated = updated.copy(
                    dolbyMode = decision.mode,
                    surroundWidth = decision.surroundWidth,
                    dialogueEnhancer = decision.dialogueEnhancer,
                    volumeLeveler = decision.volumeLeveler,
                    autoDolbyReason = decision.reason
                )
                anyChanged = true
            }
        }

        if (currentEffects.autoEqEnabled) {
            val eqDecision = AutoEqSelector.select(
                AutoEqInput(
                    title = title,
                    artist = artist,
                    album = album,
                    genre = genre,
                    durationMs = durationMs,
                    channelCount = detectedChannels,
                    sampleRateHz = detectedSampleRate,
                    bitrateBps = detectedBitrate,
                    mimeType = detectedMimeType,
                    outputKind = outputKind,
                    hourOfDay = hourOfDay,
                    volumeRatio = volumeRatio
                )
            )
            val bandsChanged = eqDecision.bandsDb.size == updated.bandsDb.size &&
                eqDecision.bandsDb.indices.any { idx -> abs(eqDecision.bandsDb[idx] - updated.bandsDb[idx]) > 0.05f }
            val eqChanged = !updated.eqEnabled ||
                eqDecision.presetId != updated.activePresetId ||
                eqDecision.presetName != updated.activePresetName ||
                bandsChanged ||
                abs(eqDecision.bassDb - updated.bassDb) > 0.05f ||
                abs(eqDecision.trebleDb - updated.trebleDb) > 0.05f ||
                abs(eqDecision.preampDb - updated.preampDb) > 0.05f ||
                eqDecision.reason != updated.autoEqReason

            if (eqChanged) {
                updated = updated.copy(
                    eqEnabled = true,
                    activePresetId = eqDecision.presetId,
                    activePresetName = eqDecision.presetName,
                    bandsDb = eqDecision.bandsDb,
                    bassDb = eqDecision.bassDb,
                    trebleDb = eqDecision.trebleDb,
                    preampDb = eqDecision.preampDb,
                    autoEqReason = eqDecision.reason
                )
                anyChanged = true
            }
        }

        if (!anyChanged) return

        effectsState = updated
        applyDolbyAudioAttributes(updated.dolbyMode)
        if (exoPlayer.isPlaying) {
            val sid = exoPlayer.audioSessionId
            if (sid != C.AUDIO_SESSION_ID_UNSET && sid > 0) {
                dspEngine.attachToSession(sid, updated)
            }
        }
        serviceScope.launch {
            settingsRepository.saveAudioEffectsState(updated)
        }
    }

    private fun refreshGestureAndAutoHooks() {
        val playing = exoPlayer.isPlaying
        PlaybackGestureBridge.updatePlaybackState(
            playing = playing,
            volumeEnabled = gestureSettings.volumeGestureEnabled,
            headphoneEnabled = gestureSettings.headphoneGestureEnabled
        )

        val shouldRegisterVolumeObserver = playing && gestureSettings.volumeGestureEnabled
        if (shouldRegisterVolumeObserver && !volumeReceiverRegistered) {
            lastObservedMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val filter = IntentFilter(ACTION_VOLUME_CHANGED)
            ContextCompat.registerReceiver(
                this,
                volumeChangedReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            volumeReceiverRegistered = true
        } else if (!shouldRegisterVolumeObserver && volumeReceiverRegistered) {
            runCatching { unregisterReceiver(volumeChangedReceiver) }
            volumeReceiverRegistered = false
            volumeDetector.cancel()
        }

        // Dynamic output-device observer ONLY while actively playing with Auto Dolby or Auto EQ ON (zero idle overhead)
        val shouldWatchAudioDevices = playing && (effectsState.autoDolbyEnabled || effectsState.autoEqEnabled)
        if (shouldWatchAudioDevices && !audioDeviceCallbackRegistered) {
            runCatching {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                audioDeviceCallbackRegistered = true
            }
        } else if (!shouldWatchAudioDevices && audioDeviceCallbackRegistered) {
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
            audioDeviceCallbackRegistered = false
        }
    }

    override fun onAccessibilityVolumeKey(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        isCanceled: Boolean,
        downTime: Long,
        eventTime: Long
    ): Boolean {
        if (!exoPlayer.isPlaying || !gestureSettings.volumeGestureEnabled) return false
        volumeDetector.holdThresholdMs = gestureSettings.volumeHoldThresholdMs
        return when (action) {
            KeyEvent.ACTION_DOWN ->
                volumeDetector.onForegroundKeyDown(keyCode, repeatCount, "Background Key")
            KeyEvent.ACTION_UP ->
                volumeDetector.onForegroundKeyUp(
                    keyCode = keyCode,
                    sourceLabel = "Background Key",
                    isCanceled = isCanceled,
                    downTime = downTime,
                    eventTime = eventTime
                )
            else -> true
        }
    }

    override fun onAccessibilityHeadsetKey(event: KeyEvent, sourceLabel: String): Boolean {
        if (!gestureSettings.headphoneGestureEnabled) return false
        headphoneDetector.windowMs = gestureSettings.headphoneMultiClickWindowMs
        return headphoneDetector.handleKeyEvent(
            keyCode = event.keyCode,
            action = event.action,
            repeatCount = event.repeatCount,
            downTime = event.downTime,
            eventTime = event.eventTime,
            sourceLabel = sourceLabel
        )
    }

    private fun applyDolbyAudioAttributes(mode: DolbyMode) {
        lastAppliedDolbyMode = mode
        val behavior = if (mode == DolbyMode.OFF) {
            C.SPATIALIZATION_BEHAVIOR_NEVER
        } else {
            C.SPATIALIZATION_BEHAVIOR_AUTO
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(
                if (mode == DolbyMode.ATMOS_VOICE) C.AUDIO_CONTENT_TYPE_SPEECH
                else C.AUDIO_CONTENT_TYPE_MUSIC
            )
            .setSpatializationBehavior(behavior)
            .build()
        exoPlayer.setAudioAttributes(attrs, true)
    }

    private fun syncPcmProcessorParams(state: AudioEffectsState) {
        lofiAudioProcessor.reverbIntensity = state.lofiReverb
        lofiAudioProcessor.slowWarmthIntensity = state.lofiSlow
        lofiAudioProcessor.spatial4dEnabled = state.spatial4dEnabled
    }

    private fun computeDspSignature(state: AudioEffectsState): Int {
        var result = state.eqEnabled.hashCode()
        result = 31 * result + state.bandsDb.hashCode()
        result = 31 * result + state.bassDb.hashCode()
        result = 31 * result + state.trebleDb.hashCode()
        result = 31 * result + state.preampDb.hashCode()
        result = 31 * result + state.dolbyMode.hashCode()
        result = 31 * result + state.surroundWidth.hashCode()
        result = 31 * result + state.dialogueEnhancer.hashCode()
        result = 31 * result + state.volumeLeveler.hashCode()
        return result
    }

    private fun scheduleLofiPlaybackParameters(state: AudioEffectsState) {
        val target = resolvePlaybackParameters(state)
        if (exoPlayer.playbackParameters == target) {
            lofiSpeedJob?.cancel()
            return
        }
        lofiSpeedJob?.cancel()
        if (target == PlaybackParameters.DEFAULT) {
            applyLofiPlaybackParametersImmediate(state)
        } else {
            lofiSpeedJob = serviceScope.launch {
                delay(160L)
                applyLofiPlaybackParametersImmediate(effectsState)
            }
        }
    }

    private fun applyLofiPlaybackParametersImmediate(state: AudioEffectsState) {
        val target = resolvePlaybackParameters(state)
        val current = exoPlayer.playbackParameters
        if (current == target) return

        val crossingDefaultBoundary =
            (current == PlaybackParameters.DEFAULT) != (target == PlaybackParameters.DEFAULT)

        if (crossingDefaultBoundary &&
            exoPlayer.currentMediaItem != null &&
            (exoPlayer.isPlaying || exoPlayer.playWhenReady)
        ) {
            // Pause briefly before crossing between Sonic active and 1.0x bypass so DefaultAudioSink
            // never deadlocks in afterDrainParameters / drainToEndOfStream().
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val resumeIndex = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
            val shouldResume = exoPlayer.playWhenReady || exoPlayer.isPlaying
            isSpeedTransitionInProgress = true
            transitionSafetyJob?.cancel()
            transitionSafetyJob = serviceScope.launch {
                delay(700L)
                isSpeedTransitionInProgress = false
            }
            runCatching {
                exoPlayer.pause()
                exoPlayer.setPlaybackParameters(target)
                exoPlayer.seekTo(resumeIndex, resumePos)
                exoPlayer.prepare()
                if (shouldResume) {
                    exoPlayer.play()
                }
            }.onFailure {
                isSpeedTransitionInProgress = false
                recoverFromSlowStallOrError(resetSlowToZero = target != PlaybackParameters.DEFAULT)
            }
            if (shouldResume) {
                armSpeedStallWatchdog()
            }
        } else {
            runCatching { exoPlayer.setPlaybackParameters(target) }
            if ((exoPlayer.playWhenReady || exoPlayer.isPlaying) && exoPlayer.currentMediaItem != null) {
                armSpeedStallWatchdog()
            }
        }
    }

    private fun armSpeedStallWatchdog() {
        speedWatchdogJob?.cancel()
        speedWatchdogJob = serviceScope.launch {
            delay(550L)
            if (!exoPlayer.playWhenReady || exoPlayer.currentMediaItem == null) return@launch
            val posA = exoPlayer.currentPosition
            delay(650L)
            if (!exoPlayer.playWhenReady || exoPlayer.currentMediaItem == null) return@launch
            val posB = exoPlayer.currentPosition
            val stalled = exoPlayer.playerError != null ||
                (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.isPlaying) ||
                (exoPlayer.playbackState == Player.STATE_IDLE) ||
                (exoPlayer.isPlaying && posB == posA)
            if (stalled && !recoveringLofiError) {
                val slowStillActive = LofiAudioMath.isSlowActive(effectsState.lofiSlow)
                recoverFromSlowStallOrError(resetSlowToZero = slowStillActive)
            }
        }
    }

    private fun recoverFromSlowStallOrError(resetSlowToZero: Boolean) {
        recoveringLofiError = true
        isSpeedTransitionInProgress = false
        lofiSpeedJob?.cancel()
        speedWatchdogJob?.cancel()
        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val resumeIndex = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
        val targetParams = if (resetSlowToZero) {
            PlaybackParameters.DEFAULT
        } else {
            resolvePlaybackParameters(effectsState)
        }
        if (resetSlowToZero) {
            serviceScope.launch {
                settingsRepository.updateAudioEffectsState { it.copy(lofiSlow = 0f) }
            }
            GestureEventBus.record("Lo-Fi", "Speed Reset", "Recovered track playback")
        }
        mainHandler.post {
            runCatching {
                exoPlayer.stop()
                exoPlayer.setPlaybackParameters(targetParams)
                exoPlayer.seekTo(resumeIndex, resumePos)
                exoPlayer.prepare()
                exoPlayer.play()
            }
            recoveringLofiError = false
        }
    }

    private fun playOrRecoverPlayback() {
        if (exoPlayer.currentMediaItem == null) return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val idx = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
        when {
            exoPlayer.playerError != null -> {
                recoverFromSlowStallOrError(resetSlowToZero = LofiAudioMath.isSlowActive(effectsState.lofiSlow))
            }
            exoPlayer.playbackState == Player.STATE_ENDED -> {
                exoPlayer.seekTo(idx, 0L)
                exoPlayer.prepare()
                exoPlayer.play()
            }
            exoPlayer.playbackState == Player.STATE_IDLE -> {
                exoPlayer.seekTo(idx, pos)
                exoPlayer.prepare()
                exoPlayer.play()
            }
            exoPlayer.playWhenReady && !exoPlayer.isPlaying -> {
                // Full AudioSink reset if playWhenReady remained true after a stall
                exoPlayer.stop()
                exoPlayer.setPlaybackParameters(resolvePlaybackParameters(effectsState))
                exoPlayer.seekTo(idx, pos)
                exoPlayer.prepare()
                exoPlayer.play()
            }
            else -> exoPlayer.play()
        }
    }

    private fun resolvePlaybackParameters(state: AudioEffectsState): PlaybackParameters {
        val speed = LofiAudioMath.computePlaybackSpeed(state.lofiSlow)
        val pitch = LofiAudioMath.computePlaybackPitch(state.lofiSlow)
        return if (speed == 1.0f && pitch == 1.0f) {
            PlaybackParameters.DEFAULT
        } else {
            PlaybackParameters(speed, pitch)
        }
    }

    private fun skipToNextLooping() {
        if (exoPlayer.mediaItemCount == 0) return
        if (exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
        } else {
            exoPlayer.seekTo(0, 0L)
        }
        if (!exoPlayer.isPlaying) exoPlayer.play()
    }

    private fun skipToPreviousLooping() {
        if (exoPlayer.mediaItemCount == 0) return
        if (exoPlayer.currentPosition > 3500L) {
            exoPlayer.seekTo(0L)
        } else if (exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekToPreviousMediaItem()
        } else {
            exoPlayer.seekTo(exoPlayer.mediaItemCount - 1, 0L)
        }
        if (!exoPlayer.isPlaying) exoPlayer.play()
    }

    private fun startPositionCheckpointing() {
        if (positionCheckpointJob?.isActive == true) return
        positionCheckpointJob = serviceScope.launch {
            while (isActive && exoPlayer.isPlaying) {
                delay(5000L)
                if (exoPlayer.isPlaying) {
                    persistPlaybackPosition(synchronous = false)
                }
            }
        }
    }

    private fun stopPositionCheckpointing() {
        positionCheckpointJob?.cancel()
        positionCheckpointJob = null
    }

    private fun persistPlaybackPosition(synchronous: Boolean) {
        if (!::exoPlayer.isInitialized) return
        val item = exoPlayer.currentMediaItem ?: return
        if (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.currentPosition <= 0L) return
        val trackId = item.mediaId
        val trackUri = item.localConfiguration?.uri?.toString().orEmpty()
        val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        settingsRepository.savePlaybackState(
            trackId = trackId,
            trackUri = trackUri,
            positionMs = positionMs,
            synchronous = synchronous
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistPlaybackPosition(synchronous = true)
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    private fun updateKeyHoldWakeLock(pressed: Boolean) {
        if (pressed) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (pm.isInteractive) return
            val wl = keyHoldWakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Harmonic::VolumeKeyHold"
            ).apply {
                setReferenceCounted(false)
                keyHoldWakeLock = this
            }
            if (!wl.isHeld) {
                runCatching { wl.acquire(6000L) }
            }
        } else {
            keyHoldWakeLock?.let { wl ->
                if (wl.isHeld) runCatching { wl.release() }
            }
        }
    }

    override fun onDestroy() {
        stopPositionCheckpointing()
        persistPlaybackPosition(synchronous = true)
        updateKeyHoldWakeLock(false)
        keyHoldWakeLock = null
        if (volumeReceiverRegistered) {
            runCatching { unregisterReceiver(volumeChangedReceiver) }
            volumeReceiverRegistered = false
        }
        if (audioDeviceCallbackRegistered) {
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
            audioDeviceCallbackRegistered = false
        }
        PlaybackGestureBridge.detachService(this)
        headphoneDetector.cancel()
        volumeDetector.cancel()
        lofiSpeedJob?.cancel()
        lofiSpeedJob = null
        speedWatchdogJob?.cancel()
        speedWatchdogJob = null
        transitionSafetyJob?.cancel()
        transitionSafetyJob = null
        lofiAudioProcessor.releaseIdleBuffers()
        dspEngine.release()
        lastDspConfigSignature = null
        mediaSession?.run {
            exoPlayer.release()
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createSessionPlayer(): Player {
        return object : ForwardingPlayer(exoPlayer) {
            override fun play() {
                if (exoPlayer.isPlaying) return
                playOrRecoverPlayback()
            }

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady && !exoPlayer.isPlaying) {
                    playOrRecoverPlayback()
                } else {
                    super.setPlayWhenReady(playWhenReady)
                }
            }
        }
    }

    private fun buildMediaSessionSafely(sessionActivity: PendingIntent): MediaSession {
        val sessionPlayer = createSessionPlayer()
        val hasCarConnectionProvider = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.resolveContentProvider(
                    "androidx.car.app.connection",
                    PackageManager.ComponentInfoFlags.of(0L)
                ) != null
            } else {
                @Suppress("DEPRECATION")
                packageManager.resolveContentProvider("androidx.car.app.connection", 0) != null
            }
        }.getOrDefault(false)

        if (hasCarConnectionProvider) {
            return MediaSession.Builder(this, sessionPlayer)
                .setSessionActivity(sessionActivity)
                .setCallback(SessionCallback())
                .build()
        }

        // When no Android Auto host package provides androidx.car.app.connection (e.g., emulators or
        // phones without Android Auto), avoid Media3's unconditional ContentResolver.query() that
        // logs ActivityThread "Failed to find provider info for androidx.car.app.connection".
        val defaultExecutor = BackgroundExecutor.get()
        val filteredExecutor = Executor { command ->
            if (!command.javaClass.name.startsWith("androidx.media3.session.AndroidAutoConnectionStateObserver")) {
                defaultExecutor.execute(command)
            }
        }
        BackgroundExecutor.set(filteredExecutor)
        return try {
            MediaSession.Builder(this, sessionPlayer)
                .setSessionActivity(sessionActivity)
                .setCallback(SessionCallback())
                .build()
        } finally {
            BackgroundExecutor.set(defaultExecutor)
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            if (!gestureSettings.headphoneGestureEnabled) {
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }

            val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
            }

            if (keyEvent != null && PlaybackGestureBridge.isSupportedHeadsetKey(keyEvent.keyCode)) {
                if (!PlaybackGestureBridge.claimKeyEvent(keyEvent.eventTime, keyEvent.action, keyEvent.keyCode)) {
                    return true
                }
                headphoneDetector.windowMs = gestureSettings.headphoneMultiClickWindowMs
                val handled = headphoneDetector.handleKeyEvent(
                    keyCode = keyEvent.keyCode,
                    action = keyEvent.action,
                    repeatCount = keyEvent.repeatCount,
                    downTime = keyEvent.downTime,
                    eventTime = keyEvent.eventTime,
                    sourceLabel = "Headset Button"
                )
                if (handled) return true
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }
}
