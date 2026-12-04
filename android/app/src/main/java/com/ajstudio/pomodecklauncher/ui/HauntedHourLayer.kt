package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.domain.GhostWander
import com.ajstudio.pomodecklauncher.domain.HauntedHour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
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

/**
 * The ghosts of haunted hour for one page. Every app here is a ghost that keeps moving on its own random path, and sometimes
 * slips off an edge and comes back. One shared clock moves them all in the draw phase. Tapping a ghost where it is now opens the
 * app; a long press offers "Open now". Nothing here changes the saved order.
 */
@Composable
fun HauntedGhosts(
    apps: List<AppEntry>, cols: Int, rowH: androidx.compose.ui.unit.Dp, time: State<Float>, still: Boolean, original: Boolean, salt: Long,
    onOpen: (AppEntry) -> Unit, onMenu: (AppEntry) -> Unit, modifier: Modifier = Modifier,
) {
    val slot = remember { mutableIntStateOf(0) }
    val fade = remember { Animatable(1f) }
    if (still) {
        LaunchedEffect(Unit) { while (true) { delay(GhostWander.STILL_SLOT_MS); slot.intValue++ } }
        LaunchedEffect(slot.intValue) { fade.snapTo(0f); fade.animateTo(1f, tween(500)) }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val areaW = constraints.maxWidth.toFloat()
        val areaH = constraints.maxHeight.toFloat()
        androidx.compose.runtime.key(apps.size) {
            apps.forEachIndexed { i, app ->
                androidx.compose.runtime.key(app.key) {
                    Ghost(app, i, apps.size, cols, rowH, areaW, areaH, time, still, original, salt, slot, fade, onOpen, onMenu)
                }
            }
        }
    }
}

@Composable
private fun Ghost(
    app: AppEntry, index: Int, count: Int, cols: Int, rowH: androidx.compose.ui.unit.Dp, areaW: Float, areaH: Float,
    time: State<Float>, still: Boolean, original: Boolean, salt: Long,
    slot: androidx.compose.runtime.MutableIntState, fade: Animatable<Float, *>,
    onOpen: (AppEntry) -> Unit, onMenu: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    // The ghost is white, so the little icon on its belly is dark.
    val argb = 0xFF1A1320.toInt()
    val icon by produceState<ImageBitmap?>(null, app.component, argb, original) {
        value = withContext(Dispatchers.Default) { Apps.icon(context, app, argb, original = original) }
    }
    val seed = app.key.hashCode()
    val track = remember(app.key, salt) { GhostWander.Track(seed.toLong() * 7919L + salt) }
    val phase = remember(app.key) { HauntedHour.hash01(seed, 5) * 6.28f }
    val t0 = remember { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { time.value } }
    Box(
        Modifier
            .size(PlateSize)
            .graphicsLayer {
                val plate = PlateSize.toPx()
                if (still) {
                    val cell = GhostWander.stillCells(salt, slot.intValue, count)[index]
                    val cw = areaW / cols
                    translationX = (cell % cols) * cw + (cw - plate) / 2f
                    translationY = (cell / cols) * rowH.toPx()
                    alpha = fade.value
                } else {
                    val t = time.value
                    val p = track.at(((t - t0) * 1000f).toLong())
                    translationX = p.x * (areaW - plate)
                    translationY = p.y * (areaH - plate) + sin(t * 2.6f + phase) * 4f * density
                    rotationZ = (p.vx * 22f).coerceIn(-14f, 14f) + sin(t * 1.7f + phase) * 3f
                    alpha = 0.82f + 0.16f * sin(t * 4.1f + phase)
                }
            }
            .semantics {
                contentDescription = "${app.label}, a ghost. Tap to open. Long-press for Open now."
                onClick { onOpen(app); true }
            }
            .pointerInput(app.key) {
                detectTapGestures(onTap = { onOpen(app) }, onLongPress = { onMenu(app) })
            },
        contentAlignment = Alignment.Center,
    ) {
        GhostSprite(Modifier.size(PlateSize * 0.9f))
        icon?.let { Image(it, null, Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).size(16.dp).graphicsLayer { alpha = 0.85f }) }
    }
}

/** Fog, a slow vignette pulse and rare faint static over home. Draws only; it never takes a touch. */
@Composable
fun HauntedAtmosphere(time: State<Float>, intensity: Float, still: Boolean, modifier: Modifier = Modifier) {
    val bg = Color(0xFF040507)
    Canvas(modifier.fillMaxSize()) {
        val k = intensity
        val t = if (still) 0f else time.value
        val w = size.width; val h = size.height
        val pulse = if (still) 0.5f else HauntedHour.vignettePulse(t, 1f)
        drawRect(
            Brush.radialGradient(listOf(Color.Transparent, bg.copy(alpha = ((0.30f + 0.28f * pulse) * k).coerceIn(0f, 0.7f))), Offset(w / 2f, h / 2f), maxOf(w, h) * 0.78f),
        )
        for (i in 0 until 3) {
            val travel = w + 900f
            val cx = if (still) w * (0.2f + 0.3f * i) else ((t * (22f + 9f * i) + i * 430f) % travel) - 450f
            val cy = h * (0.30f + 0.22f * i) + (if (still) 0f else sin(t * 0.4f + i) * 30f)
            val r = w * (0.6f + 0.1f * i)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF8B95A5).copy(alpha = 0.13f * k), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
        }
        val s = if (still) 0f else HauntedHour.staticBurst(t, k)
        if (s > 0f) {
            val rnd = Random((t * 10f).toInt())
            drawRect(Color.Black.copy(alpha = s * 0.8f))
            repeat(70) {
                val y = rnd.nextFloat() * h
                val x = rnd.nextFloat() * w
                drawRect(Color.White.copy(alpha = s * (0.6f + 0.8f * rnd.nextFloat())), Offset(x, y), Size(20f + rnd.nextFloat() * 140f, 1.5f + rnd.nextFloat() * 2.5f))
            }
        }
    }
}

/** The small pill at the top: when it ends, and the way out for tonight. */
@Composable
fun HauntedPill(text: String, onNotTonight: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Surface1.copy(alpha = 0.92f), RoundedCornerShape(99.dp)).border(1.dp, Separator, RoundedCornerShape(99.dp))
            .padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = PomoText.Small, color = TextMuted, maxLines = 1)
        Text("  \u00B7  ", style = PomoText.Small, color = TextMuted)
        Box(
            Modifier.heightIn(min = 48.dp).clickable(onClick = onNotTonight).padding(end = 16.dp)
                .semantics { contentDescription = "Not tonight. Ends haunted hour until the next night." },
            contentAlignment = Alignment.Center,
        ) { Text(HauntedHour.NOT_TONIGHT, style = PomoText.Small.copy(fontWeight = FontWeight.SemiBold), color = Green, maxLines = 1) }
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
