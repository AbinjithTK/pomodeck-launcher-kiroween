package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.requiredSize
import com.ajstudio.pomodecklauncher.domain.FaceMood
import com.ajstudio.pomodecklauncher.domain.FaceSignal
import com.ajstudio.pomodecklauncher.domain.Visemes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** How wide and how open the carved mouth is for one of the 8 mouth shapes. */
internal object PumpkinMouth {
    /** open 0..1 and a width multiplier. Rest is the closed grin. */
    fun shape(viseme: Int): Pair<Float, Float> = when (viseme) {
        Visemes.AAH -> 1.0f to 1.0f
        Visemes.EEE -> 0.35f to 1.2f
        Visemes.FFF -> 0.2f to 1.0f
        Visemes.LLL -> 0.5f to 0.9f
        Visemes.OOO -> 0.8f to 0.55f
        Visemes.SSS -> 0.25f to 1.05f
        Visemes.THH -> 0.4f to 1.0f
        else -> 0f to 1f
    }

    /** How bright the candle is for a look, before the flicker. */
    fun glow(m: FaceMood): Float = when (m) {
        FaceMood.NEUTRAL -> 0.78f
        FaceMood.HAPPY -> 0.88f
        FaceMood.THINKING -> 0.72f
        FaceMood.LISTENING -> 0.95f
        FaceMood.SLEEPY -> 0.48f
        FaceMood.CONCERNED -> 0.66f
        FaceMood.SPOOKY -> 1.0f
    }
}

/**
 * Pomo as a tomato carved like a jack-o'-lantern, lit from inside by a candle.
 * Drawn in one Canvas: ridged red skin, a green leafy top, carved eyes, nose and a toothy grin.
 * The mouth follows the 8 mouth shapes; the light brightens while Pomo speaks or listens.
 */
@Composable
fun PumpkinPomoFace(mood: FaceMood, size: Dp, modifier: Modifier = Modifier, live: Boolean = true) {
    val mouth by FaceSignal.mouth.collectAsState()
    val talking by FaceSignal.talking.collectAsState()
    val listening by FaceSignal.listening.collectAsState()
    val speaking = talking || mouth != Visemes.REST
    val time = rememberSceneTime(live, 3.7f)
    val (openT, wideT) = PumpkinMouth.shape(mouth)
    val open by animateFloatAsState(openT, tween(70), label = "open")
    val wide by animateFloatAsState(wideT, tween(90), label = "wide")
    val base by animateFloatAsState(PumpkinMouth.glow(mood), tween(400), label = "glow")
    val boost by animateFloatAsState(if (speaking || listening) 0.16f else 0f, tween(220), label = "boost")
    Canvas(modifier.requiredSize(size)) {
        val t = time.value
        val flick = if (live) 0.06f * sin(t * 6.1f) + 0.035f * sin(t * 13.7f + 1.3f) + 0.02f * sin(t * 23.3f + 0.4f) else 0f
        val g = (base + boost + flick).coerceIn(0.2f, 1f)
        val o = if (talking && mouth == Visemes.REST) 0.35f + 0.3f * (0.5f + 0.5f * sin(t * 9f)) else open
        drawPumpkin(this.size.minDimension, t, mood, o, wide, g, live)
    }
}

private val Dark = Color(0xFF0A080F)

/** The candle light inside the carved tomato. */
val Candle = Color(0xFFFF9A3C)

internal fun DrawScope.drawPumpkin(s: Float, time: Float, mood: FaceMood, open: Float, wide: Float, glow: Float, live: Boolean) {
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    // Night backdrop with the candle's warmth spilling out.
    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A1621), Color(0xFF110B14), Dark), center = p(0.5f, 0.58f), radius = s * 0.62f), s * 0.5f, p(0.5f, 0.5f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A3C).copy(alpha = 0.30f * glow), Color.Transparent), center = p(0.5f, 0.58f), radius = s * 0.5f), s * 0.5f, p(0.5f, 0.5f))

    val breath = if (live) 1f + 0.018f * sin(time * 1.9f) else 1f
    scale(breath, breath, pivot = p(0.5f, 0.88f)) {
        val cy = 0.58f
        // Lobes, outer ones first so the middle one sits in front. Each is lit from the upper left.
        val lobes = listOf(
            Triple(-0.25f, 0.15f, 0.27f), Triple(0.25f, 0.15f, 0.27f),
            Triple(-0.14f, 0.19f, 0.30f), Triple(0.14f, 0.19f, 0.30f),
            Triple(0f, 0.20f, 0.32f),
        )
        lobes.forEachIndexed { i, (dx, rx, ry) ->
            val centre = p(0.5f + dx, cy)
            val tl = Offset(centre.x - rx * s, centre.y - ry * s)
            val sz = Size(rx * 2 * s, ry * 2 * s)
            val shade = if (i < 4) 0.78f else 1f
            val hi = lerp(Color(0xFFEF6458), Color(0xFFB02A2E), 1f - shade)
            val mid = lerp(Color(0xFFD03535), Color(0xFF9E2428), 1f - shade)
            drawOval(
                Brush.radialGradient(listOf(hi, mid, Color(0xFF6E161C)), center = Offset(centre.x - rx * s * 0.35f, centre.y - ry * s * 0.45f), radius = ry * s * 1.45f),
                tl, sz,
            )
        }
        // Ridges between the lobes.
        for (sx in listOf(-1f, 1f)) for (rx in listOf(0.105f, 0.235f)) {
            val x = 0.5f + sx * rx
            val ridge = Path().apply {
                moveTo(x * s * 1f - sx * 0.01f * s, (cy - 0.285f) * s)
                quadraticTo((x + sx * 0.035f) * s, cy * s, x * s, (cy + 0.29f) * s)
            }
            drawPath(ridge, Color(0xFF5A1015).copy(alpha = 0.26f), style = Stroke(0.014f * s, cap = StrokeCap.Round))
            drawPath(ridge, Color(0xFFFF8A78).copy(alpha = 0.10f), style = Stroke(0.006f * s, cap = StrokeCap.Round))
        }
        // The candle lights the skin around the cuts from behind.
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A3C).copy(alpha = 0.34f * glow), Color.Transparent), center = p(0.5f, 0.56f), radius = s * 0.36f), s * 0.36f, p(0.5f, 0.56f), blendMode = BlendMode.Plus)
        // Soft highlight and rim light from the upper left.
        rotate(-28f, p(0.34f, 0.40f)) {
            drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), center = p(0.34f, 0.40f), radius = s * 0.10f), p(0.22f, 0.36f), Size(0.24f * s, 0.09f * s))
        }
        drawArc(Color(0xFFFFB3A0).copy(alpha = 0.28f), 195f, 62f, false, p(0.10f, cy - 0.30f), Size(0.80f * s, 0.60f * s), style = Stroke(0.011f * s, cap = StrokeCap.Round))
        // Dark bottom edge so the tomato sits in the dark.
        drawOval(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF2A0709).copy(alpha = 0.55f)), startY = (cy + 0.12f) * s, endY = (cy + 0.31f) * s), p(0.10f, cy - 0.32f), Size(0.80f * s, 0.64f * s))

        drawCalyx(s, time, live)
        drawCarvedFace(s, time, mood, open, wide, glow, live)
    }
}

private fun DrawScope.drawCalyx(s: Float, time: Float, live: Boolean) {
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    val c = p(0.5f, 0.285f)
    val sway = if (live) 1.2f * sin(time * 1.1f) else 0f
    // Leaves lie on the shoulders: angle in degrees, length.
    val leaves = listOf(Triple(198f, 0.23f, 0.5f), Triple(342f, 0.23f, 0.5f), Triple(228f, 0.20f, 0.45f), Triple(312f, 0.20f, 0.45f), Triple(270f, 0.13f, 0.4f))
    leaves.forEachIndexed { i, (deg, len, squash) ->
        val a = (deg + (if (i % 2 == 0) sway else -sway)) * PI.toFloat() / 180f
        val dir = Offset(cos(a), sin(a) * squash * 0.9f + 0.30f)
        val n = Offset(-dir.y, dir.x)
        val tip = c + dir * (len * s)
        val w = 0.05f * s
        val path = Path().apply {
            moveTo(c.x, c.y)
            quadraticTo(c.x + dir.x * len * s * 0.5f + n.x * w, c.y + dir.y * len * s * 0.5f + n.y * w, tip.x, tip.y)
            quadraticTo(c.x + dir.x * len * s * 0.5f - n.x * w, c.y + dir.y * len * s * 0.5f - n.y * w, c.x, c.y)
            close()
        }
        drawPath(path, Brush.linearGradient(listOf(Color(0xFF5DBB63), Color(0xFF2E7D3C)), c, tip))
        drawPath(path, Color(0xFF1C5228).copy(alpha = 0.55f), style = Stroke(0.006f * s, join = StrokeJoin.Round))
    }
    drawCircle(Color(0xFF3B8E48), 0.04f * s, c)
    drawCircle(Color(0xFF7BD08A).copy(alpha = 0.5f), 0.016f * s, c + Offset(-0.01f * s, -0.01f * s))
    val stem = Path().apply { moveTo(c.x, c.y - 0.01f * s); quadraticTo(c.x + 0.01f * s, c.y - 0.08f * s, c.x + 0.045f * s + sway * 0.002f * s, c.y - 0.12f * s) }
    drawPath(stem, Color(0xFF4F7A31), style = Stroke(0.034f * s, cap = StrokeCap.Round))
    drawPath(stem, Color(0xFF8FBE5A).copy(alpha = 0.55f), style = Stroke(0.012f * s, cap = StrokeCap.Round))
}

private fun DrawScope.drawCarvedFace(s: Float, time: Float, mood: FaceMood, open: Float, wide: Float, glow: Float, live: Boolean) {
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    val wob = if (live) 0.012f * sin(time * 5.2f) else 0f
    val gl = ((glow - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val brush = Brush.radialGradient(
        listOf(lerp(Color(0xFFC9540F), Color(0xFFFFF0B8), gl), lerp(Color(0xFFA83E0C), Color(0xFFFFD27A), gl), lerp(Color(0xFF7A2A08), Color(0xFFFF9A3C), gl), lerp(Color(0xFF5A1D06), Color(0xFFE8601C), gl)),
        center = p(0.5f + wob, 0.56f), radius = s * 0.34f,
    )
    val lip = Color(0xFF3F0C07)

    fun carve(path: Path, thick: Float = 0.016f) {
        drawPath(path, lip, style = Stroke(thick * s * 1.7f, join = StrokeJoin.Round))
        drawPath(path, brush)
        drawPath(path, brush, style = Stroke(thick * s * 0.9f, join = StrokeJoin.Round))
        val b = path.getBounds()
        clipPath(path) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3A0B06).copy(alpha = 0.60f), Color.Transparent), startY = b.top, endY = b.top + b.height * 0.55f), b.topLeft, b.size)
        }
    }
    fun strokeCarve(path: Path, w: Float) {
        drawPath(path, lip, style = Stroke(w * s * 1.45f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, brush, style = Stroke(w * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // Eyes. Left eye is built around the origin, the right one mirrors it.
    val blinkPhase = time % 4.6f
    val blink = if (live && blinkPhase < 0.13f) 0.12f else 1f
    val ey = 0.45f
    for (side in listOf(-1f, 1f)) {
        val cx = 0.5f + side * 0.155f
        fun pt(x: Float, y: Float) = p(cx + side * x, ey + y)
        when (mood) {
            FaceMood.HAPPY -> {
                val w = 0.075f
                val arch = Path().apply { val a = pt(-w, 0.03f); moveTo(a.x, a.y); val c = pt(0f, -0.10f * blink); val b = pt(w, 0.03f); quadraticTo(c.x, c.y, b.x, b.y) }
                strokeCarve(arch, 0.05f)
            }
            FaceMood.SLEEPY -> {
                val w = 0.07f
                val arc = Path().apply { val a = pt(-w, -0.01f); moveTo(a.x, a.y); val c = pt(0f, 0.07f); val b = pt(w, -0.01f); quadraticTo(c.x, c.y, b.x, b.y) }
                strokeCarve(arc, 0.032f)
            }
            else -> {
                // inner = how far the inner corner sits below the outer one (angry) or above it (worried).
                var w = 0.15f; var h = 0.125f; var inner = 0.03f; var dy = 0f
                when (mood) {
                    FaceMood.NEUTRAL -> { inner = 0.03f }
                    FaceMood.THINKING -> if (side < 0f) { w = 0.115f; h = 0.095f; inner = 0f; dy = 0.012f } else { w = 0.17f; h = 0.14f; inner = -0.012f; dy = -0.025f }
                    FaceMood.LISTENING -> { w = 0.18f; h = 0.15f; inner = 0.004f }
                    FaceMood.CONCERNED -> { w = 0.14f; h = 0.115f; inner = -0.04f }
                    FaceMood.SPOOKY -> { w = 0.165f; h = 0.115f; inner = 0.055f }
                    else -> {}
                }
                val hb = h * blink
                val path = Path().apply {
                    val a = pt(-w / 2, -hb / 2 + dy - 0.012f); val b = pt(w / 2, -hb / 2 + dy + inner); val c = pt(w * 0.12f, hb / 2 + dy)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
                }
                carve(path, 0.02f)
            }
        }
    }

    // Nose.
    val nose = Path().apply {
        val a = p(0.5f, 0.525f); val b = p(0.472f, 0.575f); val c = p(0.528f, 0.575f)
        moveTo(a.x, a.y); lineTo(c.x, c.y); lineTo(b.x, b.y); close()
    }
    carve(nose, 0.016f)

    drawMouth(s, mood, open, wide, brush, lip)
}

private fun DrawScope.drawMouth(s: Float, mood: FaceMood, open: Float, wide: Float, brush: Brush, lip: Color) {
    // Per look: half width, smile lift at the corners, closed height, shift, tooth positions.
    var hw = 0.21f; var lift = 0.045f; var hClosed = 0.07f; var shift = 0f; var round = 0.7f
    var up = listOf(-0.62f, 0f, 0.62f); var low = listOf(-0.31f, 0.31f)
    when (mood) {
        FaceMood.NEUTRAL -> {}
        FaceMood.HAPPY -> { hw = 0.24f; lift = 0.075f; hClosed = 0.10f }
        FaceMood.THINKING -> { hw = 0.11f; lift = -0.004f; hClosed = 0.05f; shift = 0.075f; up = listOf(-0.4f, 0.4f); low = listOf(0f) }
        FaceMood.LISTENING -> { hw = 0.085f; lift = 0f; hClosed = 0.10f; round = 0.5f; up = emptyList(); low = emptyList() }
        FaceMood.SLEEPY -> { hw = 0.11f; lift = 0.016f; hClosed = 0.035f; up = emptyList(); low = emptyList() }
        FaceMood.CONCERNED -> { hw = 0.13f; lift = -0.035f; hClosed = 0.04f; up = listOf(0f); low = emptyList() }
        FaceMood.SPOOKY -> { hw = 0.25f; lift = 0.065f; hClosed = 0.12f; up = listOf(-0.75f, -0.38f, 0f, 0.38f, 0.75f); low = listOf(-0.56f, -0.19f, 0.19f, 0.56f) }
    }
    val halfW = hw * wide.coerceIn(0.5f, 1.25f)
    val cx = 0.5f + shift
    val cy = 0.675f
    fun yU(u: Float) = cy - lift + lift * 1.35f * (1f - u * u)
    fun hAt(u: Float): Float {
        val e = (1f - u * u).coerceAtLeast(0f).pow(round)
        return (hClosed + 0.10f * open) * e
    }
    fun px(u: Float) = (cx + u * halfW) * s
    val n = 28
    val path = Path()
    for (i in 0..n) { val u = -1f + 2f * i / n; val x = px(u); val y = yU(u) * s; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    for (i in n downTo 0) { val u = -1f + 2f * i / n; path.lineTo(px(u), (yU(u) + hAt(u)) * s) }
    path.close()
    drawPath(path, lip, style = Stroke(0.026f * s, join = StrokeJoin.Round))
    drawPath(path, brush)
    drawPath(path, brush, style = Stroke(0.014f * s, join = StrokeJoin.Round))
    val b = path.getBounds()
    clipPath(path) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF3A0B06).copy(alpha = 0.55f), Color.Transparent), startY = b.top, endY = b.top + b.height * 0.5f), b.topLeft, b.size)
        // Teeth are the skin left standing: upper ones hang from the top edge, lower ones rise from the bottom edge.
        val tw = (0.062f * s) * (if (mood == FaceMood.SPOOKY) 0.85f else 1f)
        val skinTop = Color(0xFFD94642); val skinBot = Color(0xFFB02D31)
        fun tooth(u: Float, fromTop: Boolean) {
            val h = hAt(u)
            if (h < 0.012f) return
            val x = px(u)
            // Closed, the teeth fill most of the cut; open, they stay short so the mouth reads as open.
            val th = h * (0.32f + 0.22f * (1f - open))
            // Each tooth runs past its edge of the cut, so it reads as skin left standing, never a floating block.
            val r = if (fromTop) Rect(x - tw / 2, (yU(u) - 0.04f) * s, x + tw / 2, (yU(u) + th) * s)
            else Rect(x - tw / 2, (yU(u) + h - th) * s, x + tw / 2, (yU(u) + h + 0.04f) * s)
            val tp = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(tw * 0.28f))) }
            drawPath(tp, Brush.verticalGradient(listOf(skinTop, skinBot), r.top, r.bottom))
            drawPath(tp, Color(0xFF4B1007).copy(alpha = 0.55f), style = Stroke(0.006f * s))
        }
        up.forEach { tooth(it, true) }
        low.forEach { tooth(it, false) }
    }
}


/**
 * The carved tomato as a plain Android View, for the floating Pomo that lives in its own window outside Compose.
 * It redraws about 20 times a second only while [play] is on; [pause] stops every frame.
 */
class PumpkinView(context: android.content.Context) : android.view.View(context) {
    var mood: FaceMood = FaceMood.NEUTRAL
        set(v) { field = v; invalidate() }
    private var playing = false
    private var t = 3.7f
    private var last = 0L
    private val scope = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
    private val density = androidx.compose.ui.unit.Density(context.resources.displayMetrics.density)
    private val tick = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!playing) return
            if (last == 0L) last = now
            if (now - last >= 49_000_000L) { t += (now - last) / 1e9f; last = now; invalidate() }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun play(m: FaceMood) {
        mood = m
        if (playing) return
        playing = true; last = 0L
        android.view.Choreographer.getInstance().postFrameCallback(tick)
    }

    fun pause() {
        playing = false
        android.view.Choreographer.getInstance().removeFrameCallback(tick)
        invalidate()
    }

    override fun onDetachedFromWindow() { pause(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val glow = PumpkinMouth.glow(mood) + if (playing) 0.05f * sin(t * 6.1f) + 0.03f * sin(t * 13.7f + 1.3f) else 0f
        scope.draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(s, s)) {
            drawPumpkin(s, t, mood, 0f, 1f, glow.coerceIn(0.2f, 1f), playing)
        }
    }
}
