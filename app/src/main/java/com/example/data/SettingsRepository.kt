package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.EqPresetCatalog
import com.example.model.AudioEffectsState
import com.example.model.AudioTrack
import com.example.model.DolbyMode
import com.example.model.EqPreset
import com.example.model.GestureSettings
import com.example.model.PresetCategory
import com.example.update.GitHubUpdateChecker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.harmonicDataStore by preferencesDataStore(name = "harmonic_settings")

data class SavedPlaybackState(
    val trackId: String = "",
    val trackUri: String = "",
    val positionMs: Long = 0L
) {
    val hasSavedTrack: Boolean
        get() = trackId.isNotBlank() || trackUri.isNotBlank()
}

data class ResumeResolution(
    val trackIndex: Int,
    val positionMs: Long,
    val matchedSavedTrack: Boolean
)

data class TrackRenameOverride(
    val title: String,
    val artist: String
)

object PlaybackResumeResolver {
    fun resolve(
        tracks: List<AudioTrack>,
        activeControllerTrackId: String?,
        activeControllerPositionMs: Long,
        preferActiveController: Boolean,
        savedState: SavedPlaybackState
    ): ResumeResolution {
        if (tracks.isEmpty()) {
            return ResumeResolution(trackIndex = 0, positionMs = 0L, matchedSavedTrack = false)
        }

        if (preferActiveController && !activeControllerTrackId.isNullOrBlank()) {
            val activeIdx = tracks.indexOfFirst { it.id == activeControllerTrackId }
            if (activeIdx >= 0) {
                return ResumeResolution(
                    trackIndex = activeIdx,
                    positionMs = activeControllerPositionMs.coerceAtLeast(0L),
                    matchedSavedTrack = false
                )
            }
        }

        if (savedState.hasSavedTrack) {
            val savedIdx = tracks.indexOfFirst { track ->
                (savedState.trackId.isNotBlank() && track.id == savedState.trackId) ||
                    (savedState.trackUri.isNotBlank() && track.uriString == savedState.trackUri)
            }
            if (savedIdx >= 0) {
                val trackDuration = tracks[savedIdx].durationMs
                val clampedPos = if (trackDuration > 1000L) {
                    savedState.positionMs.coerceIn(0L, trackDuration - 500L)
                } else {
                    savedState.positionMs.coerceAtLeast(0L)
                }
                return ResumeResolution(
                    trackIndex = savedIdx,
                    positionMs = clampedPos,
                    matchedSavedTrack = true
                )
            }
        }

        val fallbackIdx = if (!activeControllerTrackId.isNullOrBlank()) {
            tracks.indexOfFirst { it.id == activeControllerTrackId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        val fallbackPos = if (!activeControllerTrackId.isNullOrBlank() && fallbackIdx >= 0) {
            activeControllerPositionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        return ResumeResolution(
            trackIndex = fallbackIdx,
            positionMs = fallbackPos,
            matchedSavedTrack = false
        )
    }
}

class SettingsRepository(private val context: Context) {

    private val resumePrefs by lazy {
        context.getSharedPreferences("harmonic_playback_resume", Context.MODE_PRIVATE)
    }

    private object Keys {
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val AUTO_EQ_ENABLED = booleanPreferencesKey("auto_eq_enabled")
        val AUTO_EQ_REASON = stringPreferencesKey("auto_eq_reason")
        val ACTIVE_PRESET_ID = stringPreferencesKey("active_preset_id")
        val ACTIVE_PRESET_NAME = stringPreferencesKey("active_preset_name")
        val BANDS_CSV = stringPreferencesKey("bands_csv")
        val BASS_DB = floatPreferencesKey("bass_db")
        val TREBLE_DB = floatPreferencesKey("treble_db")
        val PREAMP_DB = floatPreferencesKey("preamp_db")
        val DOLBY_MODE = stringPreferencesKey("dolby_mode")
        val AUTO_DOLBY_ENABLED = booleanPreferencesKey("auto_dolby_enabled")
        val AUTO_DOLBY_NIGHT_ENABLED = booleanPreferencesKey("auto_dolby_night_enabled")
        val AUTO_DOLBY_REASON = stringPreferencesKey("auto_dolby_reason")
        val SURROUND_WIDTH = floatPreferencesKey("surround_width")
        val DIALOGUE_ENHANCER = floatPreferencesKey("dialogue_enhancer")
        val VOLUME_LEVELER = booleanPreferencesKey("volume_leveler")
        val SPATIAL_4D_ENABLED = booleanPreferencesKey("spatial_4d_enabled")
        val LOFI_SLOW = floatPreferencesKey("lofi_slow")
        val LOFI_REVERB = floatPreferencesKey("lofi_reverb")

        val VOL_GESTURE_ENABLED = booleanPreferencesKey("vol_gesture_enabled")
        val VOL_HOLD_MS = longPreferencesKey("vol_hold_ms")
        val HEADPHONE_GESTURE_ENABLED = booleanPreferencesKey("headphone_gesture_enabled")
        val HEADPHONE_WINDOW_MS = longPreferencesKey("headphone_window_ms")

        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        val IMPORTED_TRACKS_JSON = stringPreferencesKey("imported_tracks_json")
        val AUTO_IMPORT_ENABLED = booleanPreferencesKey("auto_import_enabled")
        val AUTO_IMPORTED_TRACKS_JSON = stringPreferencesKey("auto_imported_tracks_json")
        val TRACK_RENAMES_JSON = stringPreferencesKey("track_renames_json")
        val HIDDEN_TRACK_IDS_JSON = stringPreferencesKey("hidden_track_ids_json")
        val GITHUB_UPDATE_REPO = stringPreferencesKey("github_update_repo")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }

    private val defaultPreset = EqPresetCatalog.allBuiltInPresets.first()

    val audioEffectsState: Flow<AudioEffectsState> = context.harmonicDataStore.data.map { prefs ->
        readAudioEffectsState(prefs)
    }

    private fun readAudioEffectsState(prefs: Preferences): AudioEffectsState {
        val presetId = prefs[Keys.ACTIVE_PRESET_ID] ?: defaultPreset.id
        val presetName = prefs[Keys.ACTIVE_PRESET_NAME] ?: defaultPreset.name
        val bands = prefs[Keys.BANDS_CSV]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 10 }
            ?: defaultPreset.bandsDb

        val dolby = runCatching {
            DolbyMode.valueOf(prefs[Keys.DOLBY_MODE] ?: DolbyMode.ATMOS_MUSIC.name)
        }.getOrDefault(DolbyMode.ATMOS_MUSIC)

        return AudioEffectsState(
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            autoEqEnabled = prefs[Keys.AUTO_EQ_ENABLED] ?: false,
            autoEqReason = prefs[Keys.AUTO_EQ_REASON] ?: "",
            activePresetId = presetId,
            activePresetName = presetName,
            bandsDb = bands,
            bassDb = prefs[Keys.BASS_DB] ?: 0f,
            trebleDb = prefs[Keys.TREBLE_DB] ?: 0f,
            preampDb = prefs[Keys.PREAMP_DB] ?: defaultPreset.preampDb,
            dolbyMode = dolby,
            autoDolbyEnabled = prefs[Keys.AUTO_DOLBY_ENABLED] ?: false,
            autoDolbyNightEnabled = prefs[Keys.AUTO_DOLBY_NIGHT_ENABLED] ?: false,
            autoDolbyReason = prefs[Keys.AUTO_DOLBY_REASON] ?: "",
            surroundWidth = prefs[Keys.SURROUND_WIDTH] ?: 0.65f,
            dialogueEnhancer = prefs[Keys.DIALOGUE_ENHANCER] ?: 0.35f,
            volumeLeveler = prefs[Keys.VOLUME_LEVELER] ?: false,
            spatial4dEnabled = prefs[Keys.SPATIAL_4D_ENABLED] ?: false,
            lofiSlow = (prefs[Keys.LOFI_SLOW] ?: 0f).coerceIn(0f, 1f),
            lofiReverb = (prefs[Keys.LOFI_REVERB] ?: 0f).coerceIn(0f, 1f)
        )
    }

    val gestureSettings: Flow<GestureSettings> = context.harmonicDataStore.data.map { prefs ->
        GestureSettings(
            volumeGestureEnabled = prefs[Keys.VOL_GESTURE_ENABLED] ?: true,
            volumeHoldThresholdMs = prefs[Keys.VOL_HOLD_MS] ?: 350L,
            headphoneGestureEnabled = prefs[Keys.HEADPHONE_GESTURE_ENABLED] ?: true,
            headphoneMultiClickWindowMs = prefs[Keys.HEADPHONE_WINDOW_MS] ?: 380L
        )
    }

    val customPresets: Flow<List<EqPreset>> = context.harmonicDataStore.data.map { prefs ->
        parsePresetsJson(prefs[Keys.CUSTOM_PRESETS_JSON] ?: "[]")
    }

    val importedTracks: Flow<List<AudioTrack>> = context.harmonicDataStore.data.map { prefs ->
        parseTracksJson(prefs[Keys.IMPORTED_TRACKS_JSON] ?: "[]", isAutoImported = false)
    }

    val autoImportEnabled: Flow<Boolean> = context.harmonicDataStore.data.map { prefs ->
        prefs[Keys.AUTO_IMPORT_ENABLED] ?: true
    }

    val autoImportedTracks: Flow<List<AudioTrack>> = context.harmonicDataStore.data.map { prefs ->
        parseTracksJson(prefs[Keys.AUTO_IMPORTED_TRACKS_JSON] ?: "[]", isAutoImported = true)
    }

    val trackRenames: Flow<Map<String, TrackRenameOverride>> = context.harmonicDataStore.data.map { prefs ->
        parseRenamesJson(prefs[Keys.TRACK_RENAMES_JSON] ?: "{}")
    }

    val hiddenTrackIds: Flow<Set<String>> = context.harmonicDataStore.data.map { prefs ->
        parseStringSetJson(prefs[Keys.HIDDEN_TRACK_IDS_JSON] ?: "[]")
    }

    val githubUpdateRepo: Flow<String> = context.harmonicDataStore.data.map { prefs ->
        val saved = prefs[Keys.GITHUB_UPDATE_REPO].orEmpty().trim()
        saved.ifBlank { GitHubUpdateChecker.DEFAULT_REPO_SLUG }
    }

    val lastUpdateCheckMs: Flow<Long> = context.harmonicDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }


    suspend fun saveAudioEffectsState(state: AudioEffectsState) {
        context.harmonicDataStore.edit { prefs ->
            writeAudioEffectsState(prefs, state)
        }
    }

    suspend fun updateAudioEffectsState(transform: (AudioEffectsState) -> AudioEffectsState) {
        context.harmonicDataStore.edit { prefs ->
            val current = readAudioEffectsState(prefs)
            val next = transform(current)
            writeAudioEffectsState(prefs, next)
        }
    }

    private fun writeAudioEffectsState(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        state: AudioEffectsState
    ) {
        prefs[Keys.EQ_ENABLED] = state.eqEnabled
        prefs[Keys.AUTO_EQ_ENABLED] = state.autoEqEnabled
        prefs[Keys.AUTO_EQ_REASON] = state.autoEqReason
        prefs[Keys.ACTIVE_PRESET_ID] = state.activePresetId
        prefs[Keys.ACTIVE_PRESET_NAME] = state.activePresetName
        prefs[Keys.BANDS_CSV] = state.bandsDb.joinToString(",")
        prefs[Keys.BASS_DB] = state.bassDb
        prefs[Keys.TREBLE_DB] = state.trebleDb
        prefs[Keys.PREAMP_DB] = state.preampDb
        prefs[Keys.DOLBY_MODE] = state.dolbyMode.name
        prefs[Keys.AUTO_DOLBY_ENABLED] = state.autoDolbyEnabled
        prefs[Keys.AUTO_DOLBY_NIGHT_ENABLED] = state.autoDolbyNightEnabled
        prefs[Keys.AUTO_DOLBY_REASON] = state.autoDolbyReason
        prefs[Keys.SURROUND_WIDTH] = state.surroundWidth
        prefs[Keys.DIALOGUE_ENHANCER] = state.dialogueEnhancer
        prefs[Keys.VOLUME_LEVELER] = state.volumeLeveler
        prefs[Keys.SPATIAL_4D_ENABLED] = state.spatial4dEnabled
        prefs[Keys.LOFI_SLOW] = state.lofiSlow.coerceIn(0f, 1f)
        prefs[Keys.LOFI_REVERB] = state.lofiReverb.coerceIn(0f, 1f)
    }

    suspend fun saveGestureSettings(settings: GestureSettings) {
        context.harmonicDataStore.edit { prefs ->
            prefs[Keys.VOL_GESTURE_ENABLED] = settings.volumeGestureEnabled
            prefs[Keys.VOL_HOLD_MS] = settings.volumeHoldThresholdMs
            prefs[Keys.HEADPHONE_GESTURE_ENABLED] = settings.headphoneGestureEnabled
            prefs[Keys.HEADPHONE_WINDOW_MS] = settings.headphoneMultiClickWindowMs
        }
    }

    suspend fun saveCustomPreset(preset: EqPreset) {
        context.harmonicDataStore.edit { prefs ->
            val current = parsePresetsJson(prefs[Keys.CUSTOM_PRESETS_JSON] ?: "[]").toMutableList()
            current.removeAll { it.id == preset.id }
            current.add(0, preset)
            prefs[Keys.CUSTOM_PRESETS_JSON] = encodePresetsJson(current)
        }
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.harmonicDataStore.edit { prefs ->
            val current = parsePresetsJson(prefs[Keys.CUSTOM_PRESETS_JSON] ?: "[]")
                .filterNot { it.id == presetId }
            prefs[Keys.CUSTOM_PRESETS_JSON] = encodePresetsJson(current)
        }
    }

    suspend fun addImportedTracks(tracks: List<AudioTrack>) {
        context.harmonicDataStore.edit { prefs ->
            val current = parseTracksJson(prefs[Keys.IMPORTED_TRACKS_JSON] ?: "[]", isAutoImported = false).toMutableList()
            tracks.forEach { t ->
                val existingIdx = current.indexOfFirst { it.id == t.id || it.uriString == t.uriString }
                if (existingIdx >= 0) {
                    val prev = current[existingIdx]
                    current[existingIdx] = t.copy(
                        artworkUriString = t.artworkUriString ?: prev.artworkUriString
                    )
                } else {
                    current.add(t)
                }
            }
            prefs[Keys.IMPORTED_TRACKS_JSON] = encodeTracksJson(current)
        }
    }

    suspend fun removeImportedTrack(trackId: String) {
        context.harmonicDataStore.edit { prefs ->
            val current = parseTracksJson(prefs[Keys.IMPORTED_TRACKS_JSON] ?: "[]", isAutoImported = false)
                .filterNot { it.id == trackId }
            prefs[Keys.IMPORTED_TRACKS_JSON] = encodeTracksJson(current)
        }
    }

    suspend fun setAutoImportEnabled(enabled: Boolean) {
        context.harmonicDataStore.edit { prefs ->
            prefs[Keys.AUTO_IMPORT_ENABLED] = enabled
        }
    }

    suspend fun replaceAutoImportedTracks(tracks: List<AudioTrack>) {
        context.harmonicDataStore.edit { prefs ->
            prefs[Keys.AUTO_IMPORTED_TRACKS_JSON] = encodeTracksJson(tracks)
        }
    }

    suspend fun removeAutoImportedTrack(trackId: String) {
        context.harmonicDataStore.edit { prefs ->
            val current = parseTracksJson(prefs[Keys.AUTO_IMPORTED_TRACKS_JSON] ?: "[]", isAutoImported = true)
                .filterNot { it.id == trackId }
            prefs[Keys.AUTO_IMPORTED_TRACKS_JSON] = encodeTracksJson(current)
        }
    }

    suspend fun saveTrackRename(trackId: String, newTitle: String, newArtist: String) {
        context.harmonicDataStore.edit { prefs ->
            val current = parseRenamesJson(prefs[Keys.TRACK_RENAMES_JSON] ?: "{}").toMutableMap()
            current[trackId] = TrackRenameOverride(title = newTitle.trim(), artist = newArtist.trim())
            prefs[Keys.TRACK_RENAMES_JSON] = encodeRenamesJson(current)
        }
    }

    suspend fun hideTrack(trackId: String) {
        context.harmonicDataStore.edit { prefs ->
            val current = parseStringSetJson(prefs[Keys.HIDDEN_TRACK_IDS_JSON] ?: "[]").toMutableSet()
            current.add(trackId)
            prefs[Keys.HIDDEN_TRACK_IDS_JSON] = encodeStringSetJson(current)
        }
    }

    suspend fun saveGithubUpdateRepo(repoSlug: String) {
        context.harmonicDataStore.edit { prefs ->
            prefs[Keys.GITHUB_UPDATE_REPO] = repoSlug.trim()
        }
    }

    suspend fun saveLastUpdateCheckMs(timestampMs: Long) {
        context.harmonicDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MS] = timestampMs
        }
    }

    fun savePlaybackState(
        trackId: String,
        trackUri: String,
        positionMs: Long,
        synchronous: Boolean = false
    ) {
        if (trackId.isBlank() && trackUri.isBlank()) return
        val safePos = positionMs.coerceAtLeast(0L)
        val editor = resumePrefs.edit()
            .putString("last_track_id", trackId)
            .putString("last_track_uri", trackUri)
            .putLong("last_position_ms", safePos)
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun loadPlaybackState(): SavedPlaybackState {
        return SavedPlaybackState(
            trackId = resumePrefs.getString("last_track_id", "").orEmpty(),
            trackUri = resumePrefs.getString("last_track_uri", "").orEmpty(),
            positionMs = resumePrefs.getLong("last_position_ms", 0L).coerceAtLeast(0L)
        )
    }

    private fun parsePresetsJson(raw: String): List<EqPreset> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val bandsArr = obj.getJSONArray("bands")
                val bands = List(10) { idx -> bandsArr.optDouble(idx, 0.0).toFloat() }
                add(
                    EqPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        subtitle = obj.optString("subtitle", "Custom User Curve"),
                        category = PresetCategory.CUSTOM,
                        bandsDb = bands,
                        preampDb = obj.optDouble("preamp", 0.0).toFloat(),
                        isCustom = true
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodePresetsJson(list: List<EqPreset>): String {
        val arr = JSONArray()
        list.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("subtitle", p.subtitle)
            obj.put("preamp", p.preampDb.toDouble())
            val bArr = JSONArray()
            p.bandsDb.forEach { bArr.put(it.toDouble()) }
            obj.put("bands", bArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseTracksJson(raw: String, isAutoImported: Boolean): List<AudioTrack> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.getString("id")
                if (id.startsWith("spotify_") || id.startsWith("ytm_")) continue
                add(
                    AudioTrack(
                        id = id,
                        title = obj.getString("title"),
                        artist = obj.optString("artist", "Local Artist"),
                        album = obj.optString("album", "Local Storage"),
                        uriString = obj.getString("uri"),
                        durationMs = obj.optLong("durationMs", 0L),
                        artworkResId = com.example.R.drawable.img_album_analog_warmth,
                        artworkUriString = obj.optString("artworkUri", "").ifBlank { null },
                        sampleRateLabel = obj.optString("sampleRate", "Local Audio"),
                        genre = obj.optString("genre", ""),
                        isBuiltIn = false,
                        isAutoImported = isAutoImported
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeTracksJson(list: List<AudioTrack>): String {
        val arr = JSONArray()
        list.forEach { t ->
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("title", t.title)
            obj.put("artist", t.artist)
            obj.put("album", t.album)
            obj.put("uri", t.uriString)
            obj.put("durationMs", t.durationMs)
            obj.put("artworkUri", t.artworkUriString ?: "")
            obj.put("sampleRate", t.sampleRateLabel)
            obj.put("genre", t.genre)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseRenamesJson(raw: String): Map<String, TrackRenameOverride> = runCatching {
        val obj = JSONObject(raw)
        val out = LinkedHashMap<String, TrackRenameOverride>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val entry = obj.optJSONObject(id) ?: continue
            val title = entry.optString("title", "")
            val artist = entry.optString("artist", "")
            if (title.isNotBlank() || artist.isNotBlank()) {
                out[id] = TrackRenameOverride(title = title, artist = artist)
            }
        }
        out
    }.getOrDefault(emptyMap())

    private fun encodeRenamesJson(map: Map<String, TrackRenameOverride>): String {
        val obj = JSONObject()
        map.forEach { (id, v) ->
            val entry = JSONObject()
            entry.put("title", v.title)
            entry.put("artist", v.artist)
            obj.put(id, entry)
        }
        return obj.toString()
    }

    private fun parseStringSetJson(raw: String): Set<String> = runCatching {
        val arr = JSONArray(raw)
        buildSet {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotBlank()) add(id)
            }
        }
    }.getOrDefault(emptySet())

    private fun encodeStringSetJson(set: Set<String>): String {
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        return arr.toString()
    }
}
