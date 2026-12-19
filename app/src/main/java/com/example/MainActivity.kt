package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SurroundSound
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.audio.SetToneResult
import com.example.audio.SystemToneType
import com.example.audio.TrackActionsHelper
import com.example.data.BuiltInLibrary
import com.example.model.AudioTrack
import com.example.playback.GestureEventBus
import com.example.playback.HeadphoneButtonDetector
import com.example.playback.PlaybackGestureBridge
import com.example.playback.VolumeGestureDetector
import com.example.ui.HarmonicViewModel
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.SongHoldPopupHost
import com.example.ui.screens.DolbyScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.GesturesScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleElevated
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.DolbyCyan
import com.example.ui.theme.HarmonicTheme
import com.example.ui.theme.IvoryText
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberDim
import com.example.ui.theme.WarmAmberSoft
import kotlinx.coroutines.delay

enum class HarmonicTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    PLAYER("Player", Icons.Filled.PlayCircle, Icons.Outlined.PlayCircle),
    LIBRARY("Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    EQUALIZER("Equalizer", Icons.Filled.Equalizer, Icons.Outlined.Equalizer),
    DOLBY("Dolby", Icons.Filled.SurroundSound, Icons.Outlined.SurroundSound),
    GESTURES("Gestures", Icons.Filled.TouchApp, Icons.Outlined.TouchApp)
}

class MainActivity : ComponentActivity() {

    private val viewModel: HarmonicViewModel by viewModels()
    private lateinit var foregroundVolumeDetector: VolumeGestureDetector
    private lateinit var foregroundHeadphoneDetector: HeadphoneButtonDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        foregroundVolumeDetector = VolumeGestureDetector(
            context = this,
            scope = lifecycleScope,
            onNextTrack = { viewModel.nextTrack() },
            onPreviousTrack = { viewModel.previousTrack() }
        )

        foregroundHeadphoneDetector = HeadphoneButtonDetector(
            scope = lifecycleScope,
            onPlayPause = { viewModel.togglePlayPause() },
            onNext = { viewModel.nextTrack() },
            onPrevious = { viewModel.previousTrack() }
        )

        setContent {
            HarmonicTheme {
                HarmonicApp(
                    viewModel = viewModel,
                    onSimulateVolumeKeyDown = { code ->
                        foregroundVolumeDetector.holdThresholdMs = viewModel.gestureSettings.value.volumeHoldThresholdMs
                        foregroundVolumeDetector.onForegroundKeyDown(code, 0)
                    },
                    onSimulateVolumeKeyUp = { code ->
                        foregroundVolumeDetector.onForegroundKeyUp(code)
                    },
                    onSimulateHeadphoneTap = {
                        foregroundHeadphoneDetector.windowMs = viewModel.gestureSettings.value.headphoneMultiClickWindowMs
                        foregroundHeadphoneDetector.registerClick("Test Pad")
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.connectController()
        viewModel.refreshAudioPermissionAndAutoImport()
        viewModel.maybeRunDailyUpdateCheck()
    }

    override fun onResume() {
        super.onResume()
        PlaybackGestureBridge.isForegroundActivityActive = true
    }

    override fun onPause() {
        PlaybackGestureBridge.isForegroundActivityActive = false
        super.onPause()
    }

    override fun onStop() {
        PlaybackGestureBridge.isForegroundActivityActive = false
        foregroundVolumeDetector.cancel()
        foregroundHeadphoneDetector.cancel()
        viewModel.persistCurrentPlaybackState(synchronous = true)
        viewModel.disconnectController()
        super.onStop()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val gestureCfg = viewModel.gestureSettings.value
        val isPlaying = viewModel.isPlaying.value

        if (gestureCfg.volumeGestureEnabled && isPlaying &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (!PlaybackGestureBridge.claimKeyEvent(event.eventTime, event.action, event.keyCode)) {
                return true
            }
            foregroundVolumeDetector.holdThresholdMs = gestureCfg.volumeHoldThresholdMs
            return when (event.action) {
                KeyEvent.ACTION_DOWN -> foregroundVolumeDetector.onForegroundKeyDown(event.keyCode, event.repeatCount)
                KeyEvent.ACTION_UP -> foregroundVolumeDetector.onForegroundKeyUp(event.keyCode, isCanceled = event.isCanceled)
                else -> true
            }
        }

        if (gestureCfg.headphoneGestureEnabled &&
            PlaybackGestureBridge.isSupportedHeadsetKey(event.keyCode)
        ) {
            if (PlaybackGestureBridge.dispatchHeadsetKeyToActiveService(event, "Foreground Headset Key")) {
                return true
            }
            if (!PlaybackGestureBridge.claimKeyEvent(event.eventTime, event.action, event.keyCode)) {
                return true
            }
            foregroundHeadphoneDetector.windowMs = gestureCfg.headphoneMultiClickWindowMs
            val handled = foregroundHeadphoneDetector.handleKeyEvent(
                keyCode = event.keyCode,
                action = event.action,
                repeatCount = event.repeatCount,
                downTime = event.downTime,
                eventTime = event.eventTime,
                sourceLabel = "Foreground Headset Key"
            )
            if (handled) return true
        }

        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun HarmonicApp(
    viewModel: HarmonicViewModel,
    onSimulateVolumeKeyDown: (Int) -> Unit,
    onSimulateVolumeKeyUp: (Int) -> Unit,
    onSimulateHeadphoneTap: () -> Unit
) {
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val currentIndex by viewModel.currentTrackIndex.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val shuffleEnabled by viewModel.shuffleEnabled.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val effectsState by viewModel.effectsState.collectAsStateWithLifecycle()
    val allPresets by viewModel.allPresets.collectAsStateWithLifecycle()
    val spatialTelemetry by viewModel.spatialTelemetry.collectAsStateWithLifecycle()
    val gestureSettings by viewModel.gestureSettings.collectAsStateWithLifecycle()

    val autoImportEnabled by viewModel.autoImportEnabled.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val isScanningLibrary by viewModel.isScanningLibrary.collectAsStateWithLifecycle()
    val autoImportStatus by viewModel.autoImportStatus.collectAsStateWithLifecycle()
    val updateUiState = viewModel.updateUiState.collectAsStateWithLifecycle().value

    var currentTab by rememberSaveable { mutableStateOf(HarmonicTab.PLAYER) }
    var previousNonPlayerTab by rememberSaveable { mutableStateOf(HarmonicTab.LIBRARY) }
    var gestureBannerText by remember { mutableStateOf<String?>(null) }
    var heldSongForPopup by remember { mutableStateOf<AudioTrack?>(null) }
    var pendingDeleteTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var pendingToneAfterSettings by remember { mutableStateOf<Pair<AudioTrack, SystemToneType>?>(null) }
    var showWriteSettingsPrompt by remember { mutableStateOf<Pair<AudioTrack, SystemToneType>?>(null) }


    fun navigateToTab(target: HarmonicTab) {
        if (target == HarmonicTab.PLAYER) {
            if (currentTab != HarmonicTab.PLAYER) {
                previousNonPlayerTab = currentTab
            }
        } else {
            previousNonPlayerTab = target
        }
        currentTab = target
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAccessibilityEnabled by remember {
        mutableStateOf(PlaybackGestureBridge.isAccessibilityServiceEnabled(context))
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            GestureEventBus.record("Updates", "Browser Needed", "Cannot open link")
        }
    }

    fun executeSetAsTone(track: AudioTrack, toneType: SystemToneType) {
        viewModel.applyTrackAsSystemTone(track, toneType) { result ->
            when (result) {
                is SetToneResult.Success -> { /* banner emitted by ViewModel */ }
                SetToneResult.NeedsWriteSettingsPermission -> {
                    showWriteSettingsPrompt = track to toneType
                }
                is SetToneResult.Error -> {
                    GestureEventBus.record("Set As", "Failed", result.message)
                }
            }
        }
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = pendingDeleteTrack
        pendingDeleteTrack = null
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            viewModel.onDeviceFileDeleted(target)
        }
    }

    fun requestDeviceDelete(track: AudioTrack) {
        val uri = Uri.parse(track.uriString)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                pendingDeleteTrack = track
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }.onFailure {
                viewModel.removeTrackFromLibrary(track)
            }
        } else {
            val deleted = runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
            if (deleted) {
                viewModel.onDeviceFileDeleted(track)
            } else {
                viewModel.removeTrackFromLibrary(track)
            }
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAccessibilityEnabled = PlaybackGestureBridge.isAccessibilityServiceEnabled(context)
                val pending = pendingToneAfterSettings
                if (pending != null && TrackActionsHelper.canWriteSystemSettings(context)) {
                    pendingToneAfterSettings = null
                    executeSetAsTone(pending.first, pending.second)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var askedNotificationOnce by rememberSaveable { mutableStateOf(false) }
    var askedAudioPermissionOnce by rememberSaveable { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* playback continues cleanly regardless */ }
    )

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.scanAndAutoImportMusic(force = true)
            } else {
                viewModel.refreshAudioPermissionAndAutoImport()
            }
        }
    )

    LaunchedEffect(autoImportEnabled, hasAudioPermission) {
        if (autoImportEnabled && !hasAudioPermission && !askedAudioPermissionOnce) {
            askedAudioPermissionOnce = true
            audioPermissionLauncher.launch(BuiltInLibrary.requiredAudioPermission())
        }
    }

    fun maybeAskNotificationPermission() {
        if (!askedNotificationOnce && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotificationOnce = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        viewModel.importAudioUris(uris)
    }

    LaunchedEffect(Unit) {
        viewModel.gestureBannerEvents.collect { msg ->
            gestureBannerText = msg
        }
    }

    LaunchedEffect(gestureBannerText) {
        if (gestureBannerText != null) {
            delay(1800L)
            gestureBannerText = null
        }
    }

    if (currentTab != HarmonicTab.PLAYER) {
        BackHandler {
            navigateToTab(HarmonicTab.PLAYER)
        }
    }

    val currentTrack = tracks.getOrNull(currentIndex)
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!isWideScreen) {
                    Column(
                        modifier = Modifier
                            .background(ConsoleSurface)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                                )
                            )
                    ) {
                        if (currentTab != HarmonicTab.PLAYER && currentTrack != null) {
                            MiniPlayerBar(
                                track = currentTrack,
                                isPlaying = isPlaying,
                                progress = progress,
                                effectsState = effectsState,
                                onOpenPlayer = { navigateToTab(HarmonicTab.PLAYER) },
                                onTogglePlayPause = {
                                    maybeAskNotificationPermission()
                                    viewModel.togglePlayPause()
                                },
                                onNext = { viewModel.nextTrack() }
                            )
                        }
                        NavigationBar(
                            containerColor = ConsoleSurface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0)
                        ) {
                            HarmonicTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = WarmAmberSoft,
                                        selectedTextColor = WarmAmberSoft,
                                        indicatorColor = WarmAmberDim,
                                        unselectedIconColor = SlateMuted,
                                        unselectedTextColor = SlateMuted
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                        HarmonicFooter()
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (isWideScreen) {
                        NavigationRail(
                            containerColor = ConsoleSurface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            HarmonicTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = WarmAmberSoft,
                                        selectedTextColor = WarmAmberSoft,
                                        indicatorColor = WarmAmberDim,
                                        unselectedIconColor = SlateMuted,
                                        unselectedTextColor = SlateMuted
                                    ),
                                    modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = {
                                    val slideSpring = spring<IntOffset>(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                    val fadeSpec = tween<Float>(durationMillis = 190)
                                    when {
                                        initialState == HarmonicTab.PLAYER && targetState != HarmonicTab.PLAYER -> {
                                            (fadeIn(fadeSpec) + scaleIn(initialScale = 0.96f, animationSpec = tween(210)))
                                                .togetherWith(slideOutVertically(slideSpring) { it / 3 } + fadeOut(tween(170)))
                                        }

                                        initialState != HarmonicTab.PLAYER && targetState == HarmonicTab.PLAYER -> {
                                            (slideInVertically(slideSpring) { it / 3 } + fadeIn(fadeSpec))
                                                .togetherWith(fadeOut(tween(170)))
                                        }

                                        else -> {
                                            fadeIn(tween(150)).togetherWith(fadeOut(tween(120)))
                                        }
                                    }
                                },
                                label = "harmonic_tab_transition"
                            ) { activeTab ->
                                when (activeTab) {
                                    HarmonicTab.PLAYER -> NowPlayingScreen(
                                    tracks = tracks,
                                    currentIndex = currentIndex,
                                    isPlaying = isPlaying,
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    shuffleEnabled = shuffleEnabled,
                                    repeatMode = repeatMode,
                                    effectsState = effectsState,
                                    gestureSettings = gestureSettings,
                                    onTogglePlayPause = {
                                        maybeAskNotificationPermission()
                                        viewModel.togglePlayPause()
                                    },
                                    onNext = { viewModel.nextTrack() },
                                    onPrevious = { viewModel.previousTrack() },
                                    onSeekTo = { viewModel.seekTo(it) },
                                    onToggleShuffle = { viewModel.toggleShuffle() },
                                    onCycleRepeat = { viewModel.cycleRepeatMode() },
                                    onPlayTrackAt = { idx ->
                                        maybeAskNotificationPermission()
                                        viewModel.playTrackAt(idx)
                                    },
                                    onLongPressTrack = { track -> heldSongForPopup = track },
                                    onOpenEqualizer = { navigateToTab(HarmonicTab.EQUALIZER) },
                                    onOpenDolby = { navigateToTab(HarmonicTab.DOLBY) },
                                    onOpenGestures = { navigateToTab(HarmonicTab.GESTURES) },
                                    previousScreenLabel = previousNonPlayerTab.label,
                                    previousScreenIcon = previousNonPlayerTab.selectedIcon,
                                    onDismissPlayer = { navigateToTab(previousNonPlayerTab) },
                                    onPickAudioFiles = { audioPickerLauncher.launch(arrayOf("audio/*")) }
                                )

                                HarmonicTab.LIBRARY -> LibraryScreen(
                                    tracks = tracks,
                                    currentIndex = currentIndex,
                                    isPlaying = isPlaying,
                                    autoImportEnabled = autoImportEnabled,
                                    hasAudioPermission = hasAudioPermission,
                                    isScanningLibrary = isScanningLibrary,
                                    autoImportStatus = autoImportStatus,
                                    onToggleAutoImport = { enabled ->
                                        viewModel.setAutoImportEnabled(enabled)
                                        if (enabled && !hasAudioPermission) {
                                            audioPermissionLauncher.launch(BuiltInLibrary.requiredAudioPermission())
                                        }
                                    },
                                    onRequestAudioPermission = {
                                        audioPermissionLauncher.launch(BuiltInLibrary.requiredAudioPermission())
                                    },
                                    onRescanDeviceMusic = {
                                        viewModel.scanAndAutoImportMusic(force = true)
                                    },
                                    onPlayTrackAt = { idx ->
                                        maybeAskNotificationPermission()
                                        viewModel.playTrackAt(idx)
                                    },
                                    onLongPressTrack = { track -> heldSongForPopup = track },
                                    onPickAudioFiles = { audioPickerLauncher.launch(arrayOf("audio/*")) }
                                )

                                HarmonicTab.EQUALIZER -> EqualizerScreen(
                                    effectsState = effectsState,
                                    allPresets = allPresets,
                                    onToggleEq = { viewModel.toggleEqEnabled() },
                                    onToggleAutoEq = { viewModel.setAutoEqEnabled(it) },
                                    onReanalyzeAutoEq = { viewModel.reanalyzeAutoEq() },
                                    onApplyPreset = { viewModel.applyPreset(it) },
                                    onUpdateBand = { idx, db -> viewModel.updateBandDb(idx, db) },
                                    onBassChange = { viewModel.setBassDb(it) },
                                    onTrebleChange = { viewModel.setTrebleDb(it) },
                                    onPreampChange = { viewModel.setPreampDb(it) },
                                    onResetFlat = { viewModel.resetFlatEq() },
                                    onSaveCustomPreset = { viewModel.saveCustomPreset(it) },
                                    onDeleteCustomPreset = { viewModel.deleteCustomPreset(it) },
                                    onImportSharedTune = { tune, save -> viewModel.applySharedTune(tune, save) },
                                    onLofiSlowChange = { viewModel.setLofiSlow(it) },
                                    onLofiReverbChange = { viewModel.setLofiReverb(it) },
                                    onResetLofi = { viewModel.resetLofi() },
                                    onToggleSpatial4d = { viewModel.setSpatial4dEnabled(it) }
                                )

                                HarmonicTab.DOLBY -> DolbyScreen(
                                    effectsState = effectsState,
                                    spatialTelemetry = spatialTelemetry,
                                    isPlaying = isPlaying,
                                    onSelectDolbyMode = { viewModel.setDolbyMode(it) },
                                    onToggleAutoDolby = { viewModel.setAutoDolbyEnabled(it) },
                                    onToggleAutoDolbyNight = { viewModel.setAutoDolbyNightEnabled(it) },
                                    onReanalyzeAutoDolby = { viewModel.reanalyzeAutoDolby() },
                                    onSurroundWidthChange = { viewModel.setSurroundWidth(it) },
                                    onDialogueEnhancerChange = { viewModel.setDialogueEnhancer(it) },
                                    onVolumeLevelerChange = { viewModel.setVolumeLeveler(it) }
                                )

                                HarmonicTab.GESTURES -> GesturesScreen(
                                    settings = gestureSettings,
                                    isPlaying = isPlaying,
                                    isAccessibilityEnabled = isAccessibilityEnabled,
                                    updateUiState = updateUiState,
                                    onOpenAccessibilitySettings = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    },
                                    onVolumeGestureToggle = { viewModel.setVolumeGestureEnabled(it) },
                                    onVolumeHoldThresholdChange = { viewModel.setVolumeHoldThreshold(it) },
                                    onHeadphoneGestureToggle = { viewModel.setHeadphoneGestureEnabled(it) },
                                    onHeadphoneWindowChange = { viewModel.setHeadphoneClickWindow(it) },
                                    onSimulateVolumeKeyDown = onSimulateVolumeKeyDown,
                                    onSimulateVolumeKeyUp = onSimulateVolumeKeyUp,
                                    onSimulateHeadphoneTap = onSimulateHeadphoneTap,
                                    onCheckForUpdates = { viewModel.checkForUpdatesManually() },
                                    onOpenUpdateUrl = { url -> openExternalUrl(url) }
                                )
                                }
                            }
                        }

                        if (isWideScreen && currentTab != HarmonicTab.PLAYER && currentTrack != null) {
                            MiniPlayerBar(
                                track = currentTrack,
                                isPlaying = isPlaying,
                                progress = progress,
                                effectsState = effectsState,
                                onOpenPlayer = { navigateToTab(HarmonicTab.PLAYER) },
                                onTogglePlayPause = {
                                    maybeAskNotificationPermission()
                                    viewModel.togglePlayPause()
                                },
                                onNext = { viewModel.nextTrack() }
                            )
                        }
                        if (isWideScreen) {
                            HarmonicFooter()
                        }
                    }
                }

                // Floating live gesture confirmation pill
                AnimatedVisibility(
                    visible = gestureBannerText != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ConsoleElevated)
                            .border(1.dp, WarmAmber, RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = WarmAmberSoft
                        )
                        Text(
                            text = "  ${gestureBannerText ?: ""}",
                            style = MaterialTheme.typography.labelLarge,
                            color = IvoryText
                        )
                    }
                }
            }
        }
    }

    SongHoldPopupHost(
        track = heldSongForPopup,
        onDismiss = { heldSongForPopup = null },
        onPlayNow = { target ->
            val idx = tracks.indexOfFirst { it.id == target.id }
            if (idx >= 0) {
                maybeAskNotificationPermission()
                viewModel.playTrackAt(idx)
            }
        },
        onPlayNext = { target -> viewModel.playTrackNext(target) },
        onRenameTrack = { target, newTitle, newArtist ->
            viewModel.renameTrack(target, newTitle, newArtist)
        },
        onSetAsTone = { target, toneType ->
            executeSetAsTone(target, toneType)
        },
        onShareTrack = { target ->
            TrackActionsHelper.shareTrack(context, target)
        },
        onRemoveFromLibrary = { target ->
            viewModel.removeTrackFromLibrary(target)
        },
        onDeleteFromDevice = { target ->
            requestDeviceDelete(target)
        }
    )

    showWriteSettingsPrompt?.let { (targetTrack, toneType) ->
        AlertDialog(
            onDismissRequest = { showWriteSettingsPrompt = null },
            containerColor = ConsoleElevated,
            title = { Text("Allow Modify System Settings", color = IvoryText) },
            text = {
                Text(
                    text = "To set \"${targetTrack.title}\" as your ${toneType.label.lowercase()}, enable \"Allow modify system settings\" for Harmonic on the next screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingToneAfterSettings = targetTrack to toneType
                        showWriteSettingsPrompt = null
                        TrackActionsHelper.openWriteSettingsScreen(context)
                    }
                ) {
                    Text("Open Settings", color = DolbyCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWriteSettingsPrompt = null }) {
                    Text("Cancel", color = SlateSecondary)
                }
            }
        )
    }

    val pendingRelease = updateUiState.availableRelease
    if (updateUiState.showUpdateDialog && pendingRelease != null) {
        val notesExcerpt = pendingRelease.releaseNotes
            .lineSequence()
            .filter { it.isNotBlank() }
            .take(4)
            .joinToString("\n")
            .take(260)
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            containerColor = ConsoleElevated,
            title = {
                Text(
                    text = "Update Available · ${pendingRelease.tagName}",
                    color = IvoryText
                )
            },
            text = {
                Text(
                    text = buildString {
                        append("Harmonic ${pendingRelease.tagName} is available on GitHub (installed v${updateUiState.currentVersion}).")
                        if (notesExcerpt.isNotBlank()) {
                            append("\n\n")
                            append(notesExcerpt)
                        }
                        append("\n\nPress Update Now to open the release download in your browser.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissUpdateDialog()
                        openExternalUrl(pendingRelease.bestOpenUrl)
                    },
                    modifier = Modifier.testTag("dialog_update_now_button")
                ) {
                    Text("Update Now", color = WarmAmber)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissUpdateDialog() },
                    modifier = Modifier.testTag("dialog_update_later_button")
                ) {
                    Text("Later", color = SlateSecondary)
                }
            }
        )
    }
}

@Composable
private fun HarmonicFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ConsoleSurface)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("app_footer"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.footer_copyright),
            style = MaterialTheme.typography.labelSmall,
            color = SlateSecondary.copy(alpha = 0.78f),
            textAlign = TextAlign.Center
        )
    }
}
