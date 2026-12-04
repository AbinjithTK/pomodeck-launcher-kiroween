package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.domain.Tower
import com.ajstudio.pomodecklauncher.domain.TowerMarks
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private val Glow = Color(0xFF05EC8C)
private val StoneLight = Color(0xFF262C35)
private val StoneMid = Color(0xFF181D24)
private val StoneDark = Color(0xFF0E1116)
private val Seam = Color(0xFF080A0D)
private val Edge = Color(0xFF323A45)
private val Bone = Color(0xFFD8DDE3)

/** Where the parts sit, as shares of the tower's box. The text overlay and the drawing both read these. */
private object Shape {
    const val FACE_X = 0.205f   // centre of the clock face
    const val FACE_Y = 0.47f
    const val FACE_R = 0.34f    // of the box height
    const val SHAFT_X0 = 0.335f // shaft from the clock storey to the broken base
    const val SHAFT_X1 = 0.90f
    const val SHAFT_Y = 0.50f
    const val SHAFT_HALF = 0.19f
    const val GROUND_Y = 0.86f
}

/**
 * The time on home, as a broken clock tower lying on its side. The roof points left, the clock storey sits at the top left,
 * and the shaft runs right to a snapped base in rubble. The clock face came loose and hangs upright, so it reads the right way.
 *
 * Everything in the app that runs on a clock shows on it. A focus round is a green ring around the face that drains as the
 * round runs. Task timers are small green marks on the rim where they end. The next alarm is a pale mark. The digital time is
 * cut into the shaft, with a line under it for the focus end, the next timer, the alarm or the date.
 *
 * The lamp behind the face flickers like a failing bulb, burns steady during focus, and beats in a timer's last minute.
 * Moths circle it, fog drifts across the ground, and the second hand ticks and now and then stalls.
 * It only moves while [animate] and home is on screen. Tap starts or ends a focus round; hold hides the clock.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClockTower(
    nowMs: Long, zone: ZoneId, marks: TowerMarks, showLine: Boolean, animate: Boolean, height: Dp,
    onTap: (() -> Unit)?, onHold: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val covered by HomeCover.covered.collectAsState()
    val time = rememberSceneTime(animate && !covered, still = 3f, frameMs = 40L)
    val z = Instant.ofEpochMilli(nowMs).atZone(zone)
    val digital = "%02d:%02d".format(z.hour, z.minute)
    val line = Tower.line(marks, nowMs, zone, showDate = showLine)
    val spoken = Tower.spoken(marks, nowMs, zone)
    val focusing = Tower.focusRunning(marks, nowMs)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height)
            .then(if (onTap != null || onHold != null) Modifier.combinedClickable(
                interactionSource = null, indication = null, onClick = { onTap?.invoke() }, onLongClick = onHold,
            ) else Modifier)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                if (onTap != null) onClick(if (focusing) "End focus round" else "Start a focus round") { onTap(); true }
                if (onHold != null) onLongClick(com.ajstudio.pomodecklauncher.domain.ClockBlock.HIDE_BUTTON_LABEL) { onHold(); true }
            },
    ) {
        val w = maxWidth; val h = maxHeight
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = time.value
            // Read the clock inside the draw so the second hand moves without recomposing anything.
            val ms = if (animate) System.currentTimeMillis() else nowMs
            drawScene(t, ms, zone, marks, if (animate) Tower.lamp(marks, ms, t) else 0.35f, animate)
        }
        // The digital time, cut into the shaft. Real text, so it is sharp and full contrast.
        val shaftLeft = w * (Shape.SHAFT_X0 + 0.045f)
        val shaftTop = h * (Shape.SHAFT_Y - Shape.SHAFT_HALF)
        Text(
            digital, color = Color(0xFFE8EAED), maxLines = 1,
            style = PomoText.Display.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, Offset(0f, -2f), 0f)),
            modifier = Modifier.offset(x = shaftLeft, y = shaftTop + (h * (2 * Shape.SHAFT_HALF) - 52.dp) / 2),
        )
        if (line != null) Text(
            line, color = if (focusing) Glow.copy(alpha = 0.9f) else TextMuted, maxLines = 1, style = PomoText.Small,
            modifier = Modifier.offset(x = shaftLeft + 2.dp, y = h * (Shape.GROUND_Y - 0.02f)),
        )
    }
}

private fun DrawScope.drawScene(t: Float, nowMs: Long, zone: ZoneId, m: TowerMarks, lamp: Float, moving: Boolean) {
    val w = size.width; val h = size.height; val d = density
    val face = Offset(w * Shape.FACE_X, h * Shape.FACE_Y)
    val r = h * Shape.FACE_R
    val groundY = h * Shape.GROUND_Y

    // Light from the lamp, far and soft, then the ground the tower fell on.
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.10f * lamp), Color.Transparent), face, r * 3.2f), r * 3.2f, face)
    drawOval(Brush.verticalGradient(listOf(Color(0xFF10141A), Color(0x00040507)), groundY - 8 * d, groundY + 18 * d),
        Offset(-w * 0.04f, groundY - 8 * d), Size(w * 1.02f, 26 * d))
    drawOval(Brush.radialGradient(listOf(Glow.copy(alpha = 0.20f * lamp), Color.Transparent), Offset(face.x, groundY), w * 0.22f),
        Offset(face.x - w * 0.22f, groundY - 9 * d), Size(w * 0.44f, 20 * d))

    // Rubble past the broken base, and a little at the roof.
    rubble(w * 0.93f, groundY - 4 * d, 6.5f * d, 18f)
    rubble(w * 0.975f, groundY - 1 * d, 4.2f * d, -24f)
    rubble(w * 0.895f, groundY + 2 * d, 3.4f * d, 50f)
    rubble(w * 0.02f, groundY - 1 * d, 3.0f * d, 12f)

    shaft()
    clockStorey(face, r)
    roof(face, r)
    clockFace(face, r, nowMs, zone, m, lamp, moving)

    // The lamp's halo over the stone, then the moths that live in it.
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.32f * lamp), Glow.copy(alpha = 0.07f * lamp), Color.Transparent), face, r * 1.6f), r * 1.6f, face)
    if (moving) for (i in 0 until 2) {
        val a = t * (1.3f + i * 0.4f) + i * 2.6f
        val p = face + Offset(cos(a) * r * (1.25f + 0.15f * sin(t * 2.1f + i)), sin(a * 1.3f) * r * 0.9f)
        moth(p, t * 22f + i, 0.55f)
    }

    // Fog: soft banks drifting slowly sideways, thickest along the ground.
    fun drift(speed: Float, ph: Float, amp: Float) = if (moving) sin(t * speed + ph) * amp * d else 0f
    fogBank(w * 0.28f + drift(0.08f, 0f, 14f), groundY - 2 * d, w * 0.34f, 10 * d, 0.075f)
    fogBank(w * 0.70f + drift(0.06f, 2f, 18f), groundY + 3 * d, w * 0.36f, 9 * d, 0.065f)
    fogBank(w * 0.48f + drift(0.045f, 4f, 22f), groundY - 14 * d, w * 0.30f, 6 * d, 0.035f)
    // One thin wisp that crosses the whole tower every half minute or so.
    if (moving) {
        val u = (t % 34f) / 34f
        val a = if (u < 0.15f) u / 0.15f else if (u > 0.85f) (1f - u) / 0.15f else 1f
        fogBank(-w * 0.2f + u * w * 1.4f, h * 0.40f + sin(t * 0.3f) * 6 * d, w * 0.18f, 5 * d, 0.05f * a)
    }
}

/** The shaft lying along the ground: dressed stone, two dark arched windows, a crack, a snapped base on the right. */
private fun DrawScope.shaft() {
    val w = size.width; val h = size.height; val d = density
    val x0 = w * Shape.SHAFT_X0; val x1 = w * Shape.SHAFT_X1
    val top = h * (Shape.SHAFT_Y - Shape.SHAFT_HALF); val bot = h * (Shape.SHAFT_Y + Shape.SHAFT_HALF)
    val half = (bot - top) / 2
    drawRoundRect(Color(0xAA000000), Offset(x0, top + 6 * d), Size(x1 - x0, bot - top), CornerRadius(2 * d))
    val body = Path().apply {
        moveTo(x0, top); lineTo(x1 - 6 * d, top); lineTo(x1, top + half * 0.35f); lineTo(x1 - 5 * d, top + half * 0.75f)
        lineTo(x1 + 2 * d, top + half * 1.2f); lineTo(x1 - 7 * d, top + half * 1.6f); lineTo(x1 - 2 * d, bot); lineTo(x0, bot); close()
    }
    drawPath(body, Brush.verticalGradient(listOf(StoneLight, StoneMid, StoneDark), top, bot))
    // Stone courses: vertical joints, offset each row of the two rows.
    var x = x0 + 14 * d; var k = 0
    while (x < x1 - 10 * d) {
        drawLine(Seam, Offset(x, top), Offset(x, top + half), strokeWidth = 0.9f * d)
        drawLine(Seam, Offset(x + 9 * d, top + half), Offset(x + 9 * d, bot), strokeWidth = 0.9f * d)
        x += 18 * d; k++
    }
    drawLine(Seam, Offset(x0, top + half), Offset(x1 - 4 * d, top + half), strokeWidth = 0.8f * d)
    drawLine(Edge, Offset(x0, top), Offset(x1 - 6 * d, top), strokeWidth = 1 * d)
    // Moss along the lower edge, barely green.
    for (i in 0 until 9) {
        val mx = x0 + (x1 - x0) * (0.05f + i * 0.105f)
        drawOval(Color(0xFF0E1A12), Offset(mx, bot - 3 * d), Size(10 * d + (i % 3) * 4 * d, 4 * d))
    }
    // A crack running across the shaft near the base.
    val cx = x0 + (x1 - x0) * 0.78f
    val crack = Path().apply { moveTo(cx, top); lineTo(cx + 4 * d, top + half * 0.6f); lineTo(cx - 2 * d, top + half * 1.1f); lineTo(cx + 3 * d, bot) }
    drawPath(crack, Seam, style = Stroke(1.3f * d, cap = StrokeCap.Round))
    // Broken inside of the base: darker, with a lit edge.
    drawLine(Edge, Offset(x1 - 6 * d, top), Offset(x1, top + half * 0.35f), strokeWidth = 1 * d)
}

/** The wider storey that held the clock, with a ledge on each side. */
private fun DrawScope.clockStorey(face: Offset, r: Float) {
    val d = density
    val left = face.x - r * 1.18f; val right = face.x + r * 1.18f
    val top = face.y - r * 1.22f; val bot = face.y + r * 1.22f
    drawRoundRect(Color(0xAA000000), Offset(left + 3 * d, top + 6 * d), Size(right - left, bot - top), CornerRadius(3 * d))
    drawRoundRect(Brush.verticalGradient(listOf(StoneLight, StoneMid, StoneDark), top, bot), Offset(left, top), Size(right - left, bot - top), CornerRadius(3 * d))
    drawRoundRect(Edge, Offset(left, top), Size(right - left, bot - top), CornerRadius(3 * d), style = Stroke(1 * d))
    drawRect(Edge, Offset(right - 3 * d, top), Size(3 * d, bot - top))
    // Corner stones.
    for (yy in floatArrayOf(top + 4 * d, bot - 12 * d)) for (xx in floatArrayOf(left + 4 * d, right - 15 * d)) {
        drawRoundRect(Color(0xFF1F252D), Offset(xx, yy), Size(11 * d, 8 * d), CornerRadius(1.5f * d))
    }
}

/** The spire, pointing left along the ground, its tip chipped off. */
private fun DrawScope.roof(face: Offset, r: Float) {
    val d = density
    val base = face.x - r * 1.18f
    val tip = (base - r * 1.55f).coerceAtLeast(2 * d)
    val p = Path().apply {
        moveTo(base, face.y - r * 1.28f); lineTo(tip + 5 * d, face.y - 2 * d); lineTo(tip, face.y + 2 * d)
        lineTo(tip + 6 * d, face.y + 5 * d); lineTo(base, face.y + r * 1.28f); close()
    }
    drawPath(Path().apply { addPath(p, Offset(2 * d, 5 * d)) }, Color(0xAA000000))
    drawPath(p, Brush.verticalGradient(listOf(Color(0xFF1E232B), Color(0xFF0C0F13)), face.y - r * 1.3f, face.y + r * 1.3f))
    // Slate lines.
    for (i in 1..3) {
        val f = i / 4f
        val x = base - (base - tip) * f
        drawLine(Seam, Offset(x, face.y - r * 1.28f * (1 - f)), Offset(x, face.y + r * 1.28f * (1 - f)), strokeWidth = 0.8f * d)
    }
}

/** The face: cracked glass over a dark dial, numerals as marks, the focus ring, timer and alarm marks, and the hands. */
private fun DrawScope.clockFace(c: Offset, r: Float, nowMs: Long, zone: ZoneId, m: TowerMarks, lamp: Float, moving: Boolean) {
    val d = density
    val z = Instant.ofEpochMilli(nowMs).atZone(zone)
    // Bezel and dial, lit from behind by the lamp.
    drawCircle(Color(0xFF05070A), r * 1.08f, c)
    drawCircle(lerpC(Edge, Glow, 0.5f * lamp), r * 1.08f, c, style = Stroke(1.6f * d))
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.30f * lamp), Color(0xFF0A0E12), Color(0xFF07090C)), c, r), r, c)

    // Hour marks: long at 12, 3, 6, 9.
    for (i in 0 until 60) {
        val a = (i * 6f - 90f) * PI.toFloat() / 180f
        val dir = Offset(cos(a), sin(a))
        val hour = i % 5 == 0; val quarter = i % 15 == 0
        if (!hour && r < 40 * d) continue
        val inner = if (quarter) 0.74f else if (hour) 0.82f else 0.92f
        drawLine(if (hour) Color(0xFF5A6370) else Color(0xFF2A313B), c + dir * (r * inner), c + dir * (r * 0.97f),
            strokeWidth = (if (quarter) 2.2f else if (hour) 1.4f else 0.7f) * d)
    }

    // Focus round: a green ring around the rim from now to the end, draining as the round runs.
    Tower.focusLeft(m, nowMs)?.let { left ->
        val start = Tower.minuteAngle(nowMs, zone) - 90f
        val sweep = 360f * left * (Tower.FOCUS_MS / 3_600_000f)
        val rr = r * 1.08f
        val box = Size(rr * 2, rr * 2); val tl = c - Offset(rr, rr)
        drawArc(Glow.copy(alpha = 0.22f * lamp + 0.1f), start, sweep, false, tl, box, style = Stroke(7 * d, cap = StrokeCap.Round))
        drawArc(Glow, start, sweep, false, tl, box, style = Stroke(2.6f * d, cap = StrokeCap.Round))
    }
    // Timers: a glowing green bead on the rim where each ends (within the hour); the alarm a pale bead.
    Tower.timersLeft(m, nowMs).filter { it - nowMs <= 3_600_000L }.forEach { at ->
        val a = (Tower.minuteAngle(at, zone) - 90f) * PI.toFloat() / 180f
        val p = c + Offset(cos(a), sin(a)) * (r * 1.08f)
        drawCircle(Glow.copy(alpha = 0.35f), 6 * d, p); drawCircle(Glow, 2.6f * d, p)
    }
    if (Tower.alarmSoon(m, nowMs)) {
        val az = Instant.ofEpochMilli(m.alarmAt).atZone(zone)
        val a = (((az.hour % 12) + az.minute / 60f) * 30f - 90f) * PI.toFloat() / 180f
        val p = c + Offset(cos(a), sin(a)) * (r * 0.62f)
        drawCircle(Bone.copy(alpha = 0.25f), 4.5f * d, p); drawCircle(Bone.copy(alpha = 0.8f), 1.8f * d, p, style = Stroke(1.1f * d))
    }

    // Hands, upright. Pale bone, tinted by the lamp.
    val hand = lerpC(Bone, Glow, 0.35f * lamp)
    val hAng = (((z.hour % 12) + z.minute / 60f) * 30f - 90f) * PI.toFloat() / 180f
    val mAng = ((z.minute + z.second / 60f) * 6f - 90f) * PI.toFloat() / 180f
    fun ray(a: Float, len: Float, back: Float, wd: Float, col: Color) =
        drawLine(col, c - Offset(cos(a), sin(a)) * (r * back), c + Offset(cos(a), sin(a)) * (r * len), strokeWidth = wd, cap = StrokeCap.Round)
    ray(hAng, 0.50f, 0.10f, 3.4f * d, Color(0x88000000).copy(alpha = 0.5f))
    ray(hAng, 0.50f, 0.10f, 3.0f * d, hand)
    ray(mAng, 0.78f, 0.12f, 2.0f * d, hand)
    if (moving) {
        // The second hand ticks each second with a small bounce. Once a minute it stalls, then jumps to catch up.
        val ms = nowMs % 60_000L
        val stalled = ms in 41_000L..43_800L
        val sec = if (stalled) 41f else floor(ms / 1000f)
        val frac = (ms % 1000L) / 1000f
        val bounce = if (stalled) sin(frac * 18f) * 0.6f else if (frac < 0.12f) sin(frac / 0.12f * PI.toFloat()) * 1.4f else 0f
        val sAng = ((sec + bounce / 6f) * 6f - 90f) * PI.toFloat() / 180f
        ray(sAng, 0.86f, 0.18f, 1.0f * d, Glow.copy(alpha = 0.85f))
    }
    drawCircle(hand, 2.6f * d, c)
    drawCircle(Color(0xFF05070A), 1.0f * d, c)

    // Cracked glass: a few thin pale lines from one corner, and a faint reflection.
    val g = Color(0xFFCFD6DE).copy(alpha = 0.16f)
    val o = c + Offset(r * 0.42f, -r * 0.52f)
    drawLine(g, o, o + Offset(-r * 0.55f, r * 0.30f), strokeWidth = 0.8f * d)
    drawLine(g, o, o + Offset(-r * 0.18f, r * 0.68f), strokeWidth = 0.8f * d)
    drawLine(g, o, o + Offset(r * 0.30f, r * 0.22f), strokeWidth = 0.7f * d)
    drawArc(Color.White.copy(alpha = 0.05f), 200f, 70f, false, c - Offset(r * 0.86f, r * 0.86f), Size(r * 1.72f, r * 1.72f), style = Stroke(3 * d, cap = StrokeCap.Round))
}

private fun DrawScope.rubble(x: Float, y: Float, r: Float, deg: Float) {
    val d = density
    translate(x, y) {
        rotate(deg, Offset.Zero) {
            drawRoundRect(Color(0x88000000), Offset(-r + d, -r * 0.6f + 1.5f * d), Size(r * 2, r * 1.3f), CornerRadius(r * 0.25f))
            drawRoundRect(Brush.verticalGradient(listOf(StoneLight, StoneDark), -r, r), Offset(-r, -r * 0.6f), Size(r * 2, r * 1.3f), CornerRadius(r * 0.25f))
        }
    }
}

/** A small pale moth: two wings that beat, seen from above. */
private fun DrawScope.moth(p: Offset, beat: Float, a: Float) {
    val d = density
    val open = 0.4f + 0.6f * kotlin.math.abs(sin(beat))
    val c = Color(0xFFDCE3E8).copy(alpha = a)
    drawOval(c, p + Offset(-3.2f * d * open, -1.6f * d), Size(3.2f * d * open, 3.2f * d))
    drawOval(c, p + Offset(0f, -1.6f * d), Size(3.2f * d * open, 3.2f * d))
}

private fun DrawScope.fogBank(cx: Float, cy: Float, halfW: Float, halfH: Float, a: Float) {
    if (a <= 0f) return
    translate(cx, cy) {
        scale(halfW / halfH, 1f, Offset.Zero) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFC3CCD6).copy(alpha = a), Color.Transparent), Offset.Zero, halfH), halfH, Offset.Zero)
        }
    }
}

private fun lerpC(a: Color, b: Color, f: Float): Color {
    val k = f.coerceIn(0f, 1f)
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k, 1f)
}
