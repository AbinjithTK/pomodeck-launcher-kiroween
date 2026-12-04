package com.ajstudio.pomodecklauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ajstudio.pomodecklauncher.domain.GhostTour
import com.ajstudio.pomodecklauncher.domain.Mood
import com.ajstudio.pomodecklauncher.domain.TourCopy
import com.ajstudio.pomodecklauncher.domain.TourStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The ghost guide. Pomo floats in over the real home and talks. A tour step dims the home, cuts a spotlight round the
 * real control (its bounds are measured, see [CoachMarks]) and rings it in green. Nothing advances by itself: Next, Back,
 * the dots and the close X are the only ways to move, and every one of them ends or leaves the tour safely.
 */
@Composable
fun GhostTourScreen(vm: GhostTourViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (!ui.visible) return
    val still = reducedMotion()
    val view = LocalView.current
    val ease = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }
    BackHandler { if (GhostTour.prev(ui.step, ui.steps) != null) vm.back() else vm.close() }

    BoxWithConstraints(
        // The layer takes every touch, so nothing reaches the home underneath.
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        val d = LocalDensity.current
        val rootW = with(d) { maxWidth.toPx() }
        val rootH = with(d) { maxHeight.toPx() }
        val pad = with(d) { 8.dp.toPx() }
        val slide8 = with(d) { 8.dp.roundToPx() }
        val topInset = WindowInsets.statusBars.getTop(d).toFloat()
        val botInset = WindowInsets.navigationBars.getBottom(d).toFloat()
        val step = ui.step

        fun measured(id: CoachId): Rect? = CoachMarks.rects[id]
        fun onScreen(r: Rect?): Rect? = r?.takeIf { GhostTour.usable(it.left, it.top, it.right, it.bottom, rootW, rootH) }
        fun clamped(r: Rect?): Rect? = r?.let { Rect(it.left.coerceAtLeast(0f), it.top.coerceAtLeast(0f), it.right.coerceAtMost(rootW), it.bottom.coerceAtMost(rootH)) }?.takeIf { it.width > 8f && it.height > 8f }

        val realGrave = onScreen(measured(CoachId.GRAVE))
        val exW = with(d) { 150.dp.toPx() }; val exH = with(d) { 150.dp.toPx() }
        val example = Rect(rootW / 2 - exW / 2, rootH * 0.30f, rootW / 2 + exW / 2, rootH * 0.30f + exH)
        val spot = with(d) { 84.dp.toPx() }
        val target: Rect? = when (step) {
            TourStep.TOWER -> onScreen(measured(CoachId.TOWER))
            TourStep.GRAVE -> realGrave ?: example
            TourStep.ASK -> clamped(measured(CoachId.ASK)) ?: clamped(measured(CoachId.POMO))
            TourStep.HOLD -> clamped(measured(CoachId.POMO))
            TourStep.EDIT -> Rect(rootW / 2 - spot, rootH * 0.50f - spot, rootW / 2 + spot, rootH * 0.50f + spot)
            else -> null
        }?.let { Rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad) }

        // The spotlight: its rect glides between targets, and closes to nothing when a step has no target.
        val cut by animateRectAsState(target ?: Rect(Offset(rootW / 2, rootH / 2), 0f), if (still) snap() else tween(420, easing = ease), label = "cut")
        val cutA by animateFloatAsState(if (target != null) 1f else 0f, if (still) snap() else tween(300), label = "cutA")
        val pulse = if (still) 1f else rememberInfiniteTransition(label = "pulse").animateFloat(
            0.55f, 1f, infiniteRepeatable(tween(1400, easing = ease), RepeatMode.Reverse), label = "pulseV",
        ).value

        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).clearAndSetSemantics {}) {
            drawRect(Color(0xCC040507))
            if (cutA > 0.01f && cut.width > 1f) {
                val r = min(24.dp.toPx(), min(cut.width, cut.height) / 2f)
                drawRoundRect(Color.Black, cut.topLeft, cut.size, CornerRadius(r), alpha = cutA, blendMode = BlendMode.DstOut)
                drawRoundRect(Color(0xFF05EC8C).copy(alpha = 0.10f * pulse * cutA), cut.topLeft, cut.size, CornerRadius(r), style = Stroke(16.dp.toPx()))
                drawRoundRect(Color(0xFF05EC8C).copy(alpha = 0.22f * pulse * cutA), cut.topLeft, cut.size, CornerRadius(r), style = Stroke(8.dp.toPx()))
                drawRoundRect(Color(0xFF05EC8C).copy(alpha = 0.95f * pulse * cutA), cut.topLeft, cut.size, CornerRadius(r), style = Stroke(2.dp.toPx()))
            }
        }

        // An example headstone, only when the home has none on this page. It lights up inside its own spotlight.
        if (step == TourStep.GRAVE && realGrave == null) ExampleGrave(example, d)

        // Hold step: hold the spotlight to charge Pomo's glow, as holding the real Pomo does. The real menu stays shut.
        if (step == TourStep.HOLD && target != null) HoldTry(target, still, view, ui.holdDone, vm::holdDone)

        // --- Pomo and the card ---
        val centerMode = target == null
        val pomoSize = if (centerMode) 120.dp else 72.dp
        val cardW = min(maxWidth.value - 32f, 400f).dp
        var cardH by remember { mutableIntStateOf(0) }
        val gap = with(d) { 12.dp.toPx() }
        val minY = topInset + with(d) { 56.dp.toPx() }
        val maxY = (rootH - botInset - cardH - with(d) { 12.dp.toPx() }).coerceAtLeast(minY)
        val below = target?.let { GhostTour.cardBelow(it.center.y, rootH) } ?: true
        val wantY = when {
            target == null -> (rootH - cardH) / 2f
            below -> target.bottom + gap
            else -> target.top - cardH - gap
        }.coerceIn(minY, maxY)
        val y by animateFloatAsState(wantY, if (still) snap() else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "cardY")
        // Pomo drifts sideways on its own timing, so its path between steps is a soft curve.
        val pomoRight = !centerMode && target != null && target.center.x < rootW / 2
        val pomoX by animateDpAsState(
            when { centerMode -> (cardW - pomoSize) / 2; pomoRight -> cardW - pomoSize - 8.dp; else -> 8.dp },
            if (still) snap() else tween(560, easing = ease), label = "pomoX",
        )
        val appear = remember { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(Unit) { if (!still) appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) }
        val bob = if (still) 0f else rememberInfiniteTransition(label = "bob").animateFloat(
            -4f, 4f, infiniteRepeatable(tween(2400, easing = ease), RepeatMode.Reverse), label = "bobV",
        ).value
        var ready by remember(step) { mutableStateOf(still) }
        LaunchedEffect(step) { if (!ready) { delay(GhostTour.LOCK_MS); ready = true } }

        val happy = step == TourStep.FINISH || step == TourStep.WELCOME || (step == TourStep.HOLD && ui.holdDone)
        Box(
            Modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, y.roundToInt() + ((1f - appear.value) * 40.dp.toPx()).roundToInt()) }
                .alpha(if (cardH == 0) 0f else appear.value),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.width(cardW).onSizeChanged { cardH = it.height }) {
                val overhang = pomoSize * 0.55f
                Column(
                    Modifier.fillMaxWidth().padding(top = overhang)
                        .background(Surface1, RoundedCornerShape(24.dp)).border(1.dp, Separator, RoundedCornerShape(24.dp))
                        .padding(start = 16.dp, end = 16.dp, top = pomoSize - overhang + 8.dp, bottom = 8.dp),
                ) {
                    val line = when {
                        ui.missed -> TourCopy.MISSED
                        step == TourStep.HOLD && ui.holdDone -> TourCopy.HOLD_DONE
                        else -> TourCopy.bubble(step)
                    }
                    val big = step == TourStep.WELCOME || step == TourStep.FINISH
                    AnimatedContent(
                        line, Modifier.fillMaxWidth(), label = "line",
                        transitionSpec = {
                            if (still) fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                            else (fadeIn(tween(220)) + slideInVertically(tween(260, easing = ease)) { slide8 }) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false)
                        },
                    ) { text ->
                        Text(
                            text, style = if (big) PomoText.Title else PomoText.Body, color = TextMain, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite; if (big) heading() },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    TourActions(ui, vm, view, ready)
                }
                Box(
                    Modifier.offset(x = pomoX, y = bob.dp).size(pomoSize),
                ) { SpookyPomoFace(if (happy) Mood.HAPPY else Mood.CALM, pomoSize, live = !still) }
            }
        }

        // The close X is on every step. It ends the tour, never traps.
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = with(d) { topInset.toDp() } + 4.dp, end = 8.dp).size(Tokens.MinTouch)
                .background(Surface2.copy(alpha = 0.9f), CircleShape).border(1.dp, Separator, CircleShape)
                .clickable(role = Role.Button) { vm.close() }
                .semantics { contentDescription = TourCopy.CLOSE },
            contentAlignment = Alignment.Center,
        ) { Text("\u2715", color = TextMain, style = PomoText.Body) }
    }
}

/** The buttons of one step: what is needed, then dots, Back and Next. Each target is 48 dp or taller. */
@Composable
private fun TourActions(ui: TourUi, vm: GhostTourViewModel, view: android.view.View, ready: Boolean) {
    val step = ui.step
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            step == TourStep.WELCOME -> {
                Pill(TourCopy.SHOW, true) { Haptics.tick(view); vm.next() }
                QuietButton(TourCopy.SKIP) { vm.close() }
            }
            step.perm -> {
                val label = when (step) { TourStep.HOME_ROLE -> TourCopy.HOME_ROLE_BTN; TourStep.USAGE -> TourCopy.USAGE_BTN; else -> TourCopy.NOTIFS_BTN }
                Pill(if (ui.missed) TourCopy.TRY_AGAIN else label, true) { Haptics.tick(view); vm.allow() }
            }
            step == TourStep.FINISH -> Pill(TourCopy.START, true) { Haptics.start(view); vm.close(skipped = false) }
            else -> {}
        }
        TourDots(ui, vm)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (GhostTour.prev(step, ui.steps) != null) QuietButton(TourCopy.BACK, Modifier.semantics { contentDescription = "Back to the previous step" }) { Haptics.tick(view); vm.back() }
            Spacer(Modifier.weight(1f))
            when {
                step == TourStep.WELCOME || step == TourStep.FINISH -> {}
                step.perm -> QuietButton(TourCopy.NOT_NOW) { Haptics.tick(view); vm.notNow() }
                else -> Pill(TourCopy.NEXT, ready, Modifier.widthIn(min = 112.dp).semantics { contentDescription = "Next step" }, fill = false) { Haptics.tick(view); vm.next() }
            }
        }
    }
}

@Composable
private fun TourDots(ui: TourUi, vm: GhostTourViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        ui.steps.forEachIndexed { i, s ->
            val cur = s == ui.step
            Box(
                Modifier.weight(1f).height(Tokens.MinTouch).widthIn(max = 48.dp)
                    .clickable(role = Role.Button) { vm.jump(s) }
                    .semantics { contentDescription = "Step ${i + 1} of ${ui.steps.size}, ${TourCopy.stepName(s)}" + if (cur) ", current" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (cur) 20.dp else 8.dp, 8.dp).background(if (cur) Green else TextMuted.copy(alpha = 0.7f), CircleShape))
            }
        }
    }
}

@Composable
private fun Pill(label: String, enabled: Boolean, modifier: Modifier = Modifier, fill: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).height(52.dp)
            .background(if (enabled) Green else Surface2, RoundedCornerShape(Tokens.Radius.XL))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = PomoText.BodyStrong, color = if (enabled) Bg else TextMuted) }
}

@Composable
private fun QuietButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(Tokens.MinTouch).widthIn(min = Tokens.MinTouch).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, style = PomoText.Body, color = TextMuted)
    }
}

/** The hold step: press and hold inside the spotlight and the green glow powers up; at the top it bursts. */
@Composable
private fun HoldTry(target: Rect, still: Boolean, view: android.view.View, done: Boolean, onDone: () -> Unit) {
    val d = LocalDensity.current
    val charge = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    SideEffect { HoldCharge.value.value = charge.value }
    DisposableEffect(Unit) { onDispose { HoldCharge.value.value = 0f } }
    val glow = with(d) { (target.width / density).dp } + 80.dp
    val glowPx = with(d) { glow.toPx() }
    HoldGlow(charge.value, pop.value, still, Modifier.offset { androidx.compose.ui.unit.IntOffset((target.center.x - glowPx / 2).roundToInt(), (target.center.y - glowPx / 2).roundToInt()) }.size(glow))
    Box(
        Modifier.offset { androidx.compose.ui.unit.IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
            .size(with(d) { target.width.toDp() }, with(d) { target.height.toDp() })
            .semantics { contentDescription = "Hold here to try it"; role = Role.Button }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        Haptics.charge(view)
                        charge.animateTo(1f, tween(if (still) 1 else 650, easing = LinearEasing))
                        Haptics.burst(view); onDone()
                        launch { pop.snapTo(0f); pop.animateTo(1f, tween(if (still) 1 else 450)) }
                        charge.animateTo(0f, tween(if (still) 1 else 500))
                    }
                    tryAwaitRelease()
                    if (job.isActive && charge.value < 1f) { job.cancel(); scope.launch { charge.animateTo(0f, tween(if (still) 1 else 220)) } }
                })
            },
    )
}

/** A headstone drawn like the real ones, for a home that has none to point at. */
@Composable
private fun ExampleGrave(r: Rect, d: androidx.compose.ui.unit.Density) {
    Column(
        Modifier.offset { androidx.compose.ui.unit.IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
            .size(with(d) { r.width.toDp() }, with(d) { r.height.toDp() }).padding(8.dp)
            .clearAndSetSemantics { contentDescription = TourCopy.GRAVE_EXAMPLE },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
        Box(
            Modifier.size(60.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF3B434E), Color(0xFF262C35), Color(0xFF1A1F26))), shape)
                .border(1.5.dp, Color(0xFF59626F), shape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(60.dp)) {
                val cut = Color(0xFF12161C); val cx = size.width / 2; val cy = 12.dp.toPx()
                drawLine(cut, Offset(cx, cy - 5.dp.toPx()), Offset(cx, cy + 6.dp.toPx()), strokeWidth = 2.2.dp.toPx())
                drawLine(cut, Offset(cx - 4.dp.toPx(), cy - 1.5.dp.toPx()), Offset(cx + 4.dp.toPx(), cy - 1.5.dp.toPx()), strokeWidth = 2.2.dp.toPx())
                // The app's glyph, cut into the stone: a plain rounded square.
                drawRoundRect(Color(0xFFE8EAED), Offset(cx - 11.dp.toPx(), 24.dp.toPx()), Size(22.dp.toPx(), 22.dp.toPx()), CornerRadius(6.dp.toPx()), style = Stroke(2.5.dp.toPx()))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(TourCopy.GRAVE_EXAMPLE, style = PomoText.Small, color = TextMain, textAlign = TextAlign.Center, maxLines = 3)
    }
}
