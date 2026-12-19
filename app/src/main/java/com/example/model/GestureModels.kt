package com.example.model

data class GestureSettings(
    val volumeGestureEnabled: Boolean = true,
    val volumeHoldThresholdMs: Long = 350L,
    val headphoneGestureEnabled: Boolean = true,
    val headphoneMultiClickWindowMs: Long = 380L
)

data class GestureLogEntry(
    val id: Long,
    val timestamp: String,
    val source: String,
    val gesture: String,
    val actionTaken: String
)
