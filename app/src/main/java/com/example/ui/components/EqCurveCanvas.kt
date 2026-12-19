package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ConsoleBorder
import com.example.ui.theme.ConsoleSurface
import com.example.ui.theme.DolbyCyan
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberSoft

@Composable
fun EqCurveCanvas(
    bandsDb: List<Float>,
    bassDb: Float,
    trebleDb: Float,
    eqEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val bassWeights = listOf(1.0f, 0.9f, 0.55f, 0.2f, 0f, 0f, 0f, 0f, 0f, 0f)
    val trebleWeights = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0.25f, 0.65f, 0.92f, 1.0f)

    val effective = List(10) { i ->
        val base = if (eqEnabled) bandsDb.getOrElse(i) { 0f } else 0f
        (base + bassDb * bassWeights[i] + trebleDb * trebleWeights[i]).coerceIn(-15f, 15f)
    }

    val shape = RoundedCornerShape(18.dp)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(shape)
            .background(ConsoleSurface)
            .border(1.dp, ConsoleBorder, shape)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        val w = size.width
        val h = size.height
        val zeroY = h / 2f

        // Horizontal dB grid lines (+12, +6, 0, -6, -12)
        val gridDbs = listOf(12f, 6f, 0f, -6f, -12f)
        gridDbs.forEach { db ->
            val y = zeroY - (db / 15f) * (h / 2f)
            val isZero = db == 0f
            drawLine(
                color = if (isZero) ConsoleBorder.copy(alpha = 0.9f) else ConsoleBorder.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (isZero) 1.5f else 1f,
                pathEffect = if (isZero) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
        }

        // Vertical frequency band ticks
        val points = effective.mapIndexed { idx, db ->
            val x = if (effective.size > 1) (idx.toFloat() / (effective.size - 1)) * w else w / 2f
            val y = (zeroY - (db / 15f) * (h * 0.46f)).coerceIn(4f, h - 4f)
            drawLine(
                color = ConsoleBorder.copy(alpha = 0.35f),
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1f
            )
            Offset(x, y)
        }

        if (points.size >= 2) {
            val curvePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 0 until points.lastIndex) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val midX = (p0.x + p1.x) / 2f
                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(curvePath)
                lineTo(points.last().x, zeroY)
                lineTo(points.first().x, zeroY)
                close()
            }

            val lineColor = if (eqEnabled) WarmAmber else Color.Gray
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.35f),
                        DolbyCyan.copy(alpha = 0.06f),
                        Color.Transparent
                    )
                )
            )
            drawPath(
                path = curvePath,
                brush = Brush.horizontalGradient(
                    colors = if (eqEnabled) listOf(WarmAmber, WarmAmberSoft, DolbyCyan) else listOf(Color.Gray, Color.Gray)
                ),
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )

            points.forEach { pt ->
                drawCircle(
                    color = if (eqEnabled) WarmAmberSoft else Color.Gray,
                    radius = 5.5f,
                    center = pt
                )
                drawCircle(
                    color = ConsoleSurface,
                    radius = 2.4f,
                    center = pt
                )
            }
        }
    }
}

@Composable
fun PresetSparkline(
    bandsDb: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val zeroY = h / 2f
        drawLine(
            color = ConsoleBorder.copy(alpha = 0.7f),
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1f
        )
        if (bandsDb.size >= 2) {
            val pts = bandsDb.mapIndexed { idx, db ->
                val x = (idx.toFloat() / (bandsDb.size - 1)) * w
                val y = (zeroY - (db / 10f) * (h * 0.42f)).coerceIn(2f, h - 2f)
                Offset(x, y)
            }
            val path = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val midX = (p0.x + p1.x) / 2f
                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                }
            }
            drawPath(
                path = path,
                color = if (isActive) WarmAmber else DolbyCyan.copy(alpha = 0.85f),
                style = Stroke(width = 2.6f, cap = StrokeCap.Round)
            )
        }
    }
}
