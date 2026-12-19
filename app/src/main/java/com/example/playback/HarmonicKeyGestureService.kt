package com.example.playback

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Hardware key filter for lockscreen & background Volume/Headset gestures.
 *
 * Strictly zero idle background resource usage:
 * - eventTypes is cleared to 0 on connect so no UI/window accessibility events are delivered.
 * - onKeyEvent returns false immediately whenever music is paused/stopped or gestures are off.
 */
class HarmonicKeyGestureService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        PlaybackGestureBridge.isAccessibilityConnected = true
        serviceInfo = serviceInfo?.apply {
            eventTypes = 0
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            notificationTimeout = 100
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: eventTypes = 0 ensures zero idle accessibility event overhead.
    }

    override fun onInterrupt() {
        // No ongoing state held.
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        return PlaybackGestureBridge.dispatchAccessibilityKeyEvent(event)
    }

    override fun onDestroy() {
        PlaybackGestureBridge.isAccessibilityConnected = false
        super.onDestroy()
    }
}
