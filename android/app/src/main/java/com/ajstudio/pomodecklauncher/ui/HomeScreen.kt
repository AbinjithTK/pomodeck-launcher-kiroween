package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import com.ajstudio.pomodecklauncher.domain.IconStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import com.ajstudio.pomodecklauncher.actions.Plan
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ajstudio.pomodecklauncher.HomeState
import com.ajstudio.pomodecklauncher.data.Essential
import com.ajstudio.pomodecklauncher.home.EditActions
import com.ajstudio.pomodecklauncher.home.EditHome
import com.ajstudio.pomodecklauncher.home.EssentialsBar
import com.ajstudio.pomodecklauncher.home.LiftBridge
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.ajstudio.pomodecklauncher.home.Reorder
import com.ajstudio.pomodecklauncher.home.homeCaps
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.domain.HauntTracker
import com.ajstudio.pomodecklauncher.domain.TileText
import com.ajstudio.pomodecklauncher.home.HomeCell
import com.ajstudio.pomodecklauncher.home.DockSlotW
import com.ajstudio.pomodecklauncher.home.DockSlotH
import com.ajstudio.pomodecklauncher.domain.SayAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.collectAsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A normal home screen: clock and date, the app grid, the dock.
 * Pomo lives on the edge and talks in a speech bubble; there is no chat box on the page.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onTapHaunted: (AppEntry) -> HauntTracker.Result,
    onAction: (SayAction) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
    onAsk: () -> Unit,
    onAddHome: (AppEntry) -> Unit,
    onLongPressInSearch: (AppEntry) -> Unit,
    preview: (String) -> Plan?,
    onRunPlan: (Plan) -> Unit,
    onOpenDeck: () -> Unit,
    edit: EditActions,
    widgets: WidgetsViewModel,
    onHopFlip: (Int) -> Unit = {},
    onHopDone: (Int) -> Unit = {},
    quick: QuickBridge? = null,
    onRenameSection: (Int, String) -> Unit = { _, _ -> },
    sectionOps: com.ajstudio.pomodecklauncher.home.SectionOps? = null,
    onHideClock: (clock: Boolean) -> Unit = {},
    digest: DigestViewModel? = null,
    quickMenu: QuickMenuHost? = null,
    onStopTalk: () -> Unit = {},
    onGraveChanged: () -> Unit = {},
    onHauntedNotTonight: () -> Unit = {},
) {
    val still = reducedMotion()
    // ---- Haunted hour: one clock for every ghost, read only in draw phases ----
    val zone = remember { java.time.ZoneId.systemDefault() }
    val hhOn by produceState(false, state.hh, state.hhForce) {
        while (true) {
            value = state.hhForce || com.ajstudio.pomodecklauncher.domain.HauntedHour.isActive(state.hh, java.time.Instant.now(), zone)
            delay(5_000)
        }
    }
    // Wall clock, ticking each second only while a cool down is running (for the pill's countdown).
    val calmNow by produceState(System.currentTimeMillis(), state.hhCoolUntil) {
        while (state.hhCoolUntil > System.currentTimeMillis()) { value = System.currentTimeMillis(); delay(1000) }
        value = System.currentTimeMillis()
    }
    val calm = state.hhCoolUntil > calmNow
    // Minute of the day for the haunted hour card ("4 h 18 min left" and its bar); ticks once a minute while the hour is on.
    val hhMinute by produceState(java.time.LocalTime.now().let { it.hour * 60 + it.minute }, hhOn) {
        while (hhOn) { val t = java.time.LocalTime.now(); value = t.hour * 60 + t.minute; delay(((60 - t.second) * 1000L).coerceAtLeast(1000L)) }
    }
    val covered by HomeCover.covered.collectAsState()
    val hhTime = rememberSceneTime(hhOn && !still && !covered && !state.editing, 0f, 16L)
    // The strength eases toward its target, so a cool down fades the haunting out and the build up fades it back in.
    androidx.compose.runtime.LaunchedEffect(hhOn, state.hh, state.hhForce, state.hhCoolUntil) {
        while (true) {
            val nowMs = System.currentTimeMillis()
            val now = java.time.Instant.ofEpochMilli(nowMs)
            val target = if (!hhOn) 0f else if (state.hhForce) {
                if (state.hhCoolUntil > nowMs) 0f else if (state.hhCoolUntil > 0L) ((nowMs - state.hhCoolUntil) / com.ajstudio.pomodecklauncher.domain.HauntedHour.RESUME_RAMP_MS.toFloat()).coerceIn(0f, 1f) else 1f
            } else com.ajstudio.pomodecklauncher.domain.HauntedHour.intensity(state.hh, now, zone, state.hhCoolUntil)
            val cur = HauntFx.intensity.floatValue
            HauntFx.intensity.floatValue = if (target < cur) maxOf(target, cur - 0.06f) else minOf(target, cur + 0.06f).let { if (target - cur < 0.06f) target else it }
            delay(100)
        }
    }
    androidx.compose.runtime.SideEffect { HauntFx.clock = if (hhOn && !still) hhTime else null }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HauntFx.intensity.floatValue = 0f; HauntFx.clock = null } }
    // Ghosts and plain icons cross-fade: a ghost is fully there from strength 0.25 up. Tiles are only left out when ghosts are fully there.
    val ghostsFull by remember { androidx.compose.runtime.derivedStateOf { HauntFx.intensity.floatValue >= 0.25f } }
    val ghostsAny by remember { androidx.compose.runtime.derivedStateOf { HauntFx.intensity.floatValue > 0.01f } }
    val hhScope = androidx.compose.runtime.rememberCoroutineScope()
    var hhTrans by remember { mutableStateOf<Int?>(null) }
    var hhMenu by remember { mutableStateOf<AppEntry?>(null) }
    // Opening an app during the hour plays a short spooky moment first. It never stops the app from opening.
    val launch: (AppEntry) -> Unit = { app ->
        if (hhOn && !still && HauntFx.intensity.floatValue > 0.3f) {
            hhTrans = com.ajstudio.pomodecklauncher.domain.HauntedHour.transitionFor((System.nanoTime() and 0xFFFF).toInt())
            hhScope.launch { delay(HAUNT_OPEN_MS.toLong()); onLaunch(app); delay(900); hhTrans = null }
        } else onLaunch(app)
    }
    androidx.compose.runtime.SideEffect { GraveyardTheme.on.value = state.look.graveyard }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HomeCover.covered.value = false } }
    androidx.compose.runtime.LaunchedEffect(Unit) { widgets.refresh() }
    // The digest page is the last page, and only while the digest is on, allowed by the phone, and has apps chosen.
    val digestFlow = remember(digest) { digest?.ui ?: kotlinx.coroutines.flow.MutableStateFlow(DigestUi()) }
    val digestUi = digestFlow.collectAsStateWithLifecycle().value
    val digestPage = digestUi != null && digestUi.on && digestUi.access && digestUi.selected.isNotEmpty()
    androidx.compose.runtime.LaunchedEffect(state.all.size) { digest?.refresh(state.all) }
    // Edit mode opened: the first time, one short line. Left: any half drawn box is dropped.
    androidx.compose.runtime.LaunchedEffect(state.editing) { if (state.editing) widgets.editOpened() else { widgets.cancel(); widgets.coachDone() } }
    // Apps whose ghost has just been given a spot: they run there once.
    var searching by remember { mutableStateOf(false) }
    // Debug builds only (--ez allApps true): open All apps without a swipe.
    androidx.compose.runtime.LaunchedEffect(Unit) { HomeDebug.openAll.collect { if (it) { searching = true; HomeDebug.openAll.value = false } } }
    // The first time a headstone is tapped, a small tip says it is only a sign of rest. Once, ever.
    var graveTip by remember { mutableStateOf(false) }
    var userPage by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    // Press and hold an app, then drag: it lifts and edit mode opens under the same finger.
    // Hold and let go without moving: Pomo asks what to do with it, as before.
    val lift = remember { LiftBridge() }
    val hold = remember { HoldTrack() }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val editingNow by rememberUpdatedState(state.editing)
    val longPressNow by rememberUpdatedState(onLongPress)
    val startEdit by rememberUpdatedState(edit.start)
    val doneEdit by rememberUpdatedState(edit.done)
    val density = LocalDensity.current
    // A tile's own long-press marks it; with no finger down (a screen reader action) it asks at once.
    val tileLong: (AppEntry, Boolean) -> Unit = { app, dock ->
        if (hold.pressing) { hold.pending = app to dock } else { onLongPress(app) }
    }
    Box(
        Modifier.fillMaxSize().grainBackground()
            .onGloballyPositioned { rootOrigin = it.boundsInRoot().topLeft }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (editingNow) return@awaitEachGesture
                    hold.pressing = true; hold.pending = null
                    var lifted = false
                    var moved = false
                    var last = down.position
                    try {
                        while (true) {
                            // Wake every 40 ms too, so the icon lifts the moment the hold is recognised, even with a still finger.
                            val ev = withTimeoutOrNull(40) { awaitPointerEvent(PointerEventPass.Initial) }
                            val p = hold.pending
                            if (p != null && !lifted) {
                                lifted = true
                                lift.start(p.first, p.second, last + rootOrigin)
                                startEdit()
                            }
                            if (ev == null) continue
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            val up = c.changedToUpIgnoreConsumed() || !c.pressed
                            if (!lifted) { if (up) break else continue }
                            // From here this finger carries an app: the pager and swipe-to-search stay still.
                            c.consume()
                            if (up) break
                            last = c.position
                            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            lift.move(c.position + rootOrigin)
                        }
                    } finally { hold.pressing = false }
                    val p = hold.pending
                    hold.pending = null
                    when {
                        lifted && moved -> lift.drop()
                        // Held and let go in place: it settles back, and Pomo asks what to do with it, as before.
                        lifted -> { lift.drop(); doneEdit(); p?.let { longPressNow(it.first) } }
                    }
                }
            },
    ) {
        GraveyardWorld(com.ajstudio.pomodecklauncher.domain.Graveyard.worldMode(state.look.graveyard, still))
        if (hhOn && ghostsAny) HauntedAtmosphere(hhTime, { HauntFx.intensity.floatValue }, still)
        if (state.editing) {
            val wm = widgets.mode
            val drawBar: (@Composable () -> Unit)? = if (wm is WMode.Draw) ({ WidgetDrawBar(widgets, wm.page) }) else null
            EditHome(
                state, still, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                edit.commit, { if (widgets.undos.isNotEmpty()) widgets.undoLast() else edit.undo() }, edit.done, lift,
                extraPages = widgets.editPages(), extraPage = { WidgetPage(widgets, it, true, still) },
                lockPager = wm is WMode.Draw, goTo = widgets.goTo, onWent = { widgets.goTo = null },
                bar = drawBar, addWidget = widgets::startAdd, onSettings = { edit.done(); onOpenDeck() },
                widgetUndo = widgets.undos.lastOrNull()?.let { com.ajstudio.pomodecklauncher.widget.WidgetLayout.undoLabel(it) },
                coach = if (widgets.coach) "Hold an app to move it. Tap Add a widget to draw one." else null, onCoach = widgets::coachDone,
                startPage = userPage, onRenameSection = onRenameSection, sectionOps = sectionOps,
            )
        } else Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                // Long-press on empty space edits the home screen. App tiles take their own long-press first.
                .pointerInput(Unit) { detectTapGestures(onLongPress = { edit.start() }) }
                // Swipe down or up anywhere on the home screen: search and all apps. Nothing else.
                .pointerInput(Unit) {
                    var pull = 0f
                    detectVerticalDragGestures(
                        onDragStart = { pull = 0f },
                        onDragEnd = { if (kotlin.math.abs(pull) > 36.dp.toPx()) searching = true }, // touch slop (about 8 dp) is not counted in pull, so this is about 44 dp of finger travel
                    ) { _, d -> pull += d }
                },
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Pages like a normal home screen: as many rows as fit, 4 apps a row.
                // The first page also holds the clock, so it takes fewer rows.
                val cell = HomeCell
                val cols = state.look.columns
                val clockH = com.ajstudio.pomodecklauncher.domain.ClockBlock.heightDp(state.look.showClock, state.look.showDate, state.look.graveyard).dp
                val caps = homeCaps(maxHeight, cols, state.look, state.favMode, state.sections.sumOf { it.size })
                val sectionsMode = com.ajstudio.pomodecklauncher.home.sectionsOn(state.look, state.favMode)
                val hopCell = (maxWidth - 32.dp) / cols
                val sectionCellW = (maxWidth - 32.dp) / com.ajstudio.pomodecklauncher.domain.Sections.ROW
                val ghostField = remember { GhostField() }
                androidx.compose.runtime.LaunchedEffect(caps) { edit.caps(caps) }
                androidx.compose.runtime.LaunchedEffect(maxWidth, maxHeight) { widgets.rows = widgetRows(maxWidth, maxHeight) }
                val pages = remember(state.apps, caps) { Reorder.pages(state.apps, caps) }
                // Widget pages come after the app pages, and only once there is a widget.
                val total = pages.size + widgets.widgetPages + (if (digestPage) 1 else 0)
                // The page the person swiped to is kept. A change in page count (keyboard, a new app) or a rebuild of this
                // screen never moves it on its own; the page is only clamped when it no longer exists.
                val pager = rememberPagerState(initialPage = userPage.coerceIn(0, (total - 1).coerceAtLeast(0))) { total }
                androidx.compose.runtime.LaunchedEffect(pager) {
                    var dragged = false
                    launch { pager.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) dragged = true } }
                    androidx.compose.runtime.snapshotFlow { pager.isScrollInProgress }.collect { moving ->
                        if (!moving && dragged) { userPage = pager.currentPage; dragged = false }
                    }
                }
                // Looking at the digest page re-reads the rows, so it is current when seen.
                androidx.compose.runtime.LaunchedEffect(pager.currentPage, digestPage) { if (digestPage && pager.currentPage == total - 1) digest?.refresh(state.all) }
                androidx.compose.runtime.LaunchedEffect(total) {
                    val want = userPage.coerceIn(0, (total - 1).coerceAtLeast(0))
                    if (pager.currentPage != want && !pager.isScrollInProgress) pager.scrollToPage(want)
                }
                Column(Modifier.fillMaxSize()) {
                    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { page ->
                        if (digestPage && digestUi != null && page == total - 1) DigestPage(digestUi, state.all, launch) else
                        if (page >= pages.size) WidgetPage(widgets, page - pages.size, false, still) else
                        Box(Modifier.fillMaxSize().then(if (page == 0 && sectionsMode) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier).padding(horizontal = 16.dp)) {
                            if (page == 0) Clock(state.look, onHideClock, animate = !still,
                                marks = quickMenu?.state?.marks ?: com.ajstudio.pomodecklauncher.domain.TowerMarks(),
                                onTower = quickMenu?.let { q -> { q.onPick(com.ajstudio.pomodecklauncher.domain.QuickId.FOCUS) } })
                            val top = if (page == 0) clockH else 0.dp
                            val items = pages[page]
                            // Sections: page one is a few short rows with a small name above each. The saved order is untouched.
                            val secs = if (page == 0 && sectionsMode) com.ajstudio.pomodecklauncher.domain.Sections.fit(state.sections, items.size) else null
                            val colsP = if (secs != null) com.ajstudio.pomodecklauncher.domain.Sections.ROW else cols
                            val cellWp = if (secs != null) sectionCellW else hopCell
                            val hdr = com.ajstudio.pomodecklauncher.home.SectionHeaderH
                            val gapS = com.ajstudio.pomodecklauncher.home.SectionGap
                            // A section wraps onto as many rows as its apps need, so each section top depends on the rows above.
                            fun secTop(k: Int) = com.ajstudio.pomodecklauncher.domain.Sections.topOf(secs.orEmpty(), k, hdr.value, cell.value, gapS.value).dp
                            if (secs != null) {
                                secs.forEachIndexed { k, s -> SectionHeader(s.name, Modifier.offset(y = top + secTop(k))) }
                                // Taller than the page: page one scrolls under the tower, nothing is hidden or moved.
                                androidx.compose.foundation.layout.Spacer(Modifier.height(top + com.ajstudio.pomodecklauncher.domain.Sections.height(secs, hdr.value, cell.value, gapS.value).dp + 24.dp).width(1.dp))
                            }
                            val start = Reorder.pageStart(page, caps)
                            val pkgs = items.map { it.component.packageName }
                            // Haunted hour: every app that is not an essential is a wandering ghost on this page (visual only).

                            // A haunt move is real: the saved order already changed. Each icon sits at its slot and glides when the
                            // order changes; the haunted app that just moved also makes its trip from the old cell (see GhostTravel).
                            items.forEachIndexed { i, app ->
                                androidx.compose.runtime.key(app.key) {
                                    val pkg = app.component.packageName
                                    val haunted = pkg in state.haunted
                                    val hop = state.hop?.takeIf { it.pkg == pkg && it.from - start in pkgs.indices && it.to - start in pkgs.indices &&
                                        (secs == null || (listOf(it.from) + it.peeks + it.to).map { s -> com.ajstudio.pomodecklauncher.domain.Sections.placeOf(secs, s - start)?.first }.let { ks -> ks.all { k -> k != null && k == ks.first() } }) }
                                    val running = hop != null
                                    val place = secs?.let { com.ajstudio.pomodecklauncher.domain.Sections.cellOf(it, i) }
                                    val slotCol = place?.col ?: (i % cols)
                                    // In Sections the row is counted over all section rows, so a ghost run inside one section is in cell steps.
                                    val slotRow = place?.let { com.ajstudio.pomodecklauncher.domain.Sections.rowBase(secs, it.section) + it.row } ?: (i / cols)
                                    val target = with(density) { IntOffset((cellWp * slotCol).roundToPx(), (if (place != null) top + secTop(place.section) + hdr + cell * place.row else top + cell * slotRow).roundToPx()) }
                                    val at by animateIntOffsetAsState(target, if (still || running) snap() else if (state.hop != null) tween(450, easing = androidx.compose.animation.core.FastOutSlowInEasing) else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow), label = "slot")
                                    val nudge = rememberNudge()
                                    // The name fades while the tile glides to a new slot or steps aside, so two names never print over each other.
                                    val nameAlpha = {
                                        val glide = kotlin.math.hypot((at.x - target.x).toFloat(), (at.y - target.y).toFloat()) / density.density
                                        labelAlpha(glide + kotlin.math.hypot(nudge.x.value, nudge.y.value))
                                    }
                                    // A ghost draws above the others, so its run shows over the neighbours.
                                    val ghostly = hhOn && !com.ajstudio.pomodecklauncher.domain.HauntedHour.isEssential(app.label, pkg)
                                    Box(Modifier.offset { at }.size(cellWp, cell).zIndex(if (haunted) 1f else 0f)
                                        .graphicsLayer { if (ghostly) alpha = 1f - (HauntFx.intensity.floatValue / 0.25f).coerceIn(0f, 1f) }.then(if (running) Modifier else Modifier.ghostNudge(nudge, ghostField, page, slotCol, slotRow, cellWp, cell)), contentAlignment = Alignment.TopCenter) {
                                        if (ghostly && ghostsFull) {
                                            // This app is out wandering as a ghost (see HauntedGhosts). Its cell stays empty; the order is untouched.
                                        } else if (haunted) {
                                            val trip = hop?.let {
                                                val stops = listOf(it.from) + it.peeks + it.to
                                                // Page one in Sections: columns and rows come from the sections, one row step is a section step.
                                                if (secs != null && place != null) {
                                                    val base = com.ajstudio.pomodecklauncher.domain.Sections.rowBase(secs, place.section)
                                                    val rowsK = com.ajstudio.pomodecklauncher.domain.Sections.rowsOf(secs[place.section])
                                                    // The whole run stays in this section's own rows and columns.
                                                    GhostTrip(it.id, stops.map { s -> com.ajstudio.pomodecklauncher.domain.Sections.cellOf(secs, s - start)!!.let { c -> c.col to base + c.row } },
                                                        sectionCellW, cell, it.fresh, it.peeks.size, com.ajstudio.pomodecklauncher.domain.Sections.ROW, base, base + rowsK - 1)
                                                }
                                                else GhostTrip(it.id, stops.map { s -> (s - start) % cols to (s - start) / cols }, hopCell, cell, it.fresh, it.peeks.size, cols)
                                            }
                                            HauntedTile(app, avatar = true, original = state.look.icons == IconStyle.ORIGINAL, still = still,
                                                onTap = { onTapHaunted(app) },
                                                onLongPress = { onLongPress(app) }, trip = trip, slotCol = slotCol, slotRow = slotRow, field = ghostField, page = page,
                                                onFlip = { hop?.let { h -> onHopFlip(h.id) } }, onRan = { hop?.let { h -> onHopDone(h.id) } }, nameAlpha = nameAlpha)
                                        } else {
                                            AppTile(app, showLabel = true, ghost = pkg in state.ghosts && !state.look.graveyard, grave = pkg in state.ghosts && state.look.graveyard, still = still,
                                                original = state.look.icons == IconStyle.ORIGINAL, halloween = state.look.halloween,
                                                usage = state.usage[pkg], heavy = pkg in state.heavy, nameAlpha = nameAlpha,
                                                onLongClick = { tileLong(app, false) }) { if (pkg in state.ghosts && state.look.graveyard) graveTip = true; launch(app) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth()) {
                        PageDots(total, pager.currentPage)

                    }
                }
                // Haunted hour: the ghosts of the page in view, drawn over the whole page area (never clipped by a section).
                // The dock and the pill sit after this and draw and take touches above it.
                // Every page keeps its own ghosts on their own paths (keyed by page, so a swipe never restarts them), and each
                // layer slides with the pager, so page 2 moves exactly like page 1 and nothing jumps while swiping.
                if (hhOn && ghostsAny) for (gp in pages.indices) {
                    if (kotlin.math.abs(gp - pager.currentPage) > 1) continue
                    androidx.compose.runtime.key(gp) {
                        val gItems = remember(pages, gp) { pages[gp].filter { !com.ajstudio.pomodecklauncher.domain.HauntedHour.isEssential(it.label, it.component.packageName) } }
                        HauntedGhosts(
                            gItems, cols, cell, if (gp == 0) clockH else 0.dp, hhTime, still, state.look.icons == IconStyle.ORIGINAL, gp * 131L + 17L,
                            onOpen = launch, onMenu = { hhMenu = it },
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                translationX = (gp - pager.currentPage - pager.currentPageOffsetFraction) * size.width
                            },
                        )
                    }
                }
            }
            // No Search, Ask Pomo and Settings row: swipe up or down for all apps and search; chat and Settings live in Pomo's hold menu.
            Spacer(Modifier.height(6.dp))
            Box(Modifier.padding(horizontal = 16.dp)) { Dock(state.dock, state.look.icons == IconStyle.ORIGINAL, state.usage, state.heavy, launch) { tileLong(it, true) } }
        }

        if (graveTip) TourHintChip(com.ajstudio.pomodecklauncher.domain.TourHint.HEADSTONE, com.ajstudio.pomodecklauncher.domain.TourCopy.HINT_HEADSTONE,
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp), autoHideMs = 7_000)
        // Not only in edit mode: a build in a drawn frame is opened, retried or cancelled from the plain home screen too.
        WidgetSheets(widgets)
        WidgetNotice(widgets, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp))
        if (hhOn && !state.editing) HauntedPill(
            title = if (calm) "Calm for now" else "Haunted hour",
            detail = if (calm) com.ajstudio.pomodecklauncher.domain.HauntedHour.calmText(state.hhCoolUntil, calmNow)
                else "Until ${com.ajstudio.pomodecklauncher.domain.HauntedHour.endsAtText(state.hh)}",
            progress = if (calm) 1f - (state.hhCoolUntil - calmNow) / 300_000f else com.ajstudio.pomodecklauncher.domain.HauntedHour.progress(state.hh, hhMinute),
            calm = calm, onNotTonight = onHauntedNotTonight,
            Modifier.align(Alignment.TopCenter).statusBarsPadding(),
        )
        // Film grain: moving and a little stronger during haunted hour, faint and still on the normal graveyard home.
        if (state.look.graveyard || hhOn) FilmGrain(
            hhTime, { if (hhOn) 0.02f + 0.045f * HauntFx.intensity.floatValue.coerceIn(0f, 1f) else 0.02f },
            animated = hhOn && !still,
        )
        hhMenu?.let { m -> HauntedMenu(m, { hhMenu = null; launch(m) }, { hhMenu = null }, Modifier.align(Alignment.Center)) }
        hhTrans?.let { SpookyTransition(it) }

        AllAppsSheet(
            visible = searching, state = state, preview = preview, onRunPlan = onRunPlan,
            onLaunch = launch, onLongPress = onLongPressInSearch, onAddHome = onAddHome, onTapHaunted = onTapHaunted,
            onClose = { searching = false }, still = still, onOpenDeck = { searching = false; onOpenDeck() },
        )

        if (!state.editing) PomoLayer(
            say = state.say,
            asking = state.asking,
            askOpen = state.askOpen,
            onAction = onAction,
            onDismiss = onDismiss,
            onSubmit = onSubmit,
            onFaceTap = onAsk,
            onFaceLong = onOpenDeck,
            side = state.look.side,
            onStopTalk = onStopTalk,
            quick = quick,
            menu = quickMenu,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(bottom = 104.dp),
        )
    }
}

/** Debug-only hooks set from MainActivity's debug extras. */
object HomeDebug { val openAll = kotlinx.coroutines.flow.MutableStateFlow(false) }

/** Whether a finger is down on the home screen, and which app (and whether from the dock) its long-press picked. */
private class HoldTrack {
    var pressing = false
    var pending: Pair<AppEntry, Boolean>? = null
}

internal val ClockHeight = 156.dp

@Composable
internal fun PageDots(count: Int, current: Int) {
    if (count < 2) { Spacer(Modifier.height(8.dp)); return }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            Box(
                Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (i == current) 18.dp else 6.dp)
                    .background(if (i == current) TextMain else Separator, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
internal fun Clock(
    look: com.ajstudio.pomodecklauncher.domain.LookPrefs = com.ajstudio.pomodecklauncher.domain.LookPrefs(), onHide: ((clock: Boolean) -> Unit)? = null, animate: Boolean = false,
    /** Focus round, timers and the next alarm, shown on the clock tower. */
    marks: com.ajstudio.pomodecklauncher.domain.TowerMarks = com.ajstudio.pomodecklauncher.domain.TowerMarks(),
    /** Tapping the tower starts or ends a focus round. */
    onTower: (() -> Unit)? = null,
) {
    if (!look.showClock && !look.showDate) return
    val now by produceState(Date()) {
        while (true) { value = Date(); delay(60_000 - System.currentTimeMillis() % 60_000) }
    }
    val h = com.ajstudio.pomodecklauncher.domain.ClockBlock.heightDp(look.showClock, look.showDate, look.graveyard).dp
    // With the graveyard look the time lives only on the fallen clock tower: no big digits above it.
    if (look.graveyard && look.showClock) {
        ClockTower(
            now.time, java.time.ZoneId.systemDefault(), marks, showLine = look.showDate, animate = animate, height = h - 8.dp,
            // No hold-to-hide on the tower: a long press is too easy to do by accident. Hiding stays in Deck, under Look.
            onTap = onTower, onHold = null,
            modifier = Modifier.padding(top = 8.dp).coachTarget(CoachId.TOWER),
        )
        return
    }
    Box(Modifier.fillMaxWidth().height(h)) {
    Column(Modifier.height(h).padding(start = 6.dp, top = 26.dp)) {
        if (look.showClock) {
            val hold = if (onHide == null) Modifier else Modifier.combinedClickable(
                onClick = {}, onLongClick = { onHide(true) },
                onLongClickLabel = com.ajstudio.pomodecklauncher.domain.ClockBlock.HIDE_BUTTON_LABEL,
            )
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), style = PomoText.Display, color = TextMain, maxLines = 1, modifier = hold)
        }
        if (look.showDate) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(Green, RoundedCornerShape(99.dp)))
            Spacer(Modifier.width(8.dp))
            Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now), style = PomoText.Small, color = TextMuted, maxLines = 1)
        }
    }
    }
}

@Composable
private fun Dock(
    apps: List<AppEntry>, original: Boolean, usage: Map<String, Float>, heavy: Set<String>,
    onLaunch: (AppEntry) -> Unit, onLongPress: (AppEntry) -> Unit,
) {
    if (apps.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp)
            .background(Surface1, RoundedCornerShape(32.dp))
            .border(1.dp, Separator, RoundedCornerShape(32.dp))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        apps.forEach { a ->
            val pkg = a.component.packageName
            Box(Modifier.size(DockSlotW, DockSlotH), contentAlignment = Alignment.TopCenter) {
                AppTile(a, showLabel = true, tint = Green, still = true, original = original, usage = usage[pkg], heavy = pkg in heavy,
                    onLongClick = { onLongPress(a) }) { onLaunch(a) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppTile(
    app: AppEntry, showLabel: Boolean, tint: Color = TextMain, ghost: Boolean = false, still: Boolean, original: Boolean = false, halloween: Boolean = true,
    /** 0 is the icon, 1 is the floating ghost it turns into while picked up. */
    morph: Float = 0f,
    /** Time on screen today, as a share of an hour (null without Usage access). [heavy] outlines it in red. */
    usage: Float? = null, heavy: Boolean = false,
    /** Wears a small ghost badge (edit mode, where haunted apps show in their real cell). */
    haunted: Boolean = false,
    /** Not opened for 21 days, with the graveyard look on: a headstone plate, the glyph cut into it, a small ghost at its corner. */
    grave: Boolean = false,
    /** 1 at rest, 0 while the tile is displaced (a glide to a new slot or a step aside), so two names never overlap. */
    nameAlpha: () -> Float = { 1f },
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val context = LocalContext.current
    val argb = tint.toArgb()
    val icon by produceState<ImageBitmap?>(null, app.component, argb, original) {
        value = withContext(Dispatchers.Default) { Apps.icon(context, app, argb, original = original) }
    }
    // Ghosts drift up and down a little and sit at low opacity. Reduced motion keeps them still.
    val drift = if (ghost && halloween && !still) {
        rememberInfiniteTransition(label = "ghost").animateFloat(
            initialValue = -2f, targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "drift",
        ).value
    } else 0f
    // Press feedback: the icon settles in a little under the finger and eases back. Off with animations off.
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val tileView = androidx.compose.ui.platform.LocalView.current
    val pressed by press.collectIsPressedAsState()
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && !still) 0.92f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    Column(
        Modifier
            // Opening an app that has rested 21 days: a low rumble, like it is rising from its grave.
            .combinedClickable(interactionSource = press, indication = null, onClick = { if (grave && morph == 0f) Haptics.rise(tileView); onClick() }, onLongClick = onLongClick)
            .padding(vertical = 2.dp)
            .graphicsLayer { translationY = drift * density; alpha = if (ghost) 0.38f else 1f; scaleX = pressScale; scaleY = pressScale },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val graveNow = grave && morph == 0f
        val shape = if (graveNow) RoundedCornerShape(topStart = PlateSize / 2, topEnd = PlateSize / 2, bottomStart = PlateRadius * 0.6f, bottomEnd = PlateRadius * 0.6f)
            else RoundedCornerShape(PlateRadius)
        val heavyNow = heavy && morph == 0f
        // The carved look: the glyph's shadow sits a hair above it, so the glyph reads as cut into the stone.
        val carveShadow by produceState<ImageBitmap?>(null, app.component, graveNow, original) {
            value = if (!graveNow || original) null else withContext(Dispatchers.Default) { Apps.icon(context, app, 0xFF05070A.toInt(), original = false) }
        }
        Box(
            Modifier.size(PlateSize).coachTarget(CoachId.GRAVE, enabled = graveNow)
                .then(
                    when {
                        // A lighter, weathered stone than the plain tiles, a clear edge, a cross cut at the top, and earth at its foot.
                        graveNow -> Modifier
                            .drawBehind {
                                val d = density
                                // Mound of earth, a little wider than the stone, under it.
                                drawOval(Color(0xFF0B0F0C), androidx.compose.ui.geometry.Offset(-5 * d, size.height - 9 * d), androidx.compose.ui.geometry.Size(size.width + 10 * d, 16 * d))
                                drawOval(Color(0xFF16221A), androidx.compose.ui.geometry.Offset(-2 * d, size.height - 7 * d), androidx.compose.ui.geometry.Size(size.width + 4 * d, 10 * d))
                            }
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3B434E), Color(0xFF262C35), Color(0xFF1A1F26))), shape)
                            .border(1.5.dp, Color(0xFF59626F), shape)
                            .drawWithContent {
                                drawContent()
                                val d = density; val cx = size.width / 2; val cy = 11 * d
                                val cut = Color(0xFF12161C)
                                drawLine(cut, androidx.compose.ui.geometry.Offset(cx, cy - 5 * d), androidx.compose.ui.geometry.Offset(cx, cy + 6 * d), strokeWidth = 2.2f * d)
                                drawLine(cut, androidx.compose.ui.geometry.Offset(cx - 4 * d, cy - 1.5f * d), androidx.compose.ui.geometry.Offset(cx + 4 * d, cy - 1.5f * d), strokeWidth = 2.2f * d)
                                // A crack down one side.
                                val crack = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(size.width * 0.80f, size.height * 0.30f); lineTo(size.width * 0.74f, size.height * 0.48f)
                                    lineTo(size.width * 0.82f, size.height * 0.62f); lineTo(size.width * 0.77f, size.height * 0.80f)
                                }
                                drawPath(crack, cut, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * d))
                            }
                        morph > 0f -> Modifier.background(Surface2.copy(alpha = Surface2.alpha * (1f - morph)), shape)
                        ghost && halloween -> Modifier.border(1.5.dp, TextMuted, shape)
                        heavyNow -> Modifier.background(Surface2, shape).border(1.5.dp, PomoRed, shape)
                        else -> Modifier.background(Surface2, shape)
                    },
                )
                .semantics { contentDescription = app.label + (if (ghost) ", ghost" else "") + (if (graveNow) ", not opened in 21 days" else "") + (if (heavyNow) ", used a lot today" else "") },
            contentAlignment = Alignment.Center,
        ) {
            if (morph > 0f) IconToGhost(icon, morph, iconSize = 34.dp, box = PlateSize, original = original)
            else if (graveNow) Box(Modifier.padding(top = 14.dp)) {
                carveShadow?.let { Image(it, contentDescription = null, modifier = Modifier.offset(y = (-1).dp).size(28.dp)) }
                icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(if (original) 34.dp else 28.dp)) }
            }
            else icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(if (original) 46.dp else 34.dp)) }
            if (haunted && morph == 0f) GhostSprite(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp).size(20.dp))
            if (graveNow) GhostSprite(Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp).size(24.dp))
        }
        // Today's time on screen: a short line under the icon, longer the more it was used. Red when it is a lot.
        if (usage != null && usage > 0.02f && morph == 0f) {
            Box(Modifier.padding(top = 3.dp).width(28.dp).height(2.dp).background(Separator, RoundedCornerShape(1.dp))) {
                Box(Modifier.width(28.dp * usage.coerceIn(0f, 1f)).height(2.dp).background(if (heavy) PomoRed else TextMuted, RoundedCornerShape(1.dp)))
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(if (usage != null && usage > 0.02f && morph == 0f) 1.dp else 6.dp))
            TileLabel(app.label, Modifier.graphicsLayer { alpha = (1f - morph) * nameAlpha() })
        }
    }
}

/** The name under a tile: Small (13sp) at full colour, one line, cut with an ellipsis (see TileText). */
@Composable
internal fun TileLabel(name: String, modifier: Modifier = Modifier) {
    Text(TileText.clean(name), style = PomoText.Small, color = TextMain,
        maxLines = TileText.MAX_LINES, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.padding(horizontal = 2.dp))
}

@Composable
internal fun reducedMotion(): Boolean {
    val context = LocalContext.current
    fun read() = com.ajstudio.pomodecklauncher.home.PomoPoseRules.isReduced(
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
    )
    var off by remember { androidx.compose.runtime.mutableStateOf(read()) }
    // Live: turning animations off or on in Developer options takes effect without a restart.
    androidx.compose.runtime.DisposableEffect(context) {
        val uri = android.provider.Settings.Global.getUriFor(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE)
        val obs = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { off = read() }
        }
        context.contentResolver.registerContentObserver(uri, false, obs)
        off = read()
        onDispose { context.contentResolver.unregisterContentObserver(obs) }
    }
    return off
}
