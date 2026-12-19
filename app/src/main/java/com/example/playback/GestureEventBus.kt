package com.example.playback

import com.example.model.GestureLogEntry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object GestureEventBus {
    private val idGen = AtomicLong(1L)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _logs = MutableStateFlow<List<GestureLogEntry>>(emptyList())
    val logs: StateFlow<List<GestureLogEntry>> = _logs.asStateFlow()

    private val _bannerEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val bannerEvents: SharedFlow<String> = _bannerEvents.asSharedFlow()

    fun record(source: String, gesture: String, actionTaken: String) {
        val entry = GestureLogEntry(
            id = idGen.getAndIncrement(),
            timestamp = timeFormat.format(Date()),
            source = source,
            gesture = gesture,
            actionTaken = actionTaken
        )
        _logs.value = (listOf(entry) + _logs.value).take(25)
        _bannerEvents.tryEmit("$gesture → $actionTaken")
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
