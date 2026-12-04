package com.ajstudio.pomodecklauncher.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.geometry.lerp
import kotlinx.coroutines.launch
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.ajstudio.pomodecklauncher.ui.coachTarget
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ajstudio.pomodecklauncher.ui.PomoText
import com.ajstudio.pomodecklauncher.HomeState
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Essential
import com.ajstudio.pomodecklauncher.data.Layout
import com.ajstudio.pomodecklauncher.domain.IconStyle
import com.ajstudio.pomodecklauncher.ui.AppTile
import com.ajstudio.pomodecklauncher.ui.Bg
import com.ajstudio.pomodecklauncher.ui.ClockHeight
import com.ajstudio.pomodecklauncher.ui.Clock
import com.ajstudio.pomodecklauncher.ui.Green
import com.ajstudio.pomodecklauncher.ui.PageDots
import com.ajstudio.pomodecklauncher.ui.Separator
import com.ajstudio.pomodecklauncher.ui.Surface1
import com.ajstudio.pomodecklauncher.ui.Surface2
import com.ajstudio.pomodecklauncher.ui.TextMain
import com.ajstudio.pomodecklauncher.ui.TextMuted
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the home screen needs to start, change, undo and leave edit mode. */
class EditActions(
    val start: () -> Unit,
    val commit: (grid: List<AppEntry>, dock: List<AppEntry>, essentials: List<Essential>) -> Unit,
    val undo: () -> Unit,
    val done: () -> Unit,
    /** How many icons fit per page right now, so a layout suggestion can name pages. */
    val caps: (Reorder.Caps) -> Unit = {},
)

val HomeCell = 108.dp
/** Sections layout: the small name above a row, the clear gap between sections, and the room kept for All apps. */
val SectionHeaderH = 40.dp
val SectionGap = 36.dp
val SectionFooterH = 8.dp
/** Space kept free under the last row: page dots in normal mode, Undo and Done in edit mode. */
val HomeReserve = 56.dp
/** One dock place: the plate and its name. Normal and edit mode use the same size, so nothing moves. */
val DockSlotW = 64.dp
val DockSlotH = 88.dp

/** How many icons fit on the first page (with the clock) and on later pages. Same in both modes, so entering edit mode moves nothing. */
fun homeCaps(maxHeight: Dp, cols: Int, clock: Dp = ClockHeight): Reorder.Caps {
    val h = maxHeight - HomeReserve
    val rows = (h / HomeCell).toInt().coerceAtLeast(1)
    val firstRows = ((h - clock) / HomeCell).toInt().coerceAtLeast(1)
    return Reorder.Caps(firstRows * cols, rows * cols)
}

/** Whether page one uses the Sections layout. It needs the favourites (a short list of important apps) as home. */
fun sectionsOn(look: com.ajstudio.pomodecklauncher.domain.LookPrefs, favMode: Boolean) =
    look.layout == com.ajstudio.pomodecklauncher.domain.HomeLayout.SECTIONS && favMode

/**
 * Sections mode: the saved sections fitted to the apps and cut into pages by height (page one under the clock,
 * later pages from the top). Null in Grid mode. The sections hold the Deck's number of apps, or every app they
 * already hold when that is more; the apps no section holds follow on normal grid pages.
 */
fun homePlan(maxHeight: Dp, look: com.ajstudio.pomodecklauncher.domain.LookPrefs, favMode: Boolean,
             stored: List<com.ajstudio.pomodecklauncher.domain.Sec>, appCount: Int): com.ajstudio.pomodecklauncher.domain.Sections.Plan? {
    if (!sectionsOn(look, favMode)) return null
    val S = com.ajstudio.pomodecklauncher.domain.Sections
    val clock = com.ajstudio.pomodecklauncher.domain.ClockBlock.heightDp(look.showClock, look.showDate, look.graveyard).dp
    val avail = (maxHeight - HomeReserve - clock).value
    val fit = S.fitting(avail, SectionHeaderH.value, HomeCell.value, SectionGap.value, SectionFooterH.value)
    val count = minOf(maxOf(S.cap(look.sectionCap, fit), stored.sumOf { it.size }), appCount)
    val room = com.ajstudio.pomodecklauncher.domain.Sections.Room(avail, (maxHeight - HomeReserve).value, SectionHeaderH.value, HomeCell.value, SectionGap.value, SectionFooterH.value)
    return S.plan(stored, count, room)
}

/** Same as [homeCaps], but in Sections the first pages are the section pages, each holding the apps of its sections. */
fun homeCaps(maxHeight: Dp, cols: Int, look: com.ajstudio.pomodecklauncher.domain.LookPrefs, favMode: Boolean,
             stored: List<com.ajstudio.pomodecklauncher.domain.Sec>, appCount: Int): Reorder.Caps {
    val clock = com.ajstudio.pomodecklauncher.domain.ClockBlock.heightDp(look.showClock, look.showDate, look.graveyard).dp
    val base = homeCaps(maxHeight, cols, clock)
    val plan = homePlan(maxHeight, look, favMode, stored, appCount) ?: return base
    return planCaps(base, plan)
}

/** Caps whose first pages are [plan]'s section pages. With no sections it is the plain grid, with the section limit kept. */
fun planCaps(base: Reorder.Caps, plan: com.ajstudio.pomodecklauncher.domain.Sections.Plan): Reorder.Caps =
    if (plan.pages.isEmpty()) base.copy(secMax = plan.max)
    else base.copy(first = plan.secs.sumOf { it.size }, rows = com.ajstudio.pomodecklauncher.domain.Sections.MAX_SECTIONS, lead = plan.lead, secMax = plan.max)

private fun label(id: String) = when (id) { Essential.SEARCH -> "Search"; Essential.ASK -> "Ask Pomo"; else -> "Settings" }

/** The quick buttons. In edit mode a tap shows or hides one, and a drag reorders them. */
@Composable
fun EssentialsBar(
    list: List<Essential>, editing: Boolean, onTap: (String) -> Unit,
    rects: MutableMap<String, Rect>? = null, dragging: String? = null,
) {
    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        list.filter { editing || it.shown }.forEach { e ->
            val off = !e.shown
            val text = label(e.id) + if (off) ", hidden" else ""
            Box(
                Modifier.onGloballyPositioned { rects?.put(e.id, it.boundsInRoot()) }
                    .coachTarget(com.ajstudio.pomodecklauncher.ui.CoachId.ASK, enabled = e.id == Essential.ASK && !editing)
                    .graphicsLayer { alpha = if (e.id == dragging) 0.6f else if (off) 0.45f else 1f }
                    .background(Surface2, RoundedCornerShape(99.dp))
                    .border(1.dp, if (editing && !e.locked) Green else Separator, RoundedCornerShape(99.dp))
                    .clickable { onTap(e.id) }
                    .padding(start = 11.dp, end = 14.dp, top = 9.dp, bottom = 9.dp)
                    .semantics { contentDescription = if (editing) (if (e.locked) "$text, always shown" else "$text, tap to ${if (off) "show" else "hide"}") else text },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.ajstudio.pomodecklauncher.ui.QuickGlyph(e.id, if (off) TextMuted else Green, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(text, style = PomoText.Small, fontWeight = FontWeight.SemiBold, color = if (off) TextMuted else TextMain, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Carries a press and hold that started on the normal home screen into edit mode, so the icon is
 * already under the finger when edit mode opens. Positions are in root coordinates.
 */
class LiftBridge {
    var app: AppEntry? = null; private set
    var fromDock = false; private set
    var pos = Offset.Zero; private set
    internal var onMove: ((Offset) -> Unit)? = null
    internal var onDrop: (() -> Unit)? = null

    fun start(a: AppEntry, dock: Boolean, p: Offset) { app = a; fromDock = dock; pos = p }
    fun move(p: Offset) { pos = p; onMove?.invoke(p) }
    fun drop() { onDrop?.invoke(); app = null }
}

/** What edit mode can do to sections. Each one is saved with the layout Undo by the view model. */
class SectionOps(
    /** Name and the packages picked for it (a new section starts with at least two apps). */
    val create: (String, List<String>) -> Unit, val delete: (Int) -> Unit,
    /** Section index and -1 (up) or 1 (down). */
    val move: (Int, Int) -> Unit,
    /** Package of the dragged app, section index. */
    val drop: (String, Int) -> Unit,
)

/** A dropped icon gliding from where the finger let go [from] to its place [to]. */
private data class Landing(val app: AppEntry, val fromDock: Boolean, val from: Offset, val to: Offset, val id: Long)

private sealed class Held {
    data class Icon(val app: AppEntry, val fromDock: Boolean) : Held()
    data class Chip(val id: String) : Held()
}

/** Gentle tilt while editing. Reduced motion keeps it still. */
@Composable
private fun Modifier.wiggle(still: Boolean, seed: Int): Modifier {
    if (still) return this
    val a by rememberInfiniteTransition(label = "wiggle").animateFloat(
        initialValue = -1.5f, targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(140 + (seed % 4) * 20, easing = LinearEasing), RepeatMode.Reverse), label = "tilt",
    )
    return graphicsLayer { rotationZ = a }
}

/**
 * Edit mode for the home screen. Icons wiggle. Press and hold an icon, then drag it: others ease aside,
 * the page turns when you hold it at a side edge, and dropping it on a dock slot puts it in the dock.
 * Only a drop changes anything, and every change can be undone.
 */
@Composable
fun EditHome(
    state: HomeState, still: Boolean, modifier: Modifier,
    onCommit: (grid: List<AppEntry>, dock: List<AppEntry>, essentials: List<Essential>) -> Unit,
    onUndo: () -> Unit, onDone: () -> Unit,
    lift: LiftBridge? = null,
    /** Widget pages after the app pages, drawn by [extraPage]. Icons never go to them. */
    extraPages: Int = 0,
    extraPage: @Composable (Int) -> Unit = {},
    /** Pages stay put while a widget box is being drawn. */
    lockPager: Boolean = false,
    /** Scroll to this widget page once (an index among the widget pages), then [onWent]. */
    goTo: Int? = null, onWent: () -> Unit = {},
    /** Replaces the Undo and Done row (the draw bar). */
    bar: (@Composable () -> Unit)? = null,
    addWidget: (() -> Unit)? = null,
    /** Opens Settings from edit mode, so it is reachable without Pomo. */
    onSettings: (() -> Unit)? = null,
    /** The newest widget change to take back, when there is one: it is what Undo does next. */
    widgetUndo: String? = null,
    /** The one-time line for the first edit, and what a tap on it does. */
    coach: String? = null, onCoach: () -> Unit = {},
    startPage: Int = 0,
    onRenameSection: (Int, String) -> Unit = { _, _ -> },
    sectionOps: SectionOps? = null,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var grid by remember(state.apps) { mutableStateOf(state.apps) }
    var dock by remember(state.dock) { mutableStateOf(state.dock) }
    var ess by remember(state.essentials) { mutableStateOf(state.essentials) }
    var held by remember { mutableStateOf<Held?>(null) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    var hoverDock by remember { mutableIntStateOf(-1) }
    var edgeZone by remember { mutableIntStateOf(0) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableStateOf(1f) }
    var pagerRect by remember { mutableStateOf(Rect.Zero) }
    // Pick up: the icon turns into the ghost (morph 0 to 1) and floats up (rise 0 to 1). Put down: both go back to 0.
    val morph = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    val landT = remember { Animatable(0f) }
    var landing by remember { mutableStateOf<Landing?>(null) }
    val dockRects = remember { HashMap<Int, Rect>() }
    val chipRects = remember { HashMap<String, Rect>() }
    val cols = state.look.columns
    val clockH = com.ajstudio.pomodecklauncher.domain.ClockBlock.heightDp(state.look.showClock, state.look.showDate, state.look.graveyard).dp
    val sectionsMode = sectionsOn(state.look, state.favMode)
    val boxH = with(density) { pagerRect.height.toDp() }
    // Sections: saved sizes fitted to the apps in the list as it is being arranged, cut into pages by height.
    val plan = remember(boxH, state.look, state.favMode, state.sections, grid.size) { homePlan(boxH, state.look, state.favMode, state.sections, grid.size) }
    val caps = remember(boxH, cols, plan, clockH) { val base = homeCaps(boxH, cols, clockH); plan?.let { planCaps(base, it) } ?: base }
    val pagesNow = Reorder.pages(grid, caps)
    val secsNow = plan?.secs.orEmpty()
    val secsRef by rememberUpdatedState(secsNow)
    val planRef by rememberUpdatedState(plan)
    /** The sections on [page], or null when that page is not a section page (Grid mode, or the grid pages after them). */
    fun pageSecs(page: Int): List<com.ajstudio.pomodecklauncher.domain.Sec>? =
        planRef?.takeIf { page in it.pages.indices }?.on(page)
    /** Global index of the first section on [page]. */
    fun firstSec(page: Int) = planRef?.firstOn(page) ?: 0
    // After New section: the section count to wait for, then the pager shows the page the new section landed on.
    var landSec by remember { mutableStateOf<Int?>(null) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var creating by remember { mutableStateOf(false) }
    // "New section" first asks for the apps that go in it: at least two, then a name. The section and its row appear together.
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    // The section an icon is being dragged over (it lights up), or -1.
    var hoverSec by remember { mutableIntStateOf(-1) }
    val pager = rememberPagerState { pagesNow.size + extraPages }
    val appPagesNow by rememberUpdatedState(pagesNow.size)
    LaunchedEffect(plan, landSec) {
        val k = landSec ?: return@LaunchedEffect
        val p = plan?.takeIf { it.secs.size > k }?.pageOfSection(k) ?: return@LaunchedEffect
        landSec = null
        if (p >= 0 && p != pager.currentPage) { if (still) pager.scrollToPage(p) else pager.animateScrollToPage(p) }
    }
    LaunchedEffect(goTo) { if (goTo != null) { val to = appPagesNow + goTo; if (still) pager.scrollToPage(to) else pager.animateScrollToPage(to); onWent() } }
    // Edit mode opens on the page the person was looking at, once the page box is measured.
    LaunchedEffect(pagerRect != Rect.Zero) { if (pagerRect != Rect.Zero && startPage > 0) pager.scrollToPage(startPage.coerceIn(0, (pager.pageCount - 1).coerceAtLeast(0))) }
    val original = state.look.icons == IconStyle.ORIGINAL

    // Latest values for the gesture, which is set up once.
    val gridNow by rememberUpdatedState(grid)
    val dockNow by rememberUpdatedState(dock)
    val essNow by rememberUpdatedState(ess)
    val capsNow by rememberUpdatedState(caps)
    val pageNow by rememberUpdatedState(pager.currentPage)
    val commit by rememberUpdatedState(onCommit)
    val orig by rememberUpdatedState(state)

    fun local(r: Rect) = r.translate(-origin)

    fun gridSlot(p: Offset, strict: Boolean = false): Pair<Int, Int>? {
        val page = pageNow
        if (page >= appPagesNow) return null
        val r = local(pagerRect)
        val hPad = with(density) { 16.dp.toPx() }
        val top = if (page == 0) with(density) { clockH.toPx() } else 0f
        val ps = pageSecs(page)
        if (ps != null) {
            // A section page: the slot is counted from the first app of this page's first section.
            val cw = (r.width - 2 * hPad) / com.ajstudio.pomodecklauncher.domain.Sections.ROW
            val sl = com.ajstudio.pomodecklauncher.domain.Sections.slotAt(ps, p.x - r.left - hPad, p.y - r.top - top, cw,
                with(density) { SectionHeaderH.toPx() }, with(density) { HomeCell.toPx() }, with(density) { SectionGap.toPx() }, strict) ?: return null
            return page to sl
        }
        val cellW = (r.width - 2 * hPad) / cols
        val rows = Reorder.capOf(page, capsNow) / cols
        val s = Reorder.slotAt(p.x - r.left - hPad, p.y - r.top, cols, cellW, with(density) { HomeCell.toPx() }, top, rows) ?: return null
        return page to s
    }

    fun hit(p: Offset): Held? {
        chipRects.entries.firstOrNull { local(it.value).contains(p) }?.let { return Held.Chip(it.key) }
        dockRects.entries.firstOrNull { it.key < dockNow.size && local(it.value).contains(p) }?.let { return Held.Icon(dockNow[it.key], true) }
        if (!local(pagerRect).contains(p)) return null
        val (page, s) = gridSlot(p, strict = true) ?: return null
        val i = Reorder.pageStart(page, capsNow) + s
        return gridNow.getOrNull(i)?.takeIf { i < Reorder.pageStart(page, capsNow) + Reorder.capOf(page, capsNow) }?.let { Held.Icon(it, false) }
    }

    fun moveTo(p: Offset) {
        pos = p
        edgeZone = if (held is Held.Icon) Reorder.edge(p.x, width, with(density) { 44.dp.toPx() }) else 0
        when (val h = held) {
            is Held.Chip -> {
                val cur = essNow.indexOfFirst { it.id == h.id }
                val over = chipRects.entries.firstOrNull { it.key != h.id && local(it.value).contains(p) }?.key
                val to = essNow.indexOfFirst { it.id == over }
                if (cur >= 0 && to >= 0) ess = Essential.shift(essNow, h.id, to - cur)
            }
            is Held.Icon -> {
                hoverDock = dockRects.entries.firstOrNull { local(it.value).contains(p) }?.key ?: -1
                hoverSec = -1
                // Sections: the app's own section (global index), or -1 when it sits on the grid pages after the sections.
                val curSec = if (!h.fromDock && sectionsMode) com.ajstudio.pomodecklauncher.domain.Sections.placeOf(secsRef, gridNow.indexOf(h.app))?.first ?: -1 else null
                val ps = pageSecs(pageNow)
                if (curSec != null && ps != null && sectionOps != null && hoverDock < 0 && local(pagerRect).contains(p)) {
                    val r = local(pagerRect)
                    val top = if (pageNow == 0) with(density) { clockH.toPx() } else 0f
                    val k = com.ajstudio.pomodecklauncher.domain.Sections.bandAt(ps, p.y - r.top - top,
                        with(density) { SectionHeaderH.toPx() }, with(density) { HomeCell.toPx() }, with(density) { SectionGap.toPx() })
                        ?.let { firstSec(pageNow) + it }
                    if (k != null && k != curSec) { hoverSec = k; return }
                }
                if (!h.fromDock && hoverDock < 0 && local(pagerRect).contains(p)) {
                    val (page, s) = gridSlot(p) ?: return
                    // Inside Sections an app only changes section by being dropped on one, never by sliding across:
                    // a section app never slides onto the grid pages, and a grid app never slides into a section.
                    if (curSec != null) {
                        val tps = pageSecs(page)
                        val there = tps?.let { com.ajstudio.pomodecklauncher.domain.Sections.placeOf(it, s)?.first }?.let { firstSec(page) + it }
                        if (curSec >= 0 && there != curSec) return
                        if (curSec < 0 && tps != null) return
                    }
                    val cur = gridNow.indexOf(h.app)
                    val target = Reorder.indexFor(page, s, capsNow, gridNow.size)
                    if (cur >= 0 && target != cur) grid = Reorder.move(gridNow, cur, target)
                }
            }
            null -> {}
        }
    }

    /** Where the floating ghost should come down for [app] in [a]: its slot on the page in view, or its dock place. */
    fun landingAnchor(app: AppEntry, a: Reorder.Arrangement<AppEntry>): Offset {
        val drop = with(density) { 22.dp.toPx() }
        val d = a.dock.indexOf(app)
        if (d >= 0) dockRects[d]?.let { r -> val l = local(r); return Offset(l.center.x, l.top + drop) }
        val i = a.grid.indexOf(app)
        if (i < 0 || Reorder.pageOf(i, capsNow) != pageNow) return pos
        val s = i - Reorder.pageStart(pageNow, capsNow)
        val r = local(pagerRect)
        val hPad = with(density) { 16.dp.toPx() }
        val ps = pageSecs(pageNow)
        if (ps != null) com.ajstudio.pomodecklauncher.domain.Sections.cellOf(ps, s)?.let { c ->
            val cw = (r.width - 2 * hPad) / com.ajstudio.pomodecklauncher.domain.Sections.ROW
            val secTop = com.ajstudio.pomodecklauncher.domain.Sections.topOf(ps, c.section, SectionHeaderH.value, HomeCell.value, SectionGap.value).dp
            val rowTop = with(density) { ((if (pageNow == 0) clockH else 0.dp) + secTop + SectionHeaderH + HomeCell * c.row).toPx() }
            return Offset(r.left + hPad + cw * c.col + cw / 2, r.top + rowTop + drop)
        }
        val cellW = (r.width - 2 * hPad) / cols
        val top = if (pageNow == 0) with(density) { clockH.toPx() } else 0f
        return Offset(r.left + hPad + cellW * (s % cols) + cellW / 2, r.top + top + with(density) { HomeCell.toPx() } * (s / cols) + drop)
    }

    fun drop() {
        val h = held
        if (h is Held.Icon && hoverSec >= 0 && sectionOps != null) {
            val k = hoverSec
            landing = Landing(h.app, false, pos, pos, System.nanoTime())
            held = null; hoverDock = -1; edgeZone = 0; hoverSec = -1
            grid = orig.apps
            sectionOps.drop(h.app.component.packageName, k)
            return
        }
        var a = Reorder.Arrangement(gridNow, dockNow)
        if (h is Held.Icon) {
            if (h.fromDock) {
                val from = dockNow.indexOf(h.app)
                if (hoverDock >= 0) a = Reorder.inDock(a, from, hoverDock)
                else gridSlot(pos)?.takeIf { local(pagerRect).contains(pos) }?.let { (page, s) ->
                    a = Reorder.dockToGrid(a, from, Reorder.indexFor(page, s, capsNow, gridNow.size, dragging = false))
                }
            } else if (hoverDock >= 0) {
                a = Reorder.gridToDock(a, gridNow.indexOf(h.app), hoverDock)
            }
        }
        if (h is Held.Icon) landing = Landing(h.app, h.fromDock, pos, landingAnchor(h.app, a), System.nanoTime())
        held = null; hoverDock = -1; edgeZone = 0
        grid = a.grid; dock = a.dock
        val o = orig
        if (a.grid != o.apps || a.dock != o.dock || essNow != o.essentials) commit(a.grid, a.dock, essNow)
    }

    // A hold that began on the normal home screen: pick the icon up at once and follow that finger.
    if (lift != null) DisposableEffect(lift) {
        lift.onMove = { p -> lift.app?.let { a -> if (held == null) held = Held.Icon(a, lift.fromDock); moveTo(p - origin) } }
        lift.onDrop = { if (held != null) drop() }
        lift.app?.let { held = Held.Icon(it, lift.fromDock); pos = lift.pos - origin }
        onDispose { lift.onMove = null; lift.onDrop = null }
    }

    LaunchedEffect((held as? Held.Icon)?.app) {
        if (held !is Held.Icon) return@LaunchedEffect
        landing = null
        if (still) { morph.snapTo(1f); rise.snapTo(1f); return@LaunchedEffect }
        launch { morph.animateTo(1f, tween(260)) }
        rise.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
    }
    LaunchedEffect(landing?.id) {
        if (landing == null) return@LaunchedEffect
        if (still) { morph.snapTo(0f); rise.snapTo(0f); landing = null; return@LaunchedEffect }
        landT.snapTo(0f)
        launch { rise.animateTo(0f, tween(240)) }
        launch { morph.animateTo(0f, tween(300)) }
        landT.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
        landing = null
    }

    // Hold at a side edge while dragging an icon to turn the page.
    LaunchedEffect(held != null, edgeZone, pager.currentPage) {
        if (held is Held.Icon && edgeZone != 0) {
            kotlinx.coroutines.delay(550)
            val to = (pager.currentPage + edgeZone).coerceIn(0, (appPagesNow - 1).coerceAtLeast(0))
            if (to != pager.currentPage) { if (still) pager.scrollToPage(to) else pager.animateScrollToPage(to) }
        }
    }

    if (creating) com.ajstudio.pomodecklauncher.ui.RenameSectionDialog("", { landSec = secsNow.size; sectionOps?.create?.invoke(it, picked.toList()); creating = false; picking = false; picked = emptySet() }, { creating = false }, "New section")
    renaming?.let { k -> secsNow.getOrNull(k)?.let { s ->
        com.ajstudio.pomodecklauncher.ui.RenameSectionDialog(s.name, { onRenameSection(k, it); renaming = null }, { renaming = null })
    } }
    Box(
        modifier
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft; width = it.size.width.toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = hit(down.position) ?: return@awaitEachGesture
                    // Chips can also be tapped, so only a hold starts a drag. Icons need a hold too, so a swipe still turns the page.
                    // Our own hold check: the tiles underneath also listen for clicks, which cancels the stock long-press helper.
                    val slop = viewConfiguration.touchSlop
                    var cancelled = false
                    val held0 = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val c = ev.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed || (c.position - down.position).getDistance() > slop) { cancelled = true; break }
                        }
                    }
                    if (cancelled || held0 != null) return@awaitEachGesture
                    held = start
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    moveTo(down.position)
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (c.changedToUpIgnoreConsumed() || !c.pressed) break
                        moveTo(c.position)
                    }
                    drop()
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { pagerRect = it.boundsInRoot() },
            ) {
                val cellW = (maxWidth - 32.dp) / cols
                val sectionCellW = (maxWidth - 32.dp) / com.ajstudio.pomodecklauncher.domain.Sections.ROW
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, userScrollEnabled = !lockPager) { page ->
                  if (page >= pagesNow.size) extraPage(page - pagesNow.size) else {
                    val items = pagesNow.getOrElse(page) { emptyList() }
                    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        if (page == 0) Clock(state.look)
                        val top = if (page == 0) clockH else 0.dp
                        // The sections on this page; their indices below are page-local, [g0] turns one into the global index.
                        val secs = pageSecs(page)
                        val g0 = firstSec(page)
                        val cellP = if (secs != null) sectionCellW else cellW
                        fun secTop(k: Int) = com.ajstudio.pomodecklauncher.domain.Sections.topOf(secs.orEmpty(), k, SectionHeaderH.value, HomeCell.value, SectionGap.value).dp
                        secs?.forEachIndexed { k, s ->
                            val g = g0 + k
                            val hot = hoverSec == g
                            // The section an app is dragged over opens up: a soft green frame and a slight grow.
                            val grow by animateFloatAsState(if (hot) 1.03f else 1f, if (still) snap() else tween(160), label = "secGrow")
                            Box(Modifier.offset(y = top + secTop(k)).fillMaxWidth().height(SectionHeaderH + HomeCell * com.ajstudio.pomodecklauncher.domain.Sections.rowsOf(s)).graphicsLayer { scaleX = grow; scaleY = grow }
                                .then(if (hot) Modifier.background(Green.copy(alpha = 0.08f), RoundedCornerShape(16.dp)).border(1.5.dp, Green.copy(alpha = 0.7f), RoundedCornerShape(16.dp)) else Modifier)) {
                                if (s.size == 0) Text("Drop apps here", style = PomoText.Small, color = TextMuted, modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 40.dp))
                            }
                            com.ajstudio.pomodecklauncher.ui.SectionHeader(s.name, Modifier.offset(y = top + secTop(k)), hot = hot, onClick = { renaming = g },
                                menu = if (sectionOps == null) null else com.ajstudio.pomodecklauncher.ui.SectionMenu(
                                    rename = { renaming = g }, delete = { sectionOps.delete(g) }, up = { sectionOps.move(g, -1) }, down = { sectionOps.move(g, 1) },
                                    canUp = g > 0, canDown = g < secsNow.lastIndex))
                        }
                        items.forEachIndexed { i, app ->
                            androidx.compose.runtime.key(app.key) {
                                val place = secs?.let { com.ajstudio.pomodecklauncher.domain.Sections.cellOf(it, i) }
                                val target = with(density) { if (place != null) IntOffset((cellP * place.col).roundToPx(), (top + secTop(place.section) + SectionHeaderH + HomeCell * place.row).roundToPx()) else IntOffset((cellW * (i % cols)).roundToPx(), (top + HomeCell * (i / cols)).roundToPx()) }
                                val at by animateIntOffsetAsState(
                                    target, if (still) snap() else spring(stiffness = Spring.StiffnessMediumLow), label = "slot",
                                )
                                val lifted = (held as? Held.Icon)?.app == app || landing?.app == app
                                Box(
                                    Modifier.offset { at }.size(cellP, HomeCell).then(if (lifted) Modifier else Modifier.wiggle(still, i)),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    // The place it will land: a faint outline while the icon floats above.
                                    if (lifted) Box(Modifier.padding(top = 2.dp).size(com.ajstudio.pomodecklauncher.ui.PlateSize).border(1.5.dp, Green.copy(alpha = 0.55f), RoundedCornerShape(com.ajstudio.pomodecklauncher.ui.PlateRadius)))
                                    else {
                                        val pkg = app.component.packageName
                                        AppTile(app, showLabel = true, ghost = false, still = true, original = original, halloween = false,
                                            haunted = pkg in state.haunted) { if (picking) picked = if (pkg in picked) picked - pkg else picked + pkg }
                                        // While picking apps for a new section: a green check on each chosen app.
                                        if (picking) Box(
                                            Modifier.align(Alignment.TopEnd).padding(top = 0.dp, end = 6.dp).size(22.dp)
                                                .background(if (pkg in picked) Green else Surface2, RoundedCornerShape(99.dp))
                                                .border(1.5.dp, if (pkg in picked) Green else TextMuted, RoundedCornerShape(99.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) { if (pkg in picked) Text("\u2713", style = PomoText.Small, color = Bg) }
                                    }
                                }
                            }
                        }
                    }
                  }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bg.copy(alpha = 0.85f)), horizontalAlignment = Alignment.CenterHorizontally) {
                    PageDots(pagesNow.size + extraPages, pager.currentPage)
                    if (picking) Row(Modifier.height(52.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (picked.size < 2) "Pick at least two apps" else "${picked.size} apps picked", style = PomoText.Small, color = TextMuted, maxLines = 1)
                        Text(
                            "Cancel", style = PomoText.Body, color = TextMuted, maxLines = 1,
                            modifier = Modifier.clickable { picking = false; picked = emptySet() }.padding(horizontal = 10.dp, vertical = 13.dp),
                        )
                        val ready = picked.size >= 2
                        Text(
                            "Make section", style = PomoText.BodyStrong, color = if (ready) Bg else TextMuted, maxLines = 1,
                            modifier = Modifier.background(if (ready) Green else Surface2, RoundedCornerShape(99.dp))
                                .clickable(enabled = ready) { creating = true }.padding(horizontal = 16.dp, vertical = 13.dp),
                        )
                    } else if (bar != null) bar() else Row(Modifier.height(52.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        if (addWidget != null) Text(
                            "Add a widget", style = PomoText.Body, color = Green, maxLines = 1,
                            modifier = Modifier.background(Surface2, RoundedCornerShape(99.dp)).border(1.dp, Green, RoundedCornerShape(99.dp))
                                .clickable { addWidget() }.padding(horizontal = 12.dp, vertical = 13.dp),
                        )
                        // Settings stays in Pomo's hold menu and in search. Undo shows as a short line after a change.
                        if (sectionOps != null && sectionsMode) Text(
                            "New section", style = PomoText.Body, color = Green, maxLines = 1,
                            modifier = Modifier.background(Surface2, RoundedCornerShape(99.dp)).border(1.dp, Green, RoundedCornerShape(99.dp))
                                .clickable { picking = true; picked = emptySet() }.padding(horizontal = 12.dp, vertical = 13.dp),
                        )
                        Text(
                            "Done", style = PomoText.BodyStrong, color = Bg,
                            modifier = Modifier.background(Green, RoundedCornerShape(99.dp)).clickable { onDone() }.padding(horizontal = 20.dp, vertical = 13.dp),
                        )
                    }
                }
            }
            // The Search, Ask Pomo and Settings row is gone from home: search is a swipe, chat and Settings are in Pomo's menu.
            Box(Modifier.padding(horizontal = 16.dp)) { EditDock(dock, original, hoverDock, (held as? Held.Icon)?.takeIf { it.fromDock }?.app ?: landing?.app, still, dockRects) }
        }

        // The first time edit mode opens: one short line, gone with a tap.
        if (coach != null) Text(
            coach, style = PomoText.Body, color = TextMain, modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp, start = 24.dp, end = 24.dp)
                .background(Surface2, RoundedCornerShape(16.dp)).border(1.dp, Separator, RoundedCornerShape(16.dp)).clickable { onCoach() }.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        // The icon under the finger: lifted, a little larger, hovering. Reduced motion keeps it still.
        // Picked up it turns into a little ghost and floats above the finger; put down it glides into its place and is the icon again.
        val flying = (held as? Held.Icon)?.let { it.app to it.fromDock } ?: landing?.let { it.app to it.fromDock }
        flying?.let { (app, fromDock) ->
            val hover = if (still) 0f else rememberInfiniteTransition(label = "hover").animateFloat(
                initialValue = -3f, targetValue = 3f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "bob",
            ).value
            val anchor = landing?.let { lerp(it.from, it.to, landT.value) } ?: pos
            Box(
                Modifier.offset {
                    IntOffset((anchor.x - 40.dp.toPx()).roundToInt(), (anchor.y - (22f + 30f * rise.value).dp.toPx()).roundToInt())
                }
                    .size(80.dp, 90.dp).graphicsLayer {
                        val s = 1f + 0.18f * rise.value
                        scaleX = s; scaleY = s
                        translationY = (hover * rise.value).dp.toPx(); rotationZ = hover * 1.2f * rise.value
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                AppTile(app, showLabel = !fromDock, still = true, original = original, tint = if (fromDock) Green else TextMain,
                    halloween = false, morph = morph.value) {}
            }
        }
    }
}

/** Five dock places. Empty places are outlines. */
@Composable
private fun EditDock(
    apps: List<AppEntry>, original: Boolean, hover: Int, lifted: AppEntry?, still: Boolean,
    rects: MutableMap<Int, Rect>,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp)
            .background(Surface1, RoundedCornerShape(30.dp)).border(1.dp, Separator, RoundedCornerShape(30.dp))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        repeat(Layout.MAX_DOCK) { i ->
            val app = apps.getOrNull(i)
            Box(
                Modifier.size(DockSlotW, DockSlotH).onGloballyPositioned { rects[i] = it.boundsInRoot() },
                contentAlignment = Alignment.TopCenter,
            ) {
                if (hover == i) Box(Modifier.size(com.ajstudio.pomodecklauncher.ui.PlateSize + 4.dp).border(2.dp, Green, RoundedCornerShape(com.ajstudio.pomodecklauncher.ui.PlateRadius + 2.dp)))
                if (app != null) {
                    Box(Modifier.graphicsLayer { alpha = if (app == lifted) 0f else 1f }.wiggle(still, i)) {
                        AppTile(app, showLabel = true, tint = Green, still = true, original = original) {}
                    }
                } else Box(Modifier.padding(top = 2.dp).size(com.ajstudio.pomodecklauncher.ui.PlateSize).border(1.dp, Separator, RoundedCornerShape(com.ajstudio.pomodecklauncher.ui.PlateRadius)))
            }
        }
    }
}
