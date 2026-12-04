package com.ajstudio.pomodecklauncher.domain

import com.ajstudio.pomodecklauncher.data.HauntRoam
import com.ajstudio.pomodecklauncher.home.Reorder
import com.ajstudio.pomodecklauncher.home.Reorder.Caps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sections cut into home pages by height: no page scrolls, a section never splits, none is taller than a page. */
class SectionsPagesTest {
    // The real sizes in dp: header 40, cell 108, gap 36, footer 8. Page one has 440 under the clock, a later page 700.
    private val room = Sections.Room(first = 440f, rest = 700f, header = 40f, cell = 108f, gap = 36f, footer = 8f)
    private fun four(n: Int) = List(n) { Sec("S$it", 4) }

    @Test fun pagesAreCutByHeight() {
        // One row section: 40 + 108 = 148 tall. Page one fits two (148 + 36 + 148 + 8 = 340), a later page three (524).
        assertEquals(listOf(listOf(0, 1), listOf(2, 3, 4), listOf(5)), Sections.cut(four(6), room))
        assertEquals(emptyList<List<Int>>(), Sections.cut(emptyList(), room))
        // A two row section is taller, so the next one moves on.
        val mixed = listOf(Sec("A", 8), Sec("B", 4), Sec("C", 4))
        assertEquals(listOf(listOf(0), listOf(1, 2)), Sections.cut(mixed, room))
        // Every page fits: each page's height is never more than its room.
        val many = listOf(Sec("A", 9), Sec("B", 1), Sec("C", 12), Sec("D", 4), Sec("E", 0), Sec("F", 7), Sec("G", 3), Sec("H", 5))
        Sections.cut(many, room).forEachIndexed { p, ks ->
            val h = Sections.height(ks.map { many[it] }, room.header, room.cell, room.gap) + room.footer
            assertTrue("page $p is $h tall", h <= if (p == 0) room.first else room.rest)
        }
        // Whole sections, in order, each exactly once.
        assertEquals(many.indices.toList(), Sections.cut(many, room).flatten())
    }

    @Test fun aNewSectionLandsOnTheNextPageWithRoom() {
        val secs = four(3)
        assertEquals(listOf(listOf(0, 1), listOf(2)), Sections.cut(secs, room))
        val apps = (0 until 14).map { "a$it" }
        val r = Sections.createWith(apps, secs, "New", listOf("a12", "a13"), Sections.maxSize(room))!!
        val plan = Sections.Plan(r.secs, Sections.cut(r.secs, room), Sections.maxSize(room))
        assertEquals(1, plan.pageOfSection(3))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3)), plan.pages)
        assertEquals(listOf(8, 6), plan.lead)
    }

    @Test fun aNewPageWhenNoPageHasRoom() {
        val secs = four(5)
        assertEquals(2, Sections.cut(secs, room).size)
        val apps = (0 until 22).map { "a$it" }
        val r = Sections.createWith(apps, secs, "New", listOf("a20", "a21"), Sections.maxSize(room))!!
        val pages = Sections.cut(r.secs, room)
        assertEquals(listOf(listOf(0, 1), listOf(2, 3, 4), listOf(5)), pages)
        // Only the picked apps moved: the sections before it hold the same apps.
        assertEquals(apps.take(20), r.apps.take(20))
    }

    @Test fun noSectionIsTallerThanAPage() {
        // (700 - 40 - 8) / 108 = 6 rows, four apps a row.
        val max = Sections.maxSize(room)
        assertEquals(24, max)
        // An old saved section too big for a page is split into pieces with the same name, in order.
        assertEquals(listOf(Sec("Big", 24), Sec("Big", 6)), Sections.fit(listOf(Sec("Big", 30)), 30, max))
        assertEquals(listOf(Sec("Mine", 2), Sec("Unsorted", 24), Sec("Unsorted", 4)), Sections.fit(listOf(Sec("Mine", 2)), 30, max))
        val apps = (0 until 40).map { "a$it" }
        // More picks than fit: the first 24 in home order go in, the rest stay where they were.
        val r = Sections.createWith(apps, listOf(Sec("Daily", 4)), "All", apps.drop(4).take(30), max)!!
        assertEquals(Sec("All", 24), r.secs.last())
        assertEquals(apps.drop(28), r.apps.drop(28))
        // A full section refuses a drop, from another section or from the grid pages.
        val full = listOf(Sec("Daily", 4), Sec("Full", 24))
        assertNull(Sections.moveToSection(apps, full, 0, 1, max))
        assertNull(Sections.adopt(apps, full, 30, 1, max))
        // Room left: a grid app joins at the end of the section, nothing else moves.
        val ok = Sections.adopt(apps, listOf(Sec("Daily", 4), Sec("Work", 2)), 10, 0, max)!!
        assertEquals(listOf(Sec("Daily", 5), Sec("Work", 2)), ok.secs)
        assertEquals(listOf("a0", "a1", "a2", "a3", "a10", "a4", "a5", "a6"), ok.apps.take(8))
        assertEquals(apps.size, ok.apps.size)
        // A section that fills a whole page does not fit under the clock: page one has none, it goes to page two.
        val plan = Sections.plan(listOf(Sec("Big", 24)), 24, room)
        assertEquals(listOf(emptyList(), listOf(0)), plan.pages)
        assertEquals(listOf(0, 24), plan.lead)
    }

    @Test fun pageStartAndPageOfWithLeadPages() {
        val caps = Caps(first = 14, rest = 20, lead = listOf(8, 6), secMax = 24)
        val list = (0 until 40).toList()
        assertEquals(listOf(8, 6, 20, 6), Reorder.pages(list, caps).map { it.size })
        assertEquals(listOf(0, 8, 14, 34), (0..3).map { Reorder.pageStart(it, caps) })
        assertEquals(0, Reorder.pageOf(7, caps))
        assertEquals(1, Reorder.pageOf(8, caps))
        assertEquals(1, Reorder.pageOf(13, caps))
        assertEquals(2, Reorder.pageOf(14, caps))
        assertEquals(2, Reorder.pageOf(33, caps))
        assertEquals(3, Reorder.pageOf(34, caps))
        // Every index sits on the page that holds it.
        Reorder.pages(list, caps).forEachIndexed { p, items -> items.forEach { assertEquals(p, Reorder.pageOf(it, caps)) } }
        assertEquals(6, Reorder.capOf(1, caps))
        assertEquals(20, Reorder.capOf(5, caps))
        // A drop past the end of a section page stays on it.
        assertEquals(13, Reorder.indexFor(1, 10, caps, 40))
        // A page that holds only empty sections is still a page.
        val empty = Caps(first = 4, rest = 20, lead = listOf(4, 0))
        assertEquals(listOf(4, 0, 6), Reorder.pages((0 until 10).toList(), empty).map { it.size })
        assertEquals(2, Reorder.pageOf(4, empty))
    }

    @Test fun gridCapsAreUnchanged() {
        val caps = Caps(first = 4, rest = 6)
        val list = (0 until 23).toList()
        assertEquals(listOf(4, 6, 6, 6, 1), Reorder.pages(list, caps).map { it.size })
        for (p in 0..5) assertEquals(if (p == 0) 0 else 4 + (p - 1) * 6, Reorder.pageStart(p, caps))
        for (i in 0 until 40) assertEquals(if (i < 4) 0 else 1 + (i - 4) / 6, Reorder.pageOf(i, caps))
        assertEquals(4, Reorder.capOf(0, caps))
        assertEquals(6, Reorder.capOf(3, caps))
        assertEquals(listOf(emptyList<Int>()), Reorder.pages(emptyList<Int>(), caps))
    }

    @Test fun savedCapsKeepTheSectionPages() {
        val c = Caps(first = 14, rest = 20, lead = listOf(8, 6), secMax = 24)
        assertEquals(c.copy(rows = 3), HauntRoam.decodeCaps(HauntRoam.encodeCaps(c)))
        assertEquals(Caps(12, 20), HauntRoam.decodeCaps("12,20"))
        assertEquals("12,20", HauntRoam.encodeCaps(Caps(12, 20)))
        assertNull(HauntRoam.decodeCaps("12,0"))
        assertNull(HauntRoam.decodeCaps("x,20"))
        assertNull(HauntRoam.decodeCaps(null))
    }

    @Test fun hauntRunsStayInTheirSectionOnEveryPage() {
        val stored = listOf(Sec("A", 6), Sec("B", 4), Sec("C", 9), Sec("D", 1), Sec("E", 12), Sec("F", 3), Sec("G", 7))
        val count = stored.sumOf { it.size }
        val plan = Sections.plan(stored, count, room)
        assertTrue("sections must reach later pages", plan.pages.size >= 3)
        val caps = Caps(first = count, rest = 20, lead = plan.lead, secMax = plan.max)
        val size = count + 30
        for (k in plan.secs.indices) {
            val within = Sections.rangeOf(plan.secs, k) ?: continue
            // The whole section is on one page.
            assertEquals(1, within.map { Reorder.pageOf(it, caps) }.toSet().size)
            assertEquals(plan.pageOfSection(k), Reorder.pageOf(within.first, caps))
            for (from in within) repeat(40) { seed ->
                val p = HauntMove.plan(size, from, caps, kotlin.random.Random(seed * 31 + from), within)
                if (within.count() == 1) assertNull(p)
                else assertTrue("section $k from $from", (listOf(p!!.to) + p.peeks).all { it in within })
            }
        }
        // Grid pages after the sections still roam inside their own page.
        val g = count + 5
        repeat(50) { seed ->
            val p = HauntMove.plan(size, g, caps, kotlin.random.Random(seed))!!
            assertTrue((listOf(p.to) + p.peeks).all { it >= count && Reorder.pageOf(it, caps) == Reorder.pageOf(g, caps) })
        }
    }
}
