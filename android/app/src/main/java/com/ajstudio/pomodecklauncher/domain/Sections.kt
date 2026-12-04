package com.ajstudio.pomodecklauncher.domain

/** One named group on a home page: a name and how many apps. It wraps onto more rows of [Sections.ROW]. */
data class Sec(val name: String, val size: Int)

/** Which layout the home pages use. Grid is the classic rows of apps. Saved order is the same in both. */
enum class HomeLayout { SECTIONS, GRID }

/**
 * Pure rules for the Sections layout. Sections are consecutive runs of the saved home order: the first
 * run is section one, and so on, so a layout switch never reorders anything. Only moving an app
 * between sections (or dragging it in edit mode) changes the saved order, and that is the person's own move.
 * The sections are one ordered list. Pages are cut from it by height: page one holds the sections that fit
 * under the clock, each later page the ones that fit from the top. A section is never split across pages.
 */
object Sections {
    const val ROW = 4
    const val MIN_CAP = 4
    const val DEFAULT_CAP = 8
    const val MAX_CAP = 12
    const val MAX_SECTIONS = 8
    const val MAX_NAME = 16
    /** Where apps wait after their section is deleted. A normal name: it can be renamed or deleted like any other. */
    const val UNSORTED = "Unsorted"
    val NAMES = listOf("Daily", "Work", "More")

    const val KEY = "home.sections"
    const val SEEN_KEY = "home.sections.seen"
    const val INTRO_LINE = "I put your main apps in short sections to keep home calm. Everything else is one swipe away."

    fun clampCap(v: Int) = v.coerceIn(MIN_CAP, MAX_CAP)

    /** How many apps page one holds: the Deck setting, cut to what [fitting] sections of one row can show. */
    fun cap(setting: Int, fitting: Int) = minOf(clampCap(setting), fitting.coerceIn(1, MAX_SECTIONS) * ROW)

    /** How many sections fit under the clock. Sizes are in one unit (dp): [avail] is the height below the clock. */
    fun fitting(avail: Float, header: Float, cell: Float, gap: Float, footer: Float): Int {
        var n = 1
        while (n < MAX_SECTIONS && (n + 1) * (header + cell) + n * gap + footer <= avail) n++
        return n
    }

    /** Heights in one unit (dp). [first] is the height under the clock on page one, [rest] the height of a later page. */
    data class Room(val first: Float, val rest: Float, val header: Float, val cell: Float, val gap: Float, val footer: Float)

    /** The most apps one section can hold: the rows that fit on a page without the clock, four to a row. */
    fun maxSize(room: Room): Int = maxOf(1, ((room.rest - room.header - room.footer) / room.cell).toInt()) * ROW

    /** Height that [secs] take on a page, footer included. */
    private fun pageHeight(secs: List<Sec>, room: Room) = height(secs, room.header, room.cell, room.gap) + room.footer

    /**
     * Which sections each page shows, by index into [secs]. Page one takes whole sections while they fit under the
     * clock, then each later page takes whole sections from the top. A section never splits. A section too tall even for
     * an empty page (only old saved data can make one) gets a page to itself. No sections, no pages.
     */
    fun cut(secs: List<Sec>, room: Room): List<List<Int>> {
        if (secs.isEmpty()) return emptyList()
        val pages = mutableListOf(mutableListOf<Int>())
        for (k in secs.indices) {
            while (true) {
                val cur = pages.last()
                val avail = if (pages.size == 1) room.first else room.rest
                if (pageHeight((cur + k).map { secs[it] }, room) <= avail || (cur.isEmpty() && pages.size > 1)) { cur += k; break }
                pages += mutableListOf<Int>()
            }
        }
        return pages
    }

    /** Sections cut into pages. [max] is the most apps one section may hold. */
    data class Plan(val secs: List<Sec>, val pages: List<List<Int>>, val max: Int) {
        /** Apps on each section page, for [com.ajstudio.pomodecklauncher.home.Reorder.Caps.lead]. */
        val lead: List<Int> get() = pages.map { p -> p.sumOf { secs[it].size } }
        /** Index of the first section on [page] (or the section count past the last section page). */
        fun firstOn(page: Int): Int = pages.take(page.coerceAtLeast(0)).sumOf { it.size }
        /** The sections on [page], in order, or empty past the section pages. */
        fun on(page: Int): List<Sec> = pages.getOrNull(page)?.map { secs[it] }.orEmpty()
        /** The page that shows section [k], or -1. */
        fun pageOfSection(k: Int): Int = pages.indexOfFirst { k in it }
    }

    /** Fit [stored] to [count] apps, no section over a page, and cut the pages. */
    fun plan(stored: List<Sec>, count: Int, room: Room): Plan {
        val max = maxSize(room)
        val secs = fit(stored, count, max)
        return Plan(secs, cut(secs, room), max)
    }

    private fun nameAt(i: Int) = NAMES.getOrElse(i) { NAMES.last() }

    /** First time: [count] apps in rows of four, named Daily, Work, More. */
    fun seed(count: Int): List<Sec> =
        (0 until ((count.coerceAtLeast(0) + ROW - 1) / ROW).coerceAtMost(MAX_SECTIONS)).map { i ->
            Sec(nameAt(i), minOf(ROW, count - i * ROW))
        }

    /**
     * Make [stored] describe exactly [count] apps, in at most [MAX_SECTIONS] sections, nothing left over.
     * No section holds more than [max] apps (what fits on one page): a bigger saved one is split into pieces with the
     * same name, in order, so no app changes section. Only when all eight places are used does the last one take the rest.
     */
    fun fit(stored: List<Sec>, count: Int, max: Int = Int.MAX_VALUE): List<Sec> {
        if (count <= 0) return emptyList()
        val most = max.coerceAtLeast(ROW)
        val out = ArrayList<Sec>()
        var left = count
        for (s in stored) {
            if (out.size >= MAX_SECTIONS) break
            var n = minOf(s.size.coerceAtLeast(0), left); left -= n
            val name = cleanName(s.name, out.size)
            val head = minOf(n, most)
            out += Sec(name, head); n -= head
            while (n > 0 && out.size < MAX_SECTIONS) { val p = minOf(n, most); out += Sec(name, p); n -= p }
            left += n
        }
        // Apps that no section holds (new ones, or those of a deleted section) wait in an Unsorted row.
        // They never join a section the person made. The very first time the rows are Daily, Work, More.
        val first = stored.isEmpty()
        if (left > 0 && !first) {
            val last = out.lastOrNull()
            if (last != null && last.name == UNSORTED && last.size < most) {
                val add = minOf(left, most - last.size)
                out[out.lastIndex] = last.copy(size = last.size + add); left -= add
            }
            while (left > 0 && out.size < MAX_SECTIONS) { val p = minOf(left, most); out += Sec(UNSORTED, p); left -= p }
        }
        while (left > 0 && out.size < MAX_SECTIONS) {
            val n = minOf(ROW, left)
            out += Sec(nameAt(out.size), n); left -= n
        }
        // No room for another section: the last one holds the rest, so no app is ever dropped.
        if (left > 0 && out.isNotEmpty()) out[out.lastIndex] = out.last().let { it.copy(size = it.size + left) }
        return out
    }

    /** Rows a section takes: its apps wrap in rows of [ROW]; an empty section keeps one row to drop into. */
    fun rowsOf(s: Sec) = maxOf(1, (s.size + ROW - 1) / ROW)

    /** Rows taken by the sections before [k]. */
    fun rowBase(secs: List<Sec>, k: Int) = secs.take(k).sumOf { rowsOf(it) }

    /** Top of section [k]'s header, from the top of the first header. */
    fun topOf(secs: List<Sec>, k: Int, header: Float, cell: Float, gap: Float): Float =
        secs.take(k).fold(0f) { acc, s -> acc + header + rowsOf(s) * cell + gap }

    /** Height of all sections, from the first header to the bottom of the last row. */
    fun height(secs: List<Sec>, header: Float, cell: Float, gap: Float): Float =
        if (secs.isEmpty()) 0f else topOf(secs, secs.size, header, cell, gap) - gap

    /** Section, row inside it, and column of the app at an index of the given sections. */
    data class Cell(val section: Int, val row: Int, val col: Int)
    fun cellOf(secs: List<Sec>, index: Int): Cell? {
        val (k, c) = placeOf(secs, index) ?: return null
        return Cell(k, c / ROW, c % ROW)
    }

    /** The indices section [k] holds, or null when there is no such section or it is empty. */
    fun rangeOf(secs: List<Sec>, k: Int): IntRange? {
        if (k !in secs.indices || secs[k].size == 0) return null
        val s = startOf(secs, k)
        return s until s + secs[k].size
    }

    /**
     * A new section named [raw] holding [picks], at the end of the sections. Each picked app leaves the section (or the
     * later pages) it was in, in home order; nothing else moves. At most [max] apps go in (what fits on a page): the picks
     * past that, in home order, stay where they are. Null when the name is empty or eight sections exist.
     */
    fun <T> createWith(apps: List<T>, secs: List<Sec>, raw: String, picks: List<T>, max: Int = Int.MAX_VALUE): Moved<T>? {
        val name = trimName(raw)
        if (name.isEmpty() || secs.size >= MAX_SECTIONS) return null
        val total = secs.sumOf { it.size }.coerceAtMost(apps.size)
        val chosen = apps.filter { it in picks }.take(max.coerceAtLeast(0)).toSet()
        val placed = ArrayList<T>(); val sizes = ArrayList<Sec>()
        var at = 0
        for (s in secs) {
            val slice = apps.subList(at.coerceAtMost(total), (at + s.size).coerceAtMost(total))
            val keep = slice.filter { it !in chosen }
            placed += keep; sizes += s.copy(size = keep.size); at += s.size
        }
        val moved = apps.filter { it in chosen }
        val rest = apps.drop(total).filter { it !in chosen }
        return Moved(placed + moved + rest, sizes + Sec(name, moved.size))
    }

    fun create(secs: List<Sec>, raw: String, room: Int): List<Sec>? {
        val name = trimName(raw)
        if (name.isEmpty() || secs.size >= minOf(room, MAX_SECTIONS)) return null
        return secs + Sec(name, 0)
    }

    /** Remove section [k]. Its apps go to the end of the placed apps (an Unsorted row), in the same order; none is lost. */
    fun <T> delete(apps: List<T>, secs: List<Sec>, k: Int, max: Int = Int.MAX_VALUE): Moved<T>? {
        if (k !in secs.indices) return null
        val total = secs.sumOf { it.size }
        if (total > apps.size) return null
        val s = startOf(secs, k)
        val gone = apps.subList(s, s + secs[k].size)
        val kept = apps.subList(0, total).filterIndexed { i, _ -> i < s || i >= s + secs[k].size }
        val order = kept + gone + apps.drop(total)
        return Moved(order, fit(secs.filterIndexed { i, _ -> i != k }, total, max))
    }

    /** Swap section [k] with its neighbour [dir] (-1 up, +1 down). The apps travel with their section. */
    fun <T> move(apps: List<T>, secs: List<Sec>, k: Int, dir: Int): Moved<T>? = moveTo(apps, secs, k, k + dir)

    /** Put section [from] at position [to]; the others keep their order. */
    fun <T> moveTo(apps: List<T>, secs: List<Sec>, from: Int, to: Int): Moved<T>? {
        val total = secs.sumOf { it.size }
        if (from !in secs.indices || to !in secs.indices || from == to || total > apps.size) return null
        val groups = secs.indices.map { apps.subList(startOf(secs, it), startOf(secs, it) + secs[it].size) }
        val order = secs.indices.toMutableList().also { it.add(to, it.removeAt(from)) }
        return Moved(order.flatMap { groups[it] } + apps.drop(total), order.map { secs[it] })
    }

    /** Several apps into section [to], one after the other. Apps in no section are skipped. Null when nothing moved. */
    fun <T> moveMany(apps: List<T>, secs: List<Sec>, picks: List<T>, to: Int, max: Int = Int.MAX_VALUE): Moved<T>? {
        var cur = Moved(apps, secs); var any = false
        for (p in picks) {
            val i = cur.apps.indexOf(p)
            cur = moveToSection(cur.apps, cur.secs, i, to, max)?.also { any = true } ?: cur
        }
        return if (any) cur else null
    }

    private fun trimName(raw: String) =
        raw.replace(Regex("[\\r\\n|:]+"), " ").replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim()

    fun cleanName(raw: String, index: Int): String {
        val n = raw.replace(Regex("[\\r\\n|:]+"), " ").replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim()
        return n.ifEmpty { nameAt(index) }
    }

    fun rename(secs: List<Sec>, index: Int, raw: String): List<Sec> =
        if (index !in secs.indices || trimName(raw).isEmpty()) secs else secs.toMutableList().also { it[index] = it[index].copy(name = cleanName(raw, index)) }

    /** Saved form: "Daily:4|Work:4". Names cannot hold the two separators (cleanName removes them). */
    fun encode(secs: List<Sec>) = secs.joinToString("|") { "${it.name}:${it.size}" }

    fun decode(raw: String?): List<Sec> =
        raw.orEmpty().split("|").mapNotNull { p ->
            val i = p.lastIndexOf(':')
            if (i <= 0) null else p.substring(i + 1).trim().toIntOrNull()?.let { Sec(p.substring(0, i), it) }
        }

    /** The section and column of the app at [index], or null past the last section. */
    fun placeOf(secs: List<Sec>, index: Int): Pair<Int, Int>? {
        var start = 0
        secs.forEachIndexed { k, s -> if (index < start + s.size) return k to (index - start); start += s.size }
        return null
    }

    /** Index of the first app of section [k]. */
    fun startOf(secs: List<Sec>, k: Int) = secs.take(k).sumOf { it.size }

    data class Moved<T>(val apps: List<T>, val secs: List<Sec>)

    /**
     * The app at [index] goes to the end of section [to]. The section grows (it wraps onto another row) and no
     * other app moves. Apps in no section never move. Returns null when nothing would change, or when section [to]
     * already holds [max] apps (a full section refuses the drop).
     */
    fun <T> moveToSection(apps: List<T>, secs: List<Sec>, index: Int, to: Int, max: Int = Int.MAX_VALUE): Moved<T>? {
        val total = secs.sumOf { it.size }
        if (index < 0) return null
        val from = placeOf(secs, index)?.first ?: return null
        if (to !in secs.indices || to == from || total > apps.size) return null
        if (secs[to].size >= max) return null
        val groups = secs.indices.map { k -> apps.subList(startOf(secs, k), startOf(secs, k) + secs[k].size).toMutableList() }
        val app = groups[from].removeAt(index - startOf(secs, from))
        groups[to].add(app)
        val names = secs.map { it.name }
        // An emptied section stays until the person deletes it.
        val next = groups.indices.map { Sec(names[it], groups[it].size) }
        return Moved(groups.flatten() + apps.drop(total), next)
    }

    /**
     * An app that no section holds (it sits on the grid pages after the sections) joins the end of section [to].
     * Nothing else moves. Null when the app is in a section already, [to] is not a section, or [to] is full.
     */
    fun <T> adopt(apps: List<T>, secs: List<Sec>, index: Int, to: Int, max: Int = Int.MAX_VALUE): Moved<T>? {
        val total = secs.sumOf { it.size }
        if (index < total || index !in apps.indices || to !in secs.indices || total > apps.size || secs[to].size >= max) return null
        val at = startOf(secs, to) + secs[to].size
        val order = apps.toMutableList().also { it.add(at, it.removeAt(index)) }
        return Moved(order, secs.mapIndexed { k, s -> if (k == to) s.copy(size = s.size + 1) else s })
    }

    /** The section whose header or row holds [y] (from the top of the first header), or null above the first or below the last. */
    fun bandAt(secs: List<Sec>, y: Float, header: Float, cell: Float, gap: Float): Int? {
        if (y < 0f || secs.isEmpty()) return null
        for (k in secs.indices) {
            val t = topOf(secs, k, header, cell, gap)
            if (y >= t && y < t + header + rowsOf(secs[k]) * cell) return k
        }
        return null
    }

    /** Where the section's row sits and where a point falls. All numbers in one unit. [y] is measured from the top of the first header. */
    fun slotAt(secs: List<Sec>, x: Float, y: Float, cellW: Float, header: Float, cell: Float, gap: Float, strict: Boolean): Int? {
        if (x < 0f || y < 0f || cellW <= 0f || secs.isEmpty()) return null
        var k = secs.lastIndex
        for (j in secs.indices) if (y < topOf(secs, j + 1, header, cell, gap)) { k = j; break }
        val inK = y - topOf(secs, k, header, cell, gap)
        val rows = rowsOf(secs[k])
        val inRow = inK >= header && inK < header + rows * cell
        if (strict && !inRow) return null
        val col = (x / cellW).toInt()
        if (col >= ROW) return null
        val c = ((inK - header) / cell).toInt().coerceIn(0, rows - 1) * ROW + col
        if (strict && c >= secs[k].size) return null
        if (secs[k].size == 0) return if (strict) null else startOf(secs, k)
        return startOf(secs, k) + c.coerceAtMost(secs[k].size - 1)
    }

    /** The one line, once, with Undo: shown the first time Sections is on. */
    fun shouldIntro(layout: HomeLayout, seen: Boolean, favourites: Boolean) = layout == HomeLayout.SECTIONS && !seen && favourites

    /** Undo of the intro: the look goes back to Grid. Nothing else is touched, so the saved order stays as it is. */
    fun undoIntro(look: LookPrefs) = look.copy(layout = HomeLayout.GRID)
}
