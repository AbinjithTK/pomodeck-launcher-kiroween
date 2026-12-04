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

/** Where the parts sit, as shares of the box. The drawing and the text beside it both read these. */
private object Shape {
    const val ART_W = 0.60f     // the tower takes the left part; the time sits to its right
    const val ORIGIN_X = 0.03f  // the broken end, on the left
    const val ORIGIN_Y = 0.48f
    const val LEN = 0.56f       // of the box width: only the top of the tower, snapped off
    const val THICK = 0.40f     // of the box height
    const val TILT = 8f         // degrees: it fell to the right and the roof dips into the grass
    const val GROUND_Y = 0.84f
}

/**
 * The time on home, as the top of a clock tower that snapped off and fell to the right.
 * The broken end lies on the left among rubble, the clock storey sits in the middle, and the roof dips into the grass.
 *
 * Everything in the app that runs on a clock shows on it. A focus round is a green ring around the face that drains as the
 * round runs. Task timers are small green marks on the rim where they end. The next alarm is a pale mark. The time in digits
 * sits beside it, with a line under it for the focus end, the next timer, the alarm or the date.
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
    val view = androidx.compose.ui.platform.LocalView.current
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height)
            .then(if (onTap != null || onHold != null) Modifier.combinedClickable(
                interactionSource = null, indication = null, onClick = { Haptics.tick(view); onTap?.invoke() }, onLongClick = onHold,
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
            drawScene(t, ms, zone, marks, if (animate) Tower.lamp(marks, ms, t) * HauntFx.lampDip(t) else 0.35f, animate)
        }
        androidx.compose.foundation.layout.Column(Modifier.offset(x = w * (Shape.ART_W + 0.03f), y = h * 0.18f)) {
            HauntedText(digital, PomoText.Display, Color(0xFFE8EAED), time, animate, marks, seed = 0, colonBlink = true)
            if (line != null) HauntedText(line, PomoText.Small, if (focusing) Glow.copy(alpha = 0.9f) else TextMuted, time, animate, marks, seed = 7)
        }
    }
}

private fun DrawScope.drawScene(t: Float, nowMs: Long, zone: ZoneId, m: TowerMarks, lamp: Float, moving: Boolean) {
    val d = density
    val aw = size.width * Shape.ART_W; val h = size.height
    val groundY = h * Shape.GROUND_Y
    val len = size.width * Shape.LEN
    val thick = h * Shape.THICK
    val origin = Offset(size.width * Shape.ORIGIN_X, h * Shape.ORIGIN_Y)
    val shaftEnd = len * 0.30f
    val clockEnd = len * 0.66f
    val ch = thick / 2 * 1.18f
    val rad = Shape.TILT * PI.toFloat() / 180f
    val faceLocal = (shaftEnd + clockEnd) / 2
    val face = origin + Offset(cos(rad), sin(rad)) * faceLocal
    val r = ch * 0.80f

    // The ground it fell on: a low dark mound, a little lighter at its crest.
    drawOval(Brush.verticalGradient(listOf(Color(0xFF0E1216), Color(0xFF050608)), groundY - 6 * d, groundY + 14 * d),
        Offset(0f, groundY - 6 * d), Size(aw * 1.02f, 22 * d))
    // Light from the lamp, spilled on the ground under the clock.
    drawOval(Brush.radialGradient(listOf(Glow.copy(alpha = 0.22f * lamp), Color.Transparent), Offset(face.x, groundY), aw * 0.32f),
        Offset(face.x - aw * 0.32f, groundY - 10 * d), Size(aw * 0.64f, 22 * d))
    // Rubble from the break, on the left.
    rubble(aw * 0.03f, groundY - 2 * d, 5.5f * d, 20f)
    rubble(aw * 0.11f, groundY + 1 * d, 3.8f * d, -15f)
    rubble(aw * 0.19f, groundY - 1 * d, 2.8f * d, 40f)
    rubble(aw * 0.97f, groundY + 1 * d, 2.6f * d, 10f)

    translate(origin.x, origin.y) { rotate(Shape.TILT, Offset.Zero) { towerTop(len, thick, shaftEnd, clockEnd, ch) } }

    clockFace(face, r, nowMs, zone, m, lamp, moving)

    // A pale glow round the face, the brightest thing in the corner, and the moths that live in it.
    drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.45f * lamp), Glow.copy(alpha = 0.09f * lamp), Color.Transparent), face, r * 1.9f), r * 1.9f, face)
    if (moving) for (i in 0 until 2) {
        val a = t * (1.3f + i * 0.4f) + i * 2.6f
        val p = face + Offset(cos(a) * r * (1.35f + 0.15f * sin(t * 2.1f + i)), sin(a * 1.3f) * r * 1.0f)
        moth(p, t * 22f + i, 0.55f)
    }

    // Fog: three soft banks, very faint, drifting slowly sideways, and a wisp now and then.
    fun drift(speed: Float, ph: Float, amp: Float) = if (moving) sin(t * speed + ph) * amp * d else 0f
    fogBank(aw * 0.30f + drift(0.09f, 0f, 10f), groundY - 4 * d, aw * 0.42f, 9 * d, 0.07f)
    fogBank(aw * 0.72f + drift(0.07f, 2f, 12f), groundY + 2 * d, aw * 0.38f, 8 * d, 0.06f)
    fogBank(aw * 0.50f + drift(0.05f, 4f, 14f), groundY - 16 * d, aw * 0.30f, 6 * d, 0.035f)
    if (moving) {
        val u = (t % 34f) / 34f
        val a = if (u < 0.15f) u / 0.15f else if (u > 0.85f) (1f - u) / 0.15f else 1f
        fogBank(-aw * 0.2f + u * aw * 1.4f, h * 0.42f + sin(t * 0.3f) * 6 * d, aw * 0.20f, 5 * d, 0.045f * a)
    }
}

/** The top of the tower in its own frame: x from the snapped end (0) to the roof tip ([len]); y across its width. */
private fun DrawScope.towerTop(len: Float, thick: Float, shaftEnd: Float, clockEnd: Float, ch: Float) {
    val d = density
    val half = thick / 2
    // Shadow on the grass.
    drawRoundRect(Color(0x99000000), Offset(4 * d, -half + 5 * d), Size(clockEnd - 2 * d, thick), CornerRadius(2 * d))
    // A short piece of shaft, snapped off in a jagged edge.
    val shaft = Path().apply {
        moveTo(3 * d, -half); lineTo(shaftEnd, -half); lineTo(shaftEnd, half); lineTo(4 * d, half)
        lineTo(0f, half * 0.55f); lineTo(5 * d, half * 0.2f); lineTo(1 * d, -half * 0.15f); lineTo(6 * d, -half * 0.5f); close()
    }
    drawPath(shaft, Brush.verticalGradient(listOf(StoneLight, StoneDark), -half, half))
    var x = 10 * d; var row = 0
    while (x < shaftEnd - 2 * d) {
        drawLine(Seam, Offset(x, -half), Offset(x, half), strokeWidth = 0.9f * d)
        val mid = if (row % 2 == 0) -half * 0.05f else half * 0.05f
        drawLine(Seam, Offset(x - 7 * d, mid), Offset(x, mid), strokeWidth = 0.7f * d)
        x += 8 * d; row++
    }
    drawRoundRect(Color(0xFF07090C), Offset(shaftEnd * 0.55f - 3.5f * d, -2.2f * d), Size(7 * d, 4.4f * d), CornerRadius(2.2f * d))
    val crack = Path().apply {
        moveTo(shaftEnd * 0.30f, -half); lineTo(shaftEnd * 0.36f, -half * 0.35f); lineTo(shaftEnd * 0.28f, half * 0.1f); lineTo(shaftEnd * 0.34f, half * 0.7f)
    }
    drawPath(crack, Seam, style = Stroke(1.1f * d, cap = StrokeCap.Round))
    drawLine(Edge, Offset(5 * d, -half), Offset(shaftEnd, -half), strokeWidth = 0.8f * d)
    // The clock storey: a slightly wider block with a ledge each side.
    drawRect(Brush.verticalGradient(listOf(StoneLight, StoneDark), -ch, ch), Offset(shaftEnd, -ch), Size(clockEnd - shaftEnd, ch * 2))
    drawRect(Edge, Offset(shaftEnd, -ch), Size(2 * d, ch * 2))
    drawRect(Edge, Offset(clockEnd - 2 * d, -ch), Size(2 * d, ch * 2))
    // Roof: a pointed spire, its tip chipped, resting in the grass.
    val roof = Path().apply {
        moveTo(clockEnd, -ch * 1.05f); lineTo(len - 3 * d, -2 * d); lineTo(len, 1.5f * d); lineTo(len - 4 * d, 3 * d); lineTo(clockEnd, ch * 1.05f); close()
    }
    drawPath(roof, Brush.verticalGradient(listOf(Color(0xFF1B2027), Color(0xFF0D1014)), -ch, ch))
    drawLine(Seam, Offset(clockEnd, 0f), Offset(len - 4 * d, 0.5f * d), strokeWidth = 0.8f * d)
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
        // The ring runs on the minute dial from now to the end of the round, so it shrinks as the round runs.
        val sweep = if (left > 0f) (360f * (if (m.breakUntil > nowMs) m.focusUntil - m.breakUntil else m.focusUntil - nowMs) / 3_600_000f).coerceIn(2f, 359f) else 0f
        val rr = r * 1.08f
        val box = Size(rr * 2, rr * 2); val tl = c - Offset(rr, rr)
        if (m.breakUntil > nowMs) {
            // Paused for a break: the ring turns pale and dashed, and does not drain.
            val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7 * d, 9 * d))
            drawArc(Color(0xFF8B95A5).copy(alpha = 0.7f), start, sweep, false, tl, box, style = Stroke(2.6f * d, cap = StrokeCap.Butt, pathEffect = dash))
        } else {
            drawArc(Glow.copy(alpha = 0.22f * lamp + 0.1f), start, sweep, false, tl, box, style = Stroke(7 * d, cap = StrokeCap.Round))
            drawArc(Glow, start, sweep, false, tl, box, style = Stroke(2.6f * d, cap = StrokeCap.Round))
        }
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


private val GlitchBlue = Color(0xFF3C82E6)

/**
 * Text that lives with the tower. It breathes with the tower lamp, the colon blinks with the seconds, and every few
 * seconds a short glitch splits it into green and blue, nudges it sideways and tears a thin slice out of line, like a
 * failing sign. Everything moves in the draw phase, so nothing recomposes while it runs. With [animate] off it is plain text.
 */
@Composable
private fun HauntedText(
    text: String, style: androidx.compose.ui.text.TextStyle, color: Color, time: androidx.compose.runtime.State<Float>,
    animate: Boolean, marks: TowerMarks, seed: Int, colonBlink: Boolean = false,
) {
    if (!animate) { Text(text, style = style, color = color, maxLines = 1); return }
    fun lamp() = Tower.lamp(marks, System.currentTimeMillis(), time.value)
    Box {
        // A soft green halo that brightens when the lamp does.
        Text(
            text, maxLines = 1, color = Glow.copy(alpha = 0.55f),
            style = style.copy(shadow = androidx.compose.ui.graphics.Shadow(Glow, Offset.Zero, 22f)),
            modifier = Modifier.graphicsLayer { alpha = (lamp() * 0.45f).coerceIn(0f, 0.4f) },
        )
        // The colour split, only during a glitch.
        Text(text, style = style, color = Glow, maxLines = 1, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed); alpha = g.amount * 0.85f; translationX = -g.split * density
        })
        Text(text, style = style, color = GlitchBlue, maxLines = 1, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed); alpha = g.amount * 0.75f; translationX = g.split * density; translationY = g.split * 0.3f * density
        })
        // The text itself: dims a touch with the lamp and blinks out for a frame during the worst glitches.
        val main = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed)
            alpha = (0.84f + 0.16f * lamp().coerceIn(0f, 1f)) * (1f - g.drop)
            translationX = g.jitter * density
        }
        val colon = text.indexOf(':')
        if (colonBlink && colon > 0) {
            androidx.compose.foundation.layout.Row(main) {
                Text(text.substring(0, colon), style = style, color = color, maxLines = 1)
                Text(":", style = style, color = color, maxLines = 1, modifier = Modifier.graphicsLayer {
                    time.value // redraw with the scene clock
                    val s = (System.currentTimeMillis() % 1000L) / 1000f
                    alpha = 0.3f + 0.7f * (0.5f + 0.5f * cos(2f * PI.toFloat() * s))
                })
                Text(text.substring(colon + 1), style = style, color = color, maxLines = 1)
            }
        } else Text(text, style = style, color = color, maxLines = 1, modifier = main)
        // A thin slice torn sideways.
        Text(text, style = style, color = color, maxLines = 1, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed)
            alpha = if (g.tear == 0f) 0f else 1f
            translationX = g.tear * density
            clip = true
            shape = androidx.compose.foundation.shape.GenericShape { size, _ ->
                addRect(androidx.compose.ui.geometry.Rect(0f, size.height * g.sliceTop, size.width, size.height * (g.sliceTop + g.sliceH)))
            }
        })
    }
}

/** When and how hard the clock text glitches. Pure timing from the scene clock, so it is the same every run. */
internal object TextGlitch {
    data class G(val amount: Float, val split: Float, val jitter: Float, val tear: Float, val sliceTop: Float, val sliceH: Float, val drop: Float)
    private val NONE = G(0f, 0f, 0f, 0f, 0f, 0f, 0f)
    private const val WINDOW = 4.2f   // s: at most one burst in each window
    private const val BURST = 0.34f   // s

    private fun hash(a: Int, b: Int): Float {
        var x = a * 374761393 + b * 668265263
        x = (x xor (x ushr 13)) * 1274126177
        return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777215f
    }

    fun at(t: Float, seed: Int, k: Float = HauntFx.intensity.floatValue): G {
        // Haunted hour: shorter windows and more bursts, so the time glitches much more often.
        val window = WINDOW * (1f - 0.6f * k)
        val shifted = t + seed * 1.37f
        val win = floor(shifted / window).toInt()
        val h = hash(win, seed)
        if (h > 0.7f + 0.27f * k) return NONE
        val start = hash(win, seed + 31) * (window - BURST)
        val local = shifted - win * window - start
        if (local < 0f || local > BURST) return NONE
        val frame = floor(local * 30f).toInt()
        val f = hash(win * 64 + frame, seed + 5)
        val env = sin(PI.toFloat() * local / BURST)
        val amount = (0.45f + 0.55f * f) * env
        val tearing = f > 0.55f
        return G(
            amount = amount,
            split = 1.2f + 3.2f * f * env,
            jitter = (f - 0.5f) * 4f * env,
            tear = if (tearing) (hash(frame, win) - 0.5f) * 14f else 0f,
            sliceTop = hash(frame + 3, win) * 0.7f,
            sliceH = 0.12f + 0.2f * hash(frame + 9, win),
            drop = if (f > 0.9f) 0.7f else 0f,
        )
    }
}
