package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionsCreateTest {
    private val apps = listOf("a", "b", "c", "d", "e", "f", "g", "h", "i", "j")
    private val secs = listOf(Sec("Daily", 4), Sec("Work", 4))

    @Test fun `picked apps leave their sections and form the new one, nothing lost`() {
        val r = Sections.createWith(apps, secs, "Fun", listOf("b", "f"))!!
        assertEquals(listOf("a", "c", "d", "e", "g", "h", "b", "f", "i", "j"), r.apps)
        assertEquals(listOf(Sec("Daily", 3), Sec("Work", 3), Sec("Fun", 2)), r.secs)
        assertEquals(apps.sorted(), r.apps.sorted())
    }

    @Test fun `apps from later pages can join a new section and page one grows`() {
        val r = Sections.createWith(apps, secs, "Later", listOf("i", "j", "a"))!!
        assertEquals(listOf("b", "c", "d", "e", "f", "g", "h", "a", "i", "j"), r.apps)
        assertEquals(10, r.secs.sumOf { it.size })
        assertEquals(Sec("Later", 3), r.secs.last())
    }

    @Test fun `no room limit below eight sections, empty names refused`() {
        val many = (1..7).map { Sec("S$it", 1) }
        val r = Sections.createWith(apps, many, "Eighth", listOf("h", "i"))
        assertEquals(8, r!!.secs.size)
        assertNull(Sections.createWith(apps, many + Sec("S8", 1), "Ninth", listOf("i", "j")))
        assertNull(Sections.createWith(apps, secs, "   ", listOf("a", "b")))
    }
}
