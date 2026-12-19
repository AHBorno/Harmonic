package com.example.playback

import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Multi-click detector for wired/USB-C/Bluetooth headphone inline buttons:
 * - 1 click: Play / Pause
 * - 2 clicks: Next Track
 * - 3 clicks: Previous Track
 *
 * Supports all standard wired, USB-C HID, and Bluetooth headset keycodes, handles both
 * ACTION_DOWN+ACTION_UP and ACTION_UP-only OS dispatch (including downTime == 0L synthetic HID
 * events without locking out subsequent taps), cancels pending taps on long-press repeats, and
 * notifies [onPendingWindowChanged] so the service can hold a brief timed wake lock solely during
 * the active multi-click wait window (zero idle resource usage).
 */
class HeadphoneButtonDetector(
    private val scope: CoroutineScope,
    private val onPlayPause: () -> Unit,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
    private val onPendingWindowChanged: (Boolean) -> Unit = {}
) {
    private var clickCount = 0
    private var dispatchJob: Job? = null
    private var lastHandledPositiveDownTime: Long = Long.MIN_VALUE
    private var sawZeroDownTimeDown = false
    private var lastEventTime: Long = -1L
    private var lastEventAction: Int = -1
    private var lastEventKeyCode: Int = -1

    @Volatile
    var windowMs: Long = 380L

    fun handleKeyEvent(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        downTime: Long,
        eventTime: Long,
        isCanceled: Boolean = false,
        sourceLabel: String = "Headset Button"
    ): Boolean {
        val isPlayPauseToggleKey = isMultiClickToggleKey(keyCode)
        val isDirectNextKey = isDirectNextKey(keyCode)
        val isDirectPrevKey = isDirectPreviousKey(keyCode)

        if (!isPlayPauseToggleKey && !isDirectNextKey && !isDirectPrevKey) {
            return false
        }

        // Deduplicate exact same KeyEvent timestamp/action/keyCode delivered via two paths
        if (eventTime > 0L &&
            eventTime == lastEventTime &&
            action == lastEventAction &&
            keyCode == lastEventKeyCode
        ) {
            return true
        }
        lastEventTime = eventTime
        lastEventAction = action
        lastEventKeyCode = keyCode

        // If user is holding the headset button (long press -> repeatCount > 0, e.g. Assistant),
        // cancel any pending single click so long-pressing doesn't accidentally pause playback.
        if (action == KeyEvent.ACTION_DOWN && repeatCount > 0) {
            if (clickCount == 1 && dispatchJob?.isActive == true) {
                cancelPendingDispatch()
            }
            return true
        }

        val shouldTrigger = when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (repeatCount == 0) {
                    if (downTime > 0L) {
                        lastHandledPositiveDownTime = downTime
                    } else {
                        sawZeroDownTimeDown = true
                    }
                    true
                } else {
                    false
                }
            }
            KeyEvent.ACTION_UP -> {
                if (isCanceled) {
                    sawZeroDownTimeDown = false
                    false
                } else if (downTime > 0L) {
                    if (downTime != lastHandledPositiveDownTime) {
                        lastHandledPositiveDownTime = downTime
                        true
                    } else {
                        false
                    }
                } else {
                    // Synthetic/HID events with downTime == 0L:
                    // If we already counted its paired ACTION_DOWN, consume ACTION_UP without double-counting;
                    // if the OS/driver only delivered ACTION_UP, count every tap cleanly.
                    if (sawZeroDownTimeDown) {
                        sawZeroDownTimeDown = false
                        false
                    } else {
                        true
                    }
                }
            }
            else -> false
        }

        if (shouldTrigger) {
            when {
                isPlayPauseToggleKey -> registerClick(sourceLabel)
                isDirectNextKey -> {
                    cancelPendingDispatch()
                    GestureEventBus.record(sourceLabel, "Media Next", "Next Song")
                    onNext()
                }
                isDirectPrevKey -> {
                    cancelPendingDispatch()
                    GestureEventBus.record(sourceLabel, "Media Previous", "Previous Song")
                    onPrevious()
                }
            }
        }
        return true
    }

    fun registerClick(sourceLabel: String = "Headset Button") {
        dispatchJob?.cancel()
        clickCount += 1

        if (clickCount >= 3) {
            clickCount = 0
            onPendingWindowChanged(false)
            GestureEventBus.record(sourceLabel, "Triple Click (3x)", "Previous Song")
            onPrevious()
            return
        }

        val currentCount = clickCount
        onPendingWindowChanged(true)
        dispatchJob = scope.launch {
            delay(windowMs)
            val finalCount = clickCount
            clickCount = 0
            onPendingWindowChanged(false)
            when (finalCount) {
                1 -> {
                    GestureEventBus.record(sourceLabel, "Single Click (1x)", "Play / Pause")
                    onPlayPause()
                }
                2 -> {
                    GestureEventBus.record(sourceLabel, "Double Click (2x)", "Next Song")
                    onNext()
                }
                else -> if (currentCount >= 3) {
                    GestureEventBus.record(sourceLabel, "Triple Click (3x)", "Previous Song")
                    onPrevious()
                }
            }
        }
    }

    private fun cancelPendingDispatch() {
        dispatchJob?.cancel()
        dispatchJob = null
        clickCount = 0
        onPendingWindowChanged(false)
    }

    fun cancel() {
        cancelPendingDispatch()
        lastHandledPositiveDownTime = Long.MIN_VALUE
        sawZeroDownTimeDown = false
    }

    companion object {
        fun isMultiClickToggleKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP -> true
            else -> false
        }

        fun isDirectNextKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_FORWARD,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true
            else -> false
        }

        fun isDirectPreviousKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND -> true
            else -> false
        }

        fun isSupportedHeadsetKey(keyCode: Int): Boolean =
            isMultiClickToggleKey(keyCode) || isDirectNextKey(keyCode) || isDirectPreviousKey(keyCode)
    }
}
