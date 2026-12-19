package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AudioTrack

@Composable
fun TrackArtwork(
    track: AudioTrack?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val fallbackRes = track?.artworkResId ?: R.drawable.img_album_obsidian_waves
    val artUri = track?.artworkUriString
    if (artUri != null) {
        val fallbackPainter = painterResource(id = fallbackRes)
        AsyncImage(
            model = artUri,
            contentDescription = contentDescription,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Image(
            painter = painterResource(id = fallbackRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}
