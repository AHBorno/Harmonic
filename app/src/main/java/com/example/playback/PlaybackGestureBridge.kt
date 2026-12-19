package com.example.playback

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager

/**
 * Lightweight in-memory bridge connecting PlaybackService, MainActivity, and
 * HarmonicKeyGestureService (AccessibilityService).
 *
 * Strictly zero background threads or polling: all methods are O(1) checks and
 * return immediately when playback is paused/stopped.
 */
object PlaybackGestureBridge {

    interface ServiceHost {
        fun onAccessibilityVolumeKey(
            keyCode: Int,
            action: Int,
            repeatCount: Int,
            isCanceled: Boolean,
            downTime: Long,
            eventTime: Long
        ): Boolean

        fun onAccessibilityHeadsetKey(event: KeyEvent, sourceLabel: String): Boolean
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var serviceHost: ServiceHost? = null

    @Volatile
    var isPlaying: Boolean = false

    @Volatile
    var volumeGestureEnabled: Boolean = true

    @Volatile
    var headphoneGestureEnabled: Boolean = true

    @Volatile
    var isAccessibilityConnected: Boolean = false

    @Volatile
    var isForegroundActivityActive: Boolean = false

    @Volatile
    private var lastAccessibilityVolumeEventMs: Long = 0L

    @Volatile
    private var lastClaimedEventTime: Long = -1L

    @Volatile
    private var lastClaimedAction: Int = -1

    @Volatile
    private var lastClaimedKeyCode: Int = -1

    fun attachService(host: ServiceHost) {
        serviceHost = host
    }

    fun detachService(host: ServiceHost) {
        if (serviceHost === host) {
            serviceHost = null
            isPlaying = false
        }
    }

    fun updatePlaybackState(
        playing: Boolean,
        volumeEnabled: Boolean,
        headphoneEnabled: Boolean
    ) {
        isPlaying = playing
        volumeGestureEnabled = volumeEnabled
        headphoneGestureEnabled = headphoneEnabled
    }

    fun shouldInterceptVolumeKey(): Boolean {
        return serviceHost != null && isPlaying && volumeGestureEnabled
    }

    fun shouldInterceptHeadsetKey(): Boolean {
        return serviceHost != null && isPlaying && headphoneGestureEnabled
    }

    fun wasVolumeHandledByAccessibilityRecently(
        nowMs: Long = SystemClock.elapsedRealtime(),
        windowMs: Long = 750L
    ): Boolean {
        val last = lastAccessibilityVolumeEventMs
        return last > 0L && (nowMs - last) in 0L..windowMs
    }

    /**
     * Prevents duplicate handling if both AccessibilityService/Activity/MediaSession
     * observe the exact same hardware KeyEvent timestamp.
     */
    @Synchronized
    fun claimKeyEvent(eventTime: Long, action: Int, keyCode: Int): Boolean {
        if (eventTime > 0L &&
            eventTime == lastClaimedEventTime &&
            action == lastClaimedAction &&
            keyCode == lastClaimedKeyCode
        ) {
            return false
        }
        lastClaimedEventTime = eventTime
        lastClaimedAction = action
        lastClaimedKeyCode = keyCode
        return true
    }

    fun dispatchAccessibilityKeyEvent(event: KeyEvent): Boolean {
        val host = serviceHost ?: return false
        val code = event.keyCode
        val isVolumeKey = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolumeKey) {
            if (!shouldInterceptVolumeKey()) return false
            if (!claimKeyEvent(event.eventTime, event.action, code)) return true
            lastAccessibilityVolumeEventMs = SystemClock.elapsedRealtime()
            val action = event.action
            val repeatCount = event.repeatCount
            val isCanceled = event.isCanceled
            val downTime = event.downTime
            val eventTime = event.eventTime
            if (Looper.myLooper() == Looper.getMainLooper()) {
                host.onAccessibilityVolumeKey(code, action, repeatCount, isCanceled, downTime, eventTime)
            } else {
                mainHandler.post {
                    host.onAccessibilityVolumeKey(code, action, repeatCount, isCanceled, downTime, eventTime)
                }
            }
            return true
        }

        val isHeadsetKey = isSupportedHeadsetKey(code)
        if (isHeadsetKey) {
            if (!shouldInterceptHeadsetKey()) return false
            if (!claimKeyEvent(event.eventTime, event.action, code)) return true
            val copy = KeyEvent(event)
            if (Looper.myLooper() == Looper.getMainLooper()) {
                host.onAccessibilityHeadsetKey(copy, "Headset Button")
            } else {
                mainHandler.post { host.onAccessibilityHeadsetKey(copy, "Headset Button") }
            }
            return true
        }

        return false
    }

    fun dispatchHeadsetKeyToActiveService(event: KeyEvent, sourceLabel: String): Boolean {
        val host = serviceHost ?: return false
        if (!headphoneGestureEnabled || !isSupportedHeadsetKey(event.keyCode)) return false
        if (!claimKeyEvent(event.eventTime, event.action, event.keyCode)) return true
        return host.onAccessibilityHeadsetKey(event, sourceLabel)
    }

    fun isSupportedHeadsetKey(keyCode: Int): Boolean =
        HeadphoneButtonDetector.isSupportedHeadsetKey(keyCode)

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (isAccessibilityConnected) return true
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val pkg = context.packageName
        return enabled.any {
            it.resolveInfo?.serviceInfo?.packageName == pkg &&
                it.resolveInfo?.serviceInfo?.name == HarmonicKeyGestureService::class.java.name
        }
    }
}
