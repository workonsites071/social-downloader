package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun SpeedGraph(
    samplesMbps: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        val w = size.width
        val h = size.height
        val padTop = 6f
        val padBottom = 4f
        val drawH = (h - padTop - padBottom).coerceAtLeast(1f)

        // Subtle horizontal telemetry guide lines
        for (i in 1..2) {
            val y = padTop + (drawH * i / 3f)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
        }

        if (samplesMbps.size < 2) {
            val baseY = h - padBottom
            drawLine(
                color = lineColor.copy(alpha = 0.35f),
                start = Offset(0f, baseY),
                end = Offset(w, baseY),
                strokeWidth = 2f
            )
            return@Canvas
        }

        val maxVal = (samplesMbps.maxOrNull() ?: 1f).coerceAtLeast(1f) * 1.15f
        val stepX = w / (samplesMbps.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        samplesMbps.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = padTop + drawH * (1f - normalized)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                val prevX = (idx - 1) * stepX
                val prevNorm = (samplesMbps[idx - 1] / maxVal).coerceIn(0f, 1f)
                val prevY = padTop + drawH * (1f - prevNorm)
                val cx = (prevX + x) / 2f
                linePath.cubicTo(cx, prevY, cx, y, x, y)
                fillPath.cubicTo(cx, prevY, cx, y, x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.32f),
                    lineColor.copy(alpha = 0.02f)
                )
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Glowing live dot on right edge
        val lastNorm = (samplesMbps.last() / maxVal).coerceIn(0f, 1f)
        val lastY = padTop + drawH * (1f - lastNorm)
        drawCircle(color = lineColor.copy(alpha = 0.3f), radius = 10f, center = Offset(w, lastY))
        drawCircle(color = lineColor, radius = 4.5f, center = Offset(w, lastY))
    }
}
