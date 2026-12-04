package com.ajstudio.pomodecklauncher.home

import com.ajstudio.pomodecklauncher.domain.AppRole

/**
 * Pomo's "calmer page 1" idea, worked out on the phone from the person's own usage.
 * Apps that take the most time and are not for work leave page 1 for the last page; apps used
 * for real work that sit further back come to page 1. Nothing is hidden or removed: it is only a
 * new order, shown first as a list of moves, and applied only when the person presses Apply.
 */
object LayoutSuggest {
    /** One app changing page. Pages are counted from 1 in words. */
    data class Move(val key: String, val label: String, val fromPage: Int, val toPage: Int) {
        val words get() = "Move $label from page $fromPage to page $toPage."
    }

    data class Suggestion<T>(val grid: List<T>, val moves: List<Move>) {
        /** The moves in plain words. Pomo's own sentence about them is written live ([com.ajstudio.pomodecklauncher.domain.LineKind.LAYOUT]). */
        val text get() = moves.joinToString(" ") { it.words }
    }

    /** A time sink needs this much use in the window (a week) to be worth moving. */
    const val SINK_MS = 60 * 60_000L
    /** A work app needs this much use to be worth bringing forward. */
    const val WORK_MS = 10 * 60_000L
    const val MAX_EACH = 2
    /** The preview stays short enough to read in the bubble. */
    const val MAX_MOVES = 5

    /**
     * [usageMs] is time on screen per package over the window, [role] says what kind of app it is.
     * Returns null when there is nothing worth suggesting or the grid has only one page.
     */
    fun <T> propose(
        grid: List<T>, caps: Reorder.Caps, key: (T) -> String, pkg: (T) -> String, label: (T) -> String,
        usageMs: Map<String, Long>, role: (String) -> AppRole,
    ): Suggestion<T>? {
        if (Reorder.pages(grid, caps).size < 2) return null
        val firstCap = Reorder.capOf(0, caps)
        val page1 = grid.take(firstCap)
        val later = grid.drop(firstCap)
        val sinksAll = page1.filter { role(pkg(it)) == AppRole.DISTRACTION && (usageMs[pkg(it)] ?: 0) >= SINK_MS }
            .sortedByDescending { usageMs[pkg(it)] ?: 0 }
        val workAll = later.filter { role(pkg(it)) == AppRole.FOCUS && (usageMs[pkg(it)] ?: 0) >= WORK_MS }
            .sortedByDescending { usageMs[pkg(it)] ?: 0 }
        val free = firstCap - page1.size

        var nSink = minOf(MAX_EACH, sinksAll.size)
        var nWork = minOf(MAX_EACH, workAll.size, nSink + free)
        while (nSink + nWork > 0) {
            val sinks = sinksAll.take(nSink)
            val work = workAll.take(nWork)
            val next = arrange(grid, caps, sinks, work)
            val moves = movesBetween(grid, next, caps, key, label)
            if (moves.isNotEmpty() && moves.size <= MAX_MOVES) return Suggestion(next, moves)
            // Too many knock-on moves: try a smaller change.
            if (nWork >= nSink && nWork > 0) nWork-- else nSink--
            nWork = minOf(nWork, nSink + free)
        }
        return null
    }

    /** Page 1 keeps its order without the sinks, work apps join its end, sinks go to the very end. */
    fun <T> arrange(grid: List<T>, caps: Reorder.Caps, sinks: List<T>, work: List<T>): List<T> {
        val moving = (sinks + work).toSet()
        val firstCap = Reorder.capOf(0, caps)
        val page1 = grid.take(firstCap).filter { it !in moving }
        val rest = grid.drop(firstCap).filter { it !in moving }
        return page1 + work + rest + sinks
    }

    /** Every app whose page changes, in grid order. */
    fun <T> movesBetween(before: List<T>, after: List<T>, caps: Reorder.Caps, key: (T) -> String, label: (T) -> String): List<Move> {
        val was = before.withIndex().associate { it.value to Reorder.pageOf(it.index, caps) }
        return after.withIndex().mapNotNull { (i, t) ->
            val from = was[t] ?: return@mapNotNull null
            val to = Reorder.pageOf(i, caps)
            if (from == to) null else Move(key(t), label(t), from + 1, to + 1)
        }
    }

    /** At most one suggestion a day: [lastDay] is the day one was last shown, as an epoch day. */
    fun dueToday(lastDay: Long?, today: Long) = lastDay == null || today > lastDay
}
