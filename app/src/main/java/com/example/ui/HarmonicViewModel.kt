package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.BuildConfig
import com.example.audio.AudioDspEngine
import com.example.audio.AutoDolbyInput
import com.example.audio.AutoDolbySelector
import com.example.audio.AutoEqInput
import com.example.audio.AutoEqSelector
import com.example.audio.EqPresetCatalog
import com.example.audio.SetToneResult
import com.example.audio.SharedEqTune
import com.example.audio.SystemToneType
import com.example.audio.TrackActionsHelper
import com.example.data.BuiltInLibrary
import com.example.data.PlaybackResumeResolver
import com.example.data.SavedPlaybackState
import com.example.data.SettingsRepository
import com.example.data.TrackRenameOverride
import com.example.model.AudioEffectsState
import com.example.model.AudioTrack
import com.example.model.DolbyMode
import com.example.model.EqPreset
import com.example.model.GestureSettings
import com.example.model.PresetCategory
import com.example.model.SpatialTelemetry
import com.example.playback.GestureEventBus
import com.example.playback.PlaybackService
import com.example.update.GitHubUpdateChecker
import com.example.update.UpdateCheckOutcome
import com.example.update.UpdateUiState
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HarmonicViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = SettingsRepository(appContext)
    private val telemetryChecker = AudioDspEngine(appContext)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null

    private val builtInTracks = BuiltInLibrary.builtInTracks(appContext)

    val autoImportEnabled: StateFlow<Boolean> = repository.autoImportEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _hasAudioPermission = MutableStateFlow(BuiltInLibrary.hasAudioPermission(appContext))
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _isScanningLibrary = MutableStateFlow(false)
    val isScanningLibrary: StateFlow<Boolean> = _isScanningLibrary.asStateFlow()

    private val _autoImportStatus = MutableStateFlow(
        if (BuiltInLibrary.hasAudioPermission(appContext)) "Ready to scan device music"
        else "Audio permission needed for auto-import"
    )
    val autoImportStatus: StateFlow<String> = _autoImportStatus.asStateFlow()

    private val initialSavedPlayback: SavedPlaybackState = repository.loadPlaybackState()
    private var tracksLoadedFromStore: Boolean = false
    private var savedPlaybackRestored: Boolean = !initialSavedPlayback.hasSavedTrack
    private var userInteractedWithPlayback: Boolean = false

    private val _sessionOrderOverrides = MutableStateFlow<List<String>>(emptyList())

    val tracks: StateFlow<List<AudioTrack>> = combine(
        repository.autoImportedTracks,
        repository.importedTracks,
        repository.trackRenames,
        repository.hiddenTrackIds,
        _sessionOrderOverrides
    ) { autoImported, manualImported, renames, hiddenIds, sessionOrder ->
        tracksLoadedFromStore = true
        val seenUris = HashSet<String>()
        val combinedRaw = autoImported + manualImported + builtInTracks
        val baseTracks = buildList {
            combinedRaw.forEach { rawTrack ->
                if (rawTrack.id !in hiddenIds && seenUris.add(rawTrack.uriString)) {
                    val override = renames[rawTrack.id]
                    val resolvedTrack = rawTrack.copy(
                        title = override?.title?.ifBlank { rawTrack.title } ?: rawTrack.title,
                        artist = override?.artist?.ifBlank { rawTrack.artist } ?: rawTrack.artist
                    )
                    add(resolvedTrack)
                }
            }
        }
        if (sessionOrder.isEmpty()) {
            baseTracks
        } else {
            val byId = baseTracks.associateBy { it.id }
            val ordered = sessionOrder.mapNotNull { byId[it] }
            val remaining = baseTracks.filter { it.id !in sessionOrder.toSet() }
            ordered + remaining
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), builtInTracks)

    val effectsState: StateFlow<AudioEffectsState> = repository.audioEffectsState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AudioEffectsState())

    val gestureSettings: StateFlow<GestureSettings> = repository.gestureSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GestureSettings())

    val customPresets: StateFlow<List<EqPreset>> = repository.customPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPresets: StateFlow<List<EqPreset>> = customPresets
        .combine(MutableStateFlow(EqPresetCatalog.allBuiltInPresets)) { custom, builtIn ->
            custom + builtIn
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            EqPresetCatalog.allBuiltInPresets
        )

    val gestureBannerEvents = GestureEventBus.bannerEvents

    private val _currentTrackIndex = MutableStateFlow(0)
    val currentTrackIndex: StateFlow<Int> = _currentTrackIndex.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(builtInTracks.first().durationMs)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_ALL)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _spatialTelemetry = MutableStateFlow(telemetryChecker.querySpatialTelemetry())
    val spatialTelemetry: StateFlow<SpatialTelemetry> = _spatialTelemetry.asStateFlow()

    private val _updateUiState = MutableStateFlow(
        UpdateUiState(
            currentVersion = BuildConfig.VERSION_NAME,
            repoSlug = GitHubUpdateChecker.DEFAULT_REPO_SLUG,
            statusText = "Version ${BuildConfig.VERSION_NAME}"
        )
    )
    val updateUiState: StateFlow<UpdateUiState> = _updateUiState.asStateFlow()

    private var playlistSyncedSignature: String = ""

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            refreshSpatialTelemetry()
            if (isPlaying) startProgressLoop() else stopProgressLoop()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromController()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _shuffleEnabled.value = shuffleModeEnabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatMode.value = repeatMode
        }
    }

    init {
        viewModelScope.launch {
            val savedRepo = repository.githubUpdateRepo.first().ifBlank { GitHubUpdateChecker.DEFAULT_REPO_SLUG }
            val lastChecked = repository.lastUpdateCheckMs.first()
            _updateUiState.value = _updateUiState.value.copy(
                repoSlug = savedRepo,
                lastCheckedMs = lastChecked
            )
        }
        viewModelScope.launch {
            tracks.collect { list ->
                val ctrl = mediaController
                if (ctrl == null) {
                    if (tracksLoadedFromStore && !savedPlaybackRestored && initialSavedPlayback.hasSavedTrack) {
                        val preview = PlaybackResumeResolver.resolve(
                            tracks = list,
                            activeControllerTrackId = null,
                            activeControllerPositionMs = 0L,
                            preferActiveController = false,
                            savedState = initialSavedPlayback
                        )
                        if (preview.matchedSavedTrack) {
                            _currentTrackIndex.value = preview.trackIndex
                            _positionMs.value = preview.positionMs
                            _durationMs.value = list.getOrNull(preview.trackIndex)?.durationMs ?: _durationMs.value
                        }
                    }
                    return@collect
                }
                syncPlaylistToController(ctrl, list, autoPlayIfEmpty = false)
            }
        }
    }

    fun connectController() {
        if (controllerFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            mediaController = controller
            controller.addListener(playerListener)
            if (controller.repeatMode == Player.REPEAT_MODE_OFF) {
                controller.repeatMode = Player.REPEAT_MODE_ALL
            }
            if (controller.mediaItemCount > 0 && (controller.isPlaying || controller.currentPosition > 0L)) {
                savedPlaybackRestored = true
                syncFromController()
            }
            if (tracksLoadedFromStore || controller.mediaItemCount > 0) {
                syncPlaylistToController(controller, tracks.value, autoPlayIfEmpty = false)
            }
            if (controller.mediaItemCount > 0) {
                syncFromController()
            }
            if (controller.isPlaying) startProgressLoop()
        }, MoreExecutors.directExecutor())
    }

    fun disconnectController() {
        persistCurrentPlaybackState(synchronous = true)
        stopProgressLoop()
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    fun persistCurrentPlaybackState(synchronous: Boolean = false) {
        val ctrl = mediaController ?: return
        if (!savedPlaybackRestored && !userInteractedWithPlayback && !ctrl.isPlaying) return
        val item = ctrl.currentMediaItem ?: return
        val list = tracks.value
        val matchedTrack = list.firstOrNull { it.id == item.mediaId }
            ?: list.getOrNull(_currentTrackIndex.value)
        val trackId = matchedTrack?.id ?: item.mediaId
        val trackUri = matchedTrack?.uriString ?: item.localConfiguration?.uri?.toString().orEmpty()
        val posMs = ctrl.currentPosition.coerceAtLeast(0L)
        repository.savePlaybackState(
            trackId = trackId,
            trackUri = trackUri,
            positionMs = posMs,
            synchronous = synchronous
        )
    }

    private fun syncPlaylistToController(
        controller: MediaController,
        list: List<AudioTrack>,
        autoPlayIfEmpty: Boolean
    ) {
        if (list.isEmpty()) return
        if (!tracksLoadedFromStore && controller.mediaItemCount == 0 && !autoPlayIfEmpty && initialSavedPlayback.hasSavedTrack) {
            return
        }
        val signature = list.joinToString("|") { "${it.id}:${it.title}:${it.artist}:${it.uriString}" }
        val needsSavedRestore = !savedPlaybackRestored && !userInteractedWithPlayback && !controller.isPlaying
        if (controller.mediaItemCount == list.size && signature == playlistSyncedSignature && !needsSavedRestore) {
            return
        }
        val currentId = controller.currentMediaItem?.mediaId
        val wasPlaying = controller.isPlaying
        val currentPos = controller.currentPosition.coerceAtLeast(0L)
        val preferActive = wasPlaying || userInteractedWithPlayback || savedPlaybackRestored

        val resolution = PlaybackResumeResolver.resolve(
            tracks = list,
            activeControllerTrackId = currentId,
            activeControllerPositionMs = currentPos,
            preferActiveController = preferActive,
            savedState = initialSavedPlayback
        )

        // If active playback is ongoing and the current track is still present in the updated list,
        // apply incremental MediaController updates instead of calling setMediaItems (prevents audio stutter).
        if (controller.mediaItemCount > 0 && currentId != null && list.any { it.id == currentId }) {
            val newIds = list.map { it.id }.toSet()
            var removedAny = false
            for (idx in controller.mediaItemCount - 1 downTo 0) {
                val mediaId = controller.getMediaItemAt(idx).mediaId
                if (mediaId !in newIds) {
                    controller.removeMediaItem(idx)
                    removedAny = true
                }
            }
            if (controller.mediaItemCount < list.size) {
                for (idx in controller.mediaItemCount until list.size) {
                    controller.addMediaItem(buildMediaItem(list[idx]))
                }
            }
            if (removedAny && controller.mediaItemCount == list.size) {
                playlistSyncedSignature = signature
                syncFromController()
                return
            }
            if (controller.mediaItemCount == list.size) {
                val curIdx = controller.currentMediaItemIndex
                list.forEachIndexed { index, track ->
                    if (index != curIdx) {
                        val existing = controller.getMediaItemAt(index)
                        val titleChanged = existing.mediaMetadata.title?.toString() != track.title
                        val artistChanged = existing.mediaMetadata.artist?.toString() != track.artist
                        val uriChanged = existing.localConfiguration?.uri?.toString() != track.uriString
                        if (existing.mediaId == track.id && (titleChanged || artistChanged || uriChanged)) {
                            controller.replaceMediaItem(index, buildMediaItem(track))
                        }
                    }
                }
                playlistSyncedSignature = signature
                return
            }
        }

        val mediaItems = list.map { buildMediaItem(it) }
        val targetIndex = resolution.trackIndex
        val targetPosition = resolution.positionMs

        controller.setMediaItems(mediaItems, targetIndex, targetPosition)
        controller.prepare()
        if (resolution.matchedSavedTrack) {
            savedPlaybackRestored = true
        }
        val shouldStart = wasPlaying || autoPlayIfEmpty
        if (shouldStart) {
            controller.play()
        }
        playlistSyncedSignature = signature
        _currentTrackIndex.value = targetIndex
        _positionMs.value = targetPosition
        _durationMs.value = list.getOrNull(targetIndex)?.durationMs ?: _durationMs.value
        _isPlaying.value = controller.isPlaying || shouldStart
        _shuffleEnabled.value = controller.shuffleModeEnabled
        _repeatMode.value = controller.repeatMode
    }

    private fun buildMediaItem(track: AudioTrack): MediaItem {
        val extras = Bundle().apply {
            putString("sample_rate", track.sampleRateLabel)
        }
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setExtras(extras)
        if (track.genre.isNotBlank()) {
            metadataBuilder.setGenre(track.genre)
        }
        track.artworkUriString?.let { artStr ->
            metadataBuilder.setArtworkUri(Uri.parse(artStr))
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uriString))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private fun syncFromController() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) return
        val list = tracks.value
        val activeId = controller.currentMediaItem?.mediaId
        val idx = list.indexOfFirst { it.id == activeId }.takeIf { it >= 0 }
            ?: controller.currentMediaItemIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        _currentTrackIndex.value = idx
        _isPlaying.value = controller.isPlaying
        _shuffleEnabled.value = controller.shuffleModeEnabled
        _repeatMode.value = controller.repeatMode
        _positionMs.value = controller.currentPosition.coerceAtLeast(0L)
        val controllerDur = controller.duration.takeIf { it > 0L }
        _durationMs.value = controllerDur ?: list.getOrNull(idx)?.durationMs ?: 0L
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = viewModelScope.launch {
            while (isActive && _isPlaying.value) {
                val ctrl = mediaController
                if (ctrl != null) {
                    _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                    val d = ctrl.duration
                    if (d > 0L) _durationMs.value = d
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    fun playTrackAt(index: Int) {
        val list = tracks.value
        if (index !in list.indices) return
        val track = list[index]
        val ctrl = mediaController ?: return
        userInteractedWithPlayback = true
        savedPlaybackRestored = true
        if (ctrl.mediaItemCount != list.size) {
            syncPlaylistToController(ctrl, list, autoPlayIfEmpty = false)
        }
        ctrl.seekTo(index, 0L)
        ctrl.prepare()
        ctrl.play()
        _currentTrackIndex.value = index
        _positionMs.value = 0L
        repository.savePlaybackState(track.id, track.uriString, 0L, synchronous = false)
    }


    fun togglePlayPause() {
        val ctrl = mediaController ?: return
        userInteractedWithPlayback = true
        savedPlaybackRestored = true
        if (ctrl.mediaItemCount == 0 && tracks.value.isNotEmpty()) {
            syncPlaylistToController(ctrl, tracks.value, autoPlayIfEmpty = true)
            return
        }
        if (ctrl.isPlaying) {
            ctrl.pause()
            persistCurrentPlaybackState(synchronous = false)
            return
        }
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        when {
            ctrl.playerError != null -> {
                ctrl.setPlaybackParameters(androidx.media3.common.PlaybackParameters.DEFAULT)
                if (effectsState.value.lofiSlow > 0f) {
                    setLofiSlow(0f)
                }
                ctrl.seekTo(pos)
                ctrl.prepare()
                ctrl.play()
            }
            ctrl.playbackState == Player.STATE_ENDED -> {
                ctrl.seekTo(0, 0L)
                ctrl.prepare()
                ctrl.play()
            }
            ctrl.playbackState == Player.STATE_IDLE -> {
                ctrl.prepare()
                ctrl.play()
            }
            ctrl.playWhenReady -> {
                // Recover a wedged audio sink where playWhenReady remained true after a stall
                ctrl.pause()
                ctrl.seekTo(pos)
                ctrl.prepare()
                ctrl.play()
            }
            else -> {
                ctrl.play()
            }
        }
    }

    fun nextTrack() {
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount == 0) return
        userInteractedWithPlayback = true
        savedPlaybackRestored = true
        if (ctrl.hasNextMediaItem()) {
            ctrl.seekToNextMediaItem()
        } else {
            ctrl.seekTo(0, 0L)
        }
        if (!ctrl.isPlaying) ctrl.play()
    }

    fun previousTrack() {
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount == 0) return
        userInteractedWithPlayback = true
        savedPlaybackRestored = true
        if (ctrl.currentPosition > 3500L) {
            ctrl.seekTo(0L)
        } else if (ctrl.hasPreviousMediaItem()) {
            ctrl.seekToPreviousMediaItem()
        } else {
            ctrl.seekTo(ctrl.mediaItemCount - 1, 0L)
        }
        if (!ctrl.isPlaying) ctrl.play()
    }

    fun seekTo(positionMs: Long) {
        val ctrl = mediaController ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        userInteractedWithPlayback = true
        savedPlaybackRestored = true
        ctrl.seekTo(clamped)
        _positionMs.value = clamped
        persistCurrentPlaybackState(synchronous = false)
    }

    fun toggleShuffle() {
        val ctrl = mediaController ?: return
        ctrl.shuffleModeEnabled = !ctrl.shuffleModeEnabled
        _shuffleEnabled.value = ctrl.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val ctrl = mediaController ?: return
        val next = when (ctrl.repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        ctrl.repeatMode = next
        _repeatMode.value = next
    }

    // --- Equalizer, Bass, Treble & Dolby actions ---

    fun toggleEqEnabled() {
        updateEffects { copy(eqEnabled = !eqEnabled) }
    }

    fun applyPreset(preset: EqPreset) {
        updateEffects {
            copy(
                eqEnabled = true,
                autoEqEnabled = false,
                autoEqReason = "",
                activePresetId = preset.id,
                activePresetName = preset.name,
                bandsDb = preset.bandsDb,
                preampDb = preset.preampDb
            )
        }
    }

    fun updateBandDb(bandIndex: Int, gainDb: Float) {
        updateEffects {
            val updated = bandsDb.toMutableList()
            if (bandIndex in updated.indices) {
                updated[bandIndex] = gainDb.coerceIn(-15f, 15f)
            }
            copy(
                eqEnabled = true,
                autoEqEnabled = false,
                autoEqReason = "",
                activePresetId = "custom_unsaved",
                activePresetName = "Custom Tuning",
                bandsDb = updated
            )
        }
    }

    fun setBassDb(db: Float) {
        updateEffects {
            copy(
                autoEqEnabled = false,
                autoEqReason = "",
                bassDb = db.coerceIn(-12f, 12f)
            )
        }
    }

    fun setTrebleDb(db: Float) {
        updateEffects {
            copy(
                autoEqEnabled = false,
                autoEqReason = "",
                trebleDb = db.coerceIn(-12f, 12f)
            )
        }
    }

    fun setPreampDb(db: Float) {
        updateEffects {
            copy(
                autoEqEnabled = false,
                autoEqReason = "",
                preampDb = db.coerceIn(-6f, 6f)
            )
        }
    }

    fun setSpatial4dEnabled(enabled: Boolean) {
        updateEffects {
            copy(spatial4dEnabled = enabled)
        }
    }

    fun setLofiSlow(value: Float) {
        updateEffects {
            copy(lofiSlow = value.coerceIn(0f, 1f))
        }
    }

    fun setLofiReverb(value: Float) {
        updateEffects {
            copy(lofiReverb = value.coerceIn(0f, 1f))
        }
    }

    fun resetLofi() {
        updateEffects {
            copy(lofiSlow = 0f, lofiReverb = 0f)
        }
    }

    fun resetFlatEq() {
        val flat = EqPresetCatalog.allBuiltInPresets.firstOrNull { it.id == "st_flat" }
        if (flat != null) {
            updateEffects {
                copy(
                    autoEqEnabled = false,
                    autoEqReason = "",
                    activePresetId = flat.id,
                    activePresetName = flat.name,
                    bandsDb = flat.bandsDb,
                    bassDb = 0f,
                    trebleDb = 0f,
                    preampDb = 0f
                )
            }
        }
    }

    fun setAutoEqEnabled(enabled: Boolean) {
        if (!enabled) {
            updateEffects { copy(autoEqEnabled = false, autoEqReason = "") }
            return
        }
        evaluateAutoEqForCurrentTrack()
    }

    fun reanalyzeAutoEq() {
        if (!effectsState.value.autoEqEnabled) return
        evaluateAutoEqForCurrentTrack()
    }

    private fun evaluateAutoEqForCurrentTrack() {
        val currentTrack = tracks.value.getOrNull(_currentTrackIndex.value)
        val decision = AutoEqSelector.select(
            AutoEqInput(
                title = currentTrack?.title.orEmpty(),
                artist = currentTrack?.artist.orEmpty(),
                album = currentTrack?.album.orEmpty(),
                genre = currentTrack?.genre.orEmpty(),
                durationMs = currentTrack?.durationMs ?: _durationMs.value,
                outputKind = AutoDolbySelector.detectCurrentOutputKind(appContext),
                hourOfDay = AutoDolbySelector.currentHourOfDay(),
                volumeRatio = AutoDolbySelector.currentMusicVolumeRatio(appContext)
            )
        )
        updateEffects {
            copy(
                eqEnabled = true,
                autoEqEnabled = true,
                autoEqReason = decision.reason,
                activePresetId = decision.presetId,
                activePresetName = decision.presetName,
                bandsDb = decision.bandsDb,
                bassDb = decision.bassDb,
                trebleDb = decision.trebleDb,
                preampDb = decision.preampDb
            )
        }
        GestureEventBus.record("Auto EQ", decision.presetName, decision.outputLabel)
    }

    fun saveCustomPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = effectsState.value
        val preset = EqPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = trimmed,
            subtitle = "User Custom Curve",
            category = PresetCategory.CUSTOM,
            bandsDb = current.bandsDb,
            preampDb = current.preampDb,
            isCustom = true
        )
        viewModelScope.launch {
            repository.saveCustomPreset(preset)
            repository.saveAudioEffectsState(
                current.copy(
                    activePresetId = preset.id,
                    activePresetName = preset.name
                )
            )
        }
    }

    fun deleteCustomPreset(presetId: String) {
        viewModelScope.launch {
            repository.deleteCustomPreset(presetId)
        }
    }

    fun applySharedTune(tune: SharedEqTune, saveAsCustomPreset: Boolean) {
        val current = effectsState.value
        val cleanName = tune.name.trim().ifBlank { "Shared Tune" }
        val normalizedBands = List(10) { idx ->
            tune.bandsDb.getOrElse(idx) { 0f }.coerceIn(-15f, 15f)
        }
        val clampedBass = tune.bassDb.coerceIn(-12f, 12f)
        val clampedTreble = tune.trebleDb.coerceIn(-12f, 12f)
        val clampedPreamp = tune.preampDb.coerceIn(-6f, 6f)

        viewModelScope.launch {
            val presetId = if (saveAsCustomPreset) {
                val id = "custom_${System.currentTimeMillis()}"
                val preset = EqPreset(
                    id = id,
                    name = cleanName,
                    subtitle = "Imported Share Code",
                    category = PresetCategory.CUSTOM,
                    bandsDb = normalizedBands,
                    preampDb = clampedPreamp,
                    isCustom = true
                )
                repository.saveCustomPreset(preset)
                id
            } else {
                "shared_imported"
            }

            repository.saveAudioEffectsState(
                current.copy(
                    eqEnabled = true,
                    autoEqEnabled = false,
                    autoEqReason = "",
                    activePresetId = presetId,
                    activePresetName = cleanName,
                    bandsDb = normalizedBands,
                    bassDb = clampedBass,
                    trebleDb = clampedTreble,
                    preampDb = clampedPreamp
                )
            )
            GestureEventBus.record(
                "EQ Code",
                cleanName,
                if (saveAsCustomPreset) "Applied & Saved" else "Applied"
            )
        }
    }

    fun setDolbyMode(mode: DolbyMode) {
        updateEffects {
            copy(
                dolbyMode = mode,
                autoDolbyEnabled = false,
                autoDolbyReason = ""
            )
        }
        refreshSpatialTelemetry()
    }

    fun setAutoDolbyEnabled(enabled: Boolean) {
        if (!enabled) {
            updateEffects { copy(autoDolbyEnabled = false, autoDolbyReason = "") }
            refreshSpatialTelemetry()
            return
        }
        evaluateAutoDolbyForCurrentTrack(nightEnabled = effectsState.value.autoDolbyNightEnabled)
    }

    fun setAutoDolbyNightEnabled(enabled: Boolean) {
        if (effectsState.value.autoDolbyEnabled) {
            evaluateAutoDolbyForCurrentTrack(nightEnabled = enabled)
        } else {
            updateEffects { copy(autoDolbyNightEnabled = enabled) }
        }
    }

    fun reanalyzeAutoDolby() {
        if (!effectsState.value.autoDolbyEnabled) return
        evaluateAutoDolbyForCurrentTrack(nightEnabled = effectsState.value.autoDolbyNightEnabled)
    }

    private fun evaluateAutoDolbyForCurrentTrack(nightEnabled: Boolean) {
        val currentTrack = tracks.value.getOrNull(_currentTrackIndex.value)
        val decision = AutoDolbySelector.select(
            AutoDolbyInput(
                title = currentTrack?.title.orEmpty(),
                artist = currentTrack?.artist.orEmpty(),
                album = currentTrack?.album.orEmpty(),
                durationMs = currentTrack?.durationMs ?: _durationMs.value,
                outputKind = AutoDolbySelector.detectCurrentOutputKind(appContext),
                hourOfDay = AutoDolbySelector.currentHourOfDay(),
                volumeRatio = AutoDolbySelector.currentMusicVolumeRatio(appContext),
                nightDetectionEnabled = nightEnabled
            )
        )
        updateEffects {
            copy(
                autoDolbyEnabled = true,
                autoDolbyNightEnabled = nightEnabled,
                dolbyMode = decision.mode,
                surroundWidth = decision.surroundWidth,
                dialogueEnhancer = decision.dialogueEnhancer,
                volumeLeveler = decision.volumeLeveler,
                autoDolbyReason = decision.reason
            )
        }
        GestureEventBus.record("Auto Dolby", decision.mode.title, decision.outputLabel)
        refreshSpatialTelemetry()
    }

    fun setSurroundWidth(value: Float) {
        updateEffects { copy(surroundWidth = value.coerceIn(0f, 1f)) }
    }

    fun setDialogueEnhancer(value: Float) {
        updateEffects { copy(dialogueEnhancer = value.coerceIn(0f, 1f)) }
    }

    fun setVolumeLeveler(enabled: Boolean) {
        updateEffects { copy(volumeLeveler = enabled) }
    }

    fun refreshSpatialTelemetry() {
        val base = telemetryChecker.querySpatialTelemetry()
        val fx = effectsState.value
        val modeTag = if (fx.autoDolbyEnabled) "AUTO · ${fx.dolbyMode.badge}" else fx.dolbyMode.badge
        val label = if (_isPlaying.value) {
            "Active DSP · $modeTag"
        } else {
            "Standby (Zero Idle Power)"
        }
        _spatialTelemetry.value = base.copy(activeEngineLabel = label)
    }

    private fun updateEffects(transform: AudioEffectsState.() -> AudioEffectsState) {
        viewModelScope.launch {
            repository.updateAudioEffectsState { current -> current.transform() }
        }
    }

    // --- Gestures ---

    fun setVolumeGestureEnabled(enabled: Boolean) {
        val next = gestureSettings.value.copy(volumeGestureEnabled = enabled)
        viewModelScope.launch { repository.saveGestureSettings(next) }
    }

    fun setVolumeHoldThreshold(ms: Long) {
        val next = gestureSettings.value.copy(volumeHoldThresholdMs = ms.coerceIn(220L, 650L))
        viewModelScope.launch { repository.saveGestureSettings(next) }
    }

    fun setHeadphoneGestureEnabled(enabled: Boolean) {
        val next = gestureSettings.value.copy(headphoneGestureEnabled = enabled)
        viewModelScope.launch { repository.saveGestureSettings(next) }
    }

    fun setHeadphoneClickWindow(ms: Long) {
        val next = gestureSettings.value.copy(headphoneMultiClickWindowMs = ms.coerceIn(250L, 600L))
        viewModelScope.launch { repository.saveGestureSettings(next) }
    }

    // --- Library Import ---

    fun importAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val extracted = withContext(Dispatchers.IO) {
                uris.map { BuiltInLibrary.extractTrackFromUri(appContext, it) }
            }
            repository.addImportedTracks(extracted)
            GestureEventBus.record("Library", "Imported ${extracted.size} Track(s)", "Added to Queue")
        }
    }

    fun removeImportedTrack(trackId: String) {
        viewModelScope.launch {
            repository.removeImportedTrack(trackId)
        }
    }

    fun renameTrack(track: AudioTrack, newTitle: String, newArtist: String) {
        val cleanTitle = newTitle.trim().ifBlank { track.title }
        val cleanArtist = newArtist.trim().ifBlank { track.artist }
        viewModelScope.launch {
            repository.saveTrackRename(track.id, cleanTitle, cleanArtist)
            GestureEventBus.record("Library", "Renamed Song", cleanTitle)
        }
    }

    fun removeTrackFromLibrary(track: AudioTrack) {
        viewModelScope.launch {
            if (!track.isBuiltIn && !track.isAutoImported) {
                repository.removeImportedTrack(track.id)
            } else {
                repository.hideTrack(track.id)
            }
            GestureEventBus.record("Library", "Removed Song", track.title)
        }
    }

    fun onDeviceFileDeleted(track: AudioTrack) {
        viewModelScope.launch {
            repository.removeAutoImportedTrack(track.id)
            repository.removeImportedTrack(track.id)
            GestureEventBus.record("Library", "Deleted File", track.title)
        }
    }

    fun playTrackNext(track: AudioTrack) {
        val currentList = tracks.value
        val curIdx = _currentTrackIndex.value.coerceIn(0, (currentList.size - 1).coerceAtLeast(0))
        val targetTrackIdx = currentList.indexOfFirst { it.id == track.id }
        if (targetTrackIdx < 0 || currentList.size <= 1) return

        val reordered = currentList.map { it.id }.toMutableList()
        if (targetTrackIdx == curIdx) {
            GestureEventBus.record("Queue", "Already Playing", track.title)
            return
        }
        val movedId = reordered.removeAt(targetTrackIdx)
        val insertIdx = if (targetTrackIdx < curIdx) curIdx else (curIdx + 1).coerceAtMost(reordered.size)
        reordered.add(insertIdx, movedId)

        mediaController?.let { ctrl ->
            val ctrlCur = ctrl.currentMediaItemIndex
            var ctrlFrom = -1
            for (i in 0 until ctrl.mediaItemCount) {
                if (ctrl.getMediaItemAt(i).mediaId == track.id) {
                    ctrlFrom = i
                    break
                }
            }
            if (ctrlFrom >= 0 && ctrlCur >= 0 && ctrlFrom != ctrlCur) {
                val ctrlTo = if (ctrlFrom < ctrlCur) ctrlCur else (ctrlCur + 1).coerceAtMost(ctrl.mediaItemCount - 1)
                ctrl.moveMediaItem(ctrlFrom, ctrlTo)
            }
        }
        _sessionOrderOverrides.value = reordered
        syncFromController()
        GestureEventBus.record("Queue", "Play Next", track.title)
    }

    fun applyTrackAsSystemTone(
        track: AudioTrack,
        toneType: SystemToneType,
        onResult: (SetToneResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                TrackActionsHelper.setTrackAsSystemTone(appContext, track, toneType)
            }
            if (result is SetToneResult.Success) {
                GestureEventBus.record("Set As", toneType.label, track.title)
            }
            onResult(result)
        }
    }

    fun refreshAudioPermissionAndAutoImport() {
        val granted = BuiltInLibrary.hasAudioPermission(appContext)
        _hasAudioPermission.value = granted
        if (granted && autoImportEnabled.value) {
            scanAndAutoImportMusic(force = false)
        } else if (!granted) {
            _autoImportStatus.value = "Audio permission needed for auto-import"
        }
    }

    fun setAutoImportEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoImportEnabled(enabled)
            if (enabled) {
                scanAndAutoImportMusic(force = true)
            } else {
                _autoImportStatus.value = "Auto-import paused"
            }
        }
    }

    fun scanAndAutoImportMusic(force: Boolean = true) {
        val granted = BuiltInLibrary.hasAudioPermission(appContext)
        _hasAudioPermission.value = granted
        if (!granted) {
            _autoImportStatus.value = "Audio permission needed for auto-import"
            return
        }
        if (_isScanningLibrary.value) return
        if (!force && !autoImportEnabled.value) return

        viewModelScope.launch {
            _isScanningLibrary.value = true
            _autoImportStatus.value = "Scanning device audio..."
            val scanned = withContext(Dispatchers.IO) {
                BuiltInLibrary.scanDeviceMusic(appContext)
            }
            repository.replaceAutoImportedTracks(scanned)
            _isScanningLibrary.value = false
            _autoImportStatus.value = if (scanned.isEmpty()) {
                "No device music files found"
            } else {
                "Auto-imported ${scanned.size} device song(s)"
            }
            if (scanned.isNotEmpty()) {
                GestureEventBus.record("Auto-Import", "Scanned Device Music", "${scanned.size} Song(s) Synced")
            }
        }
    }

    // --- GitHub Release Update Check (Foreground-only, max once daily auto) ---

    fun setGithubUpdateRepo(rawRepo: String) {
        _updateUiState.value = _updateUiState.value.copy(repoSlug = rawRepo)
        viewModelScope.launch {
            repository.saveGithubUpdateRepo(rawRepo)
        }
    }

    fun maybeRunDailyUpdateCheck() {
        viewModelScope.launch {
            val savedRepo = repository.githubUpdateRepo.first()
            val normalized = GitHubUpdateChecker.normalizeRepoSlug(savedRepo) ?: return@launch
            val lastChecked = repository.lastUpdateCheckMs.first()
            val nowMs = System.currentTimeMillis()
            if (GitHubUpdateChecker.shouldRunDailyCheck(lastChecked, nowMs)) {
                performUpdateCheck(rawRepo = normalized, showUpToDateBanner = false)
            }
        }
    }

    fun checkForUpdatesManually() {
        val currentSlug = _updateUiState.value.repoSlug
        viewModelScope.launch {
            repository.saveGithubUpdateRepo(currentSlug)
            performUpdateCheck(rawRepo = currentSlug, showUpToDateBanner = true)
        }
    }

    fun dismissUpdateDialog() {
        _updateUiState.value = _updateUiState.value.copy(showUpdateDialog = false)
    }

    private suspend fun performUpdateCheck(
        rawRepo: String,
        showUpToDateBanner: Boolean
    ) {
        if (_updateUiState.value.isChecking) return
        _updateUiState.value = _updateUiState.value.copy(
            isChecking = true,
            statusText = "Checking for update..."
        )

        val currentVer = BuildConfig.VERSION_NAME
        val outcome = withContext(Dispatchers.IO) {
            GitHubUpdateChecker.checkLatestRelease(rawRepo, currentVer)
        }

        when (outcome) {
            is UpdateCheckOutcome.MissingRepoConfig -> {
                _updateUiState.value = _updateUiState.value.copy(
                    isChecking = false,
                    availableRelease = null,
                    statusText = outcome.message
                )
            }

            is UpdateCheckOutcome.UpdateAvailable -> {
                val now = System.currentTimeMillis()
                repository.saveLastUpdateCheckMs(now)
                _updateUiState.value = _updateUiState.value.copy(
                    isChecking = false,
                    lastCheckedMs = now,
                    availableRelease = outcome.release,
                    showUpdateDialog = true,
                    statusText = "Update available: ${outcome.release.tagName} (installed v$currentVer)"
                )
            }

            is UpdateCheckOutcome.UpToDate -> {
                val now = System.currentTimeMillis()
                repository.saveLastUpdateCheckMs(now)
                val latestSuffix = outcome.latestTag?.let { " · latest $it" }.orEmpty()
                _updateUiState.value = _updateUiState.value.copy(
                    isChecking = false,
                    lastCheckedMs = now,
                    availableRelease = null,
                    showUpdateDialog = false,
                    statusText = "Up to date (v$currentVer$latestSuffix)"
                )
                if (showUpToDateBanner) {
                    GestureEventBus.record("Updates", "Up to Date", "Harmonic v$currentVer")
                }
            }

            is UpdateCheckOutcome.Error -> {
                val now = System.currentTimeMillis()
                if (outcome.recordCheckTimestamp) {
                    repository.saveLastUpdateCheckMs(now)
                }
                _updateUiState.value = _updateUiState.value.copy(
                    isChecking = false,
                    lastCheckedMs = if (outcome.recordCheckTimestamp) now else _updateUiState.value.lastCheckedMs,
                    statusText = outcome.message
                )
                if (showUpToDateBanner) {
                    GestureEventBus.record("Updates", "Check Failed", outcome.message)
                }
            }
        }
    }

    override fun onCleared() {
        disconnectController()
        super.onCleared()
    }
}
