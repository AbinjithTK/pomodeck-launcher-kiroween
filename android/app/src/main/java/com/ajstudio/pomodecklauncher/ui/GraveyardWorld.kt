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
 * The ground is drawn once into a bitmap. Only three faint fireflies and two pairs of eyes move, about 20 times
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

    private class Shrub(val x: Float, val y: Float, val r: Float, val eyes: Boolean)

    /** Shrubs hug the left and right edges, so they never lie under a tile. */
    private val shrubs: List<Shrub> = run {
        val e = 2 * dp
        listOf(
            Shrub(w - e, 0.40f * h, 15 * dp, true),
            Shrub(e, 0.67f * h, 16 * dp, true),
        )
    }

    private val leafPath = Path().apply {
        moveTo(-1f, 0f); cubicTo(-0.5f, -0.62f, 0.5f, -0.62f, 1f, 0f); cubicTo(0.5f, 0.62f, -0.5f, 0.62f, -1f, 0f); close()
    }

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

    /** Resting decor, kept to a handful: two faint headstones low on the page and one bare tree by the clock. */
    private fun DrawScope.decor(rnd: Random) {
        val gy = 0.668f * h
        headstone(0.26f * w, gy, 15 * dp, 22 * dp, -5f)
        headstone(0.70f * w, gy + 2 * dp, 15 * dp, 22 * dp, 6f)
        deadTree(0.90f * w, 0.082f * h, 15 * dp, rnd)
    }

    /** Plain dark soil, a few pieces of decor, two shrubs, then a fade into shadow at both edges. */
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

    private class Fly(val zone: Int, val sp: Float, val ph: Float, val green: Boolean)
    private val flies = listOf(Fly(0, 0.15f, 0.2f, true), Fly(1, 0.17f, 1.9f, false), Fly(2, 0.13f, 3.4f, true))
    private val glowGreen = Brush.radialGradient(listOf(Color(0xFF05EC8C).copy(alpha = 0.45f), Color(0xFF05EC8C).copy(alpha = 0.08f), Color.Transparent), Offset.Zero, 7 * dp)
    private val glowWarm = Brush.radialGradient(listOf(Color(0xFFFFF3D6).copy(alpha = 0.45f), Color(0xFFFFE2A0).copy(alpha = 0.08f), Color.Transparent), Offset.Zero, 7 * dp)
    private val eyeGlow = Brush.radialGradient(listOf(Color(0x30FFFFFF), Color.Transparent), Offset.Zero, 8 * dp)

    private val eyeSites = shrubs.filter { it.eyes }

    fun draw(s: DrawScope, t: Float) = with(s) {
        drawImage(ground)
        val m = 10 * dp
        for (f in flies) {
            val z = zones[f.zone]
            val cx = (z.x0 + z.x1) / 2; val cy = (z.y0 + z.y1) / 2
            val ax = z.wd / 2 - m; val ay = (z.ht / 2 - m * 0.6f).coerceAtLeast(0f)
            val x = cx + ax * sin(t * f.sp * 2f + f.ph) * (0.7f + 0.3f * sin(t * f.sp * 0.7f + f.ph))
            val y = cy + ay * sin(t * f.sp * 3.1f + f.ph * 2f)
            val a = if (moving) 0.4f + 0.5f * sin(t * 1.1f + f.ph * 3f) else 0.55f
            translate(x, y) { drawCircle(if (f.green) glowGreen else glowWarm, 8 * dp, Offset.Zero, alpha = a.coerceIn(0.15f, 1f)) }
        }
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
