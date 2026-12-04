package com.ajstudio.pomodecklauncher.domain

import com.ajstudio.pomodecklauncher.home.Reorder
import kotlin.math.abs
import kotlin.random.Random

/**
 * The real haunt move. A haunted app does not swap: it slips out of its place and into a gap between two other
 * apps on its own page, and the apps in between shift one place along (the grid wraps them to the next row).
 * The original order is stored once, when haunting starts, and Stop haunting puts it back exactly.
 */
object HauntMove {
    /** At most this many roams a day, at least [MIN_GAP_MS] apart. Taps do not count. */
    const val MAX_ROAMS_PER_DAY = 3
    const val MIN_GAP_MS = 2L * 60 * 60 * 1000
    private const val DAY = 24L * 60 * 60 * 1000

    private fun cap(page: Int, caps: Reorder.Caps) = if (page == 0) caps.first else caps.rest

    /**
     * [from] to [to] are grid indexes on one page; the app ends at index [to] after the others shift.
     * [peeks] are cells it pauses over on the way, looking for a place to hide (0 to 2, never [from] or [to]).
     */
    data class Plan(val from: Int, val to: Int, val peeks: List<Int>)

    /** Pick where the app at grid index [from] hides. Null when it has nowhere to go. Same seed, same plan. */
    /** [within]: page-one Sections keep the run inside the app's own section (absolute indices, must hold [from]). */
    fun plan(size: Int, from: Int, caps: Reorder.Caps, rnd: Random, within: IntRange? = null): Plan? {
        if (from !in 0 until size) return null
        val page = Reorder.pageOf(from, caps)
        var start = Reorder.pageStart(page, caps)
        var end = minOf(size, start + cap(page, caps))
        if (within != null && from in within) { start = maxOf(start, within.first); end = minOf(end, within.last + 1) }
        val others = (start until end).filter { it != from }
        if (others.isEmpty()) return null
        val far = others.filter { abs(it - from) >= 2 } // one place along would look like a swap
        val to = (far.ifEmpty { others }).random(rnd)
        val rest = others.filter { it != to }.shuffled(rnd)
        val n = if (rest.isEmpty()) 0 else minOf(rest.size, 1 + rnd.nextInt(2))
        return Plan(from, to, rest.take(n))
    }

    /** Take the item at [from] out and put it back at [to]. The items between shift one place. Out of range is clamped. */
    fun <T> insertMove(grid: List<T>, from: Int, to: Int): List<T> {
        if (from !in grid.indices) return grid
        val t = to.coerceIn(0, grid.lastIndex)
        if (t == from) return grid
        return grid.toMutableList().also { it.add(t, it.removeAt(from)) }
    }

    /** Move [item] with a fresh plan. Null when it is not in [grid] or has nowhere to go. */
    fun <T> flee(grid: List<T>, item: T, caps: Reorder.Caps, rnd: Random, within: IntRange? = null): Pair<Plan, List<T>>? {
        val p = plan(grid.size, grid.indexOf(item), caps, rnd, within) ?: return null
        return p to insertMove(grid, p.from, p.to)
    }

    /** All apps back in the stored [base] order. Apps no longer present drop out; new apps go last, in their current order. */
    fun <T> restoreAll(grid: List<T>, base: List<T>): List<T> {
        val present = grid.toSet()
        val kept = base.filter { it in present }
        val seen = kept.toSet()
        return kept + grid.filter { it !in seen }
    }

    /**
     * Stop haunting [item] while the apps in [stillHaunted] stay haunted. With none left this is [restoreAll], exact.
     * Otherwise [item] goes right after the app that came before it in [base], and the others stay where they are.
     */
    fun <T> restoreOne(grid: List<T>, base: List<T>, item: T, stillHaunted: Set<T>): List<T> {
        if (item !in grid) return grid
        if (stillHaunted.none { it in grid }) return restoreAll(grid, base)
        val rest = grid.filter { it != item }
        val before = base.indexOf(item).let { if (it < 0) emptyList() else base.take(it) }
        val after = before.lastOrNull { it in rest }?.let { rest.indexOf(it) + 1 } ?: 0
        return rest.toMutableList().also { it.add(after, item) }
    }

    /** A roam is due: fewer than [MAX_ROAMS_PER_DAY] in the last 24 h and the last one is at least [MIN_GAP_MS] ago. */
    fun roamDue(roams: List<Long>, now: Long): Boolean {
        val recent = roams.filter { now - it in 0 until DAY }
        return recent.size < MAX_ROAMS_PER_DAY && (recent.isEmpty() || now - recent.max() >= MIN_GAP_MS)
    }

    /** Roam times worth keeping (last 24 h) plus [now], as a stored string. */
    fun encode(roams: List<Long>, now: Long) = (roams.filter { now - it in 0 until DAY } + now).joinToString(",")
    fun decode(s: String?): List<Long> = s?.split(",")?.mapNotNull { it.trim().toLongOrNull() } ?: emptyList()

    /** The stored original order: one line of names. Names never hold a tab. */
    fun encodeBase(names: List<String>) = names.joinToString("\t")
    fun decodeBase(s: String?): List<String>? = s?.takeIf { it.isNotEmpty() }?.split("\t")
}
