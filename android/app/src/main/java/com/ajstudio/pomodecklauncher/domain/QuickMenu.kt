package com.ajstudio.pomodecklauncher.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/**
 * Pomo quick menu, pure core: the item list and where the items go.
 * No Android types, so the Compose menu on home and the View menu on the floating Pomo share it.
 * All sizes are dp (and sp for text, scaled by [LayoutInput.fontScale]).
 */
enum class QuickId { CHAT, TALK, FOCUS, BREAK, COOL, QUIET, ON_TOP, HIDE_TODAY, SETTINGS }

enum class QuickKind { SWITCH, GO }

data class QuickItem(
    val id: QuickId,
    val label: String,
    /** Empty when the item shows no state line. */
    val state: String,
    val kind: QuickKind,
    /** For a switch, or Focus while a round runs. */
    val on: Boolean,
    /** One spoken description for TalkBack. */
    val description: String,
)

data class QuickState(
    val now: Long,
    val zone: ZoneId,
    val quietUntil: Long = 0,
    /** End of the running focus round, 0 when none. */
    val focusUntil: Long = 0,
    val onTop: Boolean = false,
    /** Voice is set up and the microphone is not permanently denied. Talk is hidden otherwise. */
    val voiceReady: Boolean = true,
    /** The floating Pomo swaps On top for Hide today. */
    val floating: Boolean = false,
    /** Live voice is running: Talk shows "Listening" and picking it again stops it. */
    val live: Boolean = false,
    /** When each running task timer ends (the focus round is not one of them). Shown on the clock tower. */
    val timers: List<Long> = emptyList(),
    /** The next alarm on the phone, 0 when none. Shown on the clock tower. */
    val alarmAt: Long = 0,
    /** When the running focus round started, 0 when none. */
    val focusStart: Long = 0,
    /** End of a break inside the focus round, 0 when none. */
    val focusBreakUntil: Long = 0,
    /** Haunted hour is on right now (and not already calm): the menu offers "Cool down 5 min". */
    val hauntedOn: Boolean = false,
) {
    val marks get() = TowerMarks(focusUntil, timers, alarmAt, focusStart, focusBreakUntil)
}

object QuickMenu {
    const val FOCUS_MINUTES = 25
    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    fun focusRunning(s: QuickState) = s.focusUntil > s.now

    /** Fixed order, no customising: Chat, Talk, Focus, Quiet, On top (or Hide today), Settings. */
    fun items(s: QuickState): List<QuickItem> {
        val quiet = Quiet.active(s.quietUntil, s.now)
        val running = focusRunning(s)
        val focusState = if (running) "Ends " + clock.format(Instant.ofEpochMilli(s.focusUntil).atZone(s.zone)) else "$FOCUS_MINUTES min"
        val list = mutableListOf<QuickItem>()
        list += go(QuickId.CHAT, "Chat")
        if (s.voiceReady) list += if (s.live) QuickItem(QuickId.TALK, "Talk", "Listening", QuickKind.GO, true, "Talk, listening. Double tap to stop") else go(QuickId.TALK, "Talk")
        list += QuickItem(
            QuickId.FOCUS, "Focus", focusState, QuickKind.GO, running,
            if (running) "Focus, $focusState. Double tap to end the round" else "Focus, $FOCUS_MINUTES minutes. Double tap to start",
        )
        if (running && s.focusBreakUntil <= s.now) list += QuickItem(QuickId.BREAK, FocusCopy.BREAK_MENU, "", QuickKind.GO, false, "Break 5 minutes. Nothing waits and focus ends 5 minutes later")
        if (s.hauntedOn) list += QuickItem(QuickId.COOL, HauntedHour.COOL_MENU, "", QuickKind.GO, false, "Cool down 5 minutes. Haunted hour pauses and comes back after")
        val qs = Quiet.stateLine(s.quietUntil, s.now, s.zone)
        list += QuickItem(
            QuickId.QUIET, "Quiet", qs, QuickKind.SWITCH, quiet,
            if (quiet) "Quiet, $qs. Double tap to turn off" else "Quiet, off. Double tap to turn on",
        )
        if (s.floating) list += go(QuickId.HIDE_TODAY, "Hide today")
        else list += QuickItem(
            QuickId.ON_TOP, "On top", if (s.onTop) "On" else "Off", QuickKind.SWITCH, s.onTop,
            if (s.onTop) "On top, on. Double tap to turn off" else "On top, off. Double tap to turn on",
        )
        list += go(QuickId.SETTINGS, "Settings")
        return list
    }

    private fun go(id: QuickId, label: String) = QuickItem(id, label, "", QuickKind.GO, false, label)

    // ---- layout ----

    const val ROW_DP = 56f
    const val ROW_GAP_DP = 8f
    const val EDGE_DP = 8f
    const val POMO_RADIUS_DP = 40f
    const val BUTTON_DP = 56f

    /** From this font scale, or with a screen reader, the arc is never used. */
    const val LIST_ONLY_FONT_SCALE = 1.3f

    data class Rect(val l: Float, val t: Float, val r: Float, val b: Float) {
        val w get() = r - l
        val h get() = b - t
        fun intersects(o: Rect) = l < o.r && o.l < r && t < o.b && o.t < b
        fun inside(o: Rect) = l >= o.l && t >= o.t && r <= o.r && b <= o.b
        fun union(o: Rect) = Rect(minOf(l, o.l), minOf(t, o.t), maxOf(r, o.r), maxOf(b, o.b))
    }

    data class Insets(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f)

    data class LayoutInput(
        val windowW: Float,
        val windowH: Float,
        val insets: Insets = Insets(),
        /** Centre of Pomo, already clamped to what is visible. */
        val anchorX: Float,
        val anchorY: Float,
        val fontScale: Float = 1f,
        val screenReader: Boolean = false,
        val count: Int = 6,
    ) {
        val safe get() = Rect(
            insets.left + EDGE_DP, insets.top + EDGE_DP,
            windowW - insets.right - EDGE_DP, windowH - insets.bottom - EDGE_DP,
        )
    }

    enum class Mode { LIST, ARC }

    /** One item slot. [touch] holds the whole target: the button (or row) and its label. */
    data class Slot(val index: Int, val button: Rect, val label: Rect, val touch: Rect)

    data class Layout(
        val mode: Mode,
        val slots: List<Slot>,
        /** True when every slot is inside the safe area and no two touch rects overlap. */
        val fits: Boolean,
        /** True when the list is taller than the safe area and must scroll. */
        val scrolls: Boolean = false,
    )

    /** Row height grows with the font scale so two text lines never clip. */
    fun rowHeight(fontScale: Float) = maxOf(ROW_DP, ceil(44f * fontScale))

    fun rowWidth(i: LayoutInput) = minOf(if (i.fontScale >= LIST_ONLY_FONT_SCALE) 280f else 240f, i.safe.w)

    /** Vertical list of rows beside Pomo (list layout first, plan review 8 Q3). Always returns a usable layout. */
    fun list(i: LayoutInput): Layout {
        val safe = i.safe
        val rowH = rowHeight(i.fontScale)
        val w = rowWidth(i)
        val total = i.count * rowH + (i.count - 1) * ROW_GAP_DP
        val scrolls = total > safe.h
        val left = if (i.anchorX > i.windowW / 2f) i.anchorX - POMO_RADIUS_DP - ROW_GAP_DP - w else i.anchorX + POMO_RADIUS_DP + ROW_GAP_DP
        val x = left.coerceIn(safe.l, maxOf(safe.l, safe.r - w))
        val top = if (scrolls) safe.t else (i.anchorY - total / 2f).coerceIn(safe.t, safe.b - total)
        val slots = List(i.count) { n ->
            val t = top + n * (rowH + ROW_GAP_DP)
            val row = Rect(x, t, x + w, t + rowH)
            Slot(n, button = Rect(x, t, x + BUTTON_DP.coerceAtMost(w), t + rowH), label = row, touch = row)
        }
        return Layout(Mode.LIST, slots, fits = !scrolls && ok(slots, safe), scrolls = scrolls)
    }

    /**
     * Arc: round buttons in a curved column beside Pomo, bowing out toward the screen centre, label beside each
     * on the side away from Pomo ("Focus 25 min"). Rows are one button plus [ROW_GAP_DP] apart, so neighbours
     * never overlap (a true 150 degree arc at radius 128 cannot hold six labels, plan review 8 P9).
     * Falls back to [list] at large font scale, with a screen reader, or when it does not fit.
     */
    fun arc(i: LayoutInput): Layout {
        if (i.fontScale >= LIST_ONLY_FONT_SCALE || i.screenReader) return list(i)
        val safe = i.safe
        val labelW = 112f
        val labelH = 20f * i.fontScale
        val rowStep = BUTTON_DP + ROW_GAP_DP
        val total = i.count * BUTTON_DP + (i.count - 1) * ROW_GAP_DP
        if (total > safe.h) return list(i)
        val right = i.anchorX > i.windowW / 2f
        val dir = if (right) -1f else 1f
        val top = (i.anchorY - total / 2f).coerceIn(safe.t, safe.b - total)
        val mid = (i.count - 1) / 2f
        val slots = List(i.count) { n ->
            val k = if (mid == 0f) 0f else (n - mid) / mid
            // Base distance from Pomo's centre plus the bow: furthest in the middle, nearest at the ends.
            val dist = POMO_RADIUS_DP + ROW_GAP_DP + BUTTON_DP / 2 + ARC_BOW_DP * (1f - k * k)
            val cx = i.anchorX + dir * dist
            val cy = top + n * rowStep + BUTTON_DP / 2
            val b = Rect(cx - BUTTON_DP / 2, cy - BUTTON_DP / 2, cx + BUTTON_DP / 2, cy + BUTTON_DP / 2)
            val ly = cy - labelH / 2
            val lb = if (right) Rect(b.l - 4 - labelW, ly, b.l - 4, ly + labelH) else Rect(b.r + 4, ly, b.r + 4 + labelW, ly + labelH)
            Slot(n, b, lb, b.union(lb))
        }
        return if (ok(slots, safe)) Layout(Mode.ARC, slots, fits = true) else list(i)
    }

    /** How far the middle of the arc bows out past its ends. */
    const val ARC_BOW_DP = 36f

    /** Pick by mode; the list is the default. */
    fun layout(mode: Mode, i: LayoutInput): Layout = if (mode == Mode.ARC) arc(i) else list(i)

    /** Index of the slot under a point (release or tap), or null. Used for "lift over an item to choose it". */
    fun hit(layout: Layout, x: Float, y: Float): Int? =
        layout.slots.firstOrNull { x >= it.touch.l && x <= it.touch.r && y >= it.touch.t && y <= it.touch.b }?.index

    /** True when two touch rects (button plus label) overlap. */
    fun hasOverlap(slots: List<Slot>): Boolean {
        for (a in slots.indices) for (b in a + 1 until slots.size) if (slots[a].touch.intersects(slots[b].touch)) return true
        return false
    }

    private fun ok(slots: List<Slot>, safe: Rect) = slots.all { it.touch.inside(safe) } && !hasOverlap(slots)
}
