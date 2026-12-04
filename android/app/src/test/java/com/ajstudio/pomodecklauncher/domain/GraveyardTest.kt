package com.ajstudio.pomodecklauncher.domain

import com.ajstudio.pomodecklauncher.domain.Graveyard.WorldMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraveyardTest {
    private val day = Graveyard.DAY_MS
    private val now = 1_000L * day

    @Test fun noGravesUntilHistoryIsLongEnough() {
        assertFalse(Graveyard.historyLongEnough(now - 3 * day, now)) // a new phone: every app would look unused
        assertTrue(Graveyard.historyLongEnough(now - 21 * day, now))
        assertTrue(Graveyard.historyLongEnough(now - 300 * day, now))
    }

    @Test fun sizeTextReadsPlainly() {
        assertNull(Graveyard.sizeText(-1))
        assertEquals("1 KB", Graveyard.sizeText(10))
        assertEquals("840 KB", Graveyard.sizeText(840_000))
        assertEquals("212 MB", Graveyard.sizeText(212_400_000))
        assertEquals("1.4 GB", Graveyard.sizeText(1_400_000_000))
    }

    @Test fun summaryCountsAppsAndAddsKnownSizes() {
        val a = Graveyard.Grave("a", "A", 0, 200_000_000)
        val b = Graveyard.Grave("b", "B", 0, -1)
        val c = Graveyard.Grave("c", "C", 0, 1_000_000_000)
        assertEquals("1 app rests here.", Graveyard.summary(listOf(b)))
        assertEquals("3 apps rest here, taking 1.2 GB.", Graveyard.summary(listOf(a, b, c)))
    }

    @Test fun towerFlashIsRareAndRepeatable() {
        val samples = (0 until 2000).map { Graveyard.towerFlash(it * 0.05f) }
        assertEquals(samples, (0 until 2000).map { Graveyard.towerFlash(it * 0.05f) })
        assertTrue(samples.all { it in 0f..1f })
        val bright = samples.count { it > 0.6f }
        assertTrue("flashes now and then, not all the time: $bright", bright in 20..400)
    }

    @Test fun usedWithinTwentyOneDaysIsNotUnused() {
        assertFalse(Graveyard.isUnused(now - 20 * day, now - 200 * day, now))
        assertFalse(Graveyard.isUnused(now - 21 * day, now - 200 * day, now)) // exactly on the line is still alive
    }

    @Test fun unusedAfterTwentyOneDays() {
        assertTrue(Graveyard.isUnused(now - 21 * day - 1, now - 200 * day, now))
        assertTrue(Graveyard.isUnused(now - 90 * day, now - 200 * day, now))
    }

    @Test fun noOpenFoundIsUnusedWhenInstalledLongAgo() {
        assertTrue(Graveyard.isUnused(0L, now - 100 * day, now))
    }

    @Test fun recentInstallIsNeverUnused() {
        assertFalse(Graveyard.isUnused(0L, now - 3 * day, now))
    }

    @Test fun broughtBackAppStaysOut() {
        assertFalse(Graveyard.isUnused(now - 90 * day, now - 200 * day, now, kept = true))
    }

    @Test fun themeOffGivesPlainHome() {
        assertEquals(WorldMode.OFF, Graveyard.worldMode(themeOn = false, reducedMotion = false))
        assertEquals(WorldMode.OFF, Graveyard.worldMode(themeOn = false, reducedMotion = true))
    }

    @Test fun reducedMotionGivesOneStillFrame() {
        assertEquals(WorldMode.STILL, Graveyard.worldMode(themeOn = true, reducedMotion = true))
        assertEquals(WorldMode.MOVING, Graveyard.worldMode(themeOn = true, reducedMotion = false))
    }

    @Test fun framesRunOnlyWhenMovingAndHomeVisible() {
        assertTrue(Graveyard.shouldAnimate(WorldMode.MOVING, homeVisible = true))
        assertFalse(Graveyard.shouldAnimate(WorldMode.MOVING, homeVisible = false))
        assertFalse(Graveyard.shouldAnimate(WorldMode.STILL, homeVisible = true))
        assertFalse(Graveyard.shouldAnimate(WorldMode.OFF, homeVisible = true))
    }

    @Test fun gravesAreOldestFirstWithUnknownFirst() {
        val s = Graveyard.sorted(listOf(
            Graveyard.Grave("b", "Bee", 50 * day), Graveyard.Grave("u", "Unknown", 0L), Graveyard.Grave("a", "Ant", 10 * day),
        ))
        assertEquals(listOf("u", "a", "b"), s.map { it.pkg })
    }

    @Test fun lastOpenedLine() {
        assertEquals("Last opened 3 March 2026", Graveyard.lastOpenedText(5L) { "3 March 2026" })
        assertEquals("Not opened this year", Graveyard.lastOpenedText(0L) { "x" })
        assertNull(Graveyard.daysSince(0L, now))
        assertEquals(30, Graveyard.daysSince(now - 30 * day, now))
    }

    @Test fun graveyardThemeIsOnByDefaultAndSurvivesSaving() {
        assertTrue(LookPrefs().graveyard)
        val off = LookPrefs(graveyard = false)
        val back = LookPrefs.from(off.toMap()::get)
        assertFalse(back.graveyard)
        assertTrue(LookPrefs.from { null }.graveyard)
    }

    @Test fun copyHasNoDashesOrArrows() {
        listOf(Graveyard.NO_ACCESS, Graveyard.EMPTY).forEach {
            assertFalse(it.contains('\u2014')); assertFalse(it.contains("->")); assertFalse(it.contains('\u2192'))
        }
    }
}
