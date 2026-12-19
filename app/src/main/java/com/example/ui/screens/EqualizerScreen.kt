package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.audio.EqCodeDecodeResult
import com.example.audio.EqShareCodeCodec
import com.example.audio.LofiAudioMath
import com.example.audio.SharedEqTune
import java.util.Locale
import com.example.model.AudioEffectsState
import com.example.model.EqPreset
import com.example.model.PresetCategory
import com.example.ui.components.EqCurveCanvas
import com.example.ui.components.PresetSparkline
import com.example.ui.components.VelocityTiltSlider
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
import com.example.ui.theme.WarmAmberDim
import com.example.ui.theme.WarmAmberSoft
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EqualizerScreen(
    effectsState: AudioEffectsState,
    allPresets: List<EqPreset>,
    onToggleEq: () -> Unit,
    onToggleAutoEq: (Boolean) -> Unit,
    onReanalyzeAutoEq: () -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onUpdateBand: (Int, Float) -> Unit,
    onBassChange: (Float) -> Unit,
    onTrebleChange: (Float) -> Unit,
    onPreampChange: (Float) -> Unit,
    onResetFlat: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onImportSharedTune: (SharedEqTune, Boolean) -> Unit,
    onLofiSlowChange: (Float) -> Unit,
    onLofiReverbChange: (Float) -> Unit,
    onResetLofi: () -> Unit,
    onToggleSpatial4d: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(PresetCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showSaveDialog by remember { mutableStateOf(false) }
    var customPresetName by remember { mutableStateOf("") }
    var bandsUnlockedForDrag by remember { mutableStateOf(false) }
    var shareTuneTarget by remember { mutableStateOf<SharedEqTune?>(null) }
    var showImportCodeDialog by remember { mutableStateOf(false) }

    val filteredPresets = remember(allPresets, selectedCategory, searchQuery) {
        allPresets.filter { preset ->
            val catMatch = selectedCategory == PresetCategory.ALL || preset.category == selectedCategory
            val qMatch = searchQuery.isBlank() ||
                preset.name.contains(searchQuery, ignoreCase = true) ||
                preset.subtitle.contains(searchQuery, ignoreCase = true)
            catMatch && qMatch
        }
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
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                // Header, Auto Button & Master Bypass
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("10-BAND PARAMETRIC EQ", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                            Text(
                                text = effectsState.activePresetName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = IvoryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Dedicated Auto-Adapt EQ Button
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (effectsState.autoEqEnabled) DolbyCyan else ConsoleElevated)
                                    .border(
                                        1.dp,
                                        if (effectsState.autoEqEnabled) DolbyCyan else ConsoleBorder,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onToggleAutoEq(!effectsState.autoEqEnabled) }
                                    .padding(horizontal = 12.dp)
                                    .testTag("auto_eq_toggle_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Toggle Auto EQ",
                                    tint = if (effectsState.autoEqEnabled) ObsidianBg else DolbyCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "AUTO",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (effectsState.autoEqEnabled) ObsidianBg else IvoryText
                                )
                            }

                            IconButton(
                                onClick = onResetFlat,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("eq_reset_flat_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reset flat EQ", tint = SlateSecondary)
                            }
                            IconButton(
                                onClick = { showSaveDialog = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("eq_save_custom_button")
                            ) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = "Save custom preset", tint = WarmAmberSoft)
                            }
                            Switch(
                                checked = effectsState.eqEnabled,
                                onCheckedChange = { onToggleEq() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = WarmAmber,
                                    uncheckedThumbColor = SlateSecondary,
                                    uncheckedTrackColor = ConsoleElevated
                                ),
                                modifier = Modifier.testTag("eq_master_switch")
                            )
                        }
                    }

                    if (effectsState.autoEqEnabled) {
                        Surface(
                            color = DolbyCyanDim.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DolbyCyan.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auto_eq_status_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "AUTO-ADAPT EQ ACTIVE → ${effectsState.activePresetName.uppercase()}",
                                        style = MonoReadoutStyle,
                                        color = DolbyCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = effectsState.autoEqReason.ifBlank {
                                            "Adapting curve to current track, device & volume"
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
                                        .background(ConsoleElevated)
                                        .border(1.dp, ConsoleBorder, RoundedCornerShape(12.dp))
                                        .clickable(onClick = onReanalyzeAutoEq)
                                        .testTag("reanalyze_auto_eq_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Re-adapt Auto EQ",
                                        tint = DolbyCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Share & Import Custom Tune Code strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ConsoleSurface)
                                .border(1.dp, ConsoleBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    shareTuneTarget = SharedEqTune(
                                        name = effectsState.activePresetName.ifBlank { "Custom Tune" },
                                        bandsDb = effectsState.bandsDb,
                                        bassDb = effectsState.bassDb,
                                        trebleDb = effectsState.trebleDb,
                                        preampDb = effectsState.preampDb
                                    )
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("eq_share_code_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share tune code",
                                tint = WarmAmberSoft,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Share Tune Code",
                                style = MaterialTheme.typography.labelLarge,
                                color = IvoryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ConsoleSurface)
                                .border(1.dp, ConsoleBorder, RoundedCornerShape(14.dp))
                                .clickable { showImportCodeDialog = true }
                                .padding(horizontal = 12.dp)
                                .testTag("eq_import_code_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = "Import tune code",
                                tint = DolbyCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Import Code",
                                style = MaterialTheme.typography.labelLarge,
                                color = IvoryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item {
                EqCurveCanvas(
                    bandsDb = effectsState.bandsDb,
                    bassDb = effectsState.bassDb,
                    trebleDb = effectsState.trebleDb,
                    eqEnabled = effectsState.eqEnabled
                )
            }

            item {
                // Dedicated Bass, Treble & Preamp Scroll-Safe Horizontal Controls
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
                            Text("BASS · TREBLE · PREAMP", style = MaterialTheme.typography.labelMedium, color = DolbyCyan)
                            Text("Slide horizontally", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                        }

                        ScrollSafeToneRow(
                            label = "Bass Boost",
                            valueDb = effectsState.bassDb,
                            range = -12f..12f,
                            accent = WarmAmber,
                            onValueChange = onBassChange,
                            testTag = "bass_slider"
                        )
                        ScrollSafeToneRow(
                            label = "Treble Clarity",
                            valueDb = effectsState.trebleDb,
                            range = -12f..12f,
                            accent = DolbyCyan,
                            onValueChange = onTrebleChange,
                            testTag = "treble_slider"
                        )
                        ScrollSafeToneRow(
                            label = "Preamp Gain",
                            valueDb = effectsState.preampDb,
                            range = -6f..6f,
                            accent = WarmAmberSoft,
                            onValueChange = onPreampChange,
                            testTag = "preamp_slider"
                        )

                        HorizontalDivider(
                            color = ConsoleBorder.copy(alpha = 0.75f),
                            modifier = Modifier.padding(top = 2.dp)
                        )

                        val spatial4dActive = effectsState.spatial4dEnabled
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (spatial4dActive) DolbyCyanDim.copy(alpha = 0.42f) else ConsoleElevated
                                )
                                .border(
                                    1.dp,
                                    if (spatial4dActive) DolbyCyan.copy(alpha = 0.85f) else ConsoleBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onToggleSpatial4d(!spatial4dActive) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("spatial_4d_toggle_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (spatial4dActive) DolbyCyan else ConsoleSurface
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SurroundSound,
                                    contentDescription = if (spatial4dActive) "8D Audio Active" else "8D Audio Off",
                                    tint = if (spatial4dActive) ObsidianBg else DolbyCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "8D Audio",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IvoryText
                                )
                                Text(
                                    text = if (spatial4dActive) {
                                        "Active · Wide mixed 8D orbit sweep"
                                    } else {
                                        "Off · Wide mixed 8D head-orbit sweep"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (spatial4dActive) DolbyCyan else SlateMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (spatial4dActive) DolbyCyan else ConsoleSurface)
                                    .border(
                                        1.dp,
                                        if (spatial4dActive) DolbyCyan else ConsoleBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (spatial4dActive) "ON" else "OFF",
                                    style = MonoReadoutStyle,
                                    color = if (spatial4dActive) ObsidianBg else SlateSecondary
                                )
                            }
                        }
                    }
                }
            }

            item {
                val slowPct = (effectsState.lofiSlow.coerceIn(0f, 1f) * 100f).roundToInt()
                val reverbPct = (effectsState.lofiReverb.coerceIn(0f, 1f) * 100f).roundToInt()
                val isLofiActive = LofiAudioMath.isSlowActive(effectsState.lofiSlow) ||
                    LofiAudioMath.isReverbActive(effectsState.lofiReverb)

                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isLofiActive) DolbyCyan.copy(alpha = 0.72f) else ConsoleBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lofi_section_card")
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
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Lo-Fi",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = IvoryText
                                )
                                Text(
                                    text = if (isLofiActive) {
                                        "Active · Slow $slowPct% · Reverb $reverbPct%"
                                    } else {
                                        "Slide horizontally · Slowed & ambient room"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isLofiActive) DolbyCyan else SlateMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isLofiActive) {
                                IconButton(
                                    onClick = onResetLofi,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("lofi_reset_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Reset Lo-Fi controls",
                                        tint = DolbyCyan
                                    )
                                }
                            }
                        }

                        ScrollSafeLofiSlider(
                            label = "Slow",
                            readoutProvider = { v ->
                                val pct = (v.coerceIn(0f, 1f) * 100f).roundToInt()
                                if (pct > 0) {
                                    val spd = LofiAudioMath.computePlaybackSpeed(v)
                                    String.format(Locale.US, "%d%% · %.2fx", pct, spd)
                                } else {
                                    "0%"
                                }
                            },
                            value = effectsState.lofiSlow,
                            accent = WarmAmber,
                            commitOnReleaseOnly = true,
                            onValueChange = onLofiSlowChange,
                            testTag = "lofi_slow_slider"
                        )

                        ScrollSafeLofiSlider(
                            label = "Reverb",
                            readoutProvider = { v ->
                                "${(v.coerceIn(0f, 1f) * 100f).roundToInt()}%"
                            },
                            value = effectsState.lofiReverb,
                            accent = DolbyCyan,
                            commitOnReleaseOnly = false,
                            onValueChange = onLofiReverbChange,
                            testTag = "lofi_reverb_slider"
                        )
                    }
                }
            }

            item {
                // 10-Band Vertical Graphic EQ Console (Scroll-Safe by default)
                Surface(
                    color = ConsoleSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (bandsUnlockedForDrag) WarmAmber.copy(alpha = 0.7f) else ConsoleBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "BANDS (31 Hz – 16 kHz)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateSecondary
                                )
                                Text(
                                    text = if (bandsUnlockedForDrag) {
                                        "Band drag unlocked · Tap Lock when done"
                                    } else {
                                        "Scroll-safe active · Hold band or Unlock to tune"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (bandsUnlockedForDrag) WarmAmberSoft else SlateMuted
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (bandsUnlockedForDrag) WarmAmber else ConsoleElevated)
                                    .border(
                                        1.dp,
                                        if (bandsUnlockedForDrag) WarmAmber else ConsoleBorder,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { bandsUnlockedForDrag = !bandsUnlockedForDrag }
                                    .padding(horizontal = 12.dp)
                                    .testTag("eq_bands_lock_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (bandsUnlockedForDrag) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = if (bandsUnlockedForDrag) "Lock bands for scrolling" else "Unlock bands for vertical dragging",
                                    tint = if (bandsUnlockedForDrag) ObsidianBg else EmeraldActive,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (bandsUnlockedForDrag) "Lock Scroll" else "Edit Bands",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (bandsUnlockedForDrag) ObsidianBg else IvoryText
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            EqPreset.BAND_LABELS.forEachIndexed { idx, freqLabel ->
                                val db = effectsState.bandsDb.getOrElse(idx) { 0f }
                                VerticalEqFader(
                                    freqLabel = freqLabel,
                                    gainDb = db,
                                    enabled = effectsState.eqEnabled,
                                    directDragUnlocked = bandsUnlockedForDrag,
                                    onGainChange = { newDb -> onUpdateBand(idx, newDb) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("eq_band_fader_$idx")
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PRO EQUALIZER PRESETS (${allPresets.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmAmber
                        )
                        Text(
                            text = "${filteredPresets.size} shown",
                            style = MonoReadoutStyle,
                            color = SlateMuted
                        )
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Harman, Sennheiser, Sony, Techno...", color = SlateMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SlateSecondary) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = WarmAmber,
                            unfocusedBorderColor = ConsoleBorder,
                            focusedContainerColor = ConsoleSurface,
                            unfocusedContainerColor = ConsoleSurface,
                            focusedTextColor = IvoryText,
                            unfocusedTextColor = IvoryText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("eq_preset_search_input")
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PresetCategory.entries) { cat ->
                            val selected = selectedCategory == cat
                            FilterChip(
                                selected = selected,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = WarmAmberDim,
                                    selectedLabelColor = WarmAmberSoft,
                                    containerColor = ConsoleSurface,
                                    labelColor = SlateSecondary
                                ),
                                modifier = Modifier.testTag("eq_category_${cat.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (filteredPresets.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedCategory == PresetCategory.CUSTOM) {
                                "No custom presets saved yet. Tap the bookmark icon above to save one."
                            } else {
                                "No presets match \"$searchQuery\""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                }
            } else {
                items(filteredPresets, key = { it.id }) { preset ->
                    val isActive = preset.id == effectsState.activePresetId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isActive) ConsoleElevated else ConsoleSurface)
                            .border(
                                1.dp,
                                if (isActive) WarmAmber else ConsoleBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onApplyPreset(preset) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("eq_preset_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isActive) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Active preset", tint = WarmAmber, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isActive) WarmAmberSoft else IvoryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${preset.subtitle} · ${preset.category.label}",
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
                        Spacer(Modifier.width(10.dp))
                        PresetSparkline(
                            bandsDb = preset.bandsDb,
                            isActive = isActive,
                            modifier = Modifier
                                .width(54.dp)
                                .height(24.dp)
                        )
                        if (preset.isCustom) {
                            IconButton(
                                onClick = {
                                    shareTuneTarget = SharedEqTune(
                                        name = preset.name,
                                        bandsDb = preset.bandsDb,
                                        bassDb = if (isActive) effectsState.bassDb else 0f,
                                        trebleDb = if (isActive) effectsState.trebleDb else 0f,
                                        preampDb = preset.preampDb
                                    )
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("share_preset_${preset.id}")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share custom preset code", tint = WarmAmberSoft)
                            }
                            IconButton(
                                onClick = { onDeleteCustomPreset(preset.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("delete_preset_${preset.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete custom preset", tint = SlateMuted)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = ConsoleElevated,
            title = { Text("Save Custom EQ Preset", color = IvoryText) },
            text = {
                OutlinedTextField(
                    value = customPresetName,
                    onValueChange = { customPresetName = it },
                    label = { Text("Preset Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WarmAmber,
                        unfocusedBorderColor = ConsoleBorder,
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_preset_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (customPresetName.isNotBlank()) {
                            onSaveCustomPreset(customPresetName)
                            customPresetName = ""
                            showSaveDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_save_preset_button")
                ) {
                    Text("Save", color = WarmAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancel", color = SlateSecondary)
                }
            }
        )
    }

    shareTuneTarget?.let { target ->
        ShareTuneCodeDialog(
            initialTune = target,
            context = context,
            onDismiss = { shareTuneTarget = null }
        )
    }

    if (showImportCodeDialog) {
        ImportTuneCodeDialog(
            context = context,
            onDismiss = { showImportCodeDialog = false },
            onApplyTune = { decoded, saveAsCustom ->
                onImportSharedTune(decoded, saveAsCustom)
                showImportCodeDialog = false
            }
        )
    }
}

@Composable
private fun ShareTuneCodeDialog(
    initialTune: SharedEqTune,
    context: Context,
    onDismiss: () -> Unit
) {
    var tuneName by remember(initialTune) { mutableStateOf(initialTune.name) }
    var copied by remember(initialTune) { mutableStateOf(false) }

    val encodedCode = remember(tuneName, initialTune) {
        EqShareCodeCodec.encode(initialTune.copy(name = tuneName.ifBlank { "Custom Tune" }))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ConsoleElevated,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("SHARE EQUALIZER TUNE", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                Text("Tune Share Code", style = MaterialTheme.typography.titleLarge, color = IvoryText)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = tuneName,
                    onValueChange = {
                        tuneName = it.take(36)
                        copied = false
                    },
                    label = { Text("Tune Label") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WarmAmber,
                        unfocusedBorderColor = ConsoleBorder,
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_tune_name_input")
                )

                Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Bass ${formatDb(initialTune.bassDb)} · Treble ${formatDb(initialTune.trebleDb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateSecondary
                            )
                            PresetSparkline(
                                bandsDb = initialTune.bandsDb,
                                isActive = true,
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(22.dp)
                            )
                        }
                        Text(
                            text = encodedCode,
                            style = MonoReadoutStyle,
                            color = WarmAmberSoft,
                            modifier = Modifier.testTag("share_tune_code_value")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (copied) EmeraldActive else WarmAmber)
                            .clickable {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Harmonic EQ Code", encodedCode))
                                copied = true
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("copy_eq_code_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "Copy tune code",
                            tint = ObsidianBg,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy Code",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianBg
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ConsoleSurface)
                            .border(1.dp, ConsoleBorder, RoundedCornerShape(12.dp))
                            .clickable {
                                val shareLabel = tuneName.trim().ifBlank { "Custom Tune" }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Harmonic EQ Tune — $shareLabel:\n$encodedCode"
                                    )
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(sendIntent, "Share EQ Tune Code"))
                                }
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("share_eq_code_intent_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share via apps",
                            tint = DolbyCyan,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Share",
                            style = MaterialTheme.typography.labelLarge,
                            color = IvoryText
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = WarmAmberSoft)
            }
        }
    )
}

@Composable
private fun ImportTuneCodeDialog(
    context: Context,
    onDismiss: () -> Unit,
    onApplyTune: (SharedEqTune, Boolean) -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    val decodeResult = remember(codeInput) {
        if (codeInput.isBlank()) null else EqShareCodeCodec.decode(codeInput)
    }
    val decodedTune = (decodeResult as? EqCodeDecodeResult.Success)?.tune
    val decodeError = (decodeResult as? EqCodeDecodeResult.Error)?.message

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ConsoleElevated,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("IMPORT EQUALIZER TUNE", style = MaterialTheme.typography.labelMedium, color = DolbyCyan)
                Text("Load Tune by Code", style = MaterialTheme.typography.titleLarge, color = IvoryText)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it },
                    label = { Text("Paste HMQ1-... code") },
                    placeholder = { Text("HMQ1-...", color = SlateMuted) },
                    maxLines = 3,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                if (!pasted.isNullOrBlank()) {
                                    codeInput = pasted.trim()
                                }
                            },
                            modifier = Modifier.testTag("paste_eq_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Paste code from clipboard",
                                tint = DolbyCyan
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DolbyCyan,
                        unfocusedBorderColor = ConsoleBorder,
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_eq_code_input")
                )

                if (decodeError != null) {
                    Text(
                        text = decodeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmAmber
                    )
                }

                if (decodedTune != null) {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DolbyCyan.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_eq_preview_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = decodedTune.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IvoryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Bass ${formatDb(decodedTune.bassDb)} · Treble ${formatDb(decodedTune.trebleDb)} · Pre ${formatDb(decodedTune.preampDb)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DolbyCyan
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            PresetSparkline(
                                bandsDb = decodedTune.bandsDb,
                                isActive = true,
                                modifier = Modifier
                                    .width(58.dp)
                                    .height(24.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    enabled = decodedTune != null,
                    onClick = { decodedTune?.let { onApplyTune(it, false) } },
                    modifier = Modifier.testTag("import_eq_apply_button")
                ) {
                    Text("Apply", color = if (decodedTune != null) DolbyCyan else SlateMuted)
                }
                TextButton(
                    enabled = decodedTune != null,
                    onClick = { decodedTune?.let { onApplyTune(it, true) } },
                    modifier = Modifier.testTag("import_eq_apply_save_button")
                ) {
                    Text("Apply & Save", color = if (decodedTune != null) WarmAmber else SlateMuted)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SlateSecondary)
            }
        }
    )
}

/**
 * Scroll-safe horizontal fader: ONLY handles horizontal drag gestures after touch slop.
 * Vertical touches/scrolls pass immediately to the parent LazyColumn with zero mis-taps.
 */
@Composable
private fun ScrollSafeToneRow(
    label: String,
    valueDb: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = IvoryText)
            Text(formatDb(valueDb), style = MonoReadoutStyle, color = accent)
        }

        VelocityTiltSlider(
            value = valueDb,
            valueRange = range,
            centerValue = 0f,
            stepSize = 0.5f,
            allowTapSeek = false,
            accent = accent,
            popupLabelProvider = { v -> formatDb(v) },
            onValueChange = onValueChange,
            contentDescription = "$label slider",
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun ScrollSafeLofiSlider(
    label: String,
    readoutProvider: (Float) -> String,
    value: Float,
    accent: Color,
    commitOnReleaseOnly: Boolean,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val clampedValue = value.coerceIn(0f, 1f)
    val latestValue by rememberUpdatedState(clampedValue)
    val latestOnChange by rememberUpdatedState(onValueChange)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var dragAccumulator by remember { mutableFloatStateOf(clampedValue) }
    var localDragValue by remember { mutableStateOf<Float?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var lastCommitTimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(clampedValue) {
        if (!isDragging) {
            localDragValue = null
        }
    }
    LaunchedEffect(isDragging, localDragValue) {
        if (!isDragging && localDragValue != null) {
            delay(250L)
            if (!isDragging) {
                localDragValue = null
            }
        }
    }

    val normalized = (localDragValue ?: clampedValue).coerceIn(0f, 1f)
    val readout = readoutProvider(normalized)
    val density = LocalDensity.current

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = IvoryText)
            Text(readout, style = MonoReadoutStyle, color = if (normalized > 0f) accent else SlateSecondary)
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(commitOnReleaseOnly) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            val startVal = localDragValue ?: latestValue
                            dragAccumulator = startVal
                            localDragValue = startVal
                            lastCommitTimeMs = 0L
                        },
                        onDragEnd = {
                            val snapped = (dragAccumulator * 100f).roundToInt() / 100f
                            isDragging = false
                            localDragValue = snapped
                            latestOnChange(snapped)
                        },
                        onDragCancel = {
                            val snapped = (dragAccumulator * 100f).roundToInt() / 100f
                            isDragging = false
                            localDragValue = snapped
                            latestOnChange(snapped)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = dragAmount / trackWidthPx
                            dragAccumulator = (dragAccumulator + delta).coerceIn(0f, 1f)
                            val snapped = (dragAccumulator * 100f).roundToInt() / 100f
                            localDragValue = snapped
                            if (!commitOnReleaseOnly) {
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - lastCommitTimeMs >= 50L) {
                                    lastCommitTimeMs = now
                                    latestOnChange(snapped)
                                }
                            }
                        }
                    )
                }
                .testTag(testTag),
            contentAlignment = Alignment.CenterStart
        ) {
            val thumbSizeDp = 22.dp
            val thumbSizePx = with(density) { thumbSizeDp.toPx() }
            val usablePx = (constraints.maxWidth.toFloat() - thumbSizePx).coerceAtLeast(1f)
            val thumbX = (normalized * usablePx).roundToInt()
            val fillWidthDp = with(density) {
                (normalized * constraints.maxWidth.toFloat()).coerceAtLeast(0f).toDp()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(ConsoleBorder)
            )
            Box(
                modifier = Modifier
                    .width(fillWidthDp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbX, 0) }
                    .size(thumbSizeDp)
                    .clip(CircleShape)
                    .background(accent)
                    .border(2.dp, ObsidianBg, CircleShape)
            )
        }
    }
}

@Composable
private fun VerticalEqFader(
    freqLabel: String,
    gainDb: Float,
    enabled: Boolean,
    directDragUnlocked: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestGain by rememberUpdatedState(gainDb)
    val latestOnGainChange by rememberUpdatedState(onGainChange)
    val haptic = LocalHapticFeedback.current
    val normalized = ((15f - gainDb) / 30f).coerceIn(0f, 1f)
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var dragAccumulatorDb by remember { mutableFloatStateOf(gainDb) }
    var isActivelyDragging by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (gainDb >= 0f) "+${gainDb.roundToInt()}" else "${gainDb.roundToInt()}",
            style = MaterialTheme.typography.labelSmall,
            color = when {
                isActivelyDragging -> DolbyCyan
                enabled -> WarmAmberSoft
                else -> SlateMuted
            }
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .width(34.dp)
                .padding(vertical = 8.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, directDragUnlocked) {
                    if (!enabled) return@pointerInput
                    if (directDragUnlocked) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragAccumulatorDb = latestGain
                                isActivelyDragging = true
                            },
                            onDragEnd = { isActivelyDragging = false },
                            onDragCancel = { isActivelyDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val deltaDb = -(dragAmount / trackHeightPx) * 30f
                                dragAccumulatorDb = (dragAccumulatorDb + deltaDb).coerceIn(-15f, 15f)
                                val snapped = (dragAccumulatorDb * 2f).roundToInt() / 2f
                                latestOnGainChange(snapped)
                            }
                        )
                    } else {
                        // Locked for safe page scrolling: long-press a band briefly to adjust it directly
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                dragAccumulatorDb = latestGain
                                isActivelyDragging = true
                            },
                            onDragEnd = { isActivelyDragging = false },
                            onDragCancel = { isActivelyDragging = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val deltaDb = -(dragAmount.y / trackHeightPx) * 30f
                                dragAccumulatorDb = (dragAccumulatorDb + deltaDb).coerceIn(-15f, 15f)
                                val snapped = (dragAccumulatorDb * 2f).roundToInt() / 2f
                                latestOnGainChange(snapped)
                            }
                        )
                    }
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (isActivelyDragging) DolbyCyan.copy(alpha = 0.6f) else ConsoleBorder)
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxPx = constraints.maxHeight.toFloat()
                val thumbSize = if (isActivelyDragging) 21.dp else 18.dp
                val yOffset = (normalized * (maxPx - 36f)).roundToInt().coerceAtLeast(0)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, yOffset) }
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(
                            when {
                                isActivelyDragging -> DolbyCyan
                                enabled -> WarmAmber
                                else -> SlateMuted
                            }
                        )
                        .border(2.dp, ObsidianBg, CircleShape)
                )
            }
        }

        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelSmall,
            color = SlateSecondary
        )
    }
}
