package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import kotlin.random.Random

/** True while another screen (Deck, chat, usage, the app graveyard) covers home. The world stops moving then. */
object HomeCover {
    val covered = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * A quiet graveyard mood behind the plain home, seen from above in flat charcoal on black.
 * Everything sits at the screen edges or in the open bands between the page's blocks, never behind a tile.
 * The ground is drawn once into a bitmap. Only leaves, fireflies, eyes and one small ghost move, about 20 times
 * a second, and only while home is on screen. Reduced motion draws one still frame. It never takes a touch.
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

    /** An open band of the home page where nothing else is drawn. Moving things stay inside one. */
    private class Zone(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        val wd get() = x1 - x0
        val ht get() = y1 - y0
    }
    private val zBetween = Zone(0.06f * w, 0.352f * h, 0.94f * w, 0.405f * h)
    private val zBelow = Zone(0.05f * w, 0.625f * h, 0.95f * w, 0.715f * h)
    private val zTop = Zone(0.48f * w, 0.040f * h, 0.96f * w, 0.135f * h)
    private val zBeside = Zone(0.30f * w, 0.566f * h, 0.86f * w, 0.600f * h)
    private val zones = listOf(zBelow, zTop, zBetween, zBeside)

    private val edge = 14 * dp

    private class Shrub(val x: Float, val y: Float, val r: Float, val eyes: Boolean)

    /** Shrubs hug the left and right edges, so they never lie under a tile. */
    private val shrubs: List<Shrub> = run {
        val e = 2 * dp
        listOf(
            Shrub(e, 0.115f * h, 15 * dp, false), Shrub(w - e, 0.19f * h, 16 * dp, true),
            Shrub(e, 0.31f * h, 14 * dp, true), Shrub(w - e, 0.40f * h, 15 * dp, false),
            Shrub(e, 0.50f * h, 16 * dp, false), Shrub(w - e, 0.585f * h, 14 * dp, true),
            Shrub(e, 0.67f * h, 16 * dp, true), Shrub(w - e, 0.70f * h, 15 * dp, false),
            Shrub(e, 0.81f * h, 14 * dp, false), Shrub(w - e, 0.86f * h, 16 * dp, false),
        )
    }

    private val leafPath = Path().apply {
        moveTo(-1f, 0f); cubicTo(-0.5f, -0.62f, 0.5f, -0.62f, 1f, 0f); cubicTo(0.5f, 0.62f, -0.5f, 0.62f, -1f, 0f); close()
    }
    private val leafColors = listOf(Color(0xFF1A130E), Color(0xFF15100C), Color(0xFF1E160F), Color(0xFF120F0C))

    private fun DrawScope.leaf(x: Float, y: Float, len: Float, deg: Float, c: Color) {
        translate(x, y) { rotate(deg, Offset.Zero) { scale(len, len, Offset.Zero) { drawPath(leafPath, c) } } }
    }

    private fun DrawScope.shrub(s: Shrub, rnd: Random) {
        val r = s.r
        drawCircle(Color(0x99000000), r * 1.1f, Offset(s.x + 2 * dp, s.y + 2 * dp))
        val greens = listOf(Color(0xFF060A07), Color(0xFF080D09), Color(0xFF0A110B))
        repeat(7) {
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val dd = r * 0.5f * rnd.nextFloat()
            drawCircle(greens[rnd.nextInt(greens.size)], r * (0.42f + 0.2f * rnd.nextFloat()), Offset(s.x + cos(a) * dd, s.y + sin(a) * dd))
        }
        repeat(9) {
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val dd = r * 0.65f * rnd.nextFloat()
            leaf(s.x + cos(a) * dd, s.y + sin(a) * dd, r * (0.2f + 0.12f * rnd.nextFloat()), a * 180f / PI.toFloat(), Color(0xFF0C150E).copy(alpha = 0.8f))
        }
    }

    private fun DrawScope.rocks(x: Float, y: Float, r: Float, rnd: Random) {
        repeat(3) { i ->
            val rx = x + (i - 1) * r * 0.9f + (rnd.nextFloat() - 0.5f) * r * 0.4f
            val ry = y + (rnd.nextFloat() - 0.5f) * r * 0.8f
            val rr = r * (0.45f + 0.35f * rnd.nextFloat())
            drawOval(Color(0x99000000), Offset(rx - rr + dp, ry - rr * 0.8f + 1.5f * dp), Size(rr * 2, rr * 1.7f))
            drawOval(Brush.linearGradient(listOf(Color(0xFF20252C), Color(0xFF101318)), Offset(rx - rr, ry - rr), Offset(rx + rr, ry + rr)),
                Offset(rx - rr, ry - rr * 0.85f), Size(rr * 2, rr * 1.7f))
        }
    }

    private fun DrawScope.bone(x: Float, y: Float, len: Float, deg: Float) {
        val a = deg * PI.toFloat() / 180f
        val dx = cos(a) * len / 2; val dy = sin(a) * len / 2
        val c = Color(0xFF3A404A)
        drawLine(Color(0x77000000), Offset(x - dx + dp, y - dy + dp), Offset(x + dx + dp, y + dy + dp), strokeWidth = 2.4f * dp, cap = StrokeCap.Round)
        drawLine(c, Offset(x - dx, y - dy), Offset(x + dx, y + dy), strokeWidth = 2.2f * dp, cap = StrokeCap.Round)
        for (sg in floatArrayOf(-1f, 1f)) {
            val ex = x + dx * sg; val ey = y + dy * sg
            val nx = -sin(a) * 1.4f * dp; val ny = cos(a) * 1.4f * dp
            drawCircle(c, 1.7f * dp, Offset(ex + nx, ey + ny)); drawCircle(c, 1.7f * dp, Offset(ex - nx, ey - ny))
        }
    }

    private fun DrawScope.stump(x: Float, y: Float, r: Float) {
        drawCircle(Color(0x99000000), r * 1.1f, Offset(x + dp, y + 1.5f * dp))
        drawCircle(Color(0xFF15110D), r, Offset(x, y))
        drawCircle(Color(0xFF1E1812), r * 0.78f, Offset(x, y))
        drawCircle(Color(0xFF15110D), r * 0.5f, Offset(x, y), style = Stroke(0.7f * dp))
        drawCircle(Color(0xFF15110D), r * 0.25f, Offset(x, y), style = Stroke(0.7f * dp))
    }

    /** A dead tree from above: bare branches fanning out from a small trunk. */
    private fun DrawScope.deadTree(x: Float, y: Float, r: Float, rnd: Random) {
        val bark = Color(0xFF17120E)
        fun br(px: Float, py: Float, ang: Float, len: Float, wd: Float, depth: Int) {
            if (depth == 0 || len < 2 * dp) return
            val ex = px + cos(ang) * len; val ey = py + sin(ang) * len
            drawLine(Color(0x55000000), Offset(px + dp, py + dp), Offset(ex + dp, ey + dp), strokeWidth = wd, cap = StrokeCap.Round)
            drawLine(bark, Offset(px, py), Offset(ex, ey), strokeWidth = wd, cap = StrokeCap.Round)
            br(ex, ey, ang + 0.5f + rnd.nextFloat() * 0.3f, len * 0.7f, wd * 0.7f, depth - 1)
            br(ex, ey, ang - 0.5f - rnd.nextFloat() * 0.3f, len * 0.68f, wd * 0.7f, depth - 1)
        }
        repeat(5) { i -> br(x, y, i * 1.2566f + rnd.nextFloat() * 0.4f, r * 0.5f, 2.4f * dp, 3) }
        drawCircle(Color(0xFF1C1611), 3f * dp, Offset(x, y))
    }

    /** A small headstone from above: a thin slab with a cross cut into it, a soft shadow on the soil. */
    private fun DrawScope.headstone(x: Float, y: Float, sw: Float, sh: Float, deg: Float) {
        val cr = CornerRadius(sw * 0.42f, sw * 0.42f)
        translate(x, y) {
            rotate(deg, Offset.Zero) {
                drawRoundRect(Color(0xAA000000), Offset(-sw / 2 + 1.5f * dp, -sh / 2 + 2.5f * dp), Size(sw, sh), cr)
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF222830), Color(0xFF13171C)), Offset(-sw / 2, -sh / 2), Offset(sw / 2, sh / 2)),
                    Offset(-sw / 2, -sh / 2), Size(sw, sh), cr)
                drawRoundRect(Color(0xFF2A3038), Offset(-sw / 2, -sh / 2), Size(sw, sh), cr, style = Stroke(0.8f * dp))
                val c = Color(0xFF0B0E11)
                val top = -sh / 2 + sw * 0.55f
                drawLine(c, Offset(0f, top), Offset(0f, top + sh * 0.5f), strokeWidth = 1.9f * dp)
                drawLine(c, Offset(-sw * 0.24f, top + sh * 0.14f), Offset(sw * 0.24f, top + sh * 0.14f), strokeWidth = 1.9f * dp)
            }
        }
    }

    /** Resting decor. Only at the edges and inside the open bands. */
    private fun DrawScope.decor(rnd: Random) {
        val l = 8 * dp; val r = w - 8 * dp
        // The band under the last row: a few small headstones, a stump, rocks and a bone.
        val gy = 0.668f * h
        headstone(0.20f * w, gy, 17 * dp, 25 * dp, -5f)
        headstone(0.46f * w, gy + 3 * dp, 16 * dp, 23 * dp, 3f)
        headstone(0.72f * w, gy - 2 * dp, 18 * dp, 26 * dp, 7f)
        rocks(0.33f * w, gy + 10 * dp, 6 * dp, rnd)
        bone(0.59f * w, gy + 12 * dp, 13 * dp, 20f)
        stump(0.90f * w, gy + 6 * dp, 7 * dp)
        // The open top right, beside the clock.
        deadTree(0.88f * w, 0.082f * h, 17 * dp, rnd)
        rocks(0.60f * w, 0.108f * h, 5 * dp, rnd)
        bone(0.72f * w, 0.115f * h, 12 * dp, -15f)
        // Beside the "All apps" row.
        stump(0.56f * w, 0.583f * h, 6 * dp)
        bone(0.74f * w, 0.585f * h, 11 * dp, 160f)
        // The edge strips, small and low.
        rocks(l, 0.205f * h, 5 * dp, rnd); rocks(r, 0.325f * h, 5 * dp, rnd); rocks(l, 0.64f * h, 5 * dp, rnd); rocks(r, 0.80f * h, 5 * dp, rnd)
        stump(l, 0.41f * h, 7 * dp); stump(r, 0.665f * h, 7 * dp)
        deadTree(l, 0.745f * h, 15 * dp, rnd)
        bone(l, 0.375f * h, 11 * dp, 70f); bone(r, 0.545f * h, 11 * dp, -60f); bone(r, 0.375f * h, 11 * dp, 110f)
    }

    private fun inFree(x: Float, y: Float): Boolean = x < edge || x > w - edge || zones.any { x in it.x0..it.x1 && y in it.y0..it.y1 }

    /** Soil with grain, resting leaves and pebbles in the free places, decor, shrubs, then a fade into shadow at both edges. */
    private val ground: ImageBitmap = run {
        val img = ImageBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        val canvas = androidx.compose.ui.graphics.Canvas(img)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(dp), androidx.compose.ui.unit.LayoutDirection.Ltr, canvas, size,
        ) {
            val rnd = Random(11)
            drawRect(Soil, Offset.Zero, size)
            repeat(18) {
                val c = Offset(rnd.nextFloat() * w, rnd.nextFloat() * h)
                val rad = (60 + rnd.nextInt(110)) * dp
                val tint = if (rnd.nextBoolean()) Color(0xFF0A0B0E) else Color(0xFF020304)
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.5f), Color.Transparent), c, rad), rad, c)
            }
            val grains = (w * h / (dp * dp * 22f)).toInt()
            repeat(grains) {
                val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                val k = rnd.nextFloat()
                val c = when {
                    k < 0.6f -> Color(0xFF111418).copy(alpha = 0.3f + 0.35f * rnd.nextFloat())
                    k < 0.9f -> Color(0xFF010203).copy(alpha = 0.6f)
                    else -> Color(0xFF1A1D22).copy(alpha = 0.45f)
                }
                val s = (0.7f + 0.9f * rnd.nextFloat()) * dp
                drawRect(c, Offset(x, y), Size(s, s * (0.6f + 0.6f * rnd.nextFloat())))
            }
            repeat(160) { // twigs, pebbles and resting leaves, only where nothing sits above them
                val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                val k = rnd.nextInt(3)
                if (inFree(x, y)) when (k) {
                    0 -> drawCircle(Color(0xFF14171C), (0.8f + rnd.nextFloat()) * dp, Offset(x, y))
                    1 -> drawLine(Color(0xFF110E0B), Offset(x, y), Offset(x + (rnd.nextFloat() - 0.5f) * 12 * dp, y + (rnd.nextFloat() - 0.5f) * 5 * dp), strokeWidth = 0.8f * dp)
                    else -> leaf(x, y, (3f + 3f * rnd.nextFloat()) * dp, rnd.nextFloat() * 360f, leafColors[rnd.nextInt(leafColors.size)])
                }
            }
            decor(Random(9))
            val sr = Random(5)
            shrubs.forEach { shrub(it, sr) }
            // Fade into shadow toward both side edges, so nothing looks cut off.
            val fw = 30 * dp
            drawRect(Brush.horizontalGradient(listOf(Soil.copy(alpha = 0.85f), Color.Transparent), 0f, fw), Offset.Zero, Size(fw, h))
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Soil.copy(alpha = 0.85f)), w - fw, w), Offset(w - fw, 0f), Size(fw, h))
        }
        img
    }

    private class Drift(val zone: Int, val fx: Float, val fy: Float, val v: Float, val ph: Float, val spin: Float, val len: Float, val ci: Int)
    private val drifting = run {
        val r = Random(23)
        List(7) { Drift(it % zones.size, r.nextFloat(), r.nextFloat(), 4f + r.nextFloat() * 5f, r.nextFloat() * 6.28f, (r.nextFloat() - 0.5f) * 40f, 3.5f + r.nextFloat() * 2.5f, r.nextInt(leafColors.size)) }
    }

    private class Fly(val zone: Int, val sp: Float, val ph: Float, val green: Boolean)
    private val flies = listOf(Fly(0, 0.15f, 0.2f, true), Fly(1, 0.17f, 1.9f, false), Fly(0, 0.13f, 3.4f, false), Fly(2, 0.2f, 4.8f, true), Fly(3, 0.16f, 5.5f, true))
    private val glowGreen = Brush.radialGradient(listOf(Color(0xFF05EC8C).copy(alpha = 0.8f), Color(0xFF05EC8C).copy(alpha = 0.16f), Color.Transparent), Offset.Zero, 8 * dp)
    private val glowWarm = Brush.radialGradient(listOf(Color(0xFFFFF3D6).copy(alpha = 0.8f), Color(0xFFFFE2A0).copy(alpha = 0.14f), Color.Transparent), Offset.Zero, 8 * dp)
    private val eyeGlow = Brush.radialGradient(listOf(Color(0x30FFFFFF), Color.Transparent), Offset.Zero, 8 * dp)

    private val eyeSites = shrubs.filter { it.eyes }

    private fun DrawScope.ghost(x: Float, y: Float, sz: Float, a: Float) {
        val body = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2))
            addOval(androidx.compose.ui.geometry.Rect(x - sz * 0.9f, y + sz * 0.1f, x - sz * 0.25f, y + sz * 0.6f))
            addOval(androidx.compose.ui.geometry.Rect(x - sz * 1.4f, y + sz * 0.3f, x - sz * 0.8f, y + sz * 0.7f))
        }
        drawPath(body, Color(0xFFC9CFD8).copy(alpha = a))
        val e = (a * 3f).coerceAtMost(1f)
        drawCircle(Color(0xFF040507).copy(alpha = e), sz * 0.08f, Offset(x - sz * 0.17f, y - sz * 0.05f))
        drawCircle(Color(0xFF040507).copy(alpha = e), sz * 0.08f, Offset(x + sz * 0.17f, y - sz * 0.05f))
    }

    fun draw(s: DrawScope, t: Float) = with(s) {
        drawImage(ground)
        val m = 10 * dp
        for (dr in drifting) {
            val z = zones[dr.zone]
            val span = z.wd - 2 * m
            val x = z.x0 + m + ((dr.fx * span + (if (moving) t * dr.v * dp else 0f)) % span)
            val y = z.y0 + m + dr.fy * (z.ht - 2 * m) + (if (moving) sin(t * 0.5f + dr.ph) * 3 * dp else 0f)
            leaf(x, y.coerceIn(z.y0 + m * 0.5f, z.y1 - m * 0.5f), dr.len * dp, dr.ph * 57f + (if (moving) t * dr.spin else 0f), leafColors[dr.ci])
        }
        for (f in flies) {
            val z = zones[f.zone]
            val cx = (z.x0 + z.x1) / 2; val cy = (z.y0 + z.y1) / 2
            val ax = z.wd / 2 - m; val ay = (z.ht / 2 - m * 0.6f).coerceAtLeast(0f)
            val x = cx + ax * sin(t * f.sp * 2f + f.ph) * (0.7f + 0.3f * sin(t * f.sp * 0.7f + f.ph))
            val y = cy + ay * sin(t * f.sp * 3.1f + f.ph * 2f)
            val a = if (moving) 0.4f + 0.5f * sin(t * 1.1f + f.ph * 3f) else 0.55f
            translate(x, y) { drawCircle(if (f.green) glowGreen else glowWarm, 8 * dp, Offset.Zero, alpha = a.coerceIn(0.15f, 1f)) }
        }
        // A small ghost drifts along the open band at the top, beside the clock.
        val gp = (t % 80f) / 80f
        val gf = if (gp < 0.12f) gp / 0.12f else if (gp > 0.88f) (1f - gp) / 0.12f else 1f
        val gx0 = zTop.x0 + 14 * dp; val gx1 = zTop.x1 - 14 * dp
        if (moving) ghost(gx0 + (gx1 - gx0) * gp, h * 0.060f + sin(t * 0.8f) * 3 * dp, 13 * dp, 0.13f * gf)
        else ghost(gx0 + (gx1 - gx0) * 0.35f, h * 0.060f, 13 * dp, 0.10f)
        if (moving) eyeSites.forEachIndexed { i, st -> eyes(st, t, i) }
    }

    /** A pair of eyes opens in the shrub, blinks once, closes. Each site has its own slow rhythm, so only one or two show at a time. */
    private fun DrawScope.eyes(st: Shrub, t: Float, i: Int) {
        val period = 19f + i * 3.7f
        val u = (t + i * 5.1f) % period
        val life = 3.4f
        if (u > life) return
        val open = when {
            u < 0.5f -> u / 0.5f
            u > life - 0.45f -> (life - u) / 0.45f
            u in 1.6f..1.85f -> 0.08f
            else -> 1f
        }
        val ex = if (st.x < w / 2) st.x + st.r * 0.55f else st.x - st.r * 0.55f
        val ey = st.y + (i % 2 - 0.5f) * st.r * 0.3f
        val gap = 3.6f * dp
        translate(ex, ey) { drawCircle(eyeGlow, 8 * dp, Offset.Zero, alpha = open) }
        for (sx in floatArrayOf(-gap, gap)) {
            val ew = 2.1f * dp; val eh = 2.8f * dp * open.coerceAtLeast(0.04f)
            drawOval(Color(0xFFE6E9ED).copy(alpha = 0.85f * open.coerceAtLeast(0.2f)), Offset(ex + sx - ew, ey - eh), Size(ew * 2, eh * 2))
        }
    }
}
