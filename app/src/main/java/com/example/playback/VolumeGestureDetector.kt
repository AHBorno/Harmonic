package com.example.playback

import android.content.Context
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Unified Volume Button Gesture Detector supporting:
 * 1. Exact hardware KeyEvent handling in Foreground (Activity.dispatchKeyEvent) AND
 *    Background / Lockscreen / Screen-off (HarmonicKeyGestureService Accessibility filter):
 *    - Single Click Vol+ -> Next Track (with zero unintended volume drift, even when screen is off)
 *    - Single Click Vol- -> Previous Track (with zero unintended volume drift, even when screen is off)
 *    - Press & Hold Vol+/- -> Smoothly adjusts STREAM_MUSIC volume without skipping tracks
 * 2. Fallback dynamic STREAM_MUSIC volume observer ONLY when Accessibility is NOT connected,
 *    app is in background, screen is ON, and volume changes by exactly 1 step (filtering out
 *    on-screen volume bar drags/jumps).
 *
 * Strictly zero idle timers: all coroutines exist only during an active button press.
 */
class VolumeGestureDetector(
    private val volumeController: StreamVolumeController,
    private val scope: CoroutineScope,
    private val onNextTrack: () -> Unit,
    private val onPreviousTrack: () -> Unit,
    private val shouldIgnoreSystemVolumeChange: () -> Boolean = { false },
    private val allowVolumeBroadcastGesturesProvider: () -> Boolean = { true },
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val isScreenOffProvider: () -> Boolean = { false },
    private val osKeyRepeatTimeoutMsProvider: () -> Long = { 500L },
    private val onActiveKeyPressChanged: (Boolean) -> Unit = {}
) {
    interface StreamVolumeController {
        fun adjustMusicVolume(direction: Int, showUi: Boolean)
        fun setMusicVolumeSilent(volume: Int)
        fun currentMusicVolume(): Int
        fun maxMusicVolume(): Int
    }

    private class AndroidStreamVolumeController(context: Context) : StreamVolumeController {
        private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        override fun adjustMusicVolume(direction: Int, showUi: Boolean) {
            val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags)
        }

        override fun setMusicVolumeSilent(volume: Int) {
            val max = maxMusicVolume()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume.coerceIn(0, max), 0)
        }

        override fun currentMusicVolume(): Int =
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        override fun maxMusicVolume(): Int =
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    constructor(
        context: Context,
        scope: CoroutineScope,
        onNextTrack: () -> Unit,
        onPreviousTrack: () -> Unit,
        shouldIgnoreSystemVolumeChange: () -> Boolean = { false },
        allowVolumeBroadcastGesturesProvider: () -> Boolean = { true },
        onActiveKeyPressChanged: (Boolean) -> Unit = {}
    ) : this(
        volumeController = AndroidStreamVolumeController(context),
        scope = scope,
        onNextTrack = onNextTrack,
        onPreviousTrack = onPreviousTrack,
        shouldIgnoreSystemVolumeChange = shouldIgnoreSystemVolumeChange,
        allowVolumeBroadcastGesturesProvider = allowVolumeBroadcastGesturesProvider,
        isScreenOffProvider = {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm != null && !pm.isInteractive
        },
        osKeyRepeatTimeoutMsProvider = {
            ViewConfiguration.getKeyRepeatTimeout().toLong().coerceAtLeast(400L)
        },
        onActiveKeyPressChanged = onActiveKeyPressChanged
    )

    @Volatile
    var holdThresholdMs: Long = 350L

    private var activeDirection: Int? = null
    private var holdStarted = false
    private var pressStartElapsedMs: Long = 0L
    private var exactKeyBaselineVolume: Int? = null
    private var foregroundHoldJob: Job? = null

    // Tracks recent external volume changes so screen-off PhoneWindowManager bumps are cleanly reverted on single-click skip
    private var lastExternalPrevVol: Int = -1
    private var lastExternalNewVol: Int = -1
    private var lastExternalDir: Int = 0
    private var lastExternalAtMs: Long = 0L

    // Guards against delayed AudioService volume bumps arriving right after a single-click skip (common when screen is off)
    private var postSingleClickRestoreBaseline: Int? = null
    private var postSingleClickRestoreUntilMs: Long = 0L
    private var postSingleClickRestoreJob: Job? = null

    private var bgPendingDirection: Int? = null
    private var bgBaselineVolume: Int? = null
    private var bgSingleClickJob: Job? = null
    private var bgHoldActive = false
    private var bgHoldCooldownJob: Job? = null
    private var lastProcessedSystemVol: Int = -1
    private var lastProcessedSystemVolMs: Long = 0L

    private var expectedRestoredVolume: Int? = null
    private var ignoringSelfRestoreUntilMs: Long = 0L
    private var ignoringOwnKeyHoldUntilMs: Long = 0L

    fun onForegroundKeyDown(
        keyCode: Int,
        repeatCount: Int,
        sourceLabel: String = "Foreground Key"
    ): Boolean {
        val dir = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> return false
        }
        val now = clockMs()
        cancelBackgroundVolumeState()
        postSingleClickRestoreJob?.cancel()
        postSingleClickRestoreJob = null
        postSingleClickRestoreBaseline = null

        if (repeatCount == 0 && activeDirection != dir) {
            activeDirection = dir
            holdStarted = false
            pressStartElapsedMs = now

            // Snapshot true pre-press volume. When screen is off on Pixel/AOSP, PhoneWindowManager
            // may bump STREAM_MUSIC by +/-1 milliseconds BEFORE Accessibility onKeyEvent arrives.
            val currentVol = volumeController.currentMusicVolume()
            exactKeyBaselineVolume = if (
                lastExternalAtMs > 0L &&
                (now - lastExternalAtMs) in 0L..350L &&
                lastExternalDir == dir &&
                lastExternalNewVol == currentVol &&
                lastExternalPrevVol >= 0
            ) {
                lastExternalPrevVol
            } else {
                currentVol
            }

            onActiveKeyPressChanged(true)
            foregroundHoldJob?.cancel()
            foregroundHoldJob = scope.launch {
                delay(holdThresholdMs)
                startExactKeyHoldLoop(dir, sourceLabel)
            }
        } else if (repeatCount > 0 && activeDirection == dir && !holdStarted) {
            foregroundHoldJob?.cancel()
            foregroundHoldJob = scope.launch {
                startExactKeyHoldLoop(dir, sourceLabel)
            }
        }
        return true
    }

    private suspend fun startExactKeyHoldLoop(dir: Int, sourceLabel: String) {
        if (holdStarted) return
        holdStarted = true
        exactKeyBaselineVolume = null
        val label = if (dir == AudioManager.ADJUST_RAISE) "Vol+ Hold" else "Vol- Hold"
        val action = if (dir == AudioManager.ADJUST_RAISE) "Volume Up" else "Volume Down"
        GestureEventBus.record(sourceLabel, label, action)
        while (scope.isActive && activeDirection == dir) {
            ignoringOwnKeyHoldUntilMs = clockMs() + 750L
            volumeController.adjustMusicVolume(dir, showUi = !isScreenOffProvider())
            delay(115L)
        }
    }

    fun onForegroundKeyUp(
        keyCode: Int,
        sourceLabel: String = "Foreground Key",
        isCanceled: Boolean = false,
        downTime: Long = 0L,
        eventTime: Long = 0L
    ): Boolean {
        val dir = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> return false
        }
        if (activeDirection == dir) {
            foregroundHoldJob?.cancel()
            val wasHold = holdStarted
            val now = clockMs()
            val wallHeldMs = if (pressStartElapsedMs > 0L) (now - pressStartElapsedMs).coerceAtLeast(0L) else 0L
            val eventHeldMs = if (downTime > 0L && eventTime >= downTime) eventTime - downTime else 0L
            val exceededHoldThreshold = maxOf(wallHeldMs, eventHeldMs) >= holdThresholdMs
            val baseline = exactKeyBaselineVolume

            activeDirection = null
            holdStarted = false
            pressStartElapsedMs = 0L
            exactKeyBaselineVolume = null
            onActiveKeyPressChanged(false)

            if (isCanceled) {
                return true
            }

            if (wasHold || exceededHoldThreshold) {
                ignoringOwnKeyHoldUntilMs = now + 650L
                // If Doze deferred the hold coroutine until release, still apply a volume step and NEVER skip!
                if (!wasHold) {
                    val label = if (dir == AudioManager.ADJUST_RAISE) "Vol+ Hold" else "Vol- Hold"
                    val action = if (dir == AudioManager.ADJUST_RAISE) "Volume Up" else "Volume Down"
                    GestureEventBus.record(sourceLabel, label, action)
                    volumeController.adjustMusicVolume(dir, showUi = !isScreenOffProvider())
                }
            } else {
                if (dir == AudioManager.ADJUST_RAISE) {
                    GestureEventBus.record(sourceLabel, "Vol+ Single Click", "Next Song")
                    onNextTrack()
                } else {
                    GestureEventBus.record(sourceLabel, "Vol- Single Click", "Previous Song")
                    onPreviousTrack()
                }

                // Prevent screen-off/OEM double-action where PhoneWindowManager also nudged volume on single click
                if (baseline != null) {
                    postSingleClickRestoreBaseline = baseline
                    postSingleClickRestoreUntilMs = now + 350L
                    if (volumeController.currentMusicVolume() != baseline) {
                        restoreVolumeSilently(baseline)
                    }
                    postSingleClickRestoreJob?.cancel()
                    postSingleClickRestoreJob = scope.launch {
                        delay(140L)
                        val expected = postSingleClickRestoreBaseline ?: return@launch
                        if (activeDirection == null && volumeController.currentMusicVolume() != expected) {
                            restoreVolumeSilently(expected)
                        }
                    }
                }
            }
        }
        return true
    }

    private fun restoreVolumeSilently(targetVolume: Int) {
        expectedRestoredVolume = targetVolume
        ignoringSelfRestoreUntilMs = clockMs() + 600L
        volumeController.setMusicVolumeSilent(targetVolume)
    }

    fun computeBackgroundSingleClickWindowMs(): Long {
        val osRepeatTimeout = osKeyRepeatTimeoutMsProvider().coerceIn(400L, 700L)
        val repeatSafeWindow = osRepeatTimeout + 240L
        return maxOf(holdThresholdMs + 250L, repeatSafeWindow, 640L)
    }

    /**
     * Handles dynamic android.media.VOLUME_CHANGED_ACTION broadcasts while playback is active.
     */
    fun onSystemVolumeChanged(streamType: Int, newVolume: Int, prevVolume: Int) {
        if (streamType != AudioManager.STREAM_MUSIC) return

        val now = clockMs()
        // Ignore our own silent volume restoration broadcast
        if (expectedRestoredVolume != null &&
            now <= ignoringSelfRestoreUntilMs &&
            newVolume == expectedRestoredVolume
        ) {
            expectedRestoredVolume = null
            return
        }

        // If Android's AudioService nudged volume right after a single-click skip (e.g. screen-off),
        // immediately revert it silently so single click ONLY changes the song.
        val pendingRestore = postSingleClickRestoreBaseline
        if (pendingRestore != null && now <= postSingleClickRestoreUntilMs && activeDirection == null) {
            if (newVolume != pendingRestore) {
                restoreVolumeSilently(pendingRestore)
            }
            return
        }

        val delta = newVolume - prevVolume
        val direction = when {
            delta > 0 -> AudioManager.ADJUST_RAISE
            delta < 0 -> AudioManager.ADJUST_LOWER
            else -> return
        }

        // Ignore broadcasts caused by our own Foreground/Accessibility exact key hold loop
        if (activeDirection != null || now <= ignoringOwnKeyHoldUntilMs) {
            return
        }

        // Record recent external volume step (used as pre-key baseline if Accessibility KeyEvent arrives right after)
        lastExternalPrevVol = prevVolume
        lastExternalNewVol = newVolume
        lastExternalDir = direction
        lastExternalAtMs = now

        // When Accessibility key filter is active OR the app is in foreground, hardware volume keys
        // are already intercepted directly as KeyEvents. Any VOLUME_CHANGED_ACTION broadcast comes
        // from touching/sliding the on-screen volume bar or system UI -> NEVER trigger gestures!
        if (!allowVolumeBroadcastGesturesProvider() || shouldIgnoreSystemVolumeChange()) {
            cancelBackgroundVolumeState()
            return
        }

        // Screen-OFF safety: never trigger skips from VOLUME_CHANGED_ACTION while screen is off.
        if (isScreenOffProvider()) {
            cancelBackgroundVolumeState()
            return
        }

        // Touch/slider drag protection in fallback mode: physical button clicks ALWAYS step by exactly 1.
        // Any multi-step jump (tapping/dragging the on-screen volume bar) is immediately ignored.
        if (abs(delta) != 1) {
            cancelBackgroundVolumeState()
            return
        }

        // Deduplicate rapid identical VOLUME_CHANGED_ACTION broadcasts emitted by Android 14-16 AudioService
        if (newVolume == lastProcessedSystemVol && (now - lastProcessedSystemVolMs) in 0L..150L) {
            return
        }
        lastProcessedSystemVol = newVolume
        lastProcessedSystemVolMs = now

        // Boundary safety: holding volume into 0 or max cannot emit a second step, so never skip there.
        val maxVol = volumeController.maxMusicVolume()
        if ((direction == AudioManager.ADJUST_RAISE && newVolume >= maxVol) ||
            (direction == AudioManager.ADJUST_LOWER && newVolume <= 0)
        ) {
            cancelBackgroundVolumeState()
            return
        }

        if (bgHoldActive && bgPendingDirection == direction) {
            scheduleBackgroundHoldReset()
            return
        }

        if (bgPendingDirection == direction && bgSingleClickJob?.isActive == true) {
            // Second step arrived before single-click window elapsed -> Hold / continuous slider drag!
            bgSingleClickJob?.cancel()
            bgSingleClickJob = null
            bgHoldActive = true
            bgBaselineVolume = null
            val label = if (direction == AudioManager.ADJUST_RAISE) "Vol+ Hold" else "Vol- Hold"
            val action = if (direction == AudioManager.ADJUST_RAISE) "Volume Up" else "Volume Down"
            GestureEventBus.record("Background Volume", label, action)
            scheduleBackgroundHoldReset()
            return
        }

        // Direction reversed rapidly (typical when scrubbing an on-screen volume bar back and forth) -> treat as volume adjustment
        if (bgPendingDirection != null && bgPendingDirection != direction) {
            cancelBackgroundVolumeState()
            bgHoldActive = true
            bgPendingDirection = direction
            scheduleBackgroundHoldReset()
            return
        }

        bgSingleClickJob?.cancel()
        bgHoldCooldownJob?.cancel()
        bgHoldActive = false
        bgPendingDirection = direction
        bgBaselineVolume = prevVolume

        val waitWindowMs = computeBackgroundSingleClickWindowMs()
        bgSingleClickJob = scope.launch {
            delay(waitWindowMs)
            if (isScreenOffProvider() || !allowVolumeBroadcastGesturesProvider()) {
                bgPendingDirection = null
                bgBaselineVolume = null
                return@launch
            }
            val baseline = bgBaselineVolume
            bgPendingDirection = null
            bgBaselineVolume = null
            if (baseline != null) {
                restoreVolumeSilently(baseline)
            }
            if (direction == AudioManager.ADJUST_RAISE) {
                GestureEventBus.record("Background Volume", "Vol+ Single Click", "Next Song")
                onNextTrack()
            } else {
                GestureEventBus.record("Background Volume", "Vol- Single Click", "Previous Song")
                onPreviousTrack()
            }
        }
    }

    private fun scheduleBackgroundHoldReset() {
        bgHoldCooldownJob?.cancel()
        bgHoldCooldownJob = scope.launch {
            delay(550L)
            bgHoldActive = false
            bgPendingDirection = null
            bgBaselineVolume = null
        }
    }

    private fun cancelBackgroundVolumeState() {
        bgSingleClickJob?.cancel()
        bgSingleClickJob = null
        bgHoldCooldownJob?.cancel()
        bgHoldCooldownJob = null
        bgHoldActive = false
        bgPendingDirection = null
        bgBaselineVolume = null
    }

    fun cancel() {
        foregroundHoldJob?.cancel()
        foregroundHoldJob = null
        postSingleClickRestoreJob?.cancel()
        postSingleClickRestoreJob = null
        postSingleClickRestoreBaseline = null
        exactKeyBaselineVolume = null
        activeDirection = null
        holdStarted = false
        pressStartElapsedMs = 0L
        onActiveKeyPressChanged(false)
        cancelBackgroundVolumeState()
        expectedRestoredVolume = null
    }
}
