package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.exp
import com.example.R
import com.example.model.AudioEffectsState
import com.example.model.AudioTrack
import com.example.model.DolbyMode
import com.example.model.GestureSettings
import com.example.ui.components.TrackArtwork
import com.example.ui.components.VelocityTiltSlider
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleElevated
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.DolbyCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MonoReadoutStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberSoft

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    tracks: List<AudioTrack>,
    currentIndex: Int,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    effectsState: AudioEffectsState,
    gestureSettings: GestureSettings,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPlayTrackAt: (Int) -> Unit,
    onLongPressTrack: (AudioTrack) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDolby: () -> Unit,
    onOpenGestures: () -> Unit,
    previousScreenLabel: String,
    previousScreenIcon: ImageVector,
    onDismissPlayer: () -> Unit,
    onPickAudioFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentTrack = tracks.getOrNull(currentIndex) ?: tracks.firstOrNull()
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progressFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    var scrubFractionPreview by remember(currentTrack?.id) { mutableStateOf<Float?>(null) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val latestOnDismissPlayer by rememberUpdatedState(onDismissPlayer)
    val density = LocalDensity.current
    val triggerThresholdPx = with(density) { 76.dp.toPx() }
    val maxVisualPullPx = with(density) { 180.dp.toPx() }
    val exitGlidePx = with(density) { 260.dp.toPx() }

    // VSYNC-locked Animatable updated exclusively in render layer (graphicsLayer) for 90Hz/120Hz fluidity
    val pullVisualY = remember { Animatable(0f) }
    val rawDragAccumulator = remember { floatArrayOf(0f) }
    val isExitingToLibrary = remember { booleanArrayOf(false) }

    val isPullReady by remember(triggerThresholdPx) {
        derivedStateOf { pullVisualY.value >= triggerThresholdPx }
    }

    val libraryPullConnection = remember(triggerThresholdPx, maxVisualPullPx, exitGlidePx) {
        object : NestedScrollConnection {
            private fun dampedVisual(raw: Float): Float {
                if (raw <= 0f) return 0f
                return maxVisualPullPx * (1f - exp((-raw / maxVisualPullPx).toDouble()).toFloat())
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isExitingToLibrary[0]) return Offset.Zero
                if (rawDragAccumulator[0] > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                    val consumedY = available.y.coerceAtLeast(-rawDragAccumulator[0])
                    rawDragAccumulator[0] = (rawDragAccumulator[0] + consumedY).coerceAtLeast(0f)
                    val visual = dampedVisual(rawDragAccumulator[0])
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        pullVisualY.snapTo(visual)
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (isExitingToLibrary[0]) return Offset.Zero
                val atTop = listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
                if (atTop && available.y > 0f && source == NestedScrollSource.UserInput) {
                    rawDragAccumulator[0] = (rawDragAccumulator[0] + available.y).coerceAtMost(maxVisualPullPx * 2.4f)
                    val visual = dampedVisual(rawDragAccumulator[0])
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        pullVisualY.snapTo(visual)
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isExitingToLibrary[0]) return Velocity.Zero
                val currentPull = pullVisualY.value
                rawDragAccumulator[0] = 0f
                val shouldOpen = currentPull >= triggerThresholdPx ||
                    (currentPull >= triggerThresholdPx * 0.35f && available.y > 850f)

                if (shouldOpen) {
                    isExitingToLibrary[0] = true
                    val launchVelocity = available.y.coerceIn(900f, 3800f)
                    coroutineScope.launch {
                        pullVisualY.animateTo(
                            targetValue = exitGlidePx,
                            initialVelocity = launchVelocity,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                    latestOnDismissPlayer()
                    return available
                } else if (currentPull > 0f) {
                    coroutineScope.launch {
                        pullVisualY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!isExitingToLibrary[0] && pullVisualY.value > 0f) {
                    rawDragAccumulator[0] = 0f
                    coroutineScope.launch {
                        pullVisualY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        if (effectsState.dolbyMode != DolbyMode.OFF) DolbyCyan.copy(alpha = 0.08f) else WarmAmber.copy(alpha = 0.07f),
                        ObsidianBg,
                        ObsidianBg
                    )
                )
            )
            .nestedScroll(libraryPullConnection),
        contentAlignment = Alignment.TopCenter
    ) {
        // Always-composed indicator pill driven purely in graphicsLayer for zero frame drops
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .graphicsLayer {
                    val pull = pullVisualY.value
                    val progress = (pull / triggerThresholdPx).coerceIn(0f, 1f)
                    alpha = if (pull <= 1f) 0f else progress
                    translationY = (progress - 1f) * 18f
                    val scale = 0.90f + 0.10f * progress
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(50))
                .background(if (isPullReady) WarmAmber else ConsoleElevated)
                .border(
                    1.dp,
                    if (isPullReady) WarmAmber else ConsoleBorder,
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = previousScreenIcon,
                contentDescription = null,
                tint = if (isPullReady) ObsidianBg else WarmAmber,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (isPullReady) "Release to Open $previousScreenLabel" else "Pull down for $previousScreenLabel",
                style = MaterialTheme.typography.labelMedium,
                color = if (isPullReady) ObsidianBg else IvoryText
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .graphicsLayer {
                    val pull = pullVisualY.value
                    val progress = (pull / exitGlidePx).coerceIn(0f, 1f)
                    translationY = pull
                    val scale = 1f - (progress * 0.045f)
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0.15f)
                    alpha = (1f - progress * 0.35f).coerceIn(0.65f, 1f)
                },
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                // Subtle pull-down indicator handle (also tappable)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onDismissPlayer)
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .testTag("swipe_library_handle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Slide down for $previousScreenLabel",
                            tint = SlateMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Slide down for $previousScreenLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted
                        )
                    }
                }
            }

            item {
                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HARMONIC STUDIO",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmAmber
                        )
                        Text(
                            text = currentTrack?.sampleRateLabel ?: "Ready",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                    }
                    Surface(
                        color = ConsoleElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onPickAudioFiles)
                            .testTag("add_audio_files_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add local audio files",
                                tint = WarmAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Add Audio",
                                style = MaterialTheme.typography.labelLarge,
                                color = IvoryText
                            )
                        }
                    }
                }
            }

            item {
                // Album artwork with animated studio ring when playing
                ArtworkStage(
                    track = currentTrack,
                    isPlaying = isPlaying,
                    dolbyActive = effectsState.dolbyMode != DolbyMode.OFF
                )
            }

            item {
                // Title & artist + telemetry pills
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = currentTrack?.title ?: "No Track Selected",
                            style = MaterialTheme.typography.headlineMedium,
                            color = IvoryText,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 1600,
                                initialDelayMillis = 1000,
                                velocity = 34.dp
                            )
                        )
                        Text(
                            text = currentTrack?.let { "${it.artist} · ${it.album}" } ?: "",
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateSecondary,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 1600,
                                initialDelayMillis = 1000,
                                velocity = 34.dp
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusChip(
                            icon = Icons.Default.Equalizer,
                            label = when {
                                !effectsState.eqEnabled -> "EQ Bypassed"
                                effectsState.autoEqEnabled -> "AUTO · ${effectsState.activePresetName}"
                                else -> effectsState.activePresetName
                            },
                            accent = when {
                                !effectsState.eqEnabled -> SlateMuted
                                effectsState.autoEqEnabled -> DolbyCyan
                                else -> WarmAmber
                            },
                            onClick = onOpenEqualizer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_eq_chip")
                        )
                        StatusChip(
                            icon = Icons.Default.SurroundSound,
                            label = if (effectsState.autoDolbyEnabled) "AUTO · ${effectsState.dolbyMode.badge}" else effectsState.dolbyMode.badge,
                            accent = if (effectsState.dolbyMode != DolbyMode.OFF) DolbyCyan else SlateMuted,
                            onClick = onOpenDolby,
                            modifier = Modifier.testTag("player_dolby_chip")
                        )
                        StatusChip(
                            icon = Icons.Default.Headphones,
                            label = if (gestureSettings.volumeGestureEnabled || gestureSettings.headphoneGestureEnabled) "Gestures" else "Keys Off",
                            accent = if (gestureSettings.volumeGestureEnabled || gestureSettings.headphoneGestureEnabled) EmeraldActive else SlateMuted,
                            onClick = onOpenGestures,
                            modifier = Modifier.testTag("player_gestures_chip")
                        )
                    }
                }
            }

            item {
                // Seekbar & timestamps with velocity tilt physics
                val displayedPositionMs = scrubFractionPreview?.let { frac ->
                    (frac * safeDuration).toLong()
                } ?: positionMs

                Column(modifier = Modifier.fillMaxWidth()) {
                    VelocityTiltSlider(
                        value = progressFraction,
                        valueRange = 0f..1f,
                        allowTapSeek = true,
                        throttleCommitMs = 65L,
                        accent = WarmAmber,
                        trackColor = ConsoleBorder,
                        popupLabelProvider = { fraction ->
                            formatDuration((fraction.coerceIn(0f, 1f) * safeDuration).toLong())
                        },
                        onDragFractionPreview = { previewFrac ->
                            scrubFractionPreview = previewFrac
                        },
                        onValueChange = { fraction ->
                            onSeekTo((fraction * safeDuration).toLong())
                        },
                        contentDescription = "Music playback timestamp slider",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_seek_slider")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(displayedPositionMs),
                            style = MonoReadoutStyle,
                            color = if (scrubFractionPreview != null) WarmAmberSoft else SlateSecondary
                        )
                        Text(
                            text = formatDuration(durationMs),
                            style = MonoReadoutStyle,
                            color = SlateSecondary
                        )
                    }
                }
            }

            item {
                // Transport Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("shuffle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Toggle shuffle",
                            tint = if (shuffleEnabled) WarmAmber else SlateMuted
                        )
                    }

                    IconButton(
                        onClick = onPrevious,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(ConsoleElevated)
                            .border(1.dp, ConsoleBorder, CircleShape)
                            .testTag("previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous track",
                            tint = IvoryText,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .shadow(16.dp, CircleShape, ambientColor = WarmAmber, spotColor = WarmAmber)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(WarmAmberSoft, WarmAmber)
                                )
                            )
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = ObsidianBg,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(ConsoleElevated)
                            .border(1.dp, ConsoleBorder, CircleShape)
                            .testTag("next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next track",
                            tint = IvoryText,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("repeat_button")
                    ) {
                        Icon(
                            imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = "Cycle repeat mode",
                            tint = if (repeatMode == Player.REPEAT_MODE_OFF) SlateMuted else WarmAmber
                        )
                    }
                }
            }

            item {
                // Bass & Treble quick console strip right on Player
                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("TONE CONSOLE", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                            Text(
                                text = "Bass ${formatDb(effectsState.bassDb)} · Treble ${formatDb(effectsState.trebleDb)}",
                                style = MonoReadoutStyle,
                                color = IvoryText
                            )
                        }
                        TextButton(
                            onClick = onOpenEqualizer,
                            modifier = Modifier.testTag("tune_eq_shortcut_button")
                        ) {
                            Text("Tune EQ", color = WarmAmber)
                        }
                    }
                }
            }

            item {
                Text(
                    text = "UP NEXT IN QUEUE",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            itemsIndexed(tracks, key = { _, item -> item.id }) { idx, item ->
                val isCurrent = idx == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isCurrent) ConsoleElevated else ConsoleSurface.copy(alpha = 0.7f))
                        .border(
                            1.dp,
                            if (isCurrent) WarmAmber.copy(alpha = 0.6f) else ConsoleBorder.copy(alpha = 0.6f),
                            RoundedCornerShape(14.dp)
                        )
                        .combinedClickable(
                            onClick = { onPlayTrackAt(idx) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressTrack(item)
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("queue_track_${idx}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtwork(
                        track = item,
                        contentDescription = null,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) WarmAmberSoft else IvoryText,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 1600,
                                initialDelayMillis = 1000,
                                velocity = 34.dp
                            )
                        )
                        Text(
                            text = item.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 1600,
                                initialDelayMillis = 1000,
                                velocity = 34.dp
                            )
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (item.durationMs > 0) formatDuration(item.durationMs) else "--:--",
                        style = MonoReadoutStyle,
                        color = if (isCurrent) WarmAmber else SlateMuted
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ArtworkStage(
    track: AudioTrack?,
    isPlaying: Boolean,
    dolbyActive: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center
        ) {
            if (isPlaying) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val maxR = size.minDimension / 2f
                    val ringColor = if (dolbyActive) DolbyCyan else WarmAmber
                    drawCircle(
                        color = ringColor.copy(alpha = (1f - pulse) * 0.28f),
                        radius = maxR * (0.88f + pulse * 0.12f),
                        style = Stroke(width = 3f)
                    )
                }
            }
            TrackArtwork(
                track = track,
                contentDescription = "Album cover art",
                modifier = Modifier
                    .fillMaxSize(0.92f)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        width = 1.5.dp,
                        color = if (dolbyActive) DolbyCyan.copy(alpha = 0.45f) else WarmAmber.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(26.dp)
                    )
            )
        }
    }
}

@Composable
private fun StatusChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(ConsoleElevated)
            .border(1.dp, accent.copy(alpha = 0.4f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = IvoryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

fun formatDb(db: Float): String {
    val rounded = ((db * 10f).toInt() / 10f)
    return if (rounded > 0f) "+%.1f dB".format(rounded) else "%.1f dB".format(rounded)
}
