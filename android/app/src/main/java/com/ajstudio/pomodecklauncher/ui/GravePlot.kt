package com.ajstudio.pomodecklauncher.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** One grave seen from straight above: a soil bed, a soft shadow and a slightly raised stone slab. */
internal fun DrawScope.drawGraveSlab(size: Size, tl: Float, tr: Float, br: Float, bl: Float, seed: Int, carve: Boolean, bed: Boolean) {
    val u = 1.dp.toPx()
    val k = (seed and 0x7fffffff) % 5
    if (bed) {
        val m = 5 * u
        val bedPath = Path().apply {
            addRoundRect(RoundRect(-m, -m, size.width + m, size.height + m + u, CornerRadius(tl + m), CornerRadius(tr + m), CornerRadius(br + m), CornerRadius(bl + m)))
        }
        drawPath(bedPath, Color(0xFF080A0D))
        drawPath(bedPath, Color(0xFF1A1F26), style = Stroke(u))
    }
    val slab = Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(tl), CornerRadius(tr), CornerRadius(br), CornerRadius(bl)))
    }
    // The shadow falls down and a little right: the light is above and to the left.
    val shadow = Path().apply {
        addRoundRect(RoundRect(u, 2.5f * u, size.width + 2f * u, size.height + 3.5f * u, CornerRadius(tl), CornerRadius(tr), CornerRadius(br), CornerRadius(bl)))
    }
    drawPath(shadow, Color(0xCC000000))
    drawPath(slab, Brush.linearGradient(listOf(Color(0xFF2B323D), Color(0xFF1B2028)), Offset.Zero, Offset(size.width, size.height)))
    drawPath(slab, Brush.linearGradient(listOf(Color(0xFF515C6D), Color(0xFF2A313C)), Offset.Zero, Offset(size.width, size.height)), style = Stroke(u))
    // The carved edge, a hair inside the rim.
    val inset = 4.5f * u
    if (size.width > inset * 4 && size.height > inset * 4) {
        val carved = Path().apply {
            addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset,
                CornerRadius((tl - inset).coerceAtLeast(3 * u)), CornerRadius((tr - inset).coerceAtLeast(3 * u)),
                CornerRadius((br - inset).coerceAtLeast(3 * u)), CornerRadius((bl - inset).coerceAtLeast(3 * u))))
        }
        drawPath(carved, Color(0xFF12161B), style = Stroke(0.9f * u))
    }
    val w = size.width; val h = size.height
    // Each stone wears its own marks, so a row never repeats one picture.
    when (k) {
        0 -> { // moss in the lower corner
            drawCircle(Color(0xFF0E1A13).copy(alpha = 0.9f), w * 0.2f, Offset(w * 0.18f, h * 0.86f))
            drawCircle(Color(0xFF14261B).copy(alpha = 0.7f), w * 0.1f, Offset(w * 0.30f, h * 0.92f))
        }
        1 -> { // a hairline crack
            val c = Path().apply { moveTo(w * 0.80f, 0f); lineTo(w * 0.74f, 10 * u); lineTo(w * 0.80f, 17 * u); lineTo(w * 0.72f, 27 * u) }
            drawPath(c, Color(0xFF07090C), style = Stroke(1.1f * u))
        }
        2 -> { // a chipped corner
            val c = Path().apply { moveTo(w - 9 * u, 0f); lineTo(w, 0f); lineTo(w, 8 * u); close() }
            drawPath(c, Color(0xFF07090C))
        }
        3 -> { // lichen speck
            drawCircle(Color(0xFF1A2A1F).copy(alpha = 0.8f), 2.2f * u, Offset(w * 0.82f, h * 0.18f))
            drawCircle(Color(0xFF1A2A1F).copy(alpha = 0.6f), 1.5f * u, Offset(w * 0.76f, h * 0.24f))
        }
        else -> Unit
    }
    if (carve) {
        val c = Color(0xFF0B0E12)
        val s = Stroke(1.6f * u)
        when ((seed shr 5 and 0x7fffffff) % 3) {
            0 -> { // a cross
                drawLine(c, Offset(w / 2, 10 * u), Offset(w / 2, 28 * u), strokeWidth = 3 * u)
                drawLine(c, Offset(w / 2 - 6 * u, 16 * u), Offset(w / 2 + 6 * u, 16 * u), strokeWidth = 3 * u)
            }
            1 -> drawPath(Path().apply { moveTo(w / 2 - 7 * u, 28 * u); lineTo(w / 2 - 7 * u, 17 * u); arcTo(androidx.compose.ui.geometry.Rect(w / 2 - 7 * u, 10 * u, w / 2 + 7 * u, 24 * u), 180f, 180f, false); lineTo(w / 2 + 7 * u, 28 * u) }, c, style = s)
            else -> { // three short lines of worn text
                drawLine(c, Offset(w / 2 - 9 * u, 14 * u), Offset(w / 2 + 9 * u, 14 * u), strokeWidth = 1.6f * u)
                drawLine(c, Offset(w / 2 - 6 * u, 19 * u), Offset(w / 2 + 6 * u, 19 * u), strokeWidth = 1.6f * u)
                drawLine(c, Offset(w / 2 - 8 * u, 24 * u), Offset(w / 2 + 3 * u, 24 * u), strokeWidth = 1.6f * u)
            }
        }
    }
}

/** The plate behind an app icon on home: a grave slab seen from above. */
internal fun Modifier.gravePlot(seed: Int): Modifier = drawBehind {
    val r = 15.dp.toPx() + ((seed and 0x7fffffff) % 3) * 1.5f.dp.toPx()
    drawGraveSlab(size, r, r + ((seed shr 7 and 0x7fffffff) % 3) * 2.dp.toPx(), r, r, seed, carve = false, bed = true)
}
