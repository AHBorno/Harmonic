package com.example.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.GestureSettings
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
import com.example.update.UpdateUiState
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToLong

@Composable
fun GesturesScreen(
    settings: GestureSettings,
    isPlaying: Boolean,
    isAccessibilityEnabled: Boolean,
    updateUiState: UpdateUiState,
    onOpenAccessibilitySettings: () -> Unit,
    onVolumeGestureToggle: (Boolean) -> Unit,
    onVolumeHoldThresholdChange: (Long) -> Unit,
    onHeadphoneGestureToggle: (Boolean) -> Unit,
    onHeadphoneWindowChange: (Long) -> Unit,
    onSimulateVolumeKeyDown: (Int) -> Unit,
    onSimulateVolumeKeyUp: (Int) -> Unit,
    onSimulateHeadphoneTap: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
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
                    Text("HARDWARE BUTTON GESTURES", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                    Text("Volume & Headset Controls", style = MaterialTheme.typography.headlineSmall, color = IvoryText)
                }
            }

            item {
                // Volume Button Gestures Card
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
                                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = WarmAmber)
                                Column {
                                    Text("Volume Button Gestures", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                                    Text(
                                        "Active in foreground, lockscreen & background while playing",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SlateSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = settings.volumeGestureEnabled,
                                onCheckedChange = onVolumeGestureToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = WarmAmber,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("volume_gesture_switch")
                            )
                        }

                        GestureMappingRow("Single Click Vol +", "Next Song", WarmAmber)
                        GestureMappingRow("Single Click Vol -", "Previous Song", WarmAmber)
                        GestureMappingRow("Press & Hold Vol +/-", "Adjust Music Volume", DolbyCyan)

                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Hold Detection Threshold", style = MaterialTheme.typography.bodyMedium, color = SlateSecondary)
                                Text("${settings.volumeHoldThresholdMs} ms", style = MonoReadoutStyle, color = WarmAmberSoft)
                            }
                            Slider(
                                value = settings.volumeHoldThresholdMs.toFloat(),
                                onValueChange = { onVolumeHoldThresholdChange((it / 10f).roundToLong() * 10L) },
                                valueRange = 220f..650f,
                                enabled = settings.volumeGestureEnabled,
                                colors = SliderDefaults.colors(
                                    thumbColor = WarmAmber,
                                    activeTrackColor = WarmAmber,
                                    inactiveTrackColor = ConsoleBorder
                                ),
                                modifier = Modifier.testTag("volume_threshold_slider")
                            )
                        }

                        Surface(
                            color = ConsoleElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isAccessibilityEnabled) EmeraldActive.copy(alpha = 0.5f) else WarmAmber.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isAccessibilityEnabled) {
                                            "Lockscreen Key Filter Active"
                                        } else {
                                            "Auto Background Fallback Active"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isAccessibilityEnabled) EmeraldActive else WarmAmberSoft
                                    )
                                    Text(
                                        text = if (isAccessibilityEnabled) {
                                            "Lockscreen & background clicks skip tracks directly with zero volume popup."
                                        } else {
                                            "Enable Harmonic in Accessibility for instant zero-popup lockscreen key filtering."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateSecondary
                                    )
                                }
                                if (!isAccessibilityEnabled) {
                                    Spacer(Modifier.width(10.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(WarmAmber)
                                            .clickable(onClick = onOpenAccessibilitySettings)
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("enable_accessibility_gesture_button")
                                    ) {
                                        Text(
                                            text = "Enable",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ObsidianBg
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                // Headphone Button Gestures Card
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
                                Icon(Icons.Default.Headphones, contentDescription = null, tint = DolbyCyan)
                                Column {
                                    Text("Headphone Button Gestures", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                                    Text(
                                        "Wired inline remote & Bluetooth headset multi-tap",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SlateSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = settings.headphoneGestureEnabled,
                                onCheckedChange = onHeadphoneGestureToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = DolbyCyan,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("headphone_gesture_switch")
                            )
                        }

                        GestureMappingRow("Single Click (1x)", "Play / Pause", EmeraldActive)
                        GestureMappingRow("Double Click (2x)", "Next Song", WarmAmber)
                        GestureMappingRow("Triple Click (3x)", "Previous Song", DolbyCyan)

                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Multi-Click Window", style = MaterialTheme.typography.bodyMedium, color = SlateSecondary)
                                Text("${settings.headphoneMultiClickWindowMs} ms", style = MonoReadoutStyle, color = DolbyCyan)
                            }
                            Slider(
                                value = settings.headphoneMultiClickWindowMs.toFloat(),
                                onValueChange = { onHeadphoneWindowChange((it / 10f).roundToLong() * 10L) },
                                valueRange = 250f..600f,
                                enabled = settings.headphoneGestureEnabled,
                                colors = SliderDefaults.colors(
                                    thumbColor = DolbyCyan,
                                    activeTrackColor = DolbyCyan,
                                    inactiveTrackColor = ConsoleBorder
                                ),
                                modifier = Modifier.testTag("headphone_window_slider")
                            )
                        }
                    }
                }
            }

            item {
                // Interactive Gesture Test Pad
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("INTERACTIVE GESTURE TEST PAD", style = MaterialTheme.typography.labelMedium, color = EmeraldActive)
                                Text(
                                    text = if (isPlaying) "Playback Active — Hardware & Test Keys Live" else "Tap or hold buttons below to test gestures",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HoldTestButton(
                                label = "Vol -\nClick / Hold",
                                icon = Icons.Default.VolumeDown,
                                accent = WarmAmber,
                                onPressStart = { onSimulateVolumeKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN) },
                                onPressEnd = { onSimulateVolumeKeyUp(KeyEvent.KEYCODE_VOLUME_DOWN) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_vol_down_button")
                            )
                            HoldTestButton(
                                label = "Vol +\nClick / Hold",
                                icon = Icons.Default.VolumeUp,
                                accent = WarmAmber,
                                onPressStart = { onSimulateVolumeKeyDown(KeyEvent.KEYCODE_VOLUME_UP) },
                                onPressEnd = { onSimulateVolumeKeyUp(KeyEvent.KEYCODE_VOLUME_UP) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_vol_up_button")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ConsoleElevated)
                                .border(1.dp, DolbyCyan.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .clickable(onClick = onSimulateHeadphoneTap)
                                .padding(vertical = 14.dp, horizontal = 16.dp)
                                .testTag("test_headphone_tap_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Headphones, contentDescription = null, tint = DolbyCyan)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Tap Headset Button (1x / 2x / 3x)",
                                style = MaterialTheme.typography.titleMedium,
                                color = IvoryText
                            )
                        }
                    }
                }
            }

            item {
                // App Version & Daily GitHub Updates Card
                val lastCheckedLabel = remember(updateUiState.lastCheckedMs) {
                    if (updateUiState.lastCheckedMs <= 0L) {
                        "Not checked yet"
                    } else {
                        "Last checked: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(updateUiState.lastCheckedMs))}"
                    }
                }
                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (updateUiState.availableRelease != null) WarmAmber else ConsoleBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_updates_card")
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
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = WarmAmber)
                                Column {
                                    Text("APP VERSION & UPDATES", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                                    Text("Harmonic v${updateUiState.currentVersion}", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                                }
                            }
                            Text(
                                text = "v${updateUiState.currentVersion}",
                                style = MonoReadoutStyle,
                                color = ObsidianBg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(WarmAmberSoft)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("app_version_badge")
                            )
                        }

                        Text(
                            text = "Checks new releases automatically once every 24h when the app opens. Update Now opens the release download in your browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateSecondary
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ConsoleElevated)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = updateUiState.statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (updateUiState.availableRelease != null) WarmAmberSoft else IvoryText
                            )
                            Text(
                                text = lastCheckedLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateMuted
                            )
                        }

                        OutlinedButton(
                            onClick = onCheckForUpdates,
                            enabled = !updateUiState.isChecking,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("check_for_update_button")
                        ) {
                            if (updateUiState.isChecking) {
                                CircularProgressIndicator(
                                    color = DolbyCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Checking for Updates...", color = DolbyCyan)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = DolbyCyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Check for Update", color = DolbyCyan)
                            }
                        }

                        updateUiState.availableRelease?.let { release ->
                            Button(
                                onClick = { onOpenUpdateUrl(release.bestOpenUrl) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WarmAmber,
                                    contentColor = ObsidianBg
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("update_now_button")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Update Now (${release.tagName})")
                            }
                        }
                    }
                }
            }

            item {
                // Zero idle background usage guarantee
                Surface(
                    color = ConsoleElevated.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.BatterySaver, contentDescription = null, tint = EmeraldActive)
                        Column {
                            Text("Zero Idle Background Resource Usage", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                            Text(
                                "DSP effects, gesture timers, and background volume listeners release automatically whenever music is paused or stopped.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateSecondary
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun GestureMappingRow(trigger: String, action: String, accent: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ConsoleElevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(trigger, style = MaterialTheme.typography.bodyMedium, color = IvoryText)
        Text(action, style = MonoReadoutStyle, color = accent)
    }
}

@Composable
private fun HoldTestButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ConsoleElevated)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onPressStart()
                        tryAwaitRelease()
                        onPressEnd()
                    }
                )
            }
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = IvoryText)
    }
}
