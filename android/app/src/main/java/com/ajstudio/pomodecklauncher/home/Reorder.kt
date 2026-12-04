package com.ajstudio.pomodecklauncher.home

import com.ajstudio.pomodecklauncher.data.Layout

/**
 * Pure maths for moving icons in edit mode. The grid is one ordered list; pages are cut from it
 * by how many icons fit (the first page holds the clock, so it fits fewer). Moving an icon to
 * another page is just a move in that list, so nothing else changes place except by easing aside.
 */
object Reorder {
    /**
     * Slots on page 0 and on every later page. [lead], when not empty, is the slot count of each of the first pages
     * (the Sections pages, cut by height); [first] is then their total and later pages hold [rest] each.
     * [secMax] is the most apps one section may hold (0 when there are no sections).
     */
    data class Caps(val first: Int, val rest: Int, val rows: Int = 3, val lead: List<Int> = emptyList(), val secMax: Int = 0)

    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices) return list
        val t = to.coerceIn(0, list.lastIndex)
        if (t == from) return list
        return list.toMutableList().also { it.add(t, it.removeAt(from)) }
    }

    /** How many slots [page] has. */
    fun capOf(page: Int, caps: Caps): Int = when {
        caps.lead.isEmpty() -> if (page <= 0) caps.first else caps.rest
        page in caps.lead.indices -> caps.lead[page]
        else -> caps.rest
    }

    fun <T> pages(list: List<T>, caps: Caps): List<List<T>> {
        if (caps.lead.isEmpty()) {
            val first = list.take(caps.first)
            return listOf(first) + list.drop(first.size).chunked(caps.rest.coerceAtLeast(1))
        }
        val out = ArrayList<List<T>>()
        var at = 0
        for (n in caps.lead) { out += list.subList(at.coerceAtMost(list.size), (at + n).coerceAtMost(list.size)); at += n }
        return out + list.drop(at.coerceAtMost(list.size)).chunked(caps.rest.coerceAtLeast(1))
    }

    fun pageStart(page: Int, caps: Caps): Int {
        if (page <= 0) return 0
        if (caps.lead.isEmpty()) return caps.first + (page - 1) * caps.rest
        if (page <= caps.lead.size) return caps.lead.take(page).sum()
        return caps.lead.sum() + (page - caps.lead.size) * caps.rest
    }

    fun pageOf(index: Int, caps: Caps): Int {
        if (caps.lead.isEmpty()) return if (index < caps.first) 0 else 1 + (index - caps.first) / caps.rest.coerceAtLeast(1)
        var start = 0
        caps.lead.forEachIndexed { p, n -> if (index < start + n) return p; start += n }
        return caps.lead.size + (index - start).coerceAtLeast(0) / caps.rest.coerceAtLeast(1)
    }

    /** The list index for a drop on [slot] of [page]. Never past the last icon, so no gaps. */
    fun indexFor(page: Int, slot: Int, caps: Caps, size: Int, dragging: Boolean = true): Int {
        val cap = capOf(page, caps)
        val raw = pageStart(page, caps) + slot.coerceIn(0, (cap - 1).coerceAtLeast(0))
        return raw.coerceIn(0, (if (dragging) size - 1 else size).coerceAtLeast(0))
    }

    /** Which slot a point falls in on a page, or null outside the icons. [top] is where the first row starts. */
    fun slotAt(x: Float, y: Float, cols: Int, cellW: Float, cellH: Float, top: Float, rows: Int): Int? {
        if (x < 0f || y < top || cellW <= 0f) return null
        val c = (x / cellW).toInt()
        val r = ((y - top) / cellH).toInt()
        if (c >= cols || r >= rows) return null
        return r * cols + c
    }

    /** -1 for the left edge, 1 for the right edge, 0 elsewhere. */
    fun edge(x: Float, width: Float, zone: Float): Int = when {
        x < zone -> -1
        x > width - zone -> 1
        else -> 0
    }

    data class Arrangement<T>(val grid: List<T>, val dock: List<T>)

    /** Grid icon [gridIdx] dropped on dock slot [slot]. An occupied slot swaps, an empty one takes it (up to 5). */
    fun <T> gridToDock(a: Arrangement<T>, gridIdx: Int, slot: Int): Arrangement<T> {
        if (gridIdx !in a.grid.indices) return a
        val item = a.grid[gridIdx]
        return if (slot in a.dock.indices) {
            Arrangement(a.grid.toMutableList().also { it[gridIdx] = a.dock[slot] }, a.dock.toMutableList().also { it[slot] = item })
        } else if (a.dock.size < Layout.MAX_DOCK) {
            Arrangement(a.grid.toMutableList().also { it.removeAt(gridIdx) }, a.dock + item)
        } else a
    }

    /** Dock icon [dockIdx] dropped on grid index [gridIdx]. It leaves the dock and takes that place. */
    fun <T> dockToGrid(a: Arrangement<T>, dockIdx: Int, gridIdx: Int): Arrangement<T> {
        if (dockIdx !in a.dock.indices) return a
        val item = a.dock[dockIdx]
        return Arrangement(a.grid.toMutableList().also { it.add(gridIdx.coerceIn(0, it.size), item) }, a.dock.toMutableList().also { it.removeAt(dockIdx) })
    }

    fun <T> inDock(a: Arrangement<T>, from: Int, slot: Int) = a.copy(dock = move(a.dock, from, slot))

    /** Where a typed ask ("move Maps to the dock") puts an app. Page numbers start at 1. */
    sealed class Spot {
        object Dock : Spot()
        object First : Spot()
        data class Page(val n: Int) : Spot()
        data class Beside(val name: String) : Spot()
    }

    /**
     * The same move a drag would make, for an ask. Null when it cannot be done: the app is not on the
     * home screen, the dock is full, or the app to sit beside is not in the grid.
     */
    fun <T> place(a: Arrangement<T>, item: T, spot: Spot, caps: Caps, label: (T) -> String): Arrangement<T>? {
        val inDock = item in a.dock
        if (!inDock && item !in a.grid) return null
        val grid = a.grid.filter { it != item }
        val dock = a.dock.filter { it != item }
        fun at(i: Int) = Arrangement(grid.toMutableList().also { it.add(i.coerceIn(0, it.size), item) }, dock)
        return when (spot) {
            Spot.Dock -> when {
                inDock -> a
                dock.size >= Layout.MAX_DOCK -> null
                else -> Arrangement(grid, dock + item)
            }
            Spot.First -> at(0)
            is Spot.Page -> at(pageStart(spot.n - 1, caps))
            is Spot.Beside -> grid.indexOfFirst { label(it).equals(spot.name, ignoreCase = true) }
                .takeIf { it >= 0 }?.let { at(it + 1) }
        }
    }
}
