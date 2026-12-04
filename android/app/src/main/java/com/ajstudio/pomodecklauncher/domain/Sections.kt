package com.ajstudio.pomodecklauncher.domain

/** One named group on the first home page: a name and how many apps (one row, at most [Sections.ROW]). */
data class Sec(val name: String, val size: Int)

/** Which layout the first home page uses. Grid is the classic rows of apps. Saved order is the same in both. */
enum class HomeLayout { SECTIONS, GRID }

/**
 * Pure rules for the Sections layout. Sections are consecutive runs of the saved home order: the first
 * run is section one, and so on, so a layout switch never reorders anything. Only moving an app
 * between sections (or dragging it in edit mode) changes the saved order, and that is the person's own move.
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

    private fun nameAt(i: Int) = NAMES.getOrElse(i) { NAMES.last() }

    /** First time: [count] apps in rows of four, named Daily, Work, More. */
    fun seed(count: Int): List<Sec> =
        (0 until ((count.coerceAtLeast(0) + ROW - 1) / ROW).coerceAtMost(MAX_SECTIONS)).map { i ->
            Sec(nameAt(i), minOf(ROW, count - i * ROW))
        }

    /** Make [stored] describe exactly [count] apps: sizes 1 to 4, no more than three sections, nothing left over. */
    fun fit(stored: List<Sec>, count: Int): List<Sec> {
        if (count <= 0) return emptyList()
        val out = ArrayList<Sec>()
        var left = count
        for (s in stored) {
            if (out.size >= MAX_SECTIONS) break
            val n = minOf(s.size.coerceIn(0, ROW), left)
            out += Sec(cleanName(s.name, out.size), n); left -= n
        }
        // Apps that no section holds (new ones, or those of a deleted section) wait in an Unsorted row.
        // They never join a section the person made. The very first time the rows are Daily, Work, More.
        val first = stored.isEmpty()
        if (left > 0 && !first) {
            val last = out.lastOrNull()
            if (last != null && last.name == UNSORTED && last.size < ROW) {
                val add = minOf(ROW - last.size, left)
                out[out.lastIndex] = last.copy(size = last.size + add); left -= add
            }
        }
        while (left > 0 && out.size < MAX_SECTIONS) {
            val n = minOf(ROW, left)
            out += Sec(if (first) nameAt(out.size) else UNSORTED, n); left -= n
        }
        return out
    }

    /** A new empty section at the end, or null when the name is empty or there is no room for another row ([room] rows fit). */
    fun create(secs: List<Sec>, raw: String, room: Int): List<Sec>? {
        val name = trimName(raw)
        if (name.isEmpty() || secs.size >= minOf(room, MAX_SECTIONS)) return null
        return secs + Sec(name, 0)
    }

    /** Remove section [k]. Its apps go to the end of the placed apps (an Unsorted row), in the same order; none is lost. */
    fun <T> delete(apps: List<T>, secs: List<Sec>, k: Int): Moved<T>? {
        if (k !in secs.indices) return null
        val total = secs.sumOf { it.size }
        if (total > apps.size) return null
        val s = startOf(secs, k)
        val gone = apps.subList(s, s + secs[k].size)
        val kept = apps.subList(0, total).filterIndexed { i, _ -> i < s || i >= s + secs[k].size }
        val order = kept + gone + apps.drop(total)
        return Moved(order, fit(secs.filterIndexed { i, _ -> i != k }, total))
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

    /** Several apps into section [to], one after the other. Apps not on page one are skipped. Null when nothing moved. */
    fun <T> moveMany(apps: List<T>, secs: List<Sec>, picks: List<T>, to: Int): Moved<T>? {
        var cur = Moved(apps, secs); var any = false
        for (p in picks) {
            val i = cur.apps.indexOf(p)
            cur = moveToSection(cur.apps, cur.secs, i, to)?.also { any = true } ?: cur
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

    /** The section and column of the app at [index] on page one, or null past the last section. */
    fun placeOf(secs: List<Sec>, index: Int): Pair<Int, Int>? {
        var start = 0
        secs.forEachIndexed { k, s -> if (index < start + s.size) return k to (index - start); start += s.size }
        return null
    }

    /** Index of the first app of section [k]. */
    fun startOf(secs: List<Sec>, k: Int) = secs.take(k).sumOf { it.size }

    data class Moved<T>(val apps: List<T>, val secs: List<Sec>)

    /**
     * The app at [index] goes to the end of section [to]. A full section swaps its last app back instead,
     * so every section keeps one row. Apps past page one never move. Returns null when nothing would change.
     */
    fun <T> moveToSection(apps: List<T>, secs: List<Sec>, index: Int, to: Int): Moved<T>? {
        val total = secs.sumOf { it.size }
        if (index < 0) return null
        val from = placeOf(secs, index)?.first ?: return null
        if (to !in secs.indices || to == from || total > apps.size) return null
        val groups = secs.indices.map { k -> apps.subList(startOf(secs, k), startOf(secs, k) + secs[k].size).toMutableList() }
        val app = groups[from].removeAt(index - startOf(secs, from))
        if (groups[to].size >= ROW) groups[from].add(groups[to].removeAt(groups[to].lastIndex))
        groups[to].add(app)
        val names = secs.map { it.name }
        // An emptied section stays until the person deletes it.
        val next = groups.indices.map { Sec(names[it], groups[it].size) }
        return Moved(groups.flatten() + apps.drop(total), next)
    }

    /** The section whose header or row holds [y] (from the top of the first header), or null above the first or below the last. */
    fun bandAt(secs: List<Sec>, y: Float, header: Float, cell: Float, gap: Float): Int? {
        if (y < 0f || secs.isEmpty()) return null
        val stride = header + cell + gap
        val k = (y / stride).toInt()
        return if (k in secs.indices && y - k * stride < header + cell) k else null
    }

    /** Where the section's row sits and where a point falls. All numbers in one unit. [y] is measured from the top of the first header. */
    fun slotAt(secs: List<Sec>, x: Float, y: Float, cellW: Float, header: Float, cell: Float, gap: Float, strict: Boolean): Int? {
        if (x < 0f || y < 0f || cellW <= 0f || secs.isEmpty()) return null
        val stride = header + cell + gap
        val k = (y / stride).toInt().coerceAtMost(secs.lastIndex)
        val inK = y - k * stride
        val inRow = inK >= header && inK < header + cell
        if (strict && !inRow) return null
        val col = (x / cellW).toInt()
        if (col >= ROW || (strict && col >= secs[k].size)) return null
        if (secs[k].size == 0) return if (strict) null else startOf(secs, k)
        return startOf(secs, k) + col.coerceAtMost(secs[k].size - 1)
    }

    /** The one line, once, with Undo: shown the first time Sections is on. */
    fun shouldIntro(layout: HomeLayout, seen: Boolean, favourites: Boolean) = layout == HomeLayout.SECTIONS && !seen && favourites

    /** Undo of the intro: the look goes back to Grid. Nothing else is touched, so the saved order stays as it is. */
    fun undoIntro(look: LookPrefs) = look.copy(layout = HomeLayout.GRID)
}
