package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import com.ajstudio.pomodecklauncher.domain.Graveyard
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Glow = Color(0xFF05EC8C)
private val StoneLight = Color(0xFF232931)
private val StoneDark = Color(0xFF12161C)
private val Seam = Color(0xFF0A0D11)
private val Edge = Color(0xFF2C333C)

/**
 * A broken clock tower lying on its side in the grass, beside the time on home.
 * Its clock still shows the real time. A green lamp behind the face glows dim and now and then stutters bright,
 * and a thin fog drifts across it. It only moves while [animate] and home is on screen; otherwise one still frame.
 * Drawing only: it takes no touch and says nothing to TalkBack, so the time beside it stays the thing read out.
 */
@Composable
fun FallenClockTower(hour: Int, minute: Int, animate: Boolean, modifier: Modifier = Modifier) {
    val covered by HomeCover.covered.collectAsState()
    val time = rememberSceneTime(animate && !covered, still = 3f, frameMs = 50L)
    Canvas(modifier.graphicsLayer()) {
        val t = time.value
        drawTower(t, if (animate) Graveyard.towerFlash(t) else 0.3f, hour, minute, animate)
    }
}

private fun DrawScope.drawTower(t: Float, flash: Float, hour: Int, minute: Int, moving: Boolean) {
    val w = size.width; val h = size.height
    val d = density
    val groundY = h * 0.80f

    // The ground it fell on: a low dark mound, a little lighter at its crest.
    drawOval(Brush.verticalGradient(listOf(Color(0xFF0E1216), Color(0xFF050608)), groundY - 6 * d, groundY + 14 * d),
        Offset(w * 0.02f, groundY - 6 * d), Size(w * 0.96f, 22 * d))

    // Light from the lamp, spilled on the ground under the clock.
    val clockAt = Offset(w * 0.70f, h * 0.55f)
    drawOval(Brush.radialGradient(listOf(Glow.copy(alpha = 0.22f * flash), Color.Transparent), Offset(clockAt.x, groundY), w * 0.30f),
        Offset(clockAt.x - w * 0.30f, groundY - 10 * d), Size(w * 0.60f, 22 * d))

    // Rubble that broke off the base.
    rubble(w * 0.12f, groundY - 3 * d, 5.5f * d, 20f)
    rubble(w * 0.20f, groundY - 1 * d, 3.8f * d, -15f)
    rubble(w * 0.06f, groundY + 1 * d, 3.0f * d, 40f)
    rubble(w * 0.90f, groundY + 1 * d, 2.6f * d, 10f)

    val len = w * 0.70f
    val thick = h * 0.30f
    // Lying on its side, the base propped on rubble and the roof resting in the grass.
    translate(w * 0.13f, h * 0.50f) {
        rotate(8f, Offset.Zero) { towerBody(len, thick, flash, hour, minute) }
    }

    // A pale glow round the face, the brightest thing in the corner. Drawn last so it sits over the stone.
    val r = w * 0.20f
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.55f * flash), Glow.copy(alpha = 0.10f * flash), Color.Transparent), clockAt, r), r, clockAt)

    // Fog: three soft banks, very faint, drifting slowly sideways.
    fogBank(w * 0.30f + (if (moving) sin(t * 0.09f) * 10 * d else 0f), groundY - 4 * d, w * 0.42f, 9 * d, 0.07f)
    fogBank(w * 0.72f + (if (moving) sin(t * 0.07f + 2f) * 12 * d else 0f), groundY + 2 * d, w * 0.38f, 8 * d, 0.06f)
    fogBank(w * 0.50f + (if (moving) sin(t * 0.05f + 4f) * 14 * d else 0f), groundY - 16 * d, w * 0.30f, 6 * d, 0.035f)
}

/** The tower in its own frame: x runs from the broken base (0) to the tip of the roof ([len]); y across its width. */
private fun DrawScope.towerBody(len: Float, thick: Float, flash: Float, hour: Int, minute: Int) {
    val d = density
    val half = thick / 2
    val shaftEnd = len * 0.60f
    val clockEnd = len * 0.84f
    val ch = half * 1.18f // the clock storey is a little wider than the shaft

    // Shadow on the grass.
    drawRoundRect(Color(0x99000000), Offset(4 * d, -half + 5 * d), Size(clockEnd - 2 * d, thick), CornerRadius(2 * d))

    // Shaft, with a broken, jagged base.
    val shaft = Path().apply {
        moveTo(3 * d, -half); lineTo(shaftEnd, -half); lineTo(shaftEnd, half); lineTo(4 * d, half)
        lineTo(0f, half * 0.55f); lineTo(5 * d, half * 0.2f); lineTo(1 * d, -half * 0.15f); lineTo(6 * d, -half * 0.5f); close()
    }
    drawPath(shaft, Brush.verticalGradient(listOf(StoneLight, StoneDark), -half, half))
    // Stone courses across the shaft, offset every other row, and a crack.
    var x = 10 * d; var row = 0
    while (x < shaftEnd - 2 * d) {
        drawLine(Seam, Offset(x, -half), Offset(x, half), strokeWidth = 0.9f * d)
        val mid = if (row % 2 == 0) -half * 0.05f else half * 0.05f
        drawLine(Seam, Offset(x - 7 * d, mid), Offset(x, mid), strokeWidth = 0.7f * d)
        x += 8 * d; row++
    }
    // Two narrow arched windows, dark inside.
    for (wx in floatArrayOf(shaftEnd * 0.42f, shaftEnd * 0.74f)) {
        drawRoundRect(Color(0xFF07090C), Offset(wx - 3.5f * d, -2.2f * d), Size(7 * d, 4.4f * d), CornerRadius(2.2f * d))
    }
    val crack = Path().apply {
        moveTo(shaftEnd * 0.30f, -half); lineTo(shaftEnd * 0.34f, -half * 0.35f); lineTo(shaftEnd * 0.28f, half * 0.1f); lineTo(shaftEnd * 0.33f, half * 0.7f)
    }
    drawPath(crack, Seam, style = Stroke(1.1f * d, cap = StrokeCap.Round))
    drawLine(Edge, Offset(5 * d, -half), Offset(shaftEnd, -half), strokeWidth = 0.8f * d)

    // The clock storey: a slightly wider block with a ledge each side.
    drawRect(Brush.verticalGradient(listOf(StoneLight, StoneDark), -ch, ch), Offset(shaftEnd, -ch), Size(clockEnd - shaftEnd, ch * 2))
    drawRect(Edge, Offset(shaftEnd, -ch), Size(2 * d, ch * 2))
    drawRect(Edge, Offset(clockEnd - 2 * d, -ch), Size(2 * d, ch * 2))

    // Roof: a pointed spire, its tip chipped.
    val roof = Path().apply {
        moveTo(clockEnd, -ch * 1.05f); lineTo(len - 3 * d, -2 * d); lineTo(len, 1.5f * d); lineTo(len - 4 * d, 3 * d); lineTo(clockEnd, ch * 1.05f); close()
    }
    drawPath(roof, Brush.verticalGradient(listOf(Color(0xFF1B2027), Color(0xFF0D1014)), -ch, ch))
    drawLine(Seam, Offset(clockEnd, 0f), Offset(len - 4 * d, 0.5f * d), strokeWidth = 0.8f * d)

    // The clock face. Its twelve points toward the roof, the way it hung before it fell.
    val c = Offset((shaftEnd + clockEnd) / 2, 0f)
    val r = ch * 0.78f
    drawCircle(Color(0xFF080A0D), r, c)
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.32f * flash), Color.Transparent), c, r), r, c)
    drawCircle(lerpColor(Edge, Glow, 0.55f * flash), r, c, style = Stroke(1.4f * d))
    for (i in 0 until 12) {
        val a = i * PI.toFloat() / 6f
        val dir = Offset(cos(a), sin(a))
        val long = i % 3 == 0
        drawLine(Color(0xFF3A424C), c + dir * (r * (if (long) 0.68f else 0.78f)), c + dir * (r * 0.88f), strokeWidth = (if (long) 1.2f else 0.8f) * d)
    }
    val handColor = lerpColor(Color(0xFFB4BCC6), Glow, 0.6f * flash)
    // Angle 0 is "12", along +x toward the roof; the face is seen from above, so time runs clockwise.
    val hAng = ((hour % 12) + minute / 60f) / 12f * 2f * PI.toFloat()
    val mAng = minute / 60f * 2f * PI.toFloat()
    drawLine(handColor, c, c + Offset(cos(hAng), sin(hAng)) * (r * 0.45f), strokeWidth = 1.7f * d, cap = StrokeCap.Round)
    drawLine(handColor, c, c + Offset(cos(mAng), sin(mAng)) * (r * 0.68f), strokeWidth = 1.1f * d, cap = StrokeCap.Round)
    drawCircle(handColor, 1.4f * d, c)
}

private fun DrawScope.rubble(x: Float, y: Float, r: Float, deg: Float) {
    val d = density
    translate(x, y) {
        rotate(deg, Offset.Zero) {
            drawRoundRect(Color(0x88000000), Offset(-r + d, -r * 0.6f + d), Size(r * 2, r * 1.3f), CornerRadius(r * 0.25f))
            drawRoundRect(Brush.verticalGradient(listOf(StoneLight, StoneDark), -r, r), Offset(-r, -r * 0.6f), Size(r * 2, r * 1.3f), CornerRadius(r * 0.25f))
        }
    }
}

private fun DrawScope.fogBank(cx: Float, cy: Float, halfW: Float, halfH: Float, a: Float) {
    translate(cx, cy) {
        scale(halfW / halfH, 1f, Offset.Zero) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFC3CCD6).copy(alpha = a), Color.Transparent), Offset.Zero, halfH), halfH, Offset.Zero)
        }
    }
}

private fun lerpColor(a: Color, b: Color, f: Float): Color {
    val k = f.coerceIn(0f, 1f)
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k, 1f)
}
