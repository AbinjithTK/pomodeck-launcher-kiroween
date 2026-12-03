package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import com.ajstudio.pomodecklauncher.domain.Graveyard
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** True while another screen (Deck, chat, usage, the app graveyard) covers home. The world stops moving then. */
object HomeCover {
    val covered = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * The graveyard seen from straight above, behind the home screen: black soil, dead leaves, shrubs at the edges,
 * a few fireflies and now and then a pair of eyes in a shrub. The ground and shrubs are drawn once into a bitmap.
 * Only the leaves, fireflies and eyes move, about 20 times a second, and only while home is on screen.
 * Reduced motion draws one still frame with no eyes. It sits under the icons and never takes a touch.
 */
@Composable
fun GraveyardWorld(mode: Graveyard.WorldMode, modifier: Modifier = Modifier) {
    if (mode == Graveyard.WorldMode.OFF) return
    val covered by HomeCover.covered.collectAsState()
    val time = rememberSceneTime(Graveyard.shouldAnimate(mode, !covered), 14f, frameMs = 50L)
    androidx.compose.foundation.layout.Box(
        // Its own layer, so a tick redraws only the world and never the icons above it.
        modifier.fillMaxSize().graphicsLayer().drawWithCache {
            val scene = Scene(size, this, mode == Graveyard.WorldMode.MOVING)
            onDrawBehind { scene.draw(this, time.value) }
        },
    )
}

private val Soil = Color(0xFF040507)

private class Scene(val size: Size, d: androidx.compose.ui.unit.Density, val moving: Boolean) {
    val w = size.width
    val h = size.height
    val dp = d.density

    private class Shrub(val x: Float, val y: Float, val r: Float, val eyes: Boolean)

    /** Shrubs sit on the edges and in the corners, so they never lie under a row of apps. */
    private val shrubs: List<Shrub> = run {
        val e = 3 * dp
        listOf(
            Shrub(e, 0.115f * h, 21 * dp, false), Shrub(w - e, 0.20f * h, 24 * dp, true),
            Shrub(e, 0.30f * h, 19 * dp, true), Shrub(w - e, 0.40f * h, 20 * dp, false),
            Shrub(e, 0.50f * h, 22 * dp, false), Shrub(w - e, 0.58f * h, 19 * dp, true),
            Shrub(e, 0.66f * h, 24 * dp, true), Shrub(w - e, 0.73f * h, 22 * dp, false),
            Shrub(e, 0.80f * h, 18 * dp, false), Shrub(w - e, 0.86f * h, 25 * dp, false),
            Shrub(0.50f * w, h + 6 * dp, 30 * dp, false), Shrub(0.16f * w, h + 2 * dp, 26 * dp, false),
        )
    }

    private val leafPath = Path().apply {
        moveTo(-1f, 0f); cubicTo(-0.5f, -0.62f, 0.5f, -0.62f, 1f, 0f); cubicTo(0.5f, 0.62f, -0.5f, 0.62f, -1f, 0f); close()
    }
    private val leafColors = listOf(Color(0xFF241A12), Color(0xFF1B140E), Color(0xFF2A1E13), Color(0xFF17130F), Color(0xFF211710))

    private fun DrawScope.leaf(x: Float, y: Float, len: Float, deg: Float, c: Color, vein: Boolean = true) {
        translate(x, y) {
            rotate(deg, Offset.Zero) {
                scale(len, len, Offset.Zero) { drawPath(leafPath, c) }
                if (vein) drawLine(Color(0x66000000), Offset(-len * 0.85f, 0f), Offset(len * 0.8f, 0f), strokeWidth = 0.7f * dp)
            }
        }
    }

    private fun DrawScope.shrub(s: Shrub, rnd: Random) {
        val r = s.r
        // A soft shadow on the soil, then rounded masses of leaf seen from above, lighter at the upper left.
        drawCircle(Color(0xAA000000), r * 1.15f, Offset(s.x + 2 * dp, s.y + 3 * dp))
        val greens = listOf(Color(0xFF070C09), Color(0xFF0A110C), Color(0xFF0D170F), Color(0xFF0B130D))
        repeat(9) {
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val dd = r * 0.55f * rnd.nextFloat()
            drawCircle(greens[rnd.nextInt(greens.size)], r * (0.42f + 0.2f * rnd.nextFloat()), Offset(s.x + cos(a) * dd, s.y + sin(a) * dd))
        }
        repeat(14) {
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val dd = r * 0.7f * rnd.nextFloat()
            leaf(s.x + cos(a) * dd - r * 0.1f, s.y + sin(a) * dd - r * 0.1f, r * (0.22f + 0.14f * rnd.nextFloat()),
                a * 180f / PI.toFloat(), Color(0xFF101D14).copy(alpha = 0.55f + 0.4f * rnd.nextFloat()), vein = false)
        }
        drawCircle(Brush.radialGradient(listOf(Color(0x3322402B), Color.Transparent), Offset(s.x - r * 0.3f, s.y - r * 0.3f), r * 0.6f), r * 0.6f, Offset(s.x - r * 0.3f, s.y - r * 0.3f))
    }

    private fun DrawScope.rocks(x: Float, y: Float, r: Float, rnd: Random) {
        repeat(3) { i ->
            val rx = x + (i - 1) * r * 0.9f + (rnd.nextFloat() - 0.5f) * r * 0.4f
            val ry = y + (rnd.nextFloat() - 0.5f) * r * 0.8f
            val rr = r * (0.45f + 0.35f * rnd.nextFloat())
            drawOval(Color(0xAA000000), Offset(rx - rr + dp, ry - rr * 0.8f + 2 * dp), Size(rr * 2, rr * 1.7f))
            drawOval(Brush.linearGradient(listOf(Color(0xFF30363F), Color(0xFF15191F)), Offset(rx - rr, ry - rr), Offset(rx + rr, ry + rr)),
                Offset(rx - rr, ry - rr * 0.85f), Size(rr * 2, rr * 1.7f))
        }
    }

    private fun DrawScope.bone(x: Float, y: Float, len: Float, deg: Float) {
        val a = deg * PI.toFloat() / 180f
        val dx = cos(a) * len / 2; val dy = sin(a) * len / 2
        val c = Color(0xFF5E6672).copy(alpha = 0.75f)
        val round = androidx.compose.ui.graphics.StrokeCap.Round
        drawLine(Color(0x88000000), Offset(x - dx + dp, y - dy + 1.5f * dp), Offset(x + dx + dp, y + dy + 1.5f * dp), strokeWidth = 2.6f * dp, cap = round)
        drawLine(c, Offset(x - dx, y - dy), Offset(x + dx, y + dy), strokeWidth = 2.4f * dp, cap = round)
        for (sg in floatArrayOf(-1f, 1f)) {
            val ex = x + dx * sg; val ey = y + dy * sg
            val nx = -sin(a) * 1.5f * dp; val ny = cos(a) * 1.5f * dp
            drawCircle(c, 1.9f * dp, Offset(ex + nx, ey + ny)); drawCircle(c, 1.9f * dp, Offset(ex - nx, ey - ny))
        }
    }

    private fun DrawScope.stump(x: Float, y: Float, r: Float) {
        drawCircle(Color(0xAA000000), r * 1.1f, Offset(x + dp, y + 2 * dp))
        drawCircle(Color(0xFF1B1611), r, Offset(x, y))
        drawCircle(Color(0xFF2A2119), r * 0.78f, Offset(x, y))
        drawCircle(Color(0xFF1B1611), r * 0.5f, Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(0.8f * dp))
        drawCircle(Color(0xFF1B1611), r * 0.25f, Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(0.8f * dp))
    }

    /** A dead tree from above: bare branches fanning out from a small trunk. */
    private fun DrawScope.deadTree(x: Float, y: Float, r: Float, rnd: Random) {
        val bark = Color(0xFF1C1612)
        val round = androidx.compose.ui.graphics.StrokeCap.Round
        fun br(px: Float, py: Float, ang: Float, len: Float, wd: Float, depth: Int) {
            if (depth == 0 || len < 2 * dp) return
            val ex = px + cos(ang) * len; val ey = py + sin(ang) * len
            drawLine(Color(0x66000000), Offset(px + dp, py + 1.5f * dp), Offset(ex + dp, ey + 1.5f * dp), strokeWidth = wd, cap = round)
            drawLine(bark, Offset(px, py), Offset(ex, ey), strokeWidth = wd, cap = round)
            br(ex, ey, ang + 0.5f + rnd.nextFloat() * 0.3f, len * 0.7f, wd * 0.7f, depth - 1)
            br(ex, ey, ang - 0.5f - rnd.nextFloat() * 0.3f, len * 0.68f, wd * 0.7f, depth - 1)
        }
        repeat(5) { i -> br(x, y, i * 1.2566f + rnd.nextFloat() * 0.4f, r * 0.55f, 2.6f * dp, 3) }
        drawCircle(Color(0xFF241C15), 3.4f * dp, Offset(x, y))
    }

    private fun DrawScope.flagstone(x: Float, y: Float, sw: Float, sh: Float, deg: Float) {
        val cr = androidx.compose.ui.geometry.CornerRadius(4 * dp)
        translate(x, y) {
            rotate(deg, Offset.Zero) {
                drawRoundRect(Color(0xAA000000), Offset(-sw / 2 + dp, -sh / 2 + 2 * dp), Size(sw, sh), cr)
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF232830), Color(0xFF14181D)), Offset(-sw / 2, -sh / 2), Offset(sw / 2, sh / 2)),
                    Offset(-sw / 2, -sh / 2), Size(sw, sh), cr)
                drawRoundRect(Color(0xFF2B313A), Offset(-sw / 2, -sh / 2), Size(sw, sh), cr, style = androidx.compose.ui.graphics.drawscope.Stroke(0.8f * dp))
            }
        }
    }

    /** Sparse set dressing, only in the strips at the screen edges and the empty top right, so it is never under an icon or a label. */
    private fun DrawScope.decor(rnd: Random) {
        val l = 13 * dp; val r = w - 12 * dp
        listOf(0.64f to 0.050f, 0.72f to 0.062f, 0.80f to 0.050f, 0.88f to 0.064f).forEachIndexed { i, (fx, fy) ->
            flagstone(fx * w, fy * h, (24 + (i % 2) * 5) * dp, 15 * dp, (i * 17 - 20).toFloat())
        }
        rocks(l, 0.205f * h, 7 * dp, rnd); rocks(r, 0.325f * h, 7 * dp, rnd); rocks(8 * dp, 0.64f * h, 6 * dp, rnd); rocks(r, 0.80f * h, 7 * dp, rnd)
        stump(l + 2 * dp, 0.405f * h, 10 * dp); stump(r - 2 * dp, 0.665f * h, 9 * dp)
        deadTree(r - 4 * dp, 0.13f * h, 24 * dp, rnd); deadTree(l + 2 * dp, 0.745f * h, 22 * dp, rnd)
        bone(l + 3 * dp, 0.455f * h, 14 * dp, 35f); bone(r - 3 * dp, 0.545f * h, 13 * dp, -50f); bone(l + 5 * dp, 0.835f * h, 12 * dp, 80f)
        repeat(7) {
            val px = if (it % 2 == 0) rnd.nextFloat() * 20 * dp else w - rnd.nextFloat() * 20 * dp
            drawOval(Color(0xFF0D0F12).copy(alpha = 0.7f), Offset(px - 18 * dp, rnd.nextFloat() * h), Size(36 * dp, 20 * dp))
        }
    }

    private fun DrawScope.ghost(x: Float, y: Float, sz: Float, a: Float) {
        val body = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2))
            addOval(androidx.compose.ui.geometry.Rect(x - sz * 0.9f, y + sz * 0.1f, x - sz * 0.25f, y + sz * 0.6f))
            addOval(androidx.compose.ui.geometry.Rect(x - sz * 1.4f, y + sz * 0.3f, x - sz * 0.8f, y + sz * 0.7f))
        }
        drawPath(body, Color(0xFFDDE2EA).copy(alpha = a))
        drawCircle(Color(0xFF040507).copy(alpha = (a * 3f).coerceAtMost(1f)), sz * 0.08f, Offset(x - sz * 0.17f, y - sz * 0.05f))
        drawCircle(Color(0xFF040507).copy(alpha = (a * 3f).coerceAtMost(1f)), sz * 0.08f, Offset(x + sz * 0.17f, y - sz * 0.05f))
    }

    /** Soil with grain and blotches, a few resting leaves and the shrubs. Drawn once. */
    private val ground: ImageBitmap = run {
        val img = ImageBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        val canvas = androidx.compose.ui.graphics.Canvas(img)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(dp), androidx.compose.ui.unit.LayoutDirection.Ltr, canvas, size,
        ) {
            val rnd = Random(11)
            drawRect(Soil, Offset.Zero, size)
            repeat(26) {
                val c = Offset(rnd.nextFloat() * w, rnd.nextFloat() * h)
                val rad = (50 + rnd.nextInt(110)) * dp
                val tint = if (rnd.nextBoolean()) Color(0xFF0E1013) else Color(0xFF020304)
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.55f), Color.Transparent), c, rad), rad, c)
            }
            val grains = (w * h / (dp * dp * 14f)).toInt()
            repeat(grains) {
                val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                val k = rnd.nextFloat()
                val c = when {
                    k < 0.55f -> Color(0xFF15181D).copy(alpha = 0.35f + 0.4f * rnd.nextFloat())
                    k < 0.9f -> Color(0xFF010203).copy(alpha = 0.7f)
                    else -> Color(0xFF22262D).copy(alpha = 0.55f)
                }
                val s = (0.7f + 1.1f * rnd.nextFloat()) * dp
                drawRect(c, Offset(x, y), Size(s, s * (0.6f + 0.6f * rnd.nextFloat())))
            }
            repeat(70) { // twigs and pebbles
                val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                if (rnd.nextBoolean()) drawCircle(Color(0xFF1A1D23), (0.8f + rnd.nextFloat()) * dp, Offset(x, y))
                else drawLine(Color(0xFF16120E), Offset(x, y), Offset(x + (rnd.nextFloat() - 0.5f) * 14 * dp, y + (rnd.nextFloat() - 0.5f) * 6 * dp), strokeWidth = 0.9f * dp)
            }
            repeat(34) { leaf(rnd.nextFloat() * w, rnd.nextFloat() * h, (3.5f + 3.5f * rnd.nextFloat()) * dp, rnd.nextFloat() * 360f, leafColors[rnd.nextInt(leafColors.size)].copy(alpha = 0.85f)) }
            decor(Random(9))
            val sr = Random(5)
            shrubs.forEach { shrub(it, sr) }
        }
        img
    }

    private class Drift(val bx: Float, val by: Float, val v: Float, val sway: Float, val ph: Float, val spin: Float, val len: Float, val ci: Int)
    private val drifting = run {
        val r = Random(23)
        List(9) { Drift(r.nextFloat(), r.nextFloat(), 5f + r.nextFloat() * 6f, 8f + r.nextFloat() * 14f, r.nextFloat() * 6.28f, (r.nextFloat() - 0.5f) * 40f, 4f + r.nextFloat() * 3f, r.nextInt(leafColors.size)) }
    }

    private class Fly(val bx: Float, val by: Float, val ax: Float, val ay: Float, val sp: Float, val ph: Float, val green: Boolean)
    private val flies = listOf(
        Fly(0.30f, 0.30f, 0.16f, 0.07f, 0.17f, 0.2f, true), Fly(0.72f, 0.46f, 0.14f, 0.08f, 0.14f, 1.9f, false),
        Fly(0.45f, 0.64f, 0.18f, 0.06f, 0.19f, 3.4f, true), Fly(0.20f, 0.80f, 0.12f, 0.05f, 0.15f, 4.8f, true),
        Fly(0.80f, 0.14f, 0.10f, 0.06f, 0.21f, 5.5f, false),
    )
    private val glowGreen = Brush.radialGradient(listOf(Color(0xFF05EC8C).copy(alpha = 0.85f), Color(0xFF05EC8C).copy(alpha = 0.18f), Color.Transparent), Offset.Zero, 9 * dp)
    private val glowWarm = Brush.radialGradient(listOf(Color(0xFFFFF3D6).copy(alpha = 0.85f), Color(0xFFFFE2A0).copy(alpha = 0.16f), Color.Transparent), Offset.Zero, 9 * dp)
    private val eyeGlow = Brush.radialGradient(listOf(Color(0x33FFFFFF), Color.Transparent), Offset.Zero, 9 * dp)

    private val eyeSites = shrubs.filter { it.eyes }

    fun draw(s: DrawScope, t: Float) = with(s) {
        drawImage(ground)
        for (dr in drifting) {
            val y = (dr.by * (h + 60 * dp) + (if (moving) t * dr.v * dp else 0f)) % (h + 60 * dp) - 30 * dp
            val x = dr.bx * w + (if (moving) sin(t * 0.35f + dr.ph) * dr.sway * dp else 0f)
            leaf(x, y, dr.len * dp, dr.ph * 57f + (if (moving) t * dr.spin else 0f), leafColors[dr.ci])
        }
        for (f in flies) {
            val x = (f.bx + f.ax * sin(t * f.sp * 2f + f.ph) + 0.04f * sin(t * f.sp * 5f)) * w
            val y = (f.by + f.ay * sin(t * f.sp * 3.1f + f.ph * 2f)) * h
            val a = if (moving) 0.45f + 0.5f * sin(t * 1.1f + f.ph * 3f).coerceAtLeast(-0.4f) else 0.6f
            translate(x, y) { drawCircle(if (f.green) glowGreen else glowWarm, 9 * dp, Offset.Zero, alpha = a.coerceIn(0.15f, 1f)) }
        }
        // A small ghost drifts slowly along the empty band at the top, beside the clock.
        val gp = (t % 70f) / 70f
        val gf = if (gp < 0.1f) gp / 0.1f else if (gp > 0.9f) (1f - gp) / 0.1f else 1f
        if (moving) ghost(w * (0.50f + 0.45f * gp), h * 0.092f + sin(t * 0.8f) * 4 * dp, 15 * dp, 0.16f * gf)
        else ghost(w * 0.74f, h * 0.092f, 15 * dp, 0.12f)
        if (moving) eyeSites.forEachIndexed { i, st -> eyes(st, t, i) }
    }

    /** A pair of eyes opens in the shrub, blinks once, closes. Each site has its own slow rhythm, so only one or two show at a time. */
    private fun DrawScope.eyes(st: Shrub, t: Float, i: Int) {
        val period = 17f + i * 3.3f
        val u = (t + i * 5.1f) % period
        val life = 3.4f
        if (u > life) return
        val open = when {
            u < 0.5f -> u / 0.5f
            u > life - 0.45f -> (life - u) / 0.45f
            u in 1.6f..1.85f -> 0.08f
            else -> 1f
        }
        val ex = if (st.x < w / 2) st.x + st.r * 0.30f else st.x - st.r * 0.30f
        val ey = st.y + (i % 2 - 0.5f) * st.r * 0.3f
        val gap = 5.2f * dp
        translate(ex, ey) { drawCircle(eyeGlow, 9 * dp, Offset.Zero, alpha = open) }
        for (sx in floatArrayOf(-gap, gap)) {
            val ew = 2.6f * dp; val eh = 3.4f * dp * open.coerceAtLeast(0.04f)
            drawOval(Color(0xFFF1F3F5).copy(alpha = 0.92f * open.coerceAtLeast(0.2f)), Offset(ex + sx - ew, ey - eh), Size(ew * 2, eh * 2))
        }
    }
}
