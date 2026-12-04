package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionsTest {
    private val apps = ('a'..'l').map { it.toString() }

    @Test fun seedsFromOrderInRowsOfFour() {
        assertEquals(listOf(Sec("Daily", 4), Sec("Work", 4)), Sections.seed(8))
        assertEquals(listOf(Sec("Daily", 4), Sec("Work", 2)), Sections.seed(6))
        assertEquals(emptyList<Sec>(), Sections.seed(0))
        assertEquals(3, Sections.seed(12).size)
    }

    @Test fun capIsClampedAndLimitedByWhatFits() {
        assertEquals(8, Sections.cap(8, 3))
        assertEquals(4, Sections.cap(8, 1))
        assertEquals(8, Sections.cap(20, 2))
        assertEquals(12, Sections.cap(12, 3))
        assertEquals(4, Sections.cap(1, 3))
        assertEquals(4, Sections.clampCap(-3))
    }

    @Test fun fitKeepsOneRowAndCoversEveryApp() {
        // A section keeps every app it holds (it wraps onto more rows); later sections get what is left.
        assertEquals(listOf(Sec("Daily", 7), Sec("Work", 0)), Sections.fit(listOf(Sec("Daily", 9), Sec("Work", 9)), 7))
        assertEquals(listOf(Sec("Daily", 6), Sec("Work", 3)), Sections.fit(listOf(Sec("Daily", 6), Sec("Work", 3)), 9))
        // New apps all wait in one Unsorted section, which also grows.
        assertEquals(listOf(Sec("Daily", 2), Sec("Unsorted", 7)), Sections.fit(listOf(Sec("Daily", 2)), 9))
        // At the section limit the last section takes the rest, so nothing is dropped.
        val eight = (1..8).map { Sec("S$it", 1) }
        assertEquals(12, Sections.fit(eight, 12).sumOf { it.size })
        assertEquals(5, Sections.fit(eight, 12).last().size)
        assertEquals(listOf(Sec("Daily", 4), Sec("Unsorted", 1)), Sections.fit(listOf(Sec("Daily", 4)), 5))
        assertEquals(listOf(Sec("Mine", 2), Sec("Unsorted", 2)), Sections.fit(listOf(Sec("Mine", 2)), 4))
        assertEquals(8, Sections.fit(emptyList(), 8).sumOf { it.size })
        assertEquals(12, Sections.fit(Sections.seed(4), 12).sumOf { it.size })
    }

    @Test fun renameKeepsNamesPlainAndShort() {
        val s = Sections.seed(8)
        assertEquals("Home", Sections.rename(s, 0, "  Home ")[0].name)
        assertEquals(s, Sections.rename(s, 0, "   "))
        assertEquals(Sections.MAX_NAME, Sections.rename(s, 1, "x".repeat(40))[1].name.length)
        assertEquals(s, Sections.decode(Sections.encode(s)))
        assertEquals(s, Sections.rename(s, 9, "no"))
    }

    @Test fun moveBetweenSectionsKeepsTheSetAndOtherOrder() {
        val secs = Sections.seed(6)
        val m = Sections.moveToSection(apps, secs, 1, 1)!!
        assertEquals(apps.toSet(), m.apps.toSet())
        assertEquals(listOf(Sec("Daily", 3), Sec("Work", 3)), m.secs)
        assertEquals(listOf("a", "c", "d", "e", "f", "b"), m.apps.take(6))
        assertEquals(apps.drop(6), m.apps.drop(6))
    }

    @Test fun moveIntoAFullSectionGrowsAndNeverSwaps() {
        val m = Sections.moveToSection(apps, Sections.seed(8), 0, 1)!!
        assertEquals(listOf(3, 5), m.secs.map { it.size })
        assertEquals(listOf("b", "c", "d", "e", "f", "g", "h", "a"), m.apps.take(8))
        assertEquals(apps.drop(8), m.apps.drop(8))
        assertEquals(2, Sections.rowsOf(m.secs[1]))
        // A sixth and seventh app keep growing it; no app ever leaves Work on its own.
        val m2 = Sections.moveToSection(m.apps, m.secs, 0, 1)!!
        val m3 = Sections.moveToSection(m2.apps, m2.secs, 0, 1)!!
        assertEquals(listOf(1, 7), m3.secs.map { it.size })
        assertEquals(listOf("e", "f", "g", "h", "a", "b", "c"), m3.apps.subList(1, 8))
        assertEquals(apps.toSet(), m3.apps.toSet())
    }

    @Test fun multiRowGeometry() {
        // Daily 6 (two rows), Work 2 (one row). header 28, cell 108, gap 32.
        val secs = listOf(Sec("Daily", 6), Sec("Work", 2))
        assertEquals(0f, Sections.topOf(secs, 0, 28f, 108f, 32f))
        assertEquals(28f + 216f + 32f, Sections.topOf(secs, 1, 28f, 108f, 32f))
        assertEquals(276f + 28f + 108f, Sections.height(secs, 28f, 108f, 32f))
        assertEquals(Sections.Cell(0, 1, 1), Sections.cellOf(secs, 5))
        assertEquals(Sections.Cell(1, 0, 1), Sections.cellOf(secs, 7))
        assertEquals(2, Sections.rowBase(secs, 1))
        // Second row of Daily, second column: index 5.
        assertEquals(5, Sections.slotAt(secs, 100f, 28f + 108f + 10f, 90f, 28f, 108f, 32f, true))
        // Empty third cell of Daily's second row.
        assertNull(Sections.slotAt(secs, 200f, 28f + 108f + 10f, 90f, 28f, 108f, 32f, true))
        // Work's row.
        assertEquals(7, Sections.slotAt(secs, 100f, 276f + 28f + 10f, 90f, 28f, 108f, 32f, true))
        assertEquals(0, Sections.bandAt(secs, 200f, 28f, 108f, 32f))
        assertNull(Sections.bandAt(secs, 260f, 28f, 108f, 32f))
        assertEquals(1, Sections.bandAt(secs, 300f, 28f, 108f, 32f))
        assertEquals(0..5, Sections.rangeOf(secs, 0))
        assertEquals(6..7, Sections.rangeOf(secs, 1))
        assertNull(Sections.rangeOf(listOf(Sec("A", 0)), 0))
    }

    @Test fun hauntRunStaysInItsSection() {
        val caps = com.ajstudio.pomodecklauncher.home.Reorder.Caps(12, 20)
        val within = 4..9
        repeat(200) { seed ->
            val p = HauntMove.plan(30, 6, caps, kotlin.random.Random(seed), within)!!
            assertTrue((listOf(p.to) + p.peeks).all { it in within })
        }
        // Alone in its section: it has nowhere to go and stays put.
        assertNull(HauntMove.plan(30, 3, caps, kotlin.random.Random(1), 3..3))
    }

    @Test fun movingTheLastAppOutKeepsTheEmptySection() {
        val solo = Sections.moveToSection(apps, listOf(Sec("Daily", 3), Sec("Work", 1)), 3, 0)!!
        assertEquals(listOf(Sec("Daily", 4), Sec("Work", 0)), solo.secs)
        assertEquals(apps, solo.apps)
        val full = Sections.moveToSection(apps, listOf(Sec("Daily", 4), Sec("Work", 1)), 4, 0)!!
        assertEquals(listOf(5, 0), full.secs.map { it.size })
        assertEquals(apps, full.apps)
    }

    @Test fun createTrimsRefusesEmptyAndNeedsRoom() {
        val s = Sections.seed(8)
        assertEquals(listOf(Sec("Daily", 4), Sec("Work", 4), Sec("Play", 0)), Sections.create(s, "  Play ", 3))
        assertNull(Sections.create(s, "   ", 3))
        assertNull(Sections.create(s, "Play", 2))
        assertEquals(Sections.MAX_NAME, Sections.create(s, "x".repeat(40), 3)!!.last().name.length)
        // The same name twice is allowed.
        assertEquals("Daily", Sections.create(s, "Daily", 3)!!.last().name)
    }

    @Test fun manySectionsAreAllowed() {
        var s: List<Sec> = Sections.seed(4)
        for (i in 1..7) s = Sections.create(s, "S$i", 8)!!
        assertEquals(8, s.size)
        assertNull(Sections.create(s, "Nine", 20))
        assertEquals(s, Sections.decode(Sections.encode(s)))
    }

    @Test fun dropIntoAnEmptySection() {
        val secs = listOf(Sec("Daily", 4), Sec("Work", 4), Sec("Play", 0))
        val m = Sections.moveToSection(apps, secs, 1, 2)!!
        assertEquals(listOf(4 - 1, 4, 1), m.secs.map { it.size })
        assertEquals("b", m.apps[7])
        assertEquals(apps.toSet(), m.apps.toSet())
    }

    @Test fun deleteReturnsTheAppsToUnsortedAndLosesNone() {
        val secs = listOf(Sec("Daily", 4), Sec("Work", 4))
        val d = Sections.delete(apps, secs, 0)!!
        assertEquals(apps.toSet(), d.apps.toSet())
        assertEquals(listOf(Sec("Work", 4), Sec("Unsorted", 4)), d.secs)
        assertEquals(listOf("e", "f", "g", "h", "a", "b", "c", "d"), d.apps.take(8))
        assertEquals(apps.drop(8), d.apps.drop(8))
        val last = Sections.delete(apps, secs, 1)!!
        assertEquals(apps, last.apps)
        assertEquals(listOf(Sec("Daily", 4), Sec("Unsorted", 4)), last.secs)
        assertNull(Sections.delete(apps, secs, 5))
        val empty = Sections.delete(apps, listOf(Sec("Daily", 8 - 4), Sec("Work", 4), Sec("Play", 0)), 2)!!
        assertEquals(apps, empty.apps)
        assertEquals(listOf(Sec("Daily", 4), Sec("Work", 4)), empty.secs)
    }

    @Test fun deletedAppsJoinAnExistingUnsortedRow() {
        val secs = listOf(Sec("Daily", 2), Sec("Work", 2), Sec("Unsorted", 2))
        val d = Sections.delete(apps, secs, 0)!!
        assertEquals(listOf(Sec("Work", 2), Sec("Unsorted", 4)), d.secs)
    }

    @Test fun reorderCarriesTheApps() {
        val secs = listOf(Sec("Daily", 2), Sec("Work", 2), Sec("Play", 1))
        val m = Sections.moveTo(apps, secs, 2, 0)!!
        assertEquals(listOf("Play", "Daily", "Work"), m.secs.map { it.name })
        assertEquals(listOf("e", "a", "b", "c", "d"), m.apps.take(5))
        assertEquals(apps.drop(5), m.apps.drop(5))
        val down = Sections.move(apps, secs, 0, 1)!!
        assertEquals(listOf("c", "d", "a", "b", "e"), down.apps.take(5))
        assertNull(Sections.move(apps, secs, 0, -1))
        assertNull(Sections.move(apps, secs, 2, 1))
    }

    @Test fun moveManyPutsEachNamedAppIn() {
        val secs = listOf(Sec("Daily", 4), Sec("Work", 4), Sec("Play", 0))
        val m = Sections.moveMany(apps, secs, listOf("a", "h"), 2)!!
        assertEquals(listOf(3, 3, 2), m.secs.map { it.size })
        assertEquals(apps.toSet(), m.apps.toSet())
        assertNull(Sections.moveMany(apps, secs, listOf("z"), 2))
    }

    @Test fun bandAtFindsTheSectionUnderTheFinger() {
        val secs = listOf(Sec("Daily", 4), Sec("Work", 4))
        assertEquals(0, Sections.bandAt(secs, 100f, 28f, 108f, 32f))
        assertNull(Sections.bandAt(secs, 150f, 28f, 108f, 32f))
        assertEquals(1, Sections.bandAt(secs, 200f, 28f, 108f, 32f))
        assertNull(Sections.bandAt(secs, 400f, 28f, 108f, 32f))
    }

    @Test fun badMovesChangeNothing() {
        val secs = Sections.seed(8)
        assertNull(Sections.moveToSection(apps, secs, 1, 0))
        assertNull(Sections.moveToSection(apps, secs, 1, 5))
        assertNull(Sections.moveToSection(apps, secs, 10, 0))
    }

    @Test fun placeAndSlotAgree() {
        val secs = listOf(Sec("Daily", 4), Sec("Work", 2))
        assertEquals(1 to 1, Sections.placeOf(secs, 5))
        assertNull(Sections.placeOf(secs, 6))
        // header 28, cell 108, gap 32: second row starts at 168 + 28.
        assertEquals(5, Sections.slotAt(secs, 100f, 200f, 90f, 28f, 108f, 32f, true))
        assertNull(Sections.slotAt(secs, 100f, 170f, 90f, 28f, 108f, 32f, true))
        assertNotNull(Sections.slotAt(secs, 100f, 170f, 90f, 28f, 108f, 32f, false))
        assertNull(Sections.slotAt(secs, 300f, 200f, 90f, 28f, 108f, 32f, true))
    }

    @Test fun fittingNeedsRoomForEachSection() {
        assertEquals(1, Sections.fitting(100f, 28f, 108f, 32f, 44f))
        assertEquals(2, Sections.fitting(352f, 28f, 108f, 32f, 44f))
        assertEquals(3, Sections.fitting(600f, 28f, 108f, 32f, 44f))
    }

    @Test fun layoutSwitchAndUndoTouchOnlyTheLook() {
        val saved = mutableMapOf<String, String>()
        val look = LookPrefs.from { null }
        assertEquals(HomeLayout.SECTIONS, look.layout)
        assertEquals(8, look.sectionCap)
        assertTrue(Sections.shouldIntro(look.layout, false, true))
        assertTrue(!Sections.shouldIntro(look.layout, true, true))
        val back = Sections.undoIntro(look)
        back.toMap().forEach { (k, v) -> saved[k] = v }
        assertEquals(HomeLayout.GRID, LookPrefs.from(saved::get).layout)
        // Nothing but look keys is written, so the saved app order and sections are untouched.
        assertTrue(saved.keys.all { it.startsWith("look.") })
        assertEquals(look.copy(layout = HomeLayout.GRID), LookPrefs.from(saved::get))
    }
}
