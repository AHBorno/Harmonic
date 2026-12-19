package com.example.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AudioEffectsState
import com.example.model.DolbyMode
import com.example.model.SpatialTelemetry
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleElevated
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.DolbyCyan
import com.example.ui.theme.DolbyCyanDim
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MonoReadoutStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberSoft
import kotlin.math.roundToInt

@Composable
fun DolbyScreen(
    effectsState: AudioEffectsState,
    spatialTelemetry: SpatialTelemetry,
    isPlaying: Boolean,
    onSelectDolbyMode: (DolbyMode) -> Unit,
    onToggleAutoDolby: (Boolean) -> Unit,
    onToggleAutoDolbyNight: (Boolean) -> Unit,
    onReanalyzeAutoDolby: () -> Unit,
    onSurroundWidthChange: (Float) -> Unit,
    onDialogueEnhancerChange: (Float) -> Unit,
    onVolumeLevelerChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val systemPanelIntent = remember {
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        }
    }
    val hasSystemAudioPanel = remember(context) {
        systemPanelIntent.resolveActivity(context.packageManager) != null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text("DOLBY ATMOS & SPATIAL AUDIO", style = MaterialTheme.typography.labelMedium, color = DolbyCyan)
                    Text("3D Acoustic Engine", style = MaterialTheme.typography.headlineSmall, color = IvoryText)
                }
            }

            item {
                DolbySpatialStageVisualizer(
                    dolbyMode = effectsState.dolbyMode,
                    autoEnabled = effectsState.autoDolbyEnabled,
                    surroundWidth = effectsState.surroundWidth,
                    isPlaying = isPlaying
                )
            }

            item {
                // Auto Dolby Profile Selector Card
                Surface(
                    color = if (effectsState.autoDolbyEnabled) DolbyCyanDim.copy(alpha = 0.45f) else ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (effectsState.autoDolbyEnabled) DolbyCyan else ConsoleBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (effectsState.autoDolbyEnabled) DolbyCyan else WarmAmber,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column {
                                    Text(
                                        text = "Auto Dolby Profile Selector",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IvoryText
                                    )
                                    Text(
                                        text = "Adapts per song, channel layout, output & listening level",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SlateSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = effectsState.autoDolbyEnabled,
                                onCheckedChange = onToggleAutoDolby,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = DolbyCyan,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("auto_dolby_switch")
                            )
                        }

                        if (effectsState.autoDolbyEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ConsoleElevated)
                                    .border(1.dp, DolbyCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "AUTO → ${effectsState.dolbyMode.title.uppercase()}",
                                        style = MonoReadoutStyle,
                                        color = DolbyCyan
                                    )
                                    Text(
                                        text = effectsState.autoDolbyReason.ifBlank {
                                            "Analyzing current track & audio output"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateSecondary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ConsoleSurface)
                                        .border(1.dp, ConsoleBorder, RoundedCornerShape(12.dp))
                                        .clickable(onClick = onReanalyzeAutoDolby)
                                        .testTag("reanalyze_auto_dolby_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Re-analyze current track for Auto Dolby",
                                        tint = DolbyCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Smart Night & Quiet Leveling",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = IvoryText
                                )
                                Text(
                                    text = "Auto-switch to Atmos Night for calm tracks or low volume",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateSecondary
                                )
                            }
                            Switch(
                                checked = effectsState.autoDolbyNightEnabled,
                                onCheckedChange = onToggleAutoDolbyNight,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = WarmAmber,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("auto_dolby_night_switch")
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (effectsState.autoDolbyEnabled) {
                        "ACTIVE PROFILE (TAP ANY FOR MANUAL OVERRIDE)"
                    } else {
                        "SELECT DOLBY PROFILE"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateSecondary
                )
            }

            items(DolbyMode.entries) { mode ->
                val selected = effectsState.dolbyMode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) DolbyCyanDim.copy(alpha = 0.55f) else ConsoleSurface)
                        .border(
                            1.dp,
                            if (selected) DolbyCyan else ConsoleBorder,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectDolbyMode(mode) }
                        .padding(14.dp)
                        .testTag("dolby_mode_${mode.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SurroundSound,
                        contentDescription = null,
                        tint = if (selected) DolbyCyan else SlateMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(mode.title, style = MaterialTheme.typography.titleMedium, color = IvoryText)
                            if (selected && effectsState.autoDolbyEnabled) {
                                Text(
                                    text = "AUTO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianBg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DolbyCyan)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(mode.subtitle, style = MaterialTheme.typography.bodyMedium, color = SlateSecondary)
                    }
                    if (selected) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected Dolby mode", tint = DolbyCyan)
                    }
                }
            }

            item {
                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("SPATIAL TUNING", style = MaterialTheme.typography.labelMedium, color = DolbyCyan)

                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Surround Soundstage Width", style = MaterialTheme.typography.bodyLarge, color = IvoryText)
                                Text("${(effectsState.surroundWidth * 100).roundToInt()}%", style = MonoReadoutStyle, color = DolbyCyan)
                            }
                            Slider(
                                value = effectsState.surroundWidth,
                                onValueChange = onSurroundWidthChange,
                                enabled = effectsState.dolbyMode != DolbyMode.OFF,
                                colors = SliderDefaults.colors(
                                    thumbColor = DolbyCyan,
                                    activeTrackColor = DolbyCyan,
                                    inactiveTrackColor = ConsoleBorder
                                ),
                                modifier = Modifier.testTag("dolby_surround_slider")
                            )
                        }

                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Dialogue Clarity Enhancer", style = MaterialTheme.typography.bodyLarge, color = IvoryText)
                                Text("${(effectsState.dialogueEnhancer * 100).roundToInt()}%", style = MonoReadoutStyle, color = WarmAmberSoft)
                            }
                            Slider(
                                value = effectsState.dialogueEnhancer,
                                onValueChange = onDialogueEnhancerChange,
                                enabled = effectsState.dolbyMode != DolbyMode.OFF,
                                colors = SliderDefaults.colors(
                                    thumbColor = WarmAmber,
                                    activeTrackColor = WarmAmber,
                                    inactiveTrackColor = ConsoleBorder
                                ),
                                modifier = Modifier.testTag("dolby_dialogue_slider")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Intelligent Volume Leveler", style = MaterialTheme.typography.bodyLarge, color = IvoryText)
                                Text("Smooths dynamic peaks using Multi-Band Compression", style = MaterialTheme.typography.bodyMedium, color = SlateSecondary)
                            }
                            Switch(
                                checked = effectsState.volumeLeveler,
                                onCheckedChange = onVolumeLevelerChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = DolbyCyan,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("dolby_leveler_switch")
                            )
                        }
                    }
                }
            }

            item {
                // Hardware & Android Spatializer Telemetry
                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("HARDWARE & ANDROID SPATIALIZER", style = MaterialTheme.typography.labelMedium, color = EmeraldActive)
                        TelemetryRow("DSP Pipeline", spatialTelemetry.activeEngineLabel)
                        TelemetryRow(
                            "Android Spatializer",
                            when {
                                spatialTelemetry.androidSpatializerEnabled -> "Enabled (Hardware Spatial Audio)"
                                spatialTelemetry.androidSpatializerAvailable -> "Available (Headset/Output Dependent)"
                                else -> "Software Virtualizer Active"
                            }
                        )
                        TelemetryRow(
                            "Head Tracking",
                            if (spatialTelemetry.headTrackerAvailable) "Supported" else "Not Detected on Current Output"
                        )
                        TelemetryRow(
                            "System Dolby DAP",
                            if (spatialTelemetry.systemDolbyDetected) {
                                spatialTelemetry.systemDolbyName ?: "Detected"
                            } else {
                                "Built-in Harmonic Atmos DSP Active"
                            }
                        )

                        if (hasSystemAudioPanel) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = { runCatching { context.startActivity(systemPanelIntent) } },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_system_dolby_panel_button")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp), tint = DolbyCyan)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Device Dolby / Audio Effects Panel", color = DolbyCyan)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun DolbySpatialStageVisualizer(
    dolbyMode: DolbyMode,
    autoEnabled: Boolean,
    surroundWidth: Float,
    isPlaying: Boolean
) {
    val active = dolbyMode != DolbyMode.OFF
    val infinite = rememberInfiniteTransition(label = "dolby_stage")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "stage_wave"
    )

    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(156.dp)
            .clip(shape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        if (active) DolbyCyanDim.copy(alpha = 0.65f) else ConsoleElevated,
                        ConsoleSurface
                    )
                )
            )
            .border(1.dp, if (active) DolbyCyan.copy(alpha = 0.5f) else ConsoleBorder, shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * (0.34f + surroundWidth * 0.18f)
            val ringCount = 4
            for (i in 0 until ringCount) {
                val offsetFrac = if (active && isPlaying) ((phase + i / ringCount.toFloat()) % 1f) else (i / ringCount.toFloat())
                val r = maxR * (0.3f + offsetFrac * 0.85f)
                val alpha = if (active) (1f - offsetFrac) * 0.55f else 0.18f
                drawCircle(
                    color = if (active) DolbyCyan.copy(alpha = alpha) else SlateMuted.copy(alpha = alpha),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
            }
            drawCircle(
                color = if (active) DolbyCyan else SlateMuted,
                radius = 12f,
                center = center
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        ) {
            Text(
                text = if (autoEnabled) "AUTO · ${dolbyMode.title.uppercase()}" else dolbyMode.title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = if (active) DolbyCyan else SlateMuted
            )
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SlateSecondary)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MonoReadoutStyle, color = IvoryText)
    }
}
