package com.ajstudio.pomodecklauncher.ui.settings

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.domain.HauntedHour
import com.ajstudio.pomodecklauncher.domain.HauntedHour.Grab
import com.ajstudio.pomodecklauncher.domain.HauntedSettings
import com.ajstudio.pomodecklauncher.ui.Green
import com.ajstudio.pomodecklauncher.ui.Haptics
import com.ajstudio.pomodecklauncher.ui.PomoText
import com.ajstudio.pomodecklauncher.ui.TextMain
import com.ajstudio.pomodecklauncher.ui.TextMuted
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val Tile = Color(0xFF141922)
private val Rim = Color(0xFF1E2530)
private val Moon = Color(0xFFB9C4D6)
private val Sun = Color(0xFFE8C46A)

/**
 * A 24 hour dial for haunted hour. Midnight at the top, noon at the bottom, so a night window sits as one band over the top.
 * Drag the band to move it, drag an end to change the length. It stops at 7 hours (a small tick and a hint) and at 12.
 * Each handle is also a TalkBack control with 15 minute steps.
 */
@Composable
fun HauntedDial(s: HauntedSettings, still: Boolean, onChange: (HauntedSettings) -> Unit, nowMinute: Int, modifier: Modifier = Modifier) {
    val view = LocalView.current
    var live by remember { mutableStateOf(s) }
    LaunchedEffect(s) { live = s }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) { if (hint != null) { delay(1600); hint = null } }
    val change by rememberUpdatedState(onChange)
    val glow = if (still) 0.7f else rememberInfiniteTransition(label = "hh").animateFloat(0.45f, 0.95f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "g").value
    val measurer = rememberTextMeasurer()
    val label = PomoText.Small.copy(color = TextMuted)

    fun limit(r: HauntedHour.DragResult, grab: Grab) {
        if (r.hitLimit) {
            val h = if (r.settings.lengthMinutes <= HauntedHour.MIN_LEN) HauntedHour.MIN_HINT else HauntedHour.MAX_HINT
            if (hint != h) Haptics.tick(view)
            hint = h
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth(0.86f).aspectRatio(1f)) {
            val sizePx = constraints.maxWidth.toFloat()
            val d = LocalDensity.current
            val ringR = sizePx * 0.38f
            val handleDp = 48.dp
            val c = Offset(sizePx / 2f, sizePx / 2f)
            fun posOf(minute: Int): Offset {
                val a = (HauntedHour.angleOf(minute) - 90f) * PI.toFloat() / 180f
                return c + Offset(cos(a), sin(a)) * ringR
            }
            fun minuteAt(p: Offset): Int {
                val deg = (atan2(p.y - c.y, p.x - c.x) * 180f / PI.toFloat()) + 90f
                return HauntedHour.minuteAtAngle(deg)
            }
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(Unit) {
                    var grab: Grab? = null
                    var at = 0
                    var base = live
                    detectDragGestures(
                        onDragStart = { p ->
                            base = live
                            at = minuteAt(p)
                            val hs = posOf(base.startMinute); val he = posOf(HauntedHour.endMinute(base))
                            val touch = 34.dp.toPx()
                            val dist = hypot(p.x - c.x, p.y - c.y)
                            grab = when {
                                (p - he).getDistance() < touch -> Grab.END
                                (p - hs).getDistance() < touch -> Grab.START
                                HauntedHour.covers(base, at) && dist > ringR * 0.55f && dist < ringR * 1.35f -> Grab.BODY
                                else -> null
                            }
                        },
                        onDragEnd = { grab = null; hint = hint },
                        onDragCancel = { grab = null },
                    ) { ch, _ ->
                        val g = grab ?: return@detectDragGestures
                        ch.consume()
                        val r = HauntedHour.drag(base, g, at, minuteAt(ch.position))
                        limit(r, g)
                        if (r.settings != live) { if (g == Grab.BODY) Haptics.tick(view); live = r.settings; change(r.settings) }
                    }
                },
            ) {
                val dd = density
                // Face.
                drawCircle(Tile, ringR * 1.22f, c)
                drawCircle(Rim, ringR, c, style = Stroke(10f * dd))
                // Hour ticks, bigger every 3 h, with labels.
                for (h in 0 until 24) {
                    val a = (h * 15f - 90f) * PI.toFloat() / 180f
                    val big = h % 3 == 0
                    val r0 = ringR * (if (big) 0.80f else 0.86f); val r1 = ringR * 0.92f
                    drawLine(if (big) TextMuted else TextMuted.copy(alpha = 0.45f), c + Offset(cos(a), sin(a)) * r0, c + Offset(cos(a), sin(a)) * r1, (if (big) 2f else 1.2f) * dd, StrokeCap.Round)
                    if (big) {
                        val t = measurer.measure("%02d".format(h), label)
                        val p = c + Offset(cos(a), sin(a)) * (ringR * 0.64f)
                        drawText(t, topLeft = p - Offset(t.size.width / 2f, t.size.height / 2f))
                    }
                }
                // Moon at midnight, sun at noon, just outside the ring.
                val mp = c + Offset(0f, -ringR * 1.13f)
                drawCircle(Moon, 6f * dd, mp); drawCircle(Tile, 5.2f * dd, mp + Offset(2.6f * dd, -1.8f * dd))
                val sp = c + Offset(0f, ringR * 1.13f)
                drawCircle(Sun, 4f * dd, sp)
                for (k in 0 until 8) { val a = k * PI.toFloat() / 4f; drawLine(Sun, sp + Offset(cos(a), sin(a)) * 6f * dd, sp + Offset(cos(a), sin(a)) * 8.5f * dd, 1.4f * dd, StrokeCap.Round) }
                // The haunted window: a glowing band.
                val startDeg = HauntedHour.angleOf(live.startMinute) - 90f
                val sweep = live.lengthMinutes / 1440f * 360f
                val box = Size(ringR * 2, ringR * 2); val tl = c - Offset(ringR, ringR)
                drawArc(Green.copy(alpha = 0.18f * glow), startDeg, sweep, false, tl, box, style = Stroke(26f * dd, cap = StrokeCap.Round))
                drawArc(Green.copy(alpha = 0.30f * glow), startDeg, sweep, false, tl, box, style = Stroke(16f * dd, cap = StrokeCap.Round))
                drawArc(Green, startDeg, sweep, false, tl, box, style = Stroke(8f * dd, cap = StrokeCap.Round))
                // Handles.
                for (m in listOf(live.startMinute, HauntedHour.endMinute(live))) {
                    val p = posOf(m)
                    drawCircle(Color(0xFF040507), 13f * dd, p); drawCircle(Green, 13f * dd, p, style = Stroke(3f * dd)); drawCircle(Green, 4f * dd, p)
                }
                // Now.
                val np = posOf(nowMinute)
                val na = (HauntedHour.angleOf(nowMinute) - 90f) * PI.toFloat() / 180f
                drawLine(TextMain, c + Offset(cos(na), sin(na)) * ringR * 0.74f, np, 2f * dd, StrokeCap.Round)
                drawCircle(TextMain, 3.5f * dd, c + Offset(cos(na), sin(na)) * ringR * 0.74f)
                // Middle readout.
                val t1 = measurer.measure("${HauntedHour.startText(live)} to ${HauntedHour.endsAtText(live)}", PomoText.BodyStrong.copy(color = TextMain))
                drawText(t1, topLeft = c - Offset(t1.size.width / 2f, t1.size.height.toFloat() * 0.9f))
                val t2 = measurer.measure(HauntedHour.lengthText(live.lengthMinutes), PomoText.Small.copy(color = Green))
                drawText(t2, topLeft = c + Offset(-t2.size.width / 2f, t1.size.height * 0.2f))
            }
            // TalkBack handles: adjustable with 15 minute steps. Each sits over its handle, 48 dp.
            for (g in listOf(Grab.START, Grab.END, Grab.BODY)) {
                val m = when (g) { Grab.START -> live.startMinute; Grab.END -> HauntedHour.endMinute(live); else -> (live.startMinute + live.lengthMinutes / 2) % 1440 }
                val p = posOf(m)
                val name = when (g) { Grab.START -> "Haunted hour starts"; Grab.END -> "Haunted hour ends"; else -> "Haunted hour window" }
                val value = when (g) { Grab.START -> HauntedHour.startText(live); Grab.END -> HauntedHour.endsAtText(live); else -> HauntedHour.rangeText(live) }
                val half = with(d) { handleDp.toPx() / 2f }
                Box(
                    Modifier.offset { IntOffset((p.x - half).roundToInt(), (p.y - half).roundToInt()) }.size(handleDp)
                        .semantics {
                            contentDescription = name; stateDescription = value
                            customActions = listOf(
                                CustomAccessibilityAction("15 minutes later") { val r = HauntedHour.nudge(live, g, true); limit(r, g); live = r.settings; change(r.settings); true },
                                CustomAccessibilityAction("15 minutes earlier") { val r = HauntedHour.nudge(live, g, false); limit(r, g); live = r.settings; change(r.settings); true },
                            )
                        },
                )
            }
        }
        Text(hint ?: HauntedHour.rangeText(live), style = PomoText.Body, color = if (hint != null) Green else TextMain, modifier = Modifier.padding(top = 8.dp))
        Text("Drag the band to move it. Drag an end to change the length.", style = PomoText.Small.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = TextMuted, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 24.dp, end = 24.dp))
    }
}
