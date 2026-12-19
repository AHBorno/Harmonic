package com.example.data

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.AudioTrack

object BuiltInLibrary {

    fun requiredAudioPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            requiredAudioPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun scanDeviceMusic(context: Context): List<AudioTrack> {
        if (!hasAudioPermission(context)) return emptyList()

        val tracks = mutableListOf<AudioTrack>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val baseProjection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            baseProjection.add(MediaStore.Audio.Media.GENRE)
        }
        val projection = baseProjection.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 5000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
                } else {
                    -1
                }

                val albumArtBase = Uri.parse("content://media/external/audio/albumart")

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Untitled Track"
                    val rawArtist = cursor.getString(artistCol)
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = cursor.getString(albumCol)
                    val album = if (rawAlbum.isNullOrBlank() || rawAlbum == "<unknown>") "Device Music" else rawAlbum
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeCol) ?: "audio"
                    val formatLabel = mime.substringAfter('/').uppercase().ifBlank { "AUDIO" }
                    val rawGenre = if (genreCol >= 0) cursor.getString(genreCol).orEmpty() else ""
                    val genre = if (rawGenre == "<unknown>") "" else rawGenre

                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val artUri = if (albumId > 0L) ContentUris.withAppendedId(albumArtBase, albumId).toString() else null

                    tracks.add(
                        AudioTrack(
                            id = "ms_$id",
                            title = title,
                            artist = artist,
                            album = album,
                            uriString = contentUri.toString(),
                            durationMs = durationMs,
                            artworkResId = R.drawable.img_album_analog_warmth,
                            artworkUriString = artUri,
                            sampleRateLabel = "$formatLabel · Auto-Imported",
                            genre = genre,
                            isBuiltIn = false,
                            isAutoImported = true
                        )
                    )
                }
            }
        }
        return tracks
    }

    fun builtInTracks(context: Context): List<AudioTrack> {
        val pkg = context.packageName
        return listOf(
            AudioTrack(
                id = "builtin_rhodes",
                title = "Obsidian Rhodes (Studio Master)",
                artist = "Harmonic Acoustic Lab",
                album = "Reference Stems Vol. I",
                uriString = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://$pkg/${R.raw.track_obsidian_rhodes}",
                durationMs = 14_000L,
                artworkResId = R.drawable.img_album_obsidian_waves,
                sampleRateLabel = "22.05 kHz · 16-bit Stereo",
                genre = "Neo-Soul Jazz",
                isBuiltIn = true
            ),
            AudioTrack(
                id = "builtin_dolby",
                title = "Atmos Deep Horizon",
                artist = "Harmonic Spatial Ensemble",
                album = "3D Soundstage Calibration",
                uriString = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://$pkg/${R.raw.track_dolby_horizon}",
                durationMs = 16_000L,
                artworkResId = R.drawable.img_album_dolby_prism,
                sampleRateLabel = "22.05 kHz · Spatial Ready",
                genre = "Cinematic Score",
                isBuiltIn = true
            ),
            AudioTrack(
                id = "builtin_acoustic",
                title = "Acoustic Strings & Cello",
                artist = "Harmonic Chamber Session",
                album = "Transient & Treble Test",
                uriString = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://$pkg/${R.raw.track_acoustic_arpeggio}",
                durationMs = 14_200L,
                artworkResId = R.drawable.img_album_obsidian_waves,
                sampleRateLabel = "22.05 kHz · 16-bit Stereo",
                genre = "Acoustic Classical",
                isBuiltIn = true
            ),
            AudioTrack(
                id = "builtin_analog",
                title = "Class-A Tube Horizon",
                artist = "Harmonic Analog Console",
                album = "Sub-Bass & Harmonic Warmth",
                uriString = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://$pkg/${R.raw.track_analog_tubes}",
                durationMs = 12_000L,
                artworkResId = R.drawable.img_album_analog_warmth,
                sampleRateLabel = "22.05 kHz · 16-bit Stereo",
                genre = "Electronic Ambient",
                isBuiltIn = true
            )
        )
    }

    fun extractTrackFromUri(context: Context, uri: Uri): AudioTrack {
        val resolver = context.contentResolver
        var fileName = "Audio Track"
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) fileName = cursor.getString(idx) ?: fileName
                }
            }
        }
        val cleanName = fileName.substringBeforeLast('.').ifBlank { "Local Audio" }

        var title = cleanName
        var artist = "Local Library"
        var album = "Device Storage"
        var genre = ""
        var durationMs = 0L
        var sampleRateLabel = "Hi-Fi Local Audio"

        val mmr = MediaMetadataRetriever()
        runCatching {
            mmr.setDataSource(context, uri)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let {
                title = it
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let {
                artist = it
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let {
                album = it
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf { it.isNotBlank() }?.let {
                genre = it
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                durationMs = it
            }
            val sr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            if (sr != null && sr > 0) {
                sampleRateLabel = "${String.format("%.1f", sr / 1000f)} kHz · Local"
            }
        }
        runCatching { mmr.release() }

        return AudioTrack(
            id = "local_${uri.toString().hashCode()}",
            title = title,
            artist = artist,
            album = album,
            uriString = uri.toString(),
            durationMs = durationMs,
            artworkResId = R.drawable.img_album_analog_warmth,
            sampleRateLabel = sampleRateLabel,
            genre = genre,
            isBuiltIn = false,
            isAutoImported = false
        )
    }
}
