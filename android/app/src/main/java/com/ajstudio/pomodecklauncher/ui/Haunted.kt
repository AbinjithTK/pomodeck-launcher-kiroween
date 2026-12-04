package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.domain.HauntTracker
import com.ajstudio.pomodecklauncher.home.GhostTravel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The trip a haunted app makes: from its old cell over one or two spots to the gap it slips into (page cells, col to row). */
data class GhostTrip(val id: Int, val path: List<Pair<Int, Int>>, val cellW: Dp, val cellH: Dp, val fresh: Boolean, val peeks: Int, val cols: Int = Int.MAX_VALUE,
    val rowMin: Int = 0, val rowMax: Int = Int.MAX_VALUE)

/**
 * A haunted app. With [avatar] on (the home grid) it is drawn as a small ghost that keeps the app's name; the
 * grid draws it in the cell it really lives in. When [trip] is set it travels there from its old cell over the other
 * apps (see home/GhostTravel.kt), and a newly haunted app turns from its icon into the ghost on the way. With
 * animations off the move still happened, it just appears in the new cell. With [avatar] off (All apps) the app keeps its icon and wears
 * a small ghost badge. The touch area is always the tile's own cell, so three quick taps still open the app,
 * and a long-press offers "Stop haunting" (through [onLongPress]). Nothing here changes the saved order.
 */
@Composable
fun HauntedTile(
    app: AppEntry, onTap: () -> HauntTracker.Result, onLongPress: () -> Unit, still: Boolean,
    avatar: Boolean = false, original: Boolean = false, trip: GhostTrip? = null, slotCol: Int = 0, slotRow: Int = 0,
    onFlip: () -> Unit = {}, onRan: () -> Unit = {}, field: GhostField? = null, page: Int = 0,
    /** 1 at rest, 0 while the tile is displaced (see [labelAlpha]). */
    nameAlpha: () -> Float = { 1f },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val argb = TextMain.toArgb()
    val icon by produceState<ImageBitmap?>(null, app.component, argb, original) {
        value = withContext(Dispatchers.Default) { Apps.icon(context, app, argb, original = original) }
    }
    val dim = remember { Animatable(1f) }
    val bump = remember { Animatable(1f) }
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(GhostTravel.TOTAL_MS.toFloat()) }
    var started by remember { mutableStateOf(false) }

    LaunchedEffect(trip?.id) {
        if (trip == null) return@LaunchedEffect
        if (!still) {
            started = true
            clock.floatValue = 0f
            // The others shift along when the last leg starts, so the gap is open when the ghost slips in.
            val flipAt = GhostTravel.flipAt(trip.peeks)
            val flip = launch { kotlinx.coroutines.delay(flipAt.toLong()); onFlip() }
            // One frame loop that runs only during the flight. It also tells the neighbours where the ghost is.
            try {
                val t0 = androidx.compose.runtime.withFrameNanos { it }
                while (true) {
                    val t = ((androidx.compose.runtime.withFrameNanos { it } - t0) / 1_000_000L).toInt().coerceAtMost(GhostTravel.TOTAL_MS)
                    clock.floatValue = t.toFloat()
                    val pose = GhostTravel.pose(trip.path, t, trip.cols, trip.rowMin, trip.rowMax)
                    field?.set(page, pose.x, pose.y)
                    if (t >= GhostTravel.TOTAL_MS) break
                }
            } finally { field?.clear() }
            flip.join()
            started = false
        } else {
            // Animations off: no drift. The old order stays for a moment so quick taps still land on this app,
            // then the order changes and the app fades in at its new spot.
            kotlinx.coroutines.delay(GhostTravel.flipDelayMs(trip.peeks, true).toLong())
            onFlip()
            dim.snapTo(0f)
            dim.animateTo(1f, tween(200))
        }
        onRan()
    }
    val running = trip != null && !still
    val ms = if (running) (if (started) clock.floatValue.toInt() else 0) else GhostTravel.MS
    val g = if (!avatar) 0f else if (running) GhostTravel.morph(ms, trip.fresh) else 1f

    // Tapping answers with a small hop, so a tap is always seen (also in All apps). Nothing travels.
    fun hop() = scope.launch {
        if (still) return@launch
        bump.snapTo(0.9f); bump.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
    }
    fun rest() = scope.launch { dim.animateTo(0.45f, tween(140)); dim.animateTo(1f, tween(420)) }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(
            Modifier
                .size(PlateSize)
                .semantics { contentDescription = "${app.label}, haunted. Long-press for Stop haunting or Open now." }
                .pointerInput(app.component) {
                    detectTapGestures(
                        onTap = {
                            when (onTap()) {
                                is HauntTracker.Result.Dodge -> hop()
                                is HauntTracker.Result.Resting -> rest()
                                HauntTracker.Result.Open -> Unit
                            }
                        },
                        onLongPress = { onLongPress() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // A soft wake behind the flying ghost: two fading copies a moment behind it, so the run reads as one smooth sweep.
            if (trip != null && running && avatar) for ((lag, a) in TRAIL) {
                Box(
                    Modifier
                        .graphicsLayer {
                            val now = if (started) clock.floatValue.toInt() else 0
                            val po = GhostTravel.pose(trip.path, (now - lag).coerceAtLeast(0), trip.cols, trip.rowMin, trip.rowMax)
                            translationX = (po.x - slotCol) * trip.cellW.toPx(); translationY = (po.y + po.bobCells - slotRow) * trip.cellH.toPx()
                            rotationZ = po.bankDeg
                            val fade = if (now < lag || now >= GhostTravel.MS) 0f else GhostTravel.morph(now, trip.fresh)
                            alpha = a * fade * dim.value
                        }
                        .size(PlateSize),
                    contentAlignment = Alignment.Center,
                ) { IconToGhost(icon, 1f, iconSize = 34.dp, box = PlateSize, original = original) }
            }
            Box(
                Modifier
                    .graphicsLayer {
                        if (trip != null && running) {
                            val po = GhostTravel.pose(trip.path, ms, trip.cols, trip.rowMin, trip.rowMax)
                            translationX = (po.x - slotCol) * trip.cellW.toPx(); translationY = (po.y + po.bobCells - slotRow) * trip.cellH.toPx()
                            rotationZ = po.bankDeg; scaleX = po.scaleX; scaleY = po.scaleY
                        }
                        scaleX = scaleX * bump.value; scaleY = scaleY * bump.value; alpha = dim.value
                    }
                    .size(PlateSize)
                    .background(Surface2.copy(alpha = 1f - g), RoundedCornerShape(PlateRadius))
                    .border(1.dp, Separator.copy(alpha = 1f - g), RoundedCornerShape(PlateRadius)),
                contentAlignment = Alignment.Center,
            ) {
                IconToGhost(icon, g, iconSize = 34.dp, box = PlateSize, original = original)
                if (!avatar) GhostSprite(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp).size(22.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        TileLabel(app.label, Modifier.graphicsLayer { alpha = nameAlpha() })
    }
}


/** The wake behind a flying ghost: how far behind each copy is (ms) and how strong it is. */
private val TRAIL = listOf(110 to 0.14f, 55 to 0.28f)

/** Where the flying ghost is (page cells), read by the other icons so they step aside. Page -1 means nobody is flying. */
class GhostField {
    var page by mutableIntStateOf(-1); private set
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    fun set(p: Int, gx: Float, gy: Float) { page = p; x = gx; y = gy }
    fun clear() { page = -1 }
}

/** How far a tile is pushed aside right now (dp), kept so its name can fade while it is away from rest. */
class Nudge { val x = Animatable(0f); val y = Animatable(0f) }

@Composable
fun rememberNudge(): Nudge = remember { Nudge() }

/** The tile's name stays only while the tile sits at rest, so two names never print over each other mid-flight. [movedDp] is how far it is from rest. */
fun labelAlpha(movedDp: Float) = (1f - movedDp / LABEL_FADE_DP).coerceIn(0f, 1f)
private const val LABEL_FADE_DP = 8f

/** Steps this icon aside, with a spring, while the ghost is close, and settles back to rest after. Visual only. */
@Composable
fun Modifier.ghostNudge(nudge: Nudge, field: GhostField, page: Int, col: Int, row: Int, cellW: Dp, cellH: Dp): Modifier {
    val nx = nudge.x
    val ny = nudge.y
    LaunchedEffect(page, col, row, cellW, cellH) {
        androidx.compose.runtime.snapshotFlow {
            if (field.page == page) com.ajstudio.pomodecklauncher.home.GhostNudge.vector((col - field.x) * cellW.value, (row - field.y) * cellH.value) else 0f to 0f
        }.distinctUntilChanged().collectLatest { (vx, vy) ->
            val spec = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
            kotlinx.coroutines.coroutineScope { launch { nx.animateTo(vx, spec) }; launch { ny.animateTo(vy, spec) } }
        }
    }
    return this.graphicsLayer { translationX = nx.value * density; translationY = ny.value * density }
}
