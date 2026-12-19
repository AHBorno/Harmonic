package com.example.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleElevated
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MonoReadoutStyle
import com.example.ui.theme.ObsidianBg
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

object VelocityTiltMath {
    fun computeTiltDegrees(
        velocityPxPerSec: Float,
        maxTiltDeg: Float = 18f,
        referenceSpeedPxPerSec: Float = 1250f
    ): Float {
        if (maxTiltDeg <= 0f || referenceSpeedPxPerSec <= 0f) return 0f
        val norm = tanh((velocityPxPerSec / referenceSpeedPxPerSec).toDouble()).toFloat()
        return (norm * maxTiltDeg).coerceIn(-maxTiltDeg, maxTiltDeg)
    }

    fun blendVelocity(
        previousPxPerSec: Float,
        samplePxPerSec: Float
    ): Float = previousPxPerSec * 0.45f + samplePxPerSec * 0.55f
}

/**
 * Tactile horizontal slider with a level, rock-steady track beam and a floating
 * callout popup that appears while holding or dragging, leaning dynamically with
 * horizontal drag velocity.
 */
@Composable
fun VelocityTiltSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    centerValue: Float? = null,
    stepSize: Float? = null,
    allowTapSeek: Boolean = true,
    throttleCommitMs: Long = 0L,
    popupLabelProvider: ((Float) -> String)? = null,
    onDragFractionPreview: ((Float?) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    trackColor: Color = ConsoleBorder,
    contentDescription: String = "Slider"
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clampedExternal = value.coerceIn(valueRange.start, valueRange.endInclusive)

    val latestExternal by rememberUpdatedState(clampedExternal)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnPreview by rememberUpdatedState(onDragFractionPreview)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragAccumulator by remember { mutableFloatStateOf(clampedExternal) }
    var localDragValue by remember { mutableStateOf<Float?>(null) }

    var velocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var lastDragUptimeMs by remember { mutableLongStateOf(0L) }
    var lastCommitUptimeMs by remember { mutableLongStateOf(0L) }

    val isHolding = isPressed || isDragging

    // Decay popup tilt smoothly to 0° if the user pauses their finger while holding.
    // Exits immediately once dragging stops so zero idle background coroutines remain active.
    LaunchedEffect(isDragging) {
        if (!isDragging) return@LaunchedEffect
        while (isDragging) {
            delay(16L)
            val elapsed = SystemClock.uptimeMillis() - lastDragUptimeMs
            if (elapsed > 42L && abs(velocityPxPerSec) > 8f) {
                val decayed = velocityPxPerSec * 0.70f
                velocityPxPerSec = if (abs(decayed) < 10f) 0f else decayed
            }
        }
    }

    // Hold localDragValue briefly after release so async MediaController/DataStore updates
    // catch up without a 1-frame snap-back.
    LaunchedEffect(isDragging, localDragValue) {
        if (!isDragging && localDragValue != null) {
            delay(220L)
            if (!isDragging) {
                localDragValue = null
                latestOnPreview?.invoke(null)
            }
        }
    }

    fun snapValue(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        if (stepSize == null || stepSize <= 0f) return clamped
        val steps = ((clamped - valueRange.start) / stepSize).roundToInt()
        return (valueRange.start + steps * stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    val activeValue = (localDragValue ?: clampedExternal).coerceIn(valueRange.start, valueRange.endInclusive)
    val normalized = ((activeValue - valueRange.start) / span).coerceIn(0f, 1f)

    // Physical trailing inertia lean on the floating popup anchored at its bottom center.
    val popupTiltDeg by animateFloatAsState(
        targetValue = if (isDragging) {
            -VelocityTiltMath.computeTiltDegrees(
                velocityPxPerSec = velocityPxPerSec,
                maxTiltDeg = 18f,
                referenceSpeedPxPerSec = 1250f
            )
        } else {
            0f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "slider_popup_tilt"
    )

    val popupAlpha by animateFloatAsState(
        targetValue = if (isHolding) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "slider_popup_alpha"
    )

    val popupScale by animateFloatAsState(
        targetValue = if (isHolding) 1f else 0.78f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "slider_popup_scale"
    )

    val thumbScale by animateFloatAsState(
        targetValue = if (isHolding) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "slider_thumb_scale"
    )

    val density = LocalDensity.current

    val gestureModifier = Modifier
        // Track finger hold immediately on press without stealing vertical LazyColumn scroll
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                isPressed = true
                val startPos = down.position
                val slop = viewConfiguration.touchSlop
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dx = abs(change.position.x - startPos.x)
                        val dy = abs(change.position.y - startPos.y)
                        if (!isDragging && dy > slop && dy > dx) {
                            break
                        }
                    }
                } finally {
                    isPressed = false
                }
            }
        }
        .let { base ->
            if (allowTapSeek) {
                base.pointerInput(valueRange, stepSize) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        val tapped = snapValue(valueRange.start + frac * span)
                        localDragValue = tapped
                        latestOnPreview?.invoke(frac)
                        latestOnChange(tapped)
                        latestOnFinished?.invoke()
                    }
                }
            } else {
                base
            }
        }
        .pointerInput(valueRange, stepSize, throttleCommitMs) {
            detectHorizontalDragGestures(
                onDragStart = {
                    isDragging = true
                    val startVal = localDragValue ?: latestExternal
                    dragAccumulator = startVal
                    localDragValue = startVal
                    velocityPxPerSec = 0f
                    val now = SystemClock.uptimeMillis()
                    lastDragUptimeMs = now
                    lastCommitUptimeMs = 0L
                    latestOnPreview?.invoke(((startVal - valueRange.start) / span).coerceIn(0f, 1f))
                },
                onDragEnd = {
                    val finalVal = snapValue(dragAccumulator)
                    isDragging = false
                    velocityPxPerSec = 0f
                    localDragValue = finalVal
                    latestOnPreview?.invoke(((finalVal - valueRange.start) / span).coerceIn(0f, 1f))
                    latestOnChange(finalVal)
                    latestOnFinished?.invoke()
                },
                onDragCancel = {
                    val finalVal = snapValue(dragAccumulator)
                    isDragging = false
                    velocityPxPerSec = 0f
                    localDragValue = finalVal
                    latestOnPreview?.invoke(((finalVal - valueRange.start) / span).coerceIn(0f, 1f))
                    latestOnChange(finalVal)
                    latestOnFinished?.invoke()
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    val nowMs = SystemClock.uptimeMillis()
                    val dtMs = (nowMs - lastDragUptimeMs).coerceIn(6L, 80L)
                    lastDragUptimeMs = nowMs
                    val instVel = (dragAmount / (dtMs / 1000f)).coerceIn(-5500f, 5500f)
                    velocityPxPerSec = VelocityTiltMath.blendVelocity(velocityPxPerSec, instVel)

                    val deltaVal = (dragAmount / trackWidthPx) * span
                    dragAccumulator = (dragAccumulator + deltaVal).coerceIn(valueRange.start, valueRange.endInclusive)
                    val snapped = snapValue(dragAccumulator)
                    localDragValue = snapped
                    latestOnPreview?.invoke(((snapped - valueRange.start) / span).coerceIn(0f, 1f))
                    if (throttleCommitMs <= 0L || nowMs - lastCommitUptimeMs >= throttleCommitMs) {
                        lastCommitUptimeMs = nowMs
                        latestOnChange(snapped)
                    }
                }
            )
        }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onSizeChanged {
                trackWidthPx = it.width.toFloat().coerceAtLeast(1f)
                trackHeightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(activeValue, valueRange)
                setProgress { target ->
                    val clamped = snapValue(target)
                    latestOnChange(clamped)
                    latestOnFinished?.invoke()
                    true
                }
            }
            .then(gestureModifier),
        contentAlignment = Alignment.CenterStart
    ) {
        val thumbWidthDp = 24.dp
        val thumbHeightDp = 20.dp
        val thumbWidthPx = with(density) { thumbWidthDp.toPx() }
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val maxTrackPx = constraints.maxWidth.toFloat()
        val usablePx = (maxTrackPx - thumbWidthPx).coerceAtLeast(1f)
        val thumbX = (normalized * usablePx).roundToInt()

        val anchorNorm = centerValue?.let { ((it - valueRange.start) / span).coerceIn(0f, 1f) } ?: 0f
        val leftFrac = minOf(anchorNorm, normalized)
        val rightFrac = maxOf(anchorNorm, normalized)
        val fillStartPx = (leftFrac * maxTrackPx).roundToInt()
        val fillWidthDp = with(density) {
            ((rightFrac - leftFrac) * maxTrackPx).coerceAtLeast(0f).toDp()
        }
        val zeroCenterPx = (anchorNorm * maxTrackPx).roundToInt()

        // Level, non-tilting track & fill beam
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(trackColor)
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(fillStartPx, 0) }
                    .width(fillWidthDp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            if (centerValue != null) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((zeroCenterPx - 1).coerceAtLeast(0), 0) }
                        .width(2.dp)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(ObsidianBg.copy(alpha = 0.85f))
                )
            }
        }

        // Studio Fader Thumb with center index notch
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbX, 0) }
                .graphicsLayer {
                    scaleX = thumbScale
                    scaleY = thumbScale
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
                .shadow(
                    elevation = if (isHolding) 10.dp else 3.dp,
                    shape = RoundedCornerShape(7.dp),
                    ambientColor = accent,
                    spotColor = accent
                )
                .size(width = thumbWidthDp, height = thumbHeightDp)
                .clip(RoundedCornerShape(7.dp))
                .background(accent)
                .border(2.dp, ObsidianBg, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(ObsidianBg.copy(alpha = 0.82f))
            )
        }

        // Velocity-leaning popup callout hovered above the thumb while holding/dragging
        if (isHolding || popupAlpha > 0.02f) {
            val popupText = popupLabelProvider?.invoke(activeValue)
                ?: "${(normalized * 100f).roundToInt()}%"

            var popupSizePx by remember { mutableStateOf(IntSize.Zero) }
            val horizPadDp = 16.dp
            val vertPadDp = 12.dp
            val horizPadPx = with(density) { horizPadDp.toPx() }
            val vertPadPx = with(density) { vertPadDp.toPx() }
            val gapPx = with(density) { 8.dp.toPx() }
            val estWidthPx = with(density) { 88.dp.toPx() }
            val estHeightPx = with(density) { 56.dp.toPx() }

            val effectiveW = if (popupSizePx.width > 0) popupSizePx.width.toFloat() else estWidthPx
            val effectiveH = if (popupSizePx.height > 0) popupSizePx.height.toFloat() else estHeightPx

            val thumbCenterPx = thumbX + thumbWidthPx / 2f
            val thumbTopPx = ((trackHeightPx - thumbHeightPx) / 2f).coerceAtLeast(0f)

            val minPopupX = (-horizPadPx).roundToInt()
            val maxPopupX = (maxTrackPx - effectiveW + horizPadPx).roundToInt().coerceAtLeast(minPopupX)
            val popupX = (thumbCenterPx - effectiveW / 2f).roundToInt().coerceIn(minPopupX, maxPopupX)
            val popupY = (thumbTopPx - gapPx - (effectiveH - vertPadPx)).roundToInt()

            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(popupX, popupY),
                properties = PopupProperties(
                    focusable = false,
                    clippingEnabled = false
                )
            ) {
                // Extra padding gives room inside the Popup window so ±18° rotation & shadow never clip
                Box(
                    modifier = Modifier
                        .onSizeChanged { popupSizePx = it }
                        .padding(horizontal = horizPadDp, vertical = vertPadDp)
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                rotationZ = popupTiltDeg
                                scaleX = popupScale
                                scaleY = popupScale
                                alpha = popupAlpha
                                transformOrigin = TransformOrigin(0.5f, 1.0f)
                            }
                            .shadow(
                                elevation = 10.dp,
                                shape = RoundedCornerShape(12.dp),
                                ambientColor = accent,
                                spotColor = accent
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .background(ConsoleElevated)
                            .border(1.5.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("slider_hold_popup"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = popupText,
                            style = MonoReadoutStyle,
                            color = IvoryText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
