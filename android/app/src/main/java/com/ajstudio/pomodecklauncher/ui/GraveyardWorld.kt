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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.ajstudio.pomodecklauncher.domain.Graveyard
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** True while another screen (Deck, chat, usage, the app graveyard) covers home. The world stops moving then. */
object HomeCover {
    val covered = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * The night graveyard behind the home screen. One Canvas, drawn about 30 times a second only while it moves,
 * and not at all while home is covered or the app is in the background. Reduced motion draws one still frame.
 * It sits under the icons and never takes a touch.
 */
@Composable
fun GraveyardWorld(mode: Graveyard.WorldMode, modifier: Modifier = Modifier) {
    if (mode == Graveyard.WorldMode.OFF) return
    val covered by HomeCover.covered.collectAsState()
    val time = rememberSceneTime(Graveyard.shouldAnimate(mode, !covered), 14f, frameMs = 50L)
    androidx.compose.foundation.layout.Box(
        // Its own layer, so a tick redraws only the world and never the icons above it.
        modifier.fillMaxSize().graphicsLayer().drawWithCache {
            val scene = Scene(size, this)
            onDrawBehind { scene.draw(this, time.value) }
        },
    )
}

private val Night = Color(0xFF05060C)
private const val BACK_SCALE = 0.5f
private const val NEAR_FROM = 0.72f
/** The near hill sits just above the dock, so the stones and fence show between the dock and the page dots. */
private const val NEAR_BASE = 0.815f

private class Scene(val size: Size, d: androidx.compose.ui.unit.Density) {
    val w = size.width
    val h = size.height
    val dp = d.density

    private val sky = Brush.verticalGradient(
        0f to Color(0xFF050711), 0.35f to Color(0xFF0B0C22), 0.62f to Color(0xFF1B1131), 0.80f to Color(0xFF21122C), 1f to Color(0xFF0A0710),
        startY = 0f, endY = h,
    )
    private val moonC = Offset(w * 0.80f, h * 0.17f)
    private val moonR = w * 0.062f
    private val haze1 = Brush.radialGradient(listOf(Color(0xFFBFCBFF).copy(alpha = 0.30f), Color.Transparent), moonC, w * 0.42f)
    private val haze2 = Brush.radialGradient(listOf(Color(0xFFF3E9C6).copy(alpha = 0.40f), Color.Transparent), moonC, w * 0.17f)
    private val moonFill = Brush.radialGradient(listOf(Color(0xFFFFF6DA), Color(0xFFE9DDB4)), moonC - Offset(moonR * 0.3f, moonR * 0.3f), moonR * 1.5f)
    private val cloudSoft = Brush.radialGradient(listOf(Color(0xFF3A3560).copy(alpha = 0.55f), Color.Transparent), Offset.Zero, w * 0.25f)

    private val stars = run {
        val r = Random(7)
        List(38) { Triple(r.nextFloat() * w, r.nextFloat() * h * 0.5f, r.nextFloat()) }
    }

    private fun ridge(base: Float, amp: Float, f1: Float, f2: Float, ph: Float, margin: Float): Path {
        val p = Path()
        val x0 = -margin
        p.moveTo(x0, h)
        var x = x0
        while (x <= w + margin) {
            val y = base * h - amp * h * (0.6f * sin(x / w * f1 * 2f * PI.toFloat() + ph) + 0.4f * sin(x / w * f2 * 2f * PI.toFloat() + ph * 1.7f))
            p.lineTo(x, y)
            x += 10f * dp
        }
        p.lineTo(w + margin, h)
        p.close()
        return p
    }

    private fun ridgeY(base: Float, amp: Float, f1: Float, f2: Float, ph: Float, x: Float) =
        base * h - amp * h * (0.6f * sin(x / w * f1 * 2f * PI.toFloat() + ph) + 0.4f * sin(x / w * f2 * 2f * PI.toFloat() + ph * 1.7f))

    private val farM = 24f * dp
    private val midM = 40f * dp
    private val nearM = 14f * dp
    private val far = ridge(0.60f, 0.035f, 1.3f, 2.9f, 0.6f, farM)
    private val mid = ridge(0.70f, 0.030f, 1.1f, 2.3f, 2.1f, midM)
    private val near = ridge(NEAR_BASE, 0.012f, 0.8f, 1.9f, 4.0f, nearM)
    private val farColor = Color(0xFF17142F)
    private val midColor = Color(0xFF0E0C1F)
    private val nearColor = Color(0xFF07070E)

    /** Fence, stones, a dead tree: all one dark silhouette so it reads as shapes and never as clutter. */
    private val props: Path = Path().apply {
        fun gy(x: Float) = ridgeY(NEAR_BASE, 0.012f, 0.8f, 1.9f, 4.0f, x)
        // Iron fence with spear tops, left and right of the middle, gaps where stones stand.
        fun fence(x0: Float, x1: Float) {
            val step = 11f * dp
            var x = x0
            val ph = 40f * dp
            while (x < x1) {
                val y = gy(x)
                addRect(androidx.compose.ui.geometry.Rect(x, y - ph, x + 2.2f * dp, y + 4f * dp))
                moveTo(x - 1.6f * dp, y - ph + 1f * dp); lineTo(x + 1.1f * dp, y - ph - 8f * dp); lineTo(x + 3.8f * dp, y - ph + 1f * dp); close()
                x += step
            }
            addRect(androidx.compose.ui.geometry.Rect(x0, gy(x0) - ph * 0.78f, x1, gy(x1) - ph * 0.78f + 2f * dp))
            addRect(androidx.compose.ui.geometry.Rect(x0, gy(x0) - ph * 0.30f, x1, gy(x1) - ph * 0.30f + 2f * dp))
        }
        fence(0f, w * 0.22f)
        fence(w * 0.66f, w)
        fun stone(cx: Float, wid: Float, ht: Float, kind: Int) {
            val y = gy(cx) + 3f * dp
            when (kind) {
                0 -> { // round top
                    moveTo(cx - wid / 2, y); lineTo(cx - wid / 2, y - ht + wid / 2)
                    arcTo(androidx.compose.ui.geometry.Rect(cx - wid / 2, y - ht, cx + wid / 2, y - ht + wid), 180f, 180f, false)
                    lineTo(cx + wid / 2, y); close()
                }
                1 -> { // cross
                    addRect(androidx.compose.ui.geometry.Rect(cx - wid * 0.14f, y - ht, cx + wid * 0.14f, y))
                    addRect(androidx.compose.ui.geometry.Rect(cx - wid / 2, y - ht * 0.72f, cx + wid / 2, y - ht * 0.72f + wid * 0.28f))
                }
                else -> { // crooked slab
                    moveTo(cx - wid / 2, y); lineTo(cx - wid / 2 + 2f * dp, y - ht); lineTo(cx + wid / 2 + 1f * dp, y - ht + 3f * dp); lineTo(cx + wid / 2, y); close()
                }
            }
        }
        stone(w * 0.13f, 26f * dp, 44f * dp, 0)
        stone(w * 0.30f, 22f * dp, 34f * dp, 2)
        stone(w * 0.40f, 30f * dp, 50f * dp, 1)
        stone(w * 0.55f, 24f * dp, 38f * dp, 0)
        stone(w * 0.72f, 28f * dp, 32f * dp, 2)
        stone(w * 0.91f, 26f * dp, 46f * dp, 0)
    }

    /** A bare tree on the middle ridge, left side. */
    private val tree: Path = Path().apply {
        val bx = w * 0.10f
        val by = ridgeY(0.70f, 0.030f, 1.1f, 2.3f, 2.1f, bx) + 6f * dp
        fun branch(x: Float, y: Float, ang: Float, len: Float, wd: Float, depth: Int) {
            if (depth == 0) return
            val a = ang * PI.toFloat() / 180f
            val x2 = x + kotlin.math.cos(a) * len; val y2 = y - sin(a) * len
            val nx = -sin(a) * wd / 2; val ny = -kotlin.math.cos(a) * wd / 2
            moveTo(x + nx, y - ny); lineTo(x2, y2); lineTo(x - nx, y + ny); close()
            branch(x2, y2, ang + 28f, len * 0.72f, wd * 0.6f, depth - 1)
            branch(x2, y2, ang - 26f, len * 0.7f, wd * 0.6f, depth - 1)
        }
        branch(bx, by, 92f, 70f * dp, 9f * dp, 5)
    }

    /** Far off: a small crooked house with one lit window. */
    private val house: Path = Path().apply {
        val hx = w * 0.62f
        val hy = ridgeY(0.60f, 0.035f, 1.3f, 2.9f, 0.6f, hx) + 4f * dp
        val ww = 34f * dp; val hh = 26f * dp
        moveTo(hx - ww / 2, hy); lineTo(hx - ww / 2, hy - hh); lineTo(hx, hy - hh - 18f * dp); lineTo(hx + ww / 2, hy - hh); lineTo(hx + ww / 2, hy); close()
        addRect(androidx.compose.ui.geometry.Rect(hx + ww * 0.1f, hy - hh - 22f * dp, hx + ww * 0.24f, hy - hh - 6f * dp))
    }
    private val windowC = Offset(w * 0.62f - 4f * dp, ridgeY(0.60f, 0.035f, 1.3f, 2.9f, 0.6f, w * 0.62f) - 12f * dp)
    private val windowGlow = Brush.radialGradient(listOf(Color(0xFFFFB347).copy(alpha = 0.55f), Color.Transparent), windowC, 26f * dp)

    private val fogBrush = Brush.radialGradient(listOf(Color(0xFF9A9CC8).copy(alpha = 0.55f), Color.Transparent), Offset.Zero, w * 0.55f)
    private val wispGlow = Brush.radialGradient(listOf(Color(0xFFB8FFE8), Color(0xFF55E8B8).copy(alpha = 0.45f), Color.Transparent), Offset.Zero, 15f * dp)

    private class Wisp(val bx: Float, val by: Float, val ax: Float, val ay: Float, val sp: Float, val ph: Float)
    // The wisps keep to the open band between the last app row and the page dots, away from every label.
    private val wisps = listOf(
        Wisp(0.20f, 0.645f, 0.06f, 0.012f, 0.21f, 0.0f), Wisp(0.52f, 0.665f, 0.08f, 0.010f, 0.17f, 1.7f),
        Wisp(0.82f, 0.640f, 0.05f, 0.012f, 0.23f, 3.1f),
    )

    private val batFill = Color(0xFF0B0A14)
    private val ghostFill = Color(0xFFDDE4FF)

    /** Everything that never moves behind the fog: sky, stars, moon, far and middle hills, house, tree. Drawn once at half size. */
    private val back: ImageBitmap = bake(w * BACK_SCALE, h * BACK_SCALE, BACK_SCALE, 0f) {
        // Full scene size: the bake scales by half, so the default size would cover only a quarter.
        drawRect(sky, Offset.Zero, Size(w, h))
        for ((x, y, k) in stars) drawCircle(Color.White.copy(alpha = 0.25f + 0.45f * k), (0.6f + k * 0.9f) * dp, Offset(x, y))
        drawCircle(haze1, w * 0.42f, moonC, alpha = 0.85f)
        drawCircle(haze2, w * 0.17f, moonC, alpha = 0.85f)
        drawCircle(moonFill, moonR, moonC)
        drawCircle(Color(0xFFCDBF92).copy(alpha = 0.45f), moonR * 0.18f, moonC + Offset(-moonR * 0.35f, moonR * 0.1f))
        drawCircle(Color(0xFFCDBF92).copy(alpha = 0.35f), moonR * 0.12f, moonC + Offset(moonR * 0.30f, -moonR * 0.35f))
        drawCircle(Color(0xFFCDBF92).copy(alpha = 0.30f), moonR * 0.22f, moonC + Offset(moonR * 0.25f, moonR * 0.38f))
        drawPath(far, farColor)
        drawPath(house, Color(0xFF100E22))
        drawPath(mid, midColor)
        drawPath(tree, midColor)
    }

    /** The near hill with the fence and stones, drawn once at full size, bottom of the screen only. */
    private val nearTop = h * NEAR_FROM
    private val front: ImageBitmap = bake(w, h - nearTop, 1f, nearTop) {
        drawPath(near, nearColor)
        drawPath(props, nearColor)
    }

    private fun bake(bw: Float, bh: Float, sc: Float, top: Float, block: DrawScope.() -> Unit): ImageBitmap {
        val img = ImageBitmap(bw.toInt().coerceAtLeast(1), bh.toInt().coerceAtLeast(1))
        val canvas = androidx.compose.ui.graphics.Canvas(img)
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(dp), androidx.compose.ui.unit.LayoutDirection.Ltr, canvas, Size(bw, bh),
        ) { scale(sc, sc, Offset.Zero) { translate(0f, -top) { block() } } }
        return img
    }

    private val backDst = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt())

    fun draw(s: DrawScope, t: Float) = with(s) {
        drawImage(back, dstSize = backDst, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
        // The moon's haze breathes slowly, and a thin cloud slides past it.
        drawCircle(haze2, w * 0.17f, moonC, alpha = 0.25f * (0.5f + 0.5f * sin(t * 0.35f)))
        val cx = ((t * 6f * dp) % (w * 1.6f)) - w * 0.6f
        translate(cx + w * 0.25f, moonC.y + 6f * dp) { scale(1f, 0.10f, Offset.Zero) { drawCircle(cloudSoft, w * 0.25f, Offset.Zero) } }
        drawCircle(windowGlow, 26f * dp, windowC, alpha = 0.75f + 0.25f * sin(t * 3.1f) * sin(t * 1.3f))
        drawRect(Color(0xFFFFC46B).copy(alpha = 0.9f), windowC + Offset(-2f * dp, -2f * dp), Size(4f * dp, 5f * dp))
        fogBand(t, 0.64f, 0.13f, 7f, 0f)

        // Bat far behind, once in a while.
        val bc = t % 31f
        if (bc in 5f..17f) {
            val pr = (bc - 5f) / 12f
            val bx = -0.1f * w + pr * 1.2f * w
            val by = h * 0.30f + sin(pr * 9f) * h * 0.02f
            bat(bx, by, 11f * dp, abs(sin(t * 8f)))
        }
        // A pale ghost drifts across the sky behind the stones now and then.
        val gc = t % 53f
        if (gc in 22f..40f) {
            val pr = (gc - 22f) / 18f
            val gx = w * 1.05f - pr * w * 1.15f
            val gy = h * 0.52f + sin(pr * 11f) * 10f * dp
            val fade = if (pr < 0.12f) pr / 0.12f else if (pr > 0.88f) (1f - pr) / 0.12f else 1f
            ghost(gx, gy, 26f * dp, 0.16f * fade)
        }
        fogBand(t, 0.76f, 0.15f, 10f, 1.9f)
        wisps.forEach { ws ->
            val x = (ws.bx + ws.ax * sin(t * ws.sp * 2f + ws.ph)) * w
            val y = (ws.by + ws.ay * sin(t * ws.sp * 3.1f + ws.ph * 2f)) * h
            val a = 0.5f + 0.4f * sin(t * 0.9f + ws.ph)
            translate(x, y) { drawCircle(wispGlow, 15f * dp, Offset.Zero, alpha = a) }
        }
        drawImage(front, topLeft = Offset(0f, nearTop))
        fogBand(t, 0.90f, 0.10f, 14f, 3.7f)
    }

    private fun DrawScope.fogBand(t: Float, y: Float, thick: Float, speed: Float, ph: Float) {
        val span = w * 1.8f
        val x = ((t * speed * dp + ph * w * 0.3f) % span) - w * 0.7f
        translate(x + w * 0.55f, y * h) { scale(1f, thick, Offset.Zero) { drawCircle(fogBrush, w * 0.55f, Offset.Zero, alpha = 0.16f) } }
    }

    private fun DrawScope.bat(x: Float, y: Float, sz: Float, flap: Float) {
        val lift = (flap - 0.4f) * sz * 0.9f
        val p = Path().apply {
            moveTo(x, y - sz * 0.15f)
            quadraticTo(x - sz * 0.6f, y - sz * 0.9f - lift, x - sz * 1.5f, y - lift * 0.5f)
            quadraticTo(x - sz * 1.0f, y + sz * 0.05f, x - sz * 0.7f, y + sz * 0.25f)
            quadraticTo(x - sz * 0.35f, y - sz * 0.05f, x, y + sz * 0.35f)
            quadraticTo(x + sz * 0.35f, y - sz * 0.05f, x + sz * 0.7f, y + sz * 0.25f)
            quadraticTo(x + sz * 1.0f, y + sz * 0.05f, x + sz * 1.5f, y - lift * 0.5f)
            quadraticTo(x + sz * 0.6f, y - sz * 0.9f - lift, x, y - sz * 0.15f)
            close()
        }
        drawPath(p, batFill)
    }

    private fun DrawScope.ghost(x: Float, y: Float, sz: Float, alpha: Float) {
        val p = Path().apply {
            moveTo(x - sz * 0.4f, y + sz * 0.5f)
            lineTo(x - sz * 0.4f, y - sz * 0.1f)
            cubicTo(x - sz * 0.4f, y - sz * 0.75f, x + sz * 0.4f, y - sz * 0.75f, x + sz * 0.4f, y - sz * 0.1f)
            lineTo(x + sz * 0.4f, y + sz * 0.5f)
            quadraticTo(x + sz * 0.27f, y + sz * 0.38f, x + sz * 0.13f, y + sz * 0.5f)
            quadraticTo(x, y + sz * 0.38f, x - sz * 0.13f, y + sz * 0.5f)
            quadraticTo(x - sz * 0.27f, y + sz * 0.38f, x - sz * 0.4f, y + sz * 0.5f)
            close()
        }
        drawPath(p, ghostFill.copy(alpha = alpha))
        drawCircle(Night.copy(alpha = alpha * 3f), sz * 0.05f, Offset(x - sz * 0.15f, y - sz * 0.15f))
        drawCircle(Night.copy(alpha = alpha * 3f), sz * 0.05f, Offset(x + sz * 0.15f, y - sz * 0.15f))
    }
}
