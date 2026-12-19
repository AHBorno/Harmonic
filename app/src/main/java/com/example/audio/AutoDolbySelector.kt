package com.example.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.example.model.DolbyMode
import java.util.Calendar
import java.util.Locale

enum class AudioOutputKind(val label: String) {
    WIRED_HEADPHONES("Wired Headphones"),
    USB_HEADSET("USB-C Audio"),
    BLUETOOTH("Bluetooth Audio"),
    SPEAKER("Device Speaker")
}

data class AutoDolbyInput(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val durationMs: Long = 0L,
    val channelCount: Int = 2,
    val sampleRateHz: Int = 44100,
    val outputKind: AudioOutputKind = AudioOutputKind.SPEAKER,
    val hourOfDay: Int = 12,
    val volumeRatio: Float = 0.6f,
    val nightDetectionEnabled: Boolean = true
)

data class AutoDolbyDecision(
    val mode: DolbyMode,
    val surroundWidth: Float,
    val dialogueEnhancer: Float,
    val volumeLeveler: Boolean,
    val reason: String,
    val outputLabel: String
)

/**
 * Pure, event-driven Auto Dolby Profile Selector.
 * Evaluates track metadata, audio format (channel count / sample rate), connected output device,
 * and listening time/volume without any background polling or idle overhead.
 */
object AutoDolbySelector {

    private val voiceKeywords = listOf(
        "podcast", "audiobook", "interview", "lecture", "speech", "talk",
        "commentary", "narration", "episode", "ep.", "chapter", "news",
        "radio", "stand-up", "comedy", "acapella", "a cappella", "spoken",
        "monologue", "dialogue", "asmr", "ted talk", "sermon", "story"
    )

    private val cinemaKeywords = listOf(
        "ost", "soundtrack", "score", "cinema", "movie", "film",
        "symphony", "orchestra", "philharmonic", "concerto", "overture",
        "epic", "trailer", "live", "concert", "arena", "stadium",
        "unplugged", "dolby", "atmos", "spatial", "surround", "3d audio",
        "8d", "theme", "hans zimmer", "interstellar", "inception"
    )

    private val nightKeywords = listOf(
        "lullaby", "sleep", "ambient", "meditation", "rain", "nocturne",
        "night", "lo-fi", "lofi", "calm", "relax", "study", "white noise",
        "brown noise", "soft piano", "chill", "tranquil"
    )

    private val musicLongFormExceptions = listOf(
        "mix", "dj", "set", "concert", "symphony", "live", "album", "megamix"
    )

    fun select(input: AutoDolbyInput): AutoDolbyDecision {
        val outputLabel = input.outputKind.label
        val isHeadphones = input.outputKind != AudioOutputKind.SPEAKER
        val combinedText = listOf(input.title, input.artist, input.album, input.genre)
            .joinToString(" ")
            .lowercase(Locale.ROOT)

        // 1. Native multichannel / surround tracks (>2 channels)
        if (input.channelCount > 2) {
            return AutoDolbyDecision(
                mode = DolbyMode.ATMOS_MOVIE,
                surroundWidth = if (isHeadphones) 0.90f else 0.65f,
                dialogueEnhancer = 0.45f,
                volumeLeveler = false,
                reason = "Multichannel (${input.channelCount}ch) spatial mix · $outputLabel",
                outputLabel = outputLabel
            )
        }

        // 2. Spoken word / podcast / audiobook / mono speech
        val hasVoiceCue = matchesAnyKeyword(combinedText, voiceKeywords)
        val isMonoSpeech = input.channelCount == 1 && input.sampleRateHz in 1..24000
        val isLongSpoken = input.durationMs >= 25 * 60 * 1000L &&
            !matchesAnyKeyword(combinedText, musicLongFormExceptions)

        if (hasVoiceCue || isMonoSpeech || isLongSpoken) {
            val detail = when {
                hasVoiceCue -> "Spoken / vocal content detected"
                isMonoSpeech -> "Mono voice recording detected"
                else -> "Long-form spoken audio detected"
            }
            return AutoDolbyDecision(
                mode = DolbyMode.ATMOS_VOICE,
                surroundWidth = 0.25f,
                dialogueEnhancer = 0.85f,
                volumeLeveler = true,
                reason = "$detail · $outputLabel",
                outputLabel = outputLabel
            )
        }

        // 3. Cinematic scores, OSTs, orchestral & live concert recordings
        if (matchesAnyKeyword(combinedText, cinemaKeywords)) {
            return AutoDolbyDecision(
                mode = DolbyMode.ATMOS_MOVIE,
                surroundWidth = if (isHeadphones) 0.85f else 0.60f,
                dialogueEnhancer = 0.40f,
                volumeLeveler = false,
                reason = "Cinematic / wide soundstage track · $outputLabel",
                outputLabel = outputLabel
            )
        }

        // 4. Night / ambient / quiet dynamic leveling
        if (input.nightDetectionEnabled) {
            val hasNightCue = matchesAnyKeyword(combinedText, nightKeywords)
            val isLateNight = input.hourOfDay >= 22 || input.hourOfDay < 6
            val isQuietVolume = input.volumeRatio in 0.01f..0.22f
            val isLateNightModerate = isLateNight && input.volumeRatio <= 0.42f

            if (hasNightCue || isQuietVolume || isLateNightModerate) {
                val detail = when {
                    hasNightCue -> "Ambient / calm track detected"
                    isLateNightModerate -> "Late-night quiet listening"
                    else -> "Low-volume dynamic leveling"
                }
                return AutoDolbyDecision(
                    mode = DolbyMode.ATMOS_NIGHT,
                    surroundWidth = if (isHeadphones) 0.50f else 0.40f,
                    dialogueEnhancer = 0.55f,
                    volumeLeveler = true,
                    reason = "$detail · $outputLabel",
                    outputLabel = outputLabel
                )
            }
        }

        // 5. Default balanced audiophile spatial music tuned to output device
        val musicWidth = when (input.outputKind) {
            AudioOutputKind.WIRED_HEADPHONES, AudioOutputKind.USB_HEADSET -> 0.72f
            AudioOutputKind.BLUETOOTH -> 0.68f
            AudioOutputKind.SPEAKER -> 0.50f
        }
        return AutoDolbyDecision(
            mode = DolbyMode.ATMOS_MUSIC,
            surroundWidth = musicWidth,
            dialogueEnhancer = 0.35f,
            volumeLeveler = false,
            reason = "Stereo music tuned for $outputLabel",
            outputLabel = outputLabel
        )
    }

    fun detectCurrentOutputKind(context: Context): AudioOutputKind {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AudioOutputKind.SPEAKER
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            }
        ) {
            return AudioOutputKind.WIRED_HEADPHONES
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
        ) {
            return AudioOutputKind.USB_HEADSET
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
        ) {
            return AudioOutputKind.BLUETOOTH
        }
        return AudioOutputKind.SPEAKER
    }

    fun currentMusicVolumeRatio(context: Context): Float {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.6f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return cur.toFloat() / max.toFloat()
    }

    fun currentHourOfDay(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    private fun matchesAnyKeyword(text: String, keywords: List<String>): Boolean {
        if (text.isBlank()) return false
        return keywords.any { kw ->
            if (kw.length <= 3) {
                Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(text)
            } else {
                text.contains(kw)
            }
        }
    }
}
