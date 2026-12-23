package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PlatformLogo(
    portalId: String,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 2f

        when (portalId.lowercase()) {
            "youtube" -> {
                // Iconic red rounded rectangle + white play triangle
                val rectW = w * 0.92f
                val rectH = h * 0.66f
                val left = (w - rectW) / 2f
                val top = (h - rectH) / 2f
                drawRoundRect(
                    color = Color(0xFFFF0033),
                    topLeft = Offset(left, top),
                    size = Size(rectW, rectH),
                    cornerRadius = CornerRadius(rectH * 0.28f, rectH * 0.28f)
                )
                val tri = Path().apply {
                    moveTo(cx - rectW * 0.12f, cy - rectH * 0.24f)
                    lineTo(cx + rectW * 0.19f, cy)
                    lineTo(cx - rectW * 0.12f, cy + rectH * 0.24f)
                    close()
                }
                drawPath(tri, color = Color.White)
            }

            "instagram" -> {
                // Sunset gradient rounded square + white camera outline + lens + dot
                val pad = w * 0.06f
                val boxSize = w - pad * 2f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFEDA75),
                            Color(0xFFFA7E1E),
                            Color(0xFFD62976),
                            Color(0xFF962FBF),
                            Color(0xFF4F5BD5)
                        ),
                        start = Offset(pad, h - pad),
                        end = Offset(w - pad, pad)
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.28f, boxSize * 0.28f)
                )
                val stroke = boxSize * 0.08f
                val innerPad = w * 0.23f
                val innerSize = w - innerPad * 2f
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(innerPad, innerPad),
                    size = Size(innerSize, innerSize),
                    cornerRadius = CornerRadius(innerSize * 0.28f, innerSize * 0.28f),
                    style = Stroke(width = stroke)
                )
                drawCircle(
                    color = Color.White,
                    radius = innerSize * 0.23f,
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke)
                )
                drawCircle(
                    color = Color.White,
                    radius = stroke * 0.68f,
                    center = Offset(cx + innerSize * 0.27f, cy - innerSize * 0.27f)
                )
            }

            "tiktok" -> {
                // Dark rounded badge + cyan/magenta offset music note
                val pad = w * 0.05f
                val boxSize = w - pad * 2f
                drawRoundRect(
                    color = Color(0xFF0A0A0D),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.26f, boxSize * 0.26f)
                )
                drawRoundRect(
                    color = Color(0xFF272730),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.26f, boxSize * 0.26f),
                    style = Stroke(width = 1.5f)
                )

                fun drawNote(dx: Float, dy: Float, color: Color) {
                    val stemX = cx + w * 0.02f + dx
                    val strokeW = w * 0.11f
                    // Stem
                    drawLine(
                        color = color,
                        start = Offset(stemX, cy - h * 0.24f + dy),
                        end = Offset(stemX, cy + h * 0.16f + dy),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                    // Top right flag hook
                    val flag = Path().apply {
                        moveTo(stemX, cy - h * 0.22f + dy)
                        quadraticTo(
                            stemX + w * 0.05f, cy - h * 0.08f + dy,
                            stemX + w * 0.2f, cy - h * 0.08f + dy
                        )
                    }
                    drawPath(
                        flag,
                        color = color,
                        style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round)
                    )
                    // Bottom loop
                    drawCircle(
                        color = color,
                        radius = w * 0.13f,
                        center = Offset(stemX - w * 0.12f, cy + h * 0.14f + dy),
                        style = Stroke(width = strokeW * 0.88f)
                    )
                }

                drawNote(-w * 0.032f, -h * 0.02f, Color(0xFF00F2EA))
                drawNote(w * 0.032f, h * 0.02f, Color(0xFFFF0050))
                drawNote(0f, 0f, Color.White)
            }

            "facebook" -> {
                // Iconic blue circle + bold white lowercase 'f'
                drawCircle(color = Color(0xFF1877F2), radius = r * 0.94f, center = Offset(cx, cy))
                val measured = textMeasurer.measure(
                    text = "f",
                    style = TextStyle(
                        color = Color.White,
                        fontSize = (w * 0.62f / density).sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
                drawText(
                    measured,
                    topLeft = Offset(
                        cx - measured.size.width / 2f + w * 0.04f,
                        h - measured.size.height * 0.9f
                    )
                )
            }

            "x" -> {
                // Crisp black/slate badge + sharp geometric X glyph
                val pad = w * 0.05f
                val boxSize = w - pad * 2f
                drawRoundRect(
                    color = Color(0xFF0E1117),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.26f, boxSize * 0.26f)
                )
                drawRoundRect(
                    color = Color(0xFF3A4252),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.26f, boxSize * 0.26f),
                    style = Stroke(width = 1.6f)
                )
                val sw = w * 0.085f
                val d = w * 0.24f
                // Left-top to right-bottom thick band
                val band = Path().apply {
                    moveTo(cx - d, cy - d)
                    lineTo(cx - d + w * 0.14f, cy - d)
                    lineTo(cx + d, cy + d)
                    lineTo(cx + d - w * 0.14f, cy + d)
                    close()
                }
                drawPath(band, color = Color.White)
                // Right-top to left-bottom crisp slash
                drawLine(
                    color = Color.White,
                    start = Offset(cx + d * 0.92f, cy - d),
                    end = Offset(cx - d * 0.92f, cy + d),
                    strokeWidth = sw * 0.72f,
                    cap = StrokeCap.Square
                )
            }

            "reddit" -> {
                // Iconic orange-red circle + white round head, ears, eyes, smile & antenna
                drawCircle(color = Color(0xFFFF4500), radius = r * 0.94f, center = Offset(cx, cy))
                // Antenna
                drawLine(
                    color = Color.White,
                    start = Offset(cx, cy - h * 0.13f),
                    end = Offset(cx + w * 0.07f, cy - h * 0.28f),
                    strokeWidth = w * 0.045f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White,
                    start = Offset(cx + w * 0.07f, cy - h * 0.28f),
                    end = Offset(cx + w * 0.19f, cy - h * 0.23f),
                    strokeWidth = w * 0.045f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White,
                    radius = w * 0.065f,
                    center = Offset(cx + w * 0.21f, cy - h * 0.22f)
                )
                // Ears
                drawCircle(Color.White, radius = w * 0.085f, center = Offset(cx - w * 0.27f, cy + h * 0.02f))
                drawCircle(Color.White, radius = w * 0.085f, center = Offset(cx + w * 0.27f, cy + h * 0.02f))
                // Face oval
                drawOval(
                    color = Color.White,
                    topLeft = Offset(cx - w * 0.28f, cy - h * 0.14f),
                    size = Size(w * 0.56f, h * 0.40f)
                )
                // Eyes
                drawCircle(Color(0xFFFF4500), radius = w * 0.055f, center = Offset(cx - w * 0.11f, cy + h * 0.03f))
                drawCircle(Color(0xFFFF4500), radius = w * 0.055f, center = Offset(cx + w * 0.11f, cy + h * 0.03f))
                // Smile
                val smile = Path().apply {
                    moveTo(cx - w * 0.11f, cy + h * 0.15f)
                    quadraticTo(cx, cy + h * 0.23f, cx + w * 0.11f, cy + h * 0.15f)
                }
                drawPath(
                    smile,
                    color = Color(0xFFFF4500),
                    style = Stroke(width = w * 0.04f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            "dailymotion" -> {
                // Iconic bold deep-blue square + white geometric lowercase 'd'
                val pad = w * 0.05f
                val boxSize = w - pad * 2f
                drawRoundRect(
                    color = Color(0xFF0066DC),
                    topLeft = Offset(pad, pad),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(boxSize * 0.26f, boxSize * 0.26f)
                )
                val measured = textMeasurer.measure(
                    text = "d",
                    style = TextStyle(
                        color = Color.White,
                        fontSize = (w * 0.56f / density).sp,
                        fontWeight = FontWeight.Black
                    )
                )
                drawText(
                    measured,
                    topLeft = Offset(
                        cx - measured.size.width / 2f,
                        cy - measured.size.height / 2f - h * 0.03f
                    )
                )
            }

            "pinterest" -> {
                // Iconic crimson circle + bold stylized white 'P'
                drawCircle(color = Color(0xFFE60023), radius = r * 0.94f, center = Offset(cx, cy))
                val measured = textMeasurer.measure(
                    text = "P",
                    style = TextStyle(
                        color = Color.White,
                        fontSize = (w * 0.54f / density).sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
                drawText(
                    measured,
                    topLeft = Offset(
                        cx - measured.size.width / 2f - w * 0.01f,
                        cy - measured.size.height / 2f + h * 0.02f
                    )
                )
            }

            else -> {
                drawCircle(color = Color(0xFF2563EB), radius = r * 0.9f, center = Offset(cx, cy))
            }
        }
    }
}
