package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.audio.SystemToneType
import com.example.model.AudioTrack
import com.example.ui.screens.formatDuration
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleElevated
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DolbyCyan
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.IvoryText
import com.example.ui.theme.MonoReadoutStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberSoft

private enum class SongSubDialog {
    MENU,
    RENAME,
    SET_AS,
    DETAILS,
    DELETE_CONFIRM
}

@Composable
fun SongHoldPopupHost(
    track: AudioTrack?,
    onDismiss: () -> Unit,
    onPlayNow: (AudioTrack) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onRenameTrack: (AudioTrack, String, String) -> Unit,
    onSetAsTone: (AudioTrack, SystemToneType) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onRemoveFromLibrary: (AudioTrack) -> Unit,
    onDeleteFromDevice: (AudioTrack) -> Unit
) {
    if (track == null) return

    var activeStep by remember(track.id) { mutableStateOf(SongSubDialog.MENU) }
    var renameTitle by remember(track.id) { mutableStateOf(track.title) }
    var renameArtist by remember(track.id) { mutableStateOf(track.artist) }

    when (activeStep) {
        SongSubDialog.MENU -> {
            Dialog(onDismissRequest = onDismiss) {
                Surface(
                    color = ConsoleElevated,
                    shape = RoundedCornerShape(22.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ConsoleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_options_popup")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                track = track,
                                contentDescription = "Song artwork",
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IvoryText,
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee(
                                        iterations = Int.MAX_VALUE,
                                        repeatDelayMillis = 1500,
                                        initialDelayMillis = 900,
                                        velocity = 34.dp
                                    )
                                )
                                Text(
                                    text = "${track.artist} · ${track.album}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee(
                                        iterations = Int.MAX_VALUE,
                                        repeatDelayMillis = 1500,
                                        initialDelayMillis = 900,
                                        velocity = 34.dp
                                    )
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (track.durationMs > 0L) formatDuration(track.durationMs) else "--:--",
                                style = MonoReadoutStyle,
                                color = WarmAmber
                            )
                        }

                        HorizontalDivider(
                            color = ConsoleBorder,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )

                        PopupActionRow(
                            icon = Icons.Default.PlayArrow,
                            label = "Play Now",
                            tint = WarmAmber,
                            testTag = "song_action_play_now",
                            onClick = {
                                onDismiss()
                                onPlayNow(track)
                            }
                        )
                        PopupActionRow(
                            icon = Icons.Default.QueueMusic,
                            label = "Play Next",
                            tint = EmeraldActive,
                            testTag = "song_action_play_next",
                            onClick = {
                                onDismiss()
                                onPlayNext(track)
                            }
                        )
                        PopupActionRow(
                            icon = Icons.Default.DriveFileRenameOutline,
                            label = "Rename",
                            tint = IvoryText,
                            testTag = "song_action_rename",
                            onClick = { activeStep = SongSubDialog.RENAME }
                        )
                        PopupActionRow(
                            icon = Icons.Default.NotificationsActive,
                            label = "Set as...",
                            subtitle = "Ringtone, Notification or Alarm",
                            tint = DolbyCyan,
                            testTag = "song_action_set_as",
                            onClick = { activeStep = SongSubDialog.SET_AS }
                        )
                        PopupActionRow(
                            icon = Icons.Default.Share,
                            label = "Share Song",
                            tint = WarmAmberSoft,
                            testTag = "song_action_share",
                            onClick = {
                                onDismiss()
                                onShareTrack(track)
                            }
                        )
                        PopupActionRow(
                            icon = Icons.Default.Info,
                            label = "Song Details",
                            tint = SlateSecondary,
                            testTag = "song_action_details",
                            onClick = { activeStep = SongSubDialog.DETAILS }
                        )
                        PopupActionRow(
                            icon = Icons.Default.DeleteOutline,
                            label = if (track.isBuiltIn) "Hide from Library" else "Delete",
                            tint = CoralAlert,
                            testTag = "song_action_delete",
                            onClick = { activeStep = SongSubDialog.DELETE_CONFIRM }
                        )
                    }
                }
            }
        }

        SongSubDialog.RENAME -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ConsoleElevated,
                title = { Text("Rename Song", color = IvoryText) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = renameTitle,
                            onValueChange = { renameTitle = it },
                            label = { Text("Song Title") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = WarmAmber,
                                unfocusedBorderColor = ConsoleBorder,
                                focusedTextColor = IvoryText,
                                unfocusedTextColor = IvoryText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rename_song_title_input")
                        )
                        OutlinedTextField(
                            value = renameArtist,
                            onValueChange = { renameArtist = it },
                            label = { Text("Artist Name") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DolbyCyan,
                                unfocusedBorderColor = ConsoleBorder,
                                focusedTextColor = IvoryText,
                                unfocusedTextColor = IvoryText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rename_song_artist_input")
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = renameTitle.isNotBlank(),
                        onClick = {
                            onRenameTrack(track, renameTitle, renameArtist)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("confirm_rename_song_button")
                    ) {
                        Text("Save", color = if (renameTitle.isNotBlank()) WarmAmber else SlateMuted)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeStep = SongSubDialog.MENU }) {
                        Text("Back", color = SlateSecondary)
                    }
                }
            )
        }

        SongSubDialog.SET_AS -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ConsoleElevated,
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("SET TRACK AS", style = MaterialTheme.typography.labelMedium, color = DolbyCyan)
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = IvoryText,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 1500,
                                initialDelayMillis = 900,
                                velocity = 34.dp
                            )
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PopupActionRow(
                            icon = Icons.Default.PhoneAndroid,
                            label = "Phone Ringtone",
                            tint = WarmAmber,
                            testTag = "set_as_ringtone_button",
                            onClick = {
                                onDismiss()
                                onSetAsTone(track, SystemToneType.RINGTONE)
                            }
                        )
                        PopupActionRow(
                            icon = Icons.Default.NotificationsActive,
                            label = "Notification Sound",
                            tint = DolbyCyan,
                            testTag = "set_as_notification_button",
                            onClick = {
                                onDismiss()
                                onSetAsTone(track, SystemToneType.NOTIFICATION)
                            }
                        )
                        PopupActionRow(
                            icon = Icons.Default.Alarm,
                            label = "Alarm Tone",
                            tint = EmeraldActive,
                            testTag = "set_as_alarm_button",
                            onClick = {
                                onDismiss()
                                onSetAsTone(track, SystemToneType.ALARM)
                            }
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { activeStep = SongSubDialog.MENU }) {
                        Text("Back", color = SlateSecondary)
                    }
                }
            )
        }

        SongSubDialog.DETAILS -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ConsoleElevated,
                title = { Text("Song Details", color = IvoryText) },
                text = {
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
                            DetailRow("Title", track.title)
                            DetailRow("Artist", track.artist)
                            DetailRow("Album", track.album)
                            if (track.genre.isNotBlank()) {
                                DetailRow("Genre", track.genre)
                            }
                            DetailRow(
                                "Duration",
                                if (track.durationMs > 0L) formatDuration(track.durationMs) else "--:--"
                            )
                            DetailRow("Audio", track.sampleRateLabel)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = WarmAmber)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeStep = SongSubDialog.MENU }) {
                        Text("Back", color = SlateSecondary)
                    }
                }
            )
        }

        SongSubDialog.DELETE_CONFIRM -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ConsoleElevated,
                title = {
                    Text(
                        text = if (track.isBuiltIn) "Hide Reference Track?" else "Delete Song?",
                        color = IvoryText
                    )
                },
                text = {
                    Text(
                        text = when {
                            track.isBuiltIn -> "Remove \"${track.title}\" from your library list? The bundled audio stays safe."
                            track.isAutoImported -> "Choose whether to remove \"${track.title}\" only from Harmonic or delete the audio file from your phone storage."
                            else -> "Remove \"${track.title}\" from your Harmonic library?"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (track.isAutoImported && track.uriString.startsWith("content://media/")) {
                            TextButton(
                                onClick = {
                                    onDismiss()
                                    onDeleteFromDevice(track)
                                },
                                modifier = Modifier.testTag("confirm_delete_device_button")
                            ) {
                                Text("Delete File", color = CoralAlert)
                            }
                        }
                        TextButton(
                            onClick = {
                                onDismiss()
                                onRemoveFromLibrary(track)
                            },
                            modifier = Modifier.testTag("confirm_remove_library_button")
                        ) {
                            Text(
                                text = if (track.isAutoImported) "Hide in App" else "Remove",
                                color = if (track.isAutoImported) WarmAmber else CoralAlert
                            )
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeStep = SongSubDialog.MENU }) {
                        Text("Cancel", color = SlateSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun PopupActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ConsoleSurface)
            .border(1.dp, ConsoleBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = IvoryText
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = SlateMuted)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = IvoryText)
    }
}
