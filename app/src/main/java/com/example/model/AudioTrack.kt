package com.example.model

import androidx.annotation.DrawableRes

data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uriString: String,
    val durationMs: Long,
    @DrawableRes val artworkResId: Int? = null,
    val artworkUriString: String? = null,
    val sampleRateLabel: String = "44.1 kHz · Stereo",
    val genre: String = "",
    val isBuiltIn: Boolean = false,
    val isAutoImported: Boolean = false
)

