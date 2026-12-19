package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.model.AudioTrack
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun LibraryFastScrollbar(
    listState: LazyListState,
    tracks: List<AudioTrack>,
    headerItemCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val totalCount = headerItemCount + tracks.size
    if (totalCount <= 0) return
    val coroutineScope = rememberCoroutineScope()
    Box(
        modifier = modifier
            .width(28.dp)
            .fillMaxHeight()
            .pointerInput(totalCount) {
                detectVerticalDragGestures { change, _ ->
                    val yFraction = (change.position.y / size.height).coerceIn(0f, 1f)
                    val targetIndex = (yFraction * (totalCount - 1)).roundToInt()
                    coroutineScope.launch {
                        listState.scrollToItem(targetIndex)
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(4.dp)
                .fillMaxHeight()
                .background(WarmAmber.copy(alpha = 0.2f), RoundedCornerShape(2.dp))
        )
    }
}
