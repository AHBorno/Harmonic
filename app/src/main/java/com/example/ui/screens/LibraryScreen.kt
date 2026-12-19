package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.AudioTrack
import com.example.ui.components.LibraryFastScrollbar
import com.example.ui.components.TrackArtwork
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
import com.example.ui.theme.WarmAmberDim
import com.example.ui.theme.WarmAmberSoft

enum class LibrarySection(val label: String) {
    TRACKS("Tracks"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    GENRES("Genres")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    tracks: List<AudioTrack>,
    currentIndex: Int,
    isPlaying: Boolean,
    autoImportEnabled: Boolean,
    hasAudioPermission: Boolean,
    isScanningLibrary: Boolean,
    autoImportStatus: String,
    onToggleAutoImport: (Boolean) -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRescanDeviceMusic: () -> Unit,
    onPlayTrackAt: (Int) -> Unit,
    onLongPressTrack: (AudioTrack) -> Unit,
    onPickAudioFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var selectedSection by remember { mutableStateOf(LibrarySection.TRACKS) }
    var query by remember { mutableStateOf("") }
    var selectedArtistFilter by remember { mutableStateOf<String?>(null) }
    var selectedAlbumFilter by remember { mutableStateOf<String?>(null) }
    var selectedGenreFilter by remember { mutableStateOf<String?>(null) }

    val savedIndexedTracks = remember(tracks) {
        tracks.mapIndexed { idx, track -> idx to track }
    }
    val savedTracksOnly = tracks

    val artistsList = remember(savedTracksOnly, query) {
        savedTracksOnly.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .map { (artist, list) -> artist to list }
            .filter { (artist, list) ->
                query.isBlank() || artist.contains(query, true) || list.any { it.title.contains(query, true) }
            }
            .sortedBy { it.first.lowercase() }
    }

    val albumsList = remember(savedTracksOnly, query) {
        savedTracksOnly.groupBy { it.album.ifBlank { "Unknown Album" } }
            .map { (album, list) -> album to list }
            .filter { (album, list) ->
                query.isBlank() || album.contains(query, true) || list.any {
                    it.artist.contains(query, true) || it.title.contains(query, true)
                }
            }
            .sortedBy { it.first.lowercase() }
    }

    val genresList = remember(savedTracksOnly, query) {
        savedTracksOnly.groupBy { it.genre.ifBlank { "Uncategorized" } }
            .map { (genre, list) -> genre to list }
            .filter { (genre, _) -> query.isBlank() || genre.contains(query, true) }
            .sortedBy { it.first.lowercase() }
    }

    val filteredTracks = remember(savedIndexedTracks, query, selectedArtistFilter, selectedAlbumFilter, selectedGenreFilter) {
        savedIndexedTracks.filter { (_, t) ->
            val matchesQuery = query.isBlank() ||
                t.title.contains(query, true) ||
                t.artist.contains(query, true) ||
                t.album.contains(query, true) ||
                t.genre.contains(query, true)
            val matchesArtist = selectedArtistFilter == null || t.artist.equals(selectedArtistFilter, true)
            val matchesAlbum = selectedAlbumFilter == null || t.album.equals(selectedAlbumFilter, true)
            val matchesGenre = selectedGenreFilter == null || t.genre.equals(selectedGenreFilter, true)
            matchesQuery && matchesArtist && matchesAlbum && matchesGenre
        }
    }

    val listState = rememberLazyListState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 24.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("MUSIC LIBRARY", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                            Text("${savedTracksOnly.size} Tracks Ready", style = MaterialTheme.typography.headlineSmall, color = IvoryText)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hasAudioPermission) {
                                IconButton(
                                    onClick = onRequestAudioPermission,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ConsoleSurface)
                                        .border(1.dp, ConsoleBorder, RoundedCornerShape(14.dp))
                                        .testTag("grant_audio_permission_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = "Allow audio permission to scan device music",
                                        tint = WarmAmberSoft
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = onRescanDeviceMusic,
                                    enabled = !isScanningLibrary,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ConsoleSurface)
                                        .border(1.dp, ConsoleBorder, RoundedCornerShape(14.dp))
                                        .testTag("rescan_music_button")
                                ) {
                                    if (isScanningLibrary) {
                                        CircularProgressIndicator(
                                            color = EmeraldActive,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Rescan device music",
                                            tint = SlateSecondary
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = onPickAudioFiles,
                                colors = ButtonDefaults.buttonColors(containerColor = WarmAmber, contentColor = ObsidianBg),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("library_import_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Files")
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search songs, artists, albums, or genres...", color = SlateMuted) },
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
                            .testTag("library_search_input")
                    )
                }

                // Top Section Tabs (Tracks, Artists, Albums, Genres)
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(LibrarySection.entries) { sec ->
                            val selected = selectedSection == sec
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedSection = sec
                                    if (sec != LibrarySection.TRACKS) {
                                        selectedArtistFilter = null
                                        selectedAlbumFilter = null
                                        selectedGenreFilter = null
                                    }
                                },
                                label = { Text(sec.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = WarmAmberDim,
                                    selectedLabelColor = WarmAmberSoft,
                                    containerColor = ConsoleSurface,
                                    labelColor = SlateSecondary
                                ),
                                modifier = Modifier.testTag("library_section_${sec.name.lowercase()}")
                            )
                        }
                    }
                }

                // Active Filter Pill Bar if filtered
                if (selectedArtistFilter != null || selectedAlbumFilter != null || selectedGenreFilter != null) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ConsoleElevated)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append("Filtering by: ")
                                    selectedArtistFilter?.let { append("Artist: $it ") }
                                    selectedAlbumFilter?.let { append("Album: $it ") }
                                    selectedGenreFilter?.let { append("Genre: $it ") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = WarmAmberSoft
                            )
                            TextButton(
                                onClick = {
                                    selectedArtistFilter = null
                                    selectedAlbumFilter = null
                                    selectedGenreFilter = null
                                }
                            ) {
                                Text("Clear Filter", color = SlateSecondary)
                            }
                        }
                    }
                }

                when (selectedSection) {
                    LibrarySection.TRACKS -> {
                        if (filteredTracks.isEmpty()) {
                            item {
                                EmptyLibraryState(
                                    title = "No matching tracks",
                                    subtitle = "Tap + Add Files above or allow music scan to load your songs."
                                )
                            }
                        } else {
                            itemsIndexed(filteredTracks, key = { _, pair -> pair.second.id }) { _, (origIndex, track) ->
                                TrackRowItem(
                                    track = track,
                                    origIndex = origIndex,
                                    currentIndex = currentIndex,
                                    isPlaying = isPlaying,
                                    haptic = haptic,
                                    onPlayTrackAt = onPlayTrackAt,
                                    onLongPressTrack = onLongPressTrack
                                )
                            }
                        }
                    }

                    LibrarySection.ARTISTS -> {
                        if (artistsList.isEmpty()) {
                            item {
                                EmptyLibraryState(
                                    title = "No artists found",
                                    subtitle = "Import local audio or scan device music to browse by artist."
                                )
                            }
                        } else {
                            items(artistsList, key = { it.first }) { (artist, artistTracks) ->
                                GroupCardItem(
                                    title = artist,
                                    subtitle = "${artistTracks.size} track(s)",
                                    icon = Icons.Default.Person,
                                    accent = WarmAmber,
                                    artworkUriString = artistTracks.firstNotNullOfOrNull { it.artworkUriString },
                                    testTag = "artist_group_${artist.hashCode()}",
                                    onClick = {
                                        selectedArtistFilter = artist
                                        selectedSection = LibrarySection.TRACKS
                                    }
                                )
                            }
                        }
                    }

                    LibrarySection.ALBUMS -> {
                        if (albumsList.isEmpty()) {
                            item {
                                EmptyLibraryState(
                                    title = "No albums found",
                                    subtitle = "Import local music to browse your library by album."
                                )
                            }
                        } else {
                            items(albumsList, key = { it.first }) { (album, albumTracks) ->
                                GroupCardItem(
                                    title = album,
                                    subtitle = "${albumTracks.firstOrNull()?.artist ?: "Various"} · ${albumTracks.size} track(s)",
                                    icon = Icons.Default.Album,
                                    accent = DolbyCyan,
                                    artworkUriString = albumTracks.firstNotNullOfOrNull { it.artworkUriString },
                                    testTag = "album_group_${album.hashCode()}",
                                    onClick = {
                                        selectedAlbumFilter = album
                                        selectedSection = LibrarySection.TRACKS
                                    }
                                )
                            }
                        }
                    }

                    LibrarySection.GENRES -> {
                        if (genresList.isEmpty()) {
                            item {
                                EmptyLibraryState(
                                    title = "No genres found",
                                    subtitle = "Imported songs will be grouped automatically by genre."
                                )
                            }
                        } else {
                            items(genresList, key = { it.first }) { (genre, genreTracks) ->
                                GroupCardItem(
                                    title = genre,
                                    subtitle = "${genreTracks.size} track(s)",
                                    icon = Icons.Default.MusicNote,
                                    accent = EmeraldActive,
                                    artworkUriString = genreTracks.firstNotNullOfOrNull { it.artworkUriString },
                                    testTag = "genre_group_${genre.hashCode()}",
                                    onClick = {
                                        selectedGenreFilter = genre
                                        selectedSection = LibrarySection.TRACKS
                                    }
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(12.dp)) }
            }

            if (selectedSection == LibrarySection.TRACKS) {
                LibraryFastScrollbar(
                    listState = listState,
                    tracks = filteredTracks.map { it.second },
                    headerItemCount = 3,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 18.dp, horizontal = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowItem(
    track: AudioTrack,
    origIndex: Int,
    currentIndex: Int,
    isPlaying: Boolean,
    haptic: HapticFeedback,
    onPlayTrackAt: (Int) -> Unit,
    onLongPressTrack: (AudioTrack) -> Unit
) {
    val isCurrent = origIndex == currentIndex
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) ConsoleElevated else ConsoleSurface)
            .border(
                1.dp,
                if (isCurrent) WarmAmber.copy(alpha = 0.7f) else ConsoleBorder,
                RoundedCornerShape(16.dp)
            )
            .combinedClickable(
                onClick = { onPlayTrackAt(origIndex) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressTrack(track)
                }
            )
            .padding(12.dp)
            .testTag("library_track_${origIndex}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(
            track = track,
            contentDescription = "Track artwork",
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isCurrent && isPlaying) {
                    Icon(Icons.Default.GraphicEq, contentDescription = "Now playing", tint = WarmAmber, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = track.title,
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
            }
            Text(
                text = "${track.artist} · ${track.album}",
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
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = if (track.durationMs > 0L) formatDuration(track.durationMs) else "--:--",
            style = MonoReadoutStyle,
            color = if (isCurrent) WarmAmber else SlateMuted,
            modifier = Modifier.padding(end = 4.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupCardItem(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    artworkUriString: String? = null,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ConsoleSurface)
            .border(1.dp, ConsoleBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.15f))
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (artworkUriString != null) {
                AsyncImage(
                    model = artworkUriString,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = IvoryText,
                maxLines = 1,
                modifier = Modifier.basicMarquee(
                    iterations = Int.MAX_VALUE,
                    repeatDelayMillis = 1600,
                    initialDelayMillis = 1000,
                    velocity = 34.dp
                )
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SlateSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyLibraryState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.MusicNote, contentDescription = null, tint = SlateMuted, modifier = Modifier.size(42.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = SlateSecondary)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = SlateMuted, textAlign = TextAlign.Center)
    }
}
