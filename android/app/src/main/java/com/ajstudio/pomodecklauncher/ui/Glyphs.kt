package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import com.ajstudio.pomodecklauncher.domain.QuickId
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ajstudio.pomodecklauncher.data.Essential

/**
 * The quick button glyphs, drawn on one 24 unit grid with the same round 2 unit stroke and no fills,
 * so they read as one set: a magnifier for Search, three sliders for Deck, a speech bubble for Ask.
 */
@Composable
fun QuickGlyph(id: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        when (id) {
            Essential.SEARCH -> {
                drawCircle(tint, 7f * u, p(10.5f, 10.5f), style = stroke)
                drawLine(tint, p(15.8f, 15.8f), p(21f, 21f), 2f * u, StrokeCap.Round)
            }
            Essential.DECK -> {
                for ((y, k) in listOf(6f to 8f, 12f to 15f, 18f to 10f)) {
                    drawLine(tint, p(3.5f, y), p(20.5f, y), 2f * u, StrokeCap.Round)
                    drawCircle(Color(0xFF141922), 2.6f * u, p(k, y))
                    drawCircle(tint, 2.6f * u, p(k, y), style = stroke)
                }
            }
            else -> {
                val bubble = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(p(3f, 4f).x, p(3f, 4f).y, p(21f, 17f).x, p(21f, 17f).y, CornerRadius(5f * u)))
                }
                drawPath(bubble, tint, style = stroke)
                val tail = Path().apply { moveTo(8f * u, 17f * u); lineTo(8f * u, 21f * u); lineTo(12.5f * u, 17f * u) }
                drawPath(tail, tint, style = stroke)
                drawLine(tint, p(8.5f, 10.5f), p(8.6f, 10.5f), 2.4f * u, StrokeCap.Round)
                drawLine(tint, p(12f, 10.5f), p(12.1f, 10.5f), 2.4f * u, StrokeCap.Round)
                drawLine(tint, p(15.5f, 10.5f), p(15.6f, 10.5f), 2.4f * u, StrokeCap.Round)
            }
        }
    }
}

/**
 * One glyph per quick menu item, same 24 unit grid, same round 2 unit stroke and no fills as [QuickGlyph]. One colour: [tint].
 */
@Composable
fun QuickItemGlyph(id: QuickId, tint: Color, modifier: Modifier = Modifier) {
    when (id) {
        QuickId.CHAT -> QuickGlyph("chat", tint, modifier)
        QuickId.SETTINGS -> QuickGlyph(Essential.DECK, tint, modifier)
        else -> Canvas(modifier) {
            val u = size.minDimension / 24f
            val stroke = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun p(x: Float, y: Float) = Offset(x * u, y * u)
            when (id) {
                QuickId.TALK -> {
                    drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p(9f, 3f).x, p(9f, 3f).y, p(15f, 14f).x, p(15f, 14f).y, CornerRadius(3f * u))) }, tint, style = stroke)
                    drawPath(Path().apply { moveTo(5.5f * u, 11f * u); quadraticTo(5.5f * u, 18f * u, 12f * u, 18f * u); quadraticTo(18.5f * u, 18f * u, 18.5f * u, 11f * u) }, tint, style = stroke)
                    drawLine(tint, p(12f, 18f), p(12f, 21f), 2f * u, StrokeCap.Round)
                }
                QuickId.FOCUS -> {
                    drawCircle(tint, 9f * u, p(12f, 12f), style = stroke)
                    drawCircle(tint, 4.5f * u, p(12f, 12f), style = stroke)
                    drawCircle(tint, 0.6f * u, p(12f, 12f), style = stroke)
                }
                QuickId.QUIET -> {
                    val a = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p(4f, 3f), p(20f, 19f))) }
                    val b = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p(9f, 1f), p(25f, 17f))) }
                    drawPath(Path.combine(PathOperation.Difference, a, b), tint, style = stroke)
                }
                QuickId.ON_TOP -> {
                    drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p(8f, 3.5f).x, p(8f, 3.5f).y, p(20.5f, 14f).x, p(20.5f, 14f).y, CornerRadius(3f * u))) }, tint, style = stroke)
                    drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p(3.5f, 9.5f).x, p(3.5f, 9.5f).y, p(16f, 20.5f).x, p(16f, 20.5f).y, CornerRadius(3f * u))) }, tint, style = stroke)
                }
                QuickId.BREAK, QuickId.COOL -> { // two bars: a pause
                    drawLine(tint, p(9f, 5f), p(9f, 19f), 2f * u, StrokeCap.Round)
                    drawLine(tint, p(15f, 5f), p(15f, 19f), 2f * u, StrokeCap.Round)
                }
                else -> { // HIDE_TODAY: an eye with a slash
                    drawPath(Path().apply { moveTo(2f * u, 12f * u); quadraticTo(12f * u, 3f * u, 22f * u, 12f * u); quadraticTo(12f * u, 21f * u, 2f * u, 12f * u) }, tint, style = stroke)
                    drawCircle(tint, 3f * u, p(12f, 12f), style = stroke)
                    drawLine(tint, p(4.5f, 19.5f), p(19.5f, 4.5f), 2f * u, StrokeCap.Round)
                }
            }
        }
    }
}