package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.DownloadStatus
import com.example.ui.theme.PulseAmber
import com.example.ui.theme.PulseCobalt
import com.example.ui.theme.PulseEmerald
import com.example.ui.theme.PulseRose

@Composable
fun SegmentedProgressBar(
    segmentFractions: List<Float>,
    overallFraction: Float,
    status: DownloadStatus,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeStart = MaterialTheme.colorScheme.primary
    val activeEnd = PulseCobalt
    val accentColor = when (status) {
        DownloadStatus.COMPLETED -> PulseEmerald
        DownloadStatus.PAUSED -> PulseAmber
        DownloadStatus.FAILED -> PulseRose
        DownloadStatus.MERGING -> PulseEmerald
        else -> activeStart
    }

    val isIndeterminate = status == DownloadStatus.ANALYZING ||
        status == DownloadStatus.MERGING ||
        (status == DownloadStatus.DOWNLOADING && overallFraction <= 0f)

    val shimmerOffset by rememberInfiniteTransition(label = "pulse_bar").animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(9.dp)
    ) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(h / 2f, h / 2f)

        if (isIndeterminate) {
            drawRoundRect(color = trackColor, cornerRadius = r)
            val barW = w * 0.34f
            val x = (w * shimmerOffset - barW / 2f).coerceIn(0f, w)
            val drawW = barW.coerceAtMost(w - x)
            if (drawW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(accentColor, activeEnd)),
                    topLeft = Offset(x, 0f),
                    size = Size(drawW, h),
                    cornerRadius = r
                )
            }
            return@Canvas
        }

        val count = segmentFractions.size.coerceAtLeast(1)
        if (count == 1 || status == DownloadStatus.COMPLETED) {
            drawRoundRect(color = trackColor, cornerRadius = r)
            val fill = if (status == DownloadStatus.COMPLETED) 1f else overallFraction.coerceIn(0f, 1f)
            if (fill > 0f) {
                val brush = if (status == DownloadStatus.DOWNLOADING) {
                    Brush.horizontalGradient(listOf(activeStart, activeEnd))
                } else {
                    Brush.horizontalGradient(listOf(accentColor, accentColor))
                }
                drawRoundRect(
                    brush = brush,
                    size = Size(w * fill, h),
                    cornerRadius = r
                )
            }
        } else {
            // IDM-style parallel segmented track: one bar cell per concurrent thread!
            val gap = 3.dp.toPx()
            val totalGap = gap * (count - 1)
            val segW = ((w - totalGap) / count).coerceAtLeast(2f)
            val cellR = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            segmentFractions.forEachIndexed { idx, frac ->
                val x = idx * (segW + gap)
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(segW, h),
                    cornerRadius = cellR
                )
                val clamped = frac.coerceIn(0f, 1f)
                if (clamped > 0f) {
                    val segColor: Color = when {
                        clamped >= 0.999f && status == DownloadStatus.DOWNLOADING -> PulseEmerald
                        status == DownloadStatus.DOWNLOADING -> if (idx % 2 == 0) activeStart else activeEnd.copy(alpha = 0.95f)
                        else -> accentColor
                    }
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(x, 0f),
                        size = Size(segW * clamped, h),
                        cornerRadius = cellR
                    )
                }
            }
        }
    }
}
