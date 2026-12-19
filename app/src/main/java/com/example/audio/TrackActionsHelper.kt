package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import com.example.model.AudioTrack

enum class SystemToneType(
    val ringtoneType: Int,
    val label: String,
    val directory: String
) {
    RINGTONE(RingtoneManager.TYPE_RINGTONE, "Phone Ringtone", Environment.DIRECTORY_RINGTONES),
    NOTIFICATION(RingtoneManager.TYPE_NOTIFICATION, "Notification Sound", Environment.DIRECTORY_NOTIFICATIONS),
    ALARM(RingtoneManager.TYPE_ALARM, "Alarm Tone", Environment.DIRECTORY_ALARMS)
}

sealed class SetToneResult {
    data class Success(val message: String) : SetToneResult()
    data object NeedsWriteSettingsPermission : SetToneResult()
    data class Error(val message: String) : SetToneResult()
}

object TrackActionsHelper {

    fun canWriteSystemSettings(context: Context): Boolean {
        return Settings.System.canWrite(context)
    }

    fun openWriteSettingsScreen(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun setTrackAsSystemTone(
        context: Context,
        track: AudioTrack,
        toneType: SystemToneType
    ): SetToneResult {
        if (!Settings.System.canWrite(context)) {
            return SetToneResult.NeedsWriteSettingsPermission
        }

        val sourceUri = Uri.parse(track.uriString)
        // Direct MediaStore audio URIs can often be assigned straight away.
        if (track.uriString.startsWith("content://media/")) {
            val directOk = runCatching {
                RingtoneManager.setActualDefaultRingtoneUri(context, toneType.ringtoneType, sourceUri)
            }.isSuccess
            if (directOk) {
                return SetToneResult.Success("Set \"${track.title}\" as ${toneType.label}")
            }
        }

        // Fallback: copy stream into scoped MediaStore Ringtones/Notifications/Alarms on Android 10+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val copiedUri = copyAudioIntoMediaStoreToneFolder(context, track, sourceUri, toneType)
            if (copiedUri != null) {
                val applied = runCatching {
                    RingtoneManager.setActualDefaultRingtoneUri(context, toneType.ringtoneType, copiedUri)
                }.isSuccess
                if (applied) {
                    return SetToneResult.Success("Set \"${track.title}\" as ${toneType.label}")
                }
            }
        }

        return SetToneResult.Error("Could not assign this track as ${toneType.label.lowercase()}.")
    }

    private fun copyAudioIntoMediaStoreToneFolder(
        context: Context,
        track: AudioTrack,
        sourceUri: Uri,
        toneType: SystemToneType
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val safeTitle = track.title.replace(Regex("[^A-Za-z0-9 _.-]"), "_").trim().ifBlank { "Harmonic_Tone" }
        val mime = resolver.getType(sourceUri)?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
        val ext = when {
            mime.contains("wav") -> "wav"
            mime.contains("flac") -> "flac"
            mime.contains("ogg") -> "ogg"
            mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> "m4a"
            else -> "mp3"
        }

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "${safeTitle}_${System.currentTimeMillis()}.$ext")
            put(MediaStore.Audio.Media.TITLE, track.title)
            put(MediaStore.Audio.Media.ARTIST, track.artist)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, toneType.directory)
            put(MediaStore.Audio.Media.IS_RINGTONE, toneType == SystemToneType.RINGTONE)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, toneType == SystemToneType.NOTIFICATION)
            put(MediaStore.Audio.Media.IS_ALARM, toneType == SystemToneType.ALARM)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val targetUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            val copied = resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(targetUri)?.use { output ->
                    input.copyTo(output)
                }
            }
            if (copied == null) {
                resolver.delete(targetUri, null, null)
                null
            } else {
                val publish = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(targetUri, publish, null, null)
                targetUri
            }
        } catch (_: Throwable) {
            runCatching { resolver.delete(targetUri, null, null) }
            null
        }
    }

    fun shareTrack(context: Context, track: AudioTrack) {
        val intent = if (!track.isBuiltIn && track.uriString.startsWith("content://")) {
            Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(track.uriString))
                putExtra(Intent.EXTRA_SUBJECT, track.title)
                putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Listening on Harmonic: ${track.title} — ${track.artist}")
            }
        }
        runCatching {
            val chooser = Intent.createChooser(intent, "Share Song").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }
}
