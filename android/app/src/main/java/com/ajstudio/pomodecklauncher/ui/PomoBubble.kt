package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import com.ajstudio.pomodecklauncher.domain.HoldCue
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.customActions
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import com.ajstudio.pomodecklauncher.chat.CardAction
import com.ajstudio.pomodecklauncher.chat.CardView
import com.ajstudio.pomodecklauncher.chat.PeekAnswer
import com.ajstudio.pomodecklauncher.chat.UiMessage
import com.ajstudio.pomodecklauncher.domain.QuickAct
import com.ajstudio.pomodecklauncher.domain.QuickAnswer
import com.ajstudio.pomodecklauncher.domain.QuickChatState
import com.ajstudio.pomodecklauncher.domain.FaceSignal
import com.ajstudio.pomodecklauncher.domain.TYPE_MS
import com.ajstudio.pomodecklauncher.domain.Kind
import com.ajstudio.pomodecklauncher.domain.Say
import com.ajstudio.pomodecklauncher.domain.SayAction
import com.ajstudio.pomodecklauncher.domain.Visemes
import com.ajstudio.pomodecklauncher.home.PomoCause
import com.ajstudio.pomodecklauncher.home.PomoMotion
import com.ajstudio.pomodecklauncher.home.PomoPoseRules
import com.ajstudio.pomodecklauncher.domain.Mood
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Pomo easing: arrive with ease out (quint), leave with ease in. No overshoot anywhere.
private val EaseOutQuint = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val EaseInLeave = CubicBezierEasing(0.4f, 0f, 1f, 1f)

// Speech bubble colours: the PomoDeck dark card (#0C1017) with light words, so it matches the black home.
private val BubbleBg = Color(0xFF0C1017)
private val BubbleText = Color(0xFFE8EAED)
private val BubbleMuted = Color(0xFF8B95A5)

/**
 * Pomo, the side agent. A face that sits half-tucked into the screen edge (drag it to move),
 * and a speech bubble that opens from it when Pomo has something to say.
 * Tap the face and the bubble asks "What do you need?" with a small field inside it.
 * This is the only chat box in the launcher.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PomoLayer(
    say: Say?,
    asking: Boolean,
    askOpen: Boolean,
    onAction: (SayAction) -> Unit,
    onDismiss: () -> Unit,
    onFaceTap: () -> Unit,
    onFaceLong: () -> Unit,
    onSubmit: (String) -> Unit,
    side: com.ajstudio.pomodecklauncher.domain.Side,
    onStopTalk: () -> Unit = {},
    modifier: Modifier = Modifier,
    quick: QuickBridge? = null,
    menu: QuickMenuHost? = null,
) {
    val still = reducedMotion()
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val face = 64.dp
        val facePx = with(density) { face.toPx() }
        val maxX = with(density) { maxWidth.toPx() } - facePx
        val maxY = with(density) { maxHeight.toPx() } - facePx
        val tuck = facePx * 0.42f
        val margin = with(density) { 10.dp.toPx() }

        var onRight by remember(side) { mutableStateOf(side == com.ajstudio.pomodecklauncher.domain.Side.RIGHT) }
        var y by remember { mutableFloatStateOf(maxY * 0.58f) }
        // The keyboard shrinks this area: keep Pomo (and so the bubble) inside it.
        LaunchedEffect(maxY) { y = y.coerceIn(0f, maxY.coerceAtLeast(0f)) }
        var dragX by remember { mutableStateOf<Float?>(null) }
        var askText by remember { mutableStateOf("") }
        val quickOpen = quick?.state?.open == true
        var menuOpen by remember { mutableStateOf(false) }
        var menuAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val listening by FaceSignal.listening.collectAsState()
        val showing = say != null || askOpen || quickOpen || menuOpen || listening
        LaunchedEffect(askOpen) { if (!askOpen) askText = "" }

        // Pomo slides out of the edge to talk, and tucks back in when done: one smooth ease.
        val peek by animateFloatAsState(if (showing) 1f else 0f, if (still) snap() else tween(420, easing = if (showing) EaseOutQuint else EaseInLeave), label = "peek")
        val edgeX = if (onRight) (maxX + tuck) - peek * (tuck + margin) else -tuck + peek * (tuck + margin)
        // After a drag Pomo eases to the edge instead of jumping there.
        val release = remember { Animatable(1f) }
        var releaseX by remember { mutableFloatStateOf(0f) }
        val x = dragX ?: (releaseX + (edgeX - releaseX) * release.value)

        // Why Pomo moves. With no cause it only breathes, and after 30 s of that the frame clock stops.
        val life = LocalLifecycleOwner.current.lifecycle
        var resumed by remember { mutableStateOf(life.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
        DisposableEffect(life) {
            val o = LifecycleEventObserver { _, _ -> resumed = life.currentState.isAtLeast(Lifecycle.State.RESUMED) }
            life.addObserver(o)
            onDispose { life.removeObserver(o) }
        }
        var pressed by remember { mutableStateOf(false) }
        var longHeld by remember { mutableStateOf(false) }
        // The press-and-hold cue: a ring fills while the finger is down, light ticks on the way, then a pop at the threshold.
        // Letting go early is a tap, and the ring rewinds. HoldCue holds the numbers.
        val holdMs = androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
        val hostView = androidx.compose.ui.platform.LocalView.current
        val hold = remember { Animatable(0f) }
        val popT = remember { Animatable(1f) }
        LaunchedEffect(pressed, dragX == null, menu != null) {
            if (pressed && dragX == null && menu != null && !menuOpen) {
                // The swell under the green glow as it starts to power up.
                if (GraveyardTheme.on.value) Haptics.charge(hostView)
                hold.animateTo(1f, tween(holdMs, easing = androidx.compose.animation.core.LinearEasing))
            }
            else hold.animateTo(0f, if (still) snap() else tween(180, easing = FastOutSlowInEasing))
        }
        LaunchedEffect(menu != null) {
            androidx.compose.runtime.snapshotFlow { HoldCue.ticksDue(hold.value) }.collect { n ->
                if (n in 1 until HoldCue.TICKS && pressed && !longHeld) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            }
        }
        var typing by remember { mutableStateOf(false) }
        var noticing by remember { mutableStateOf(false) }
        var typeTick by remember { mutableIntStateOf(0) }
        val xNow = rememberUpdatedState(x)
        fun openMenu() {
            // Anchor on where Pomo will sit once it slides out, kept inside the visible layer (a tucked Pomo is half off screen).
            val ax = (if (onRight) maxX - margin else margin) + facePx / 2
            menuAnchor = androidx.compose.ui.geometry.Offset(ax.coerceIn(0f, maxX + facePx), y + facePx / 2)
            onDismiss()
            menu?.onOpen?.invoke()
            menuOpen = true
            scope.launch { hold.snapTo(0f); popT.snapTo(0f); popT.animateTo(1f, if (still) snap() else tween(340, easing = EaseOutQuint)) }
            // The gathered light bursts: a firm thud with the spooky Pomo, the usual long-press buzz otherwise.
            if (GraveyardTheme.on.value) Haptics.burst(hostView) else haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        }
        fun choose(item: com.ajstudio.pomodecklauncher.domain.QuickItem) {
            menu?.onPick?.invoke(item.id)
            // A switch stays 700 ms so the new state is seen; everything else closes at once.
            if (item.kind == com.ajstudio.pomodecklauncher.domain.QuickKind.SWITCH) scope.launch { delay(700); menuOpen = false } else menuOpen = false
        }
        val speaking by FaceSignal.speaking.collectAsState()
        val asleep = say?.mood == Mood.SLEEPY
        val cause = PomoPoseRules.cause(pressed, dragX != null, typing, speaking, if (noticing) 0L else 99_999L, asleep, longHeld)
        LaunchedEffect(typeTick) { if (typeTick > 0) { typing = true; delay(1200); typing = false } }
        LaunchedEffect(askText) { if (askText.isNotEmpty()) typeTick++ }
        // A new line gets one small look toward the bubble, held 1.5 s. Not repeated for the same line.
        LaunchedEffect(say?.at) { if (say != null) { noticing = true; delay(PomoPoseRules.NOTICE_MS); noticing = false } }

        var clock by remember { mutableFloatStateOf(0f) }
        var clockOn by remember { mutableStateOf(true) }
        LaunchedEffect(resumed, cause, still) {
            clockOn = !still && resumed
            if (still || !resumed) return@LaunchedEffect
            var last = 0L; var idleMs = 0L
            while (true) {
                val go = withFrameNanos { n ->
                    val dt = if (last == 0L) 0L else ((n - last) / 1_000_000L).coerceAtMost(50L)
                    last = n
                    clock += dt / 1000f
                    idleMs = if (cause != PomoCause.IDLE) 0L else idleMs + dt
                    PomoPoseRules.clockShouldRun(true, true, cause, idleMs)
                }
                if (!go) { clockOn = false; break }
            }
        }

        val pressAnim = animateFloatAsState(
            if (pressed && dragX == null && !still) PomoPoseRules.PRESS_SCALE else 1f,
            if (still) snap() else tween(if (pressed) 90 else 220, easing = EaseOutQuint), label = "press",
        )
        val liftAnim = animateFloatAsState(if (longHeld && !still) -2f else 0f, if (still) snap() else tween(240, easing = EaseOutQuint), label = "lift")
        val rampAnim = animateFloatAsState(if (speaking && !still) 1f else 0f, if (still) snap() else tween(if (speaking) 200 else 300, easing = FastOutSlowInEasing), label = "speakRamp")
        val lookOn = (typing || noticing) && !still
        val lookAnim = animateFloatAsState(if (lookOn) 1f else 0f, if (still) snap() else tween(if (lookOn) 180 else 400, easing = FastOutSlowInEasing), label = "look")
        // A mood change: a tiny dip and back, no bounce.
        val moodDip = remember { Animatable(1f) }
        var firstMood by remember { mutableStateOf(true) }
        LaunchedEffect(say?.mood) {
            if (firstMood) { firstMood = false; return@LaunchedEffect }
            if (!still) { moodDip.animateTo(0.985f, tween(60, easing = FastOutSlowInEasing)); moodDip.animateTo(1f, tween(60, easing = FastOutSlowInEasing)) }
        }
        // Drag: the face follows the finger with a soft lag and leans a little with its speed, then settles. No overshoot.
        val lean = remember { Animatable(0f) }
        var tx by remember { mutableFloatStateOf(0f) }
        var ty by remember { mutableFloatStateOf(0f) }
        val dragging = dragX != null
        LaunchedEffect(dragging, still) {
            if (!dragging) return@LaunchedEffect
            var last = 0L
            while (true) {
                withFrameNanos { n ->
                    val dt = if (last == 0L) 0f else ((n - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    last = n
                    val px = dragX
                    if (dt > 0f && px != null) {
                        val tau = if (still) 0f else 0.055f
                        val nx = PomoPoseRules.follow(px, tx, dt, tau)
                        y = PomoPoseRules.follow(y, ty, dt, tau)
                        dragX = nx
                        if (!still) {
                            val goal = PomoPoseRules.leanDeg((nx - px) / dt, density.density)
                            scope.launch { lean.snapTo(lean.value + (goal - lean.value) * 0.25f) }
                        }
                    }
                }
            }
        }

        // A soft settle when a line arrives, unless Pomo is already speaking (streamed lines would pump it).
        val swell = remember { Animatable(1f) }
        LaunchedEffect(say?.at) {
            if (say != null && !still && !FaceSignal.speaking.value) {
                swell.animateTo(1.02f, tween(160, easing = FastOutSlowInEasing))
                swell.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            }
        }

        // Tap anywhere else closes a bubble that is waiting for an answer. A half-typed question is never thrown away.
        val needsAnswer = (say != null && (say.buttons.isNotEmpty() || say.kind == Kind.PROMPT)) || askOpen || quickOpen
        if (needsAnswer) {
            // The quick chat always closes on a tap outside, and on a swipe.
            Box(Modifier.fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (quickOpen || !(askOpen && askText.isNotBlank())) onDismiss()
                }
                .pointerInput(quickOpen) {
                    if (quickOpen) detectDragGestures(onDragStart = { onDismiss() }) { change, _ -> change.consume() }
                })
        }

        // The bubble opens from Pomo (scale and fade) and closes the same way. It keeps its last content while fading out.
        val open by animateFloatAsState(if (showing) 1f else 0f, if (still) snap() else tween(240, delayMillis = if (showing) 80 else 0, easing = EaseOutQuint), label = "bubble")
        var lastSay by remember { mutableStateOf<Say?>(null) }
        var lastAsk by remember { mutableStateOf(false) }
        var lastQuick by remember { mutableStateOf(false) }
        if (showing) { lastSay = say; lastAsk = askOpen; lastQuick = quickOpen }
        val shownSay = if (showing) say else lastSay
        val shownAsk = if (showing) askOpen else lastAsk
        val shownQuick = if (showing) quickOpen else lastQuick

        if (open > 0.01f && (shownSay != null || shownAsk || shownQuick)) {
            val listMax = (maxHeight * 0.5f).coerceAtLeast(240.dp) // tall enough for a confirm card with the keyboard open
            val maxBubble = with(density) { (maxWidth - face - 28.dp).toPx() }
            // A chat needs room to read: the ask bubble is as wide as the screen allows beside Pomo; a one-line say stays compact.
            val bubbleW = minOf(maxBubble, with(density) { (if (shownQuick) 340.dp else 290.dp).toPx() })
            var bubbleH by remember { mutableIntStateOf(0) }
            val faceCy = y + facePx / 2
            val top = (faceCy - bubbleH * 0.7f).coerceIn(0f, (with(density) { maxHeight.toPx() } - bubbleH).coerceAtLeast(0f))
            val left = if (onRight) x - bubbleW - margin else x + facePx + margin
            val tailY = (faceCy - top).coerceIn(28f, (bubbleH - 28f).coerceAtLeast(28f))

            Box(
                Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .width(with(density) { bubbleW.toDp() })
                    .onSizeChanged { bubbleH = it.height }
                    .graphicsLayer {
                        val s = 0.92f + 0.08f * open
                        scaleX = s; scaleY = s; alpha = open
                        transformOrigin = TransformOrigin(if (onRight) 1f else 0f, if (bubbleH > 0) tailY / bubbleH else 0.5f)
                    },
            ) {
                // Tail pointing at Pomo.
                Canvas(Modifier.size(1.dp).offset { IntOffset(if (onRight) bubbleW.roundToInt() else 0, 0) }) {
                    val t = 9.dp.toPx(); val d = if (onRight) 1f else -1f
                    drawPath(Path().apply {
                        moveTo(0f, tailY - t); lineTo(d * t * 1.3f, tailY); lineTo(0f, tailY + t); close()
                    }, BubbleBg)
                }
                Column(
                    Modifier.fillMaxWidth().shadow(14.dp, RoundedCornerShape(22.dp))
                        .background(BubbleBg, RoundedCornerShape(22.dp)).border(1.dp, Color(0xFF232A36), RoundedCornerShape(22.dp))
                        .padding(horizontal = if (shownQuick) 18.dp else 16.dp, vertical = if (shownQuick) 16.dp else 14.dp),
                ) {
                    if (shownQuick && quick != null) QuickInside(quick, listMax, still) { typeTick++ }
                    else if (shownAsk) AskInside(askText, { askText = it }, onSubmit, onDismiss)
                    else if (shownSay != null) SayInside(shownSay, onAction, still)
                }
            }
        }

        // A soft shadow on the ground under Pomo. It narrows a little as Pomo drifts up.
        Box(
            Modifier
                .offset { IntOffset((x + facePx * 0.17f).roundToInt(), (y + facePx * 0.98f).roundToInt()) }
                .graphicsLayer {
                    val k = PomoMotion.breath(clock, asleep)
                    scaleX = k; scaleY = k; alpha = 0.55f * (1f - peek * 0.5f)
                }
                .size(face * 0.66f, 9.dp)
                .background(Brush.radialGradient(listOf(Color(0x66000000), Color.Transparent)), CircleShape),
        )

        // With the graveyard look, holding Pomo charges a green glow behind it instead of a ring (see HoldGlow).
        val spookyFace by GraveyardTheme.on.collectAsState()
        if (spookyFace) {
            androidx.compose.runtime.SideEffect { HoldCharge.value.value = hold.value }
            HoldGlow(hold.value, popT.value, still, Modifier.offset { IntOffset((x - 48.dp.toPx()).roundToInt(), (y - 48.dp.toPx()).roundToInt()) }.size(face + 96.dp))
        }
        // The hold ring (fills while the finger is down, bursts at the threshold) and the listening pulse.
        if (!spookyFace) Canvas(Modifier.offset { IntOffset((x - 10.dp.toPx()).roundToInt(), (y - 10.dp.toPx()).roundToInt()) }.size(face + 20.dp)) {
            val c = center
            val r = size.minDimension / 2 - 4.dp.toPx()
            val pr = hold.value
            if (pr > 0.01f) {
                drawCircle(Color(0x33E8EAED), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                drawArc(Green, -90f, 360f * pr, false, androidx.compose.ui.geometry.Offset(c.x - r, c.y - r), androidx.compose.ui.geometry.Size(2 * r, 2 * r),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            val t = popT.value
            if (t < 1f && !still) drawCircle(Green.copy(alpha = (1f - t) * 0.85f), r + t * 22.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(((1f - t) * 3f + 1f).dp.toPx()))
        }
        if (listening) ListenRing(still, Modifier.offset { IntOffset((x - 10.dp.toPx()).roundToInt(), (y - 10.dp.toPx()).roundToInt()) }.size(face + 20.dp))

        // The face. The Rive view is an Android View that swallows touches, so a plain
        // Compose layer sits on top of it and takes the taps and drags.
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .graphicsLayer {
                    val sp = PomoPoseRules.speakPose(clock, PomoPoseRules.WORDS_PER_SEC, rampAnim.value)
                    val lk = PomoPoseRules.lookPose(if (onRight) -1f else 1f, lookAnim.value)
                    val s = swell.value * PomoMotion.breath(clock, asleep) * pressAnim.value * moodDip.value * sp.scale
                    val sq = HoldCue.squash(hold.value, still)
                    val bump = 1f + HoldCue.popBump(popT.value, still)
                    scaleX = s * sq.first * bump; scaleY = s * sq.second * bump
                    translationX = (sp.dx + lk.dx) * density.density
                    translationY = (sp.dy + lk.dy + liftAnim.value) * density.density
                    rotationZ = sp.rot + lk.rot + lean.value
                }
                // The spooky Pomo stands free on a clear background; the plain face keeps its round frame.
                .then(if (spookyFace) Modifier else Modifier.shadow(10.dp, CircleShape)
                    .border(2.dp, if (showing) Green.copy(alpha = 0.7f) else Separator, CircleShape)),
        ) {
            PomoFace(mood = say?.mood, size = face, asking = asking, live = (clockOn || showing) && !still && resumed)
            Box(Modifier.size(face).coachTarget(CoachId.POMO)
                .semantics {
                    contentDescription = if (menu != null) "Pomo. Tap to ask, hold for the quick menu, drag to move." else "Pomo. Tap to ask, drag to move."
                    onClick { if (menuOpen) menuOpen = false else if (showing) onDismiss() else onFaceTap(); true }
                    if (menu != null) customActions = listOf(androidx.compose.ui.semantics.CustomAccessibilityAction("Open quick menu") { openMenu(); true })
                }
                .pointerInput(menu) {
                    // Lift over an item to choose it. Watches the same finger without taking its events.
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            val c = e.changes.firstOrNull() ?: continue
                            if (c.previousPressed && !c.pressed && menuOpen && longHeld && menu != null) {
                                val dx = (xNow.value + c.position.x) / density.density
                                val dy = (y + c.position.y) / density.density
                                menu.itemAt(dx, dy)?.let { choose(it) }
                            }
                        }
                    }
                }
                .pointerInput(showing, menu) {
                    detectTapGestures(
                        onPress = { pressed = true; longHeld = false; tryAwaitRelease(); pressed = false; longHeld = false },
                        onLongPress = { longHeld = true; if (menu != null) openMenu() else onFaceLong() },
                        onTap = { if (menuOpen) menuOpen = false else if (showing) onDismiss() else onFaceTap() },
                    )
                }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { if (!menuOpen) { tx = x; ty = y; dragX = x } },
                        onDragEnd = {
                            if (dragX != null) {
                            val from = dragX ?: x
                            onRight = from > maxX / 2
                            releaseX = from; dragX = null
                            scope.launch { lean.animateTo(0f, if (still) snap() else tween(260, easing = FastOutSlowInEasing)) }
                            scope.launch { release.snapTo(0f); release.animateTo(1f, tween(if (still) 1 else 420, easing = FastOutSlowInEasing)) }
                            }
                        },
                        onDragCancel = { dragX = null; scope.launch { lean.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) } },
                    ) { change, drag ->
                        change.consume()
                        if (menuOpen) return@detectDragGestures
                        tx = (tx + drag.x).coerceIn(-tuck, maxX + tuck)
                        ty = (ty + drag.y).coerceIn(0f, maxY)
                    }
                })
        }
        if (listening) {
            // Listening label and a big Stop, beside Pomo and away from the screen edge.
            val w = 172.dp
            val wPx = with(density) { w.toPx() }
            Row(
                Modifier.offset { IntOffset((if (onRight) x - wPx - margin else x + facePx + margin).roundToInt(), (y + facePx / 2 - 28.dp.toPx()).roundToInt()) }
                    .size(w, 56.dp).shadow(8.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Color(0xFF141922))
                    .border(2.dp, Green, RoundedCornerShape(28.dp))
                    .semantics { contentDescription = "Pomo is listening. Stop" }
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { onStopTalk() }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(22.dp).background(Green, RoundedCornerShape(5.dp)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Stop", color = TextMain, style = PomoText.BodyStrong)
                    val doing by FaceSignal.doing.collectAsState()
                    Text(doing ?: "Listening", color = Green, style = PomoText.Small, maxLines = 1)
                }
            }
        }
        if (menu != null) {
            val d = density.density
            PomoQuickMenu(
                open = menuOpen, host = menu,
                anchorXdp = menuAnchor.x / d, anchorYdp = menuAnchor.y / d,
                widthDp = (maxX + facePx) / d, heightDp = (maxY + facePx) / d,
                still = still, onChoose = { choose(it) }, onClose = { menuOpen = false },
            )
        }
    }
}

/** How fast the bubble types: about 40 characters a second, close to speech, so the mouth has time to show each shape. */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SayInside(say: Say, onAction: (SayAction) -> Unit, still: Boolean) {
    var shown by remember(say.at, say.text) { mutableIntStateOf(if (still) say.text.length else 0) }
    // A placeholder ("Let me think...") has no words to mouth; the face already looks thoughtful.
    val mouthed = !still && !say.text.startsWith("Let me think")
    // The original face has no mouth: only a face file that has one gets per-letter shapes. The old face sways slowly instead.
    val hasMouth = FaceBackend.hasNewFace(androidx.compose.ui.platform.LocalContext.current)
    LaunchedEffect(say.at, say.text) {
        if (mouthed) FaceSignal.speaking.value = true
        while (shown < say.text.length) {
            shown++
            // One owner for the mouth: the phone's voice or the live voice when they run, else the typing.
            if (hasMouth && mouthed && !FaceSignal.voiceOn.value && !FaceSignal.listening.value) FaceSignal.mouth.value = Visemes.at(say.text, shown - 1)
            delay(TYPE_MS)
        }
        FaceSignal.speaking.value = false
        if (!FaceSignal.voiceOn.value) FaceSignal.mouth.value = Visemes.REST
    }
    // A dismissed or replaced bubble never leaves the mouth open or the sway running.
    DisposableEffect(say.at, say.text) {
        onDispose { FaceSignal.speaking.value = false; if (!FaceSignal.voiceOn.value) FaceSignal.mouth.value = Visemes.REST }
    }
    if (!say.chip.isNullOrBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
            Box(Modifier.size(6.dp).background(if (say.chip == "cloud") Color(0xFF3C82E6) else Color(0xFF02A964), CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(say.chip, style = PomoText.Small, color = BubbleMuted)
        }
    }
    Box {
        // The full text is laid out invisibly first so the bubble does not grow while typing.
        Text(say.text, style = sayStyle(say), color = Color.Transparent)
        Text(say.text.take(shown), style = sayStyle(say), color = BubbleText)
    }
    if (say.buttons.isNotEmpty()) {
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            say.buttons.forEach { b -> BubblePill(b.label, b.primary) { onAction(b.action) } }
        }
    }
}

/** Most suggestion chips the bubble shows at once. */
private const val MAX_CHIPS = 3

/** Pomo's line is heavy only when it asks something; a plain answer is regular weight. */
private fun sayStyle(say: Say) = if (say.kind == Kind.PROMPT || say.buttons.isNotEmpty()) PomoText.BodyStrong else PomoText.Body

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskInside(text: String, onText: (String) -> Unit, onSend: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
    Text("What do you need?", style = PomoText.BodyStrong, color = BubbleText)
    Box(
        Modifier.fillMaxWidth().padding(top = 10.dp).background(Surface2, RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF2A3240), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (text.isEmpty()) Text("Open an app, set a timer, ask...", style = PomoText.Body, color = BubbleMuted)
        BasicTextField(
            value = text, onValueChange = onText, singleLine = true,
            textStyle = PomoText.Body.copy(color = BubbleText),
            cursorBrush = SolidColor(BubbleText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) onSend(text) }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
    }
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Spec 1.2: at most three suggestion chips. Close is the way out, not a suggestion.
        listOf<Pair<String, () -> Unit>>(
            "What's next?" to { onSend("What should I do next for my goal?") },
            "5 min break" to { onSend("set a break for 5 min") },
            "Quick note" to { onText("note: ") },
        ).take(MAX_CHIPS).forEach { (l, f) -> BubblePill(l, false, f) }
        if (text.isNotBlank()) BubblePill("Send", true) { onSend(text) }
        BubblePill("Close", false) { onClose() }
    }
}

/** Everything the bubble needs for its own chat. The home screen builds it from the view models. */
class QuickBridge(
    val state: QuickChatState,
    /** The chat message behind an answer, read live so a Confirm that was answered shows its result. */
    val message: (Long) -> UiMessage?,
    val send: (String) -> Unit,
    val onCard: (Long, CardAction) -> Unit,
    val act: (QuickAct) -> Unit,
    val openFull: () -> Unit,
    val close: () -> Unit,
    /** A picked picture or document, ready for the next message. */
    val attach: (com.ajstudio.pomodecklauncher.domain.QuickFile) -> Unit = {},
    val detach: () -> Unit = {},
    /** A fresh talk in the bubble. */
    val newChat: () -> Unit = {},
    /** Take a screenshot (Android asks first), then draw on it. */
    val screenshot: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickInside(q: QuickBridge, listMax: androidx.compose.ui.unit.Dp, still: Boolean, onTyping: () -> Unit) {
    val s = q.state
    var text by remember { mutableStateOf("") }
    val scroll = androidx.compose.foundation.rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
    LaunchedEffect(s.turns.size, s.busy) { delay(60); scroll.animateScrollTo(scroll.maxValue) }
    LaunchedEffect(text) { if (text.isNotEmpty()) onTyping() }
    fun go(t: String) { val v = t.trim(); if ((v.isNotEmpty() || s.file != null) && !s.busy) { text = ""; q.send(v) } }

    // A small header row: who you are talking to, Full chat once there is a talk, and a close button. No fixed question, no canned chips.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pomo", style = PomoText.Small.copy(fontWeight = FontWeight.SemiBold), color = Green, modifier = Modifier.weight(1f))
        if (s.turns.isNotEmpty() && !s.busy) {
            Text("New", style = PomoText.Small, color = BubbleMuted,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button) { q.newChat() }
                    .semantics { contentDescription = "Start a new chat" }.padding(horizontal = 10.dp, vertical = 10.dp))
            Text("Full chat", style = PomoText.Small, color = BubbleMuted,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button) { q.openFull() }.padding(horizontal = 10.dp, vertical = 10.dp))
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button) { q.close() }
                .semantics { contentDescription = "Close" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) {
                val w = 1.8.dp.toPx()
                drawLine(BubbleMuted, androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset(size.width, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(BubbleMuted, androidx.compose.ui.geometry.Offset(size.width, 0f), androidx.compose.ui.geometry.Offset(0f, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
    if (s.turns.isNotEmpty()) Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(max = listMax).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        s.turns.forEachIndexed { i, t ->
            // Your words on the right in a dark pill, Pomo's answer on the left in full, like any chat.
            t.file?.let { FileThumb(it, t.fileIsImage, Modifier.fillMaxWidth(), alignEnd = true) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    t.question, style = PomoText.Body, color = BubbleText, maxLines = 4,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 40.dp).background(Surface2, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            val a = t.answer
            if (a == null) ThinkingDots(still)
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { QuickAnswerView(t.id, a, q, latest = i == s.turns.lastIndex, still = still) }
        }
    }
    // What is attached for the next message, with a way to take it off.
    s.file?.let { f ->
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumb(f.path, f.isImage, Modifier.weight(1f), label = f.name)
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button) { q.detach() }
                .semantics { contentDescription = "Remove attachment" }, contentAlignment = Alignment.Center) {
                Text("\u00D7", style = PomoText.Title, color = BubbleMuted)
            }
        }
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val f = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.ajstudio.pomodecklauncher.chat.Attach.fromUri(ctx, uri) }
            if (f != null) q.attach(f) else android.widget.Toast.makeText(ctx, "That file couldn't be added. Up to 15 MB.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    var plusOpen by remember { mutableStateOf(false) }
    if (plusOpen) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BubblePill("Photo or file", false) { plusOpen = false; pick.launch(arrayOf("image/*", "application/pdf", "text/plain", "text/csv")) }
        BubblePill("Screenshot", false) { plusOpen = false; q.screenshot() }
    }
    // The field: roomy, with + for files and a screenshot on the left and its own send button, so it reads as a place to talk.
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp).background(Surface2, RoundedCornerShape(26.dp))
            .border(1.dp, if (text.isNotBlank() || s.file != null) Green.copy(alpha = 0.5f) else Color(0xFF2A3240), RoundedCornerShape(26.dp))
            .padding(start = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (plusOpen) Green.copy(alpha = 0.18f) else Color.Transparent)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { plusOpen = !plusOpen }
                .semantics { contentDescription = if (plusOpen) "Close attach options" else "Attach a photo, file or screenshot" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp).graphicsLayer { rotationZ = if (plusOpen) 45f else 0f }) {
                val c = if (plusOpen) Green else BubbleMuted
                val w = 2.dp.toPx()
                drawLine(c, androidx.compose.ui.geometry.Offset(size.width / 2, 0f), androidx.compose.ui.geometry.Offset(size.width / 2, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(c, androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2), w, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (text.isEmpty()) Text(if (s.turns.isEmpty()) "Ask Pomo anything" else "Reply", style = PomoText.Body, color = BubbleMuted)
            BasicTextField(
                value = text, onValueChange = { text = it }, maxLines = 4,
                textStyle = PomoText.Body.copy(color = BubbleText),
                cursorBrush = SolidColor(Green),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { go(text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Ask Pomo" },
            )
        }
        val ready = (text.isNotBlank() || s.file != null) && !s.busy
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (ready) Green else Color(0xFF1C222C))
                .clickable(enabled = ready, role = androidx.compose.ui.semantics.Role.Button) { go(text) }
                .semantics { contentDescription = "Send" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                // An upward arrow head, drawn so no icon font is needed.
                val c = if (ready) Color(0xFF02140B) else BubbleMuted
                val w = 2.dp.toPx()
                drawLine(c, androidx.compose.ui.geometry.Offset(size.width / 2, size.height), androidx.compose.ui.geometry.Offset(size.width / 2, 0f), w, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(c, androidx.compose.ui.geometry.Offset(size.width / 2, 0f), androidx.compose.ui.geometry.Offset(size.width * 0.15f, size.height * 0.38f), w, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(c, androidx.compose.ui.geometry.Offset(size.width / 2, 0f), androidx.compose.ui.geometry.Offset(size.width * 0.85f, size.height * 0.38f), w, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/** A picture as a small rounded preview, or a document as its name on a chip. */
@Composable
private fun FileThumb(path: String, isImage: Boolean, modifier: Modifier = Modifier, label: String? = null, alignEnd: Boolean = false) {
    val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = if (!isImage) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                android.graphics.BitmapFactory.decodeFile(path, o)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        val b = bmp
        if (isImage && b != null) androidx.compose.foundation.Image(b, contentDescription = label ?: "Attached picture",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(width = 120.dp, height = 90.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Color(0xFF2A3240), RoundedCornerShape(12.dp)))
        else Text(label ?: java.io.File(path).name.substringAfter('-'), style = PomoText.Small, color = BubbleText, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.background(Surface2, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

/** Pomo is working: three green dots that rise in turn. Reduced motion shows them still. */
@Composable
private fun ThinkingDots(still: Boolean) {
    val t = if (still) 0f else androidx.compose.animation.core.rememberInfiniteTransition(label = "think").animateFloat(
        0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.LinearEasing)), label = "dots",
    ).value
    Row(Modifier.padding(vertical = 6.dp).semantics { contentDescription = "Pomo is thinking" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val ph = ((t - i * 0.18f) % 1f + 1f) % 1f
            val lift = if (ph < 0.4f) kotlin.math.sin(ph / 0.4f * Math.PI.toFloat()) else 0f
            Box(Modifier.offset(y = (-5f * lift).dp).size(8.dp).background(Green.copy(alpha = 0.45f + 0.55f * lift), CircleShape))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAnswerView(turnId: Long, a: QuickAnswer, q: QuickBridge, latest: Boolean, still: Boolean) {
    val msg = a.msgId?.let(q.message)
    val text = msg?.text ?: a.text
    val surface = msg?.surface
    val chip = surface?.chip
    if (PeekAnswer(text, surface, a.msgId).showText) {
        SayInside(Say(text, Kind.REPLY, turnId, chip = chip), {}, still || !latest)
    } else if (!chip.isNullOrBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(if (chip == "cloud") Color(0xFF3C82E6) else Color(0xFF02A964), CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(chip, style = PomoText.Small, color = BubbleMuted)
        }
    }
    if (surface != null && !surface.isEmpty && a.msgId != null) {
        // The cards are drawn for a dark surface, so they sit on a dark panel inside the light bubble.
        Box(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(14.dp)).padding(10.dp)) {
            CardView(surface) { act -> q.onCard(a.msgId, act) }
        }
    }
    // Buttons belong to the newest answer only; an older "Draw it" would act on the wrong words.
    if (latest && a.buttons.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        a.buttons.forEach { b -> BubblePill(b.label, b.primary) { q.act(b.act) } }
    }
}

@Composable
private fun BubblePill(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label, style = PomoText.BodyStrong,
        color = if (primary) Color(0xFF02140B) else BubbleText,
        modifier = Modifier
            .then(if (primary) Modifier.background(Green, RoundedCornerShape(99.dp))
                  else Modifier.border(1.dp, Color(0xFF3A4352), RoundedCornerShape(99.dp)))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}


/** The soft pulsing ring while Talk is live. With reduced motion it is a still ring. The SDK owns the microphone and gives no level, so the pulse is paced by time. */
@Composable
private fun ListenRing(still: Boolean, modifier: Modifier) {
    val t = if (still) 0f else androidx.compose.animation.core.rememberInfiniteTransition(label = "listen").animateFloat(
        0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1500, easing = androidx.compose.animation.core.LinearEasing)), label = "pulse",
    ).value
    Canvas(modifier) {
        val r = size.minDimension / 2 - 4.dp.toPx()
        if (!still) repeat(2) { i ->
            val ph = (t + i * 0.5f) % 1f
            drawCircle(Green.copy(alpha = 0.5f * (1f - ph)), r + ph * 14.dp.toPx(), center, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
        drawCircle(Green.copy(alpha = 0.9f), r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
    }
}
