package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.domain.GhostDepth
import com.ajstudio.pomodecklauncher.domain.GhostTrack
import com.ajstudio.pomodecklauncher.domain.GhostWander
import com.ajstudio.pomodecklauncher.domain.HauntedHour
import com.ajstudio.pomodecklauncher.domain.TileText
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sin
import kotlin.random.Random

/**
 * What the rest of the app reads while haunted hour is on: how strong it is (0 to 1) and the one scene clock.
 * Read only inside draw or graphicsLayer blocks, so a tick never recomposes anything.
 */
object HauntFx {
    val intensity = mutableFloatStateOf(0f)
    var clock: State<Float>? = null

    /** The tower lamp dips now and then, harder as the hour builds. 1 means no dip. */
    fun lampDip(t: Float): Float {
        val k = intensity.floatValue
        if (k <= 0f) return 1f
        return if (HauntedHour.hash01((t * 12f).toInt(), 3) > 1f - 0.4f * k) 0.25f else 1f
    }

    /** Small random jitter and fade for list rows (All apps). */
    fun jitter(seed: Int): Modifier = Modifier.graphicsLayer {
        val k = intensity.floatValue
        val c = clock
        if (k > 0f && c != null) {
            val w = (c.value * 3f).toInt()
            val h = HauntedHour.hash01(w, seed)
            if (h > 1f - 0.22f * k) {
                translationX = (HauntedHour.hash01(w, seed + 1) - 0.5f) * 8f * density
                alpha = 0.35f + 0.4f * HauntedHour.hash01(w, seed + 2)
            }
        }
    }
}

private val NameGreen = Color(0xFF05EC8C)
private val NameBlue = Color(0xFF3C82E6)

/**
 * The ghosts of haunted hour for one page. Every app here is a ghost that keeps moving on its own smooth random path,
 * sometimes slips off an edge and comes back, and now and then swells toward the screen. Each carries its name.
 * One shared clock moves them all in the draw phase. Tapping a ghost where it is now opens the app; a long press
 * offers "Open now". Nothing here changes the saved order. Not clipped: it may draw past its box while leaving.
 */
@Composable
fun HauntedGhosts(
    apps: List<AppEntry>, cols: Int, rowH: Dp, stillTop: Dp, time: State<Float>, still: Boolean, original: Boolean, salt: Long,
    onOpen: (AppEntry) -> Unit, onMenu: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val slot = remember { mutableIntStateOf(0) }
    val fade = remember { Animatable(1f) }
    if (still) {
        LaunchedEffect(Unit) { while (true) { delay(GhostWander.STILL_SLOT_MS); slot.intValue++ } }
        LaunchedEffect(slot.intValue) { fade.snapTo(0f); fade.animateTo(1f, tween(500)) }
    }
    BoxWithConstraints(modifier) {
        val areaW = constraints.maxWidth.toFloat()
        val areaH = constraints.maxHeight.toFloat()
        // Where each ghost is this frame (x, y in px), so a name behind another ghost can step back.
        val pos = remember(apps.size, salt) { FloatArray(apps.size * 2) { -9999f } }
        // One path per ghost and one start time, shared by the ghosts and their light trails.
        val rows = ((apps.size + cols - 1) / cols).coerceAtLeast(1)
        val tracks = remember(apps.map { it.key }, salt) { apps.map { GhostTrack(it.key.hashCode().toLong() * 7919L + salt, cols, rows) } }
        val t0 = remember(salt) { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { time.value } }
        // The light trails: a soft green wake behind each ghost, a few hundred ms long, thinner and dimmer at the tail.
        // One canvas for all of them, drawn from the same shared clock.
        if (!still) Canvas(Modifier.matchParentSize()) {
            val t = time.value
            val ms = ((t - t0) * 1000f).toLong()
            val k = (HauntFx.intensity.floatValue / 0.25f).coerceIn(0f, 1f)
            if (k <= 0f) return@Canvas
            val w = GhostW.toPx(); val h = (GhostBox + NameH).toPx()
            // The wake leaves from the ghost's wavy hem, not its middle, and starts only once it is clear of the body,
            // so it reads as a trail behind the ghost and never as a glow on top of it.
            val hem = GhostBox.toPx() * 0.78f
            val clear = GhostBox.toPx() * 0.42f
            val wide = 9.dp.toPx(); val thin = 3.dp.toPx()
            tracks.forEach { tr ->
                val head = tr.at(ms)
                if (head.phase == GhostWander.Phase.AWAY) return@forEach
                val hx = head.x * (areaW - w) + w / 2f; val hy = head.y * (areaH - h) + hem
                var prev: Offset? = null
                for (n in 1..TRAIL_STEPS) {
                    val p = tr.at(ms - n * TRAIL_STEP_MS)
                    if (p.phase == GhostWander.Phase.AWAY) break
                    val c = Offset(p.x * (areaW - w) + w / 2f, p.y * (areaH - h) + hem)
                    val dx = c.x - hx; val dy = c.y - hy
                    if (prev == null) { if (dx * dx + dy * dy < clear * clear) continue; prev = c; continue }
                    val f = 1f - n / (TRAIL_STEPS + 1f)          // 1 near the ghost, 0 at the tail
                    val ease = f * f * (3f - 2f * f)
                    // A soft wide glow under a thin bright core, both tapering and fading toward the tail.
                    drawLine(NameGreen.copy(alpha = 0.10f * ease * k), prev, c, strokeWidth = wide * (0.3f + 0.7f * ease), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(NameGreen.copy(alpha = 0.32f * ease * k), prev, c, strokeWidth = thin * (0.25f + 0.75f * ease), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    prev = c
                }
            }
        }
        androidx.compose.runtime.key(apps.size, salt) {
            apps.forEachIndexed { i, app ->
                androidx.compose.runtime.key(app.key) {
                    Ghost(app, i, apps.size, cols, rowH, stillTop, areaW, areaH, time, still, salt, slot, fade, onOpen, onMenu, pos, tracks[i], t0)
                }
            }
        }
    }
}

/** Trail length: steps x step = about 460 ms, sampled finely so the wake is one smooth curve. Shorten first if frames drop. */
private const val TRAIL_STEPS = 23
private const val TRAIL_STEP_MS = 20L

private val GhostBox = 56.dp
private val NameH = 18.dp
/** Wide enough for the name under the ghost, so it is never cut. */
private val GhostW = 92.dp

@Composable
private fun Ghost(
    app: AppEntry, index: Int, count: Int, cols: Int, rowH: Dp, stillTop: Dp, areaW: Float, areaH: Float,
    time: State<Float>, still: Boolean, salt: Long,
    slot: androidx.compose.runtime.MutableIntState, fade: Animatable<Float, *>,
    onOpen: (AppEntry) -> Unit, onMenu: (AppEntry) -> Unit, pos: FloatArray, track: GhostTrack, t0: Float,
) {
    val seed = app.key.hashCode()
    val phase = remember(app.key) { HauntedHour.hash01(seed, 5) * 6.28f }
    // The bank angle follows a smoothed velocity: it is averaged over the last moments, so it never snaps.
    Box(
        Modifier
            .size(GhostW, GhostBox + NameH)
            .graphicsLayer {
                val w = GhostW.toPx(); val h = (GhostBox + NameH).toPx()
                clip = false
                if (still) {
                    val cell = GhostWander.stillCells(salt, slot.intValue, count)[index]
                    val cw = areaW / cols
                    translationX = (cell % cols) * cw + (cw - w) / 2f
                    translationY = stillTop.toPx() + (cell / cols) * rowH.toPx()
                    alpha = fade.value * HauntFx.intensity.floatValue.coerceIn(0f, 1f)
                } else {
                    val t = time.value
                    val ms = ((t - t0) * 1000f).toLong()
                    val p = track.at(ms)
                    // Bank from velocity averaged over 0.6 s, and an extra ease on the swell, so neither ever snaps.
                    val pa = track.at(ms - 300L); val pb = track.at(ms + 300L)
                    val vx = (pb.x - pa.x) / 0.6f
                    val s = GhostDepth.swell(t, index, count).let { it * it * (3f - 2f * it) }
                    translationX = p.x * (areaW - w) + sin(t * 1.3f + phase) * 3f * density
                    translationY = p.y * (areaH - h) + sin(t * 2.1f + phase) * 4f * density
                    rotationZ = (vx * 16f).coerceIn(-12f, 12f)
                    val z = 1f + (GhostDepth.MAX_SCALE - 1f) * s
                    scaleX = z; scaleY = z
                    shadowElevation = 14f * density * s
                    shape = CircleShape
                    ambientShadowColor = Color.Black; spotShadowColor = Color.Black
                    // Passing over the clock at the top of page one, a ghost goes see-through so the time stays readable.
                    val overClock = stillTop.toPx() > 0f && translationY < stillTop.toPx() - h * 0.3f
                    alpha = (0.88f + 0.08f * sin(t * 3.4f + phase)) * (1f - 0.18f * s) * (if (overClock) 0.3f else 1f) *
                        HauntFx.intensity.floatValue.coerceIn(0f, 1f).let { (it / 0.25f).coerceIn(0f, 1f) }
                }
                if (index * 2 + 1 < pos.size) { pos[index * 2] = translationX; pos[index * 2 + 1] = translationY }
            }
            .semantics {
                contentDescription = "${app.label}, a ghost. Tap to open. Long-press for Open now."
                onClick { onOpen(app); true }
            }
            .pointerInput(app.key) {
                detectTapGestures(onTap = { onOpen(app) }, onLongPress = { onMenu(app) })
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        GhostSprite(Modifier.size(GhostBox))
        GhostName(app.label, seed, time, Modifier.align(Alignment.BottomCenter).graphicsLayer {
            // A ghost drawn later sits in front. When one is close, this name fades, so two names never print over each other.
            time.value // redraw with the shared clock
            val x = pos.getOrElse(index * 2) { 0f }; val y = pos.getOrElse(index * 2 + 1) { 0f }
            var near = 0f
            for (j in index + 1 until count) {
                val dx = kotlin.math.abs(pos.getOrElse(j * 2) { -9999f } - x) / (GhostW.toPx())
                val dy = kotlin.math.abs(pos.getOrElse(j * 2 + 1) { -9999f } - y) / (32.dp.toPx())
                if (dx < 1f && dy < 1f) near = maxOf(near, 1f - maxOf(dx, dy))
            }
            alpha = 1f - (near * 2f).coerceIn(0f, 1f)
        })
    }
}

/** The app's name under its ghost. Now and then it glitches like the tower text: colour split and a jolt, then reads clearly again. */
@Composable
private fun GhostName(label: String, seed: Int, time: State<Float>, modifier: Modifier) {
    val style = PomoText.Small.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val name = TileText.clean(label)
    Box(modifier.width(GhostW).heightIn(min = NameH), contentAlignment = Alignment.TopCenter) {
        Text(name, style = style, color = NameGreen, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed, 0f); alpha = g.amount * 0.9f; translationX = -g.split * 1.3f * density
        })
        Text(name, style = style, color = NameBlue, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed, 0f); alpha = g.amount * 0.8f; translationX = g.split * 1.3f * density
        })
        Text(name, style = style, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer {
            val g = TextGlitch.at(time.value, seed, 0f); alpha = 1f - g.drop; translationX = g.jitter * 1.5f * density
        })
    }
}

/** Fog, a slow vignette pulse and rare static over home. Draws only; it never takes a touch. */
@Composable
fun HauntedAtmosphere(time: State<Float>, intensity: () -> Float, still: Boolean, modifier: Modifier = Modifier) {
    val bg = Color(0xFF040507)
    Canvas(modifier.fillMaxSize()) {
        val k = intensity().coerceIn(0f, 1f)
        val t = if (still) 0f else time.value
        val w = size.width; val h = size.height
        val pulse = if (still) 0.5f else HauntedHour.vignettePulse(t, 1f)
        // Edges darken clearly and breathe slowly.
        drawRect(
            Brush.radialGradient(
                0.45f to Color.Transparent, 1f to bg.copy(alpha = ((0.55f + 0.3f * pulse) * k).coerceIn(0f, 0.9f)),
                center = Offset(w / 2f, h / 2f), radius = maxOf(w, h) * 0.62f,
            ),
        )
        // Low fog bands that roll across the lower half, plus a few soft banks higher up.
        for (i in 0 until 5) {
            val travel = w * 1.6f
            val speed = 26f + 11f * i
            val cx = if (still) w * (0.15f + 0.2f * i) else ((t * speed + i * 370f) % travel) - w * 0.3f
            val cy = h * (0.52f + 0.09f * i) + (if (still) 0f else sin(t * 0.35f + i) * 22f)
            val rx = w * (0.55f + 0.08f * (i % 3)); val ry = h * 0.07f
            val a = (0.11f + 0.025f * i) * k
            drawOval(Brush.radialGradient(listOf(Color(0xFFA9B4C6).copy(alpha = a), Color.Transparent), Offset(cx, cy), rx),
                Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
        }
        val s = if (still) 0f else HauntedHour.staticBurst(t, k) * 2.6f
        if (s > 0f) {
            val rnd = Random((t * 10f).toInt())
            drawRect(Color.Black.copy(alpha = (s * 0.8f).coerceAtMost(0.4f)))
            repeat(90) {
                val y = rnd.nextFloat() * h
                val x = rnd.nextFloat() * w
                drawRect(Color.White.copy(alpha = (s * (0.5f + 0.8f * rnd.nextFloat())).coerceAtMost(0.6f)), Offset(x, y), Size(20f + rnd.nextFloat() * 160f, 1.5f + rnd.nextFloat() * 2.5f))
            }
        }
    }
}

/**
 * Fine film grain over the whole home. The noise tile is made once; while [animated] it only shifts each frame
 * (about 24 times a second), so no bitmap is ever made again. Still with animations off. Never takes a touch.
 */
@Composable
fun FilmGrain(time: State<Float>?, strength: () -> Float, animated: Boolean, modifier: Modifier = Modifier) {
    val tile = remember {
        val n = 128
        val px = IntArray(n * n)
        val r = Random(7)
        for (i in px.indices) { val v = r.nextInt(256); px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val brush = remember(tile) { androidx.compose.ui.graphics.ShaderBrush(androidx.compose.ui.graphics.ImageShader(tile, androidx.compose.ui.graphics.TileMode.Repeated, androidx.compose.ui.graphics.TileMode.Repeated)) }
    Canvas(modifier.fillMaxSize()) {
        val a = strength().coerceIn(0f, 0.2f)
        if (a <= 0f) return@Canvas
        val frame = if (animated && time != null) (time.value * 24f).toInt() else 0
        val ox = HauntedHour.hash01(frame, 21) * 128f; val oy = HauntedHour.hash01(frame, 22) * 128f
        translate(-ox, -oy) {
            drawRect(brush, topLeft = Offset.Zero, size = Size(size.width + 128f, size.height + 128f), alpha = a)
        }
    }
}

/**
 * A small, quiet marker at the top while the hour runs: a moon in a thin ring that fills as the night passes, a softly
 * pulsing live dot on the ring, and when it ends. One tap shows "Not tonight" for a few seconds, the way out.
 * During a cool down it shows the calm countdown and the dot goes still.
 */
@Composable
fun HauntedPill(
    title: String, detail: String, progress: Float, calm: Boolean, onNotTonight: () -> Unit, modifier: Modifier = Modifier,
) {
    // A tap shows "Not tonight" for a few seconds; otherwise the marker stays small and quiet.
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(open) { if (open) { delay(4_000); open = false } }
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "hh-live")
    val beat by pulse.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween<Float>(1800, easing = androidx.compose.animation.core.FastOutSlowInEasing)),
        label = "beat",
    )
    val accent = if (calm) TextMuted else Green
    Row(
        modifier
            .heightIn(min = 32.dp)
            .background(Surface1.copy(alpha = 0.55f), RoundedCornerShape(99.dp))
            .clickable(onClickLabel = "Show Not tonight") { if (!calm) open = !open }
            .semantics { contentDescription = "$title. $detail" }
            .padding(start = 8.dp, end = 12.dp)
            .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A small moon inside a thin ring that fills as the night passes, with the live dot riding the ring.
        androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
            val r = size.minDimension / 2f
            val sw = 1.5.dp.toPx()
            drawCircle(Separator, r - sw / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            val p = progress.coerceIn(0f, 1f)
            drawArc(
                accent.copy(alpha = 0.9f), -90f, 360f * p, false,
                topLeft = Offset(sw / 2f, sw / 2f), size = Size(size.width - sw, size.height - sw),
                style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            val mr = r * 0.48f
            val moon = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, mr)) }
            val bite = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(center.x + mr * 0.5f, center.y - mr * 0.4f), mr * 0.85f)) }
            drawPath(androidx.compose.ui.graphics.Path().apply { op(moon, bite, androidx.compose.ui.graphics.PathOperation.Difference) }, TextMain.copy(alpha = 0.85f))
            if (!calm) {
                val a = Math.toRadians(-90.0 + 360.0 * p)
                val d = Offset(center.x + (r - sw / 2f) * kotlin.math.cos(a).toFloat(), center.y + (r - sw / 2f) * sin(a).toFloat())
                drawCircle(accent.copy(alpha = 0.4f * (1f - beat)), 2.dp.toPx() + 3.dp.toPx() * beat, d)
                drawCircle(accent, 2.dp.toPx(), d)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(detail, style = PomoText.Small, color = TextMuted, maxLines = 1)
        androidx.compose.animation.AnimatedVisibility(open && !calm) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.heightIn(min = 32.dp).clickable(onClick = { open = false; onNotTonight() })
                        .semantics { contentDescription = "Not tonight. Ends haunted hour until the next night." },
                    contentAlignment = Alignment.Center,
                ) { Text(HauntedHour.NOT_TONIGHT, style = PomoText.Small.copy(fontWeight = FontWeight.SemiBold), color = Green, maxLines = 1) }
            }
        }
    }
}

/** A long press on a ghost: open the app now, or close the card. */
@Composable
fun HauntedMenu(app: AppEntry, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Surface1, RoundedCornerShape(20.dp)).border(1.dp, Separator, RoundedCornerShape(20.dp)).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(app.label, style = PomoText.Body, color = TextMain, maxLines = 1)
        Spacer(Modifier.size(12.dp))
        Row {
            Box(Modifier.heightIn(min = 48.dp).background(Green, RoundedCornerShape(99.dp)).clickable(onClick = onOpen).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                Text("Open now", style = PomoText.BodyStrong, color = Bg)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.heightIn(min = 48.dp).border(1.dp, Separator, RoundedCornerShape(99.dp)).clickable(onClick = onClose).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                Text("Close", style = PomoText.BodyStrong, color = TextMain)
            }
        }
    }
}

/**
 * The short spooky moment before an app opens during haunted hour: static wipe, fog dissolve or glitch slide.
 * [kind] is 0..2. It ends dark so the app opens straight after. Not drawn with animations off.
 */
@Composable
fun SpookyTransition(kind: Int, modifier: Modifier = Modifier) {
    val p = remember(kind) { Animatable(0f) }
    LaunchedEffect(kind) { p.animateTo(1f, tween(HAUNT_OPEN_MS, easing = LinearEasing)) }
    val bg = Color(0xFF040507)
    Canvas(modifier.fillMaxSize()) {
        val f = p.value
        val w = size.width; val h = size.height
        when (kind) {
            0 -> {
                val rnd = Random((f * 12f).toInt() + 5)
                drawRect(bg.copy(alpha = f * 0.9f))
                repeat((20 + 90 * f).toInt()) {
                    drawRect(Color.White.copy(alpha = 0.25f * rnd.nextFloat()), Offset(rnd.nextFloat() * w, rnd.nextFloat() * h), Size(30f + rnd.nextFloat() * 200f, 2f + rnd.nextFloat() * 3f))
                }
            }
            1 -> {
                for (i in 0 until 4) {
                    val cx = w * (0.1f + 0.27f * i); val cy = h * (0.25f + 0.17f * i)
                    val r = w * (0.3f + 0.9f * f)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF8B95A5).copy(alpha = 0.5f * f), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
                }
                drawRect(bg.copy(alpha = f * f))
            }
            else -> {
                val rnd = Random((f * 10f).toInt() + 9)
                repeat(14) {
                    val y = rnd.nextFloat() * h; val bh = 6f + rnd.nextFloat() * 40f
                    val dx = (rnd.nextFloat() - 0.5f) * 90f * f
                    drawRect((if (it % 2 == 0) Green else Color(0xFF3C82E6)).copy(alpha = 0.22f * f), Offset(dx, y), Size(w, bh))
                }
                drawRect(bg.copy(alpha = f * 0.85f))
            }
        }
    }
}

/** How long the opening moment lasts before the app launches. */
const val HAUNT_OPEN_MS = 260
