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
        assertEquals("Not opened in a long time", Graveyard.lastOpenedText(0L) { "x" })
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

    @Test fun mouthShapesAreOpenOnlyForSpeechSounds() {
        assertEquals(0f, com.ajstudio.pomodecklauncher.ui.PumpkinMouth.shape(Visemes.REST).first, 0f)
        assertTrue(com.ajstudio.pomodecklauncher.ui.PumpkinMouth.shape(Visemes.AAH).first > com.ajstudio.pomodecklauncher.ui.PumpkinMouth.shape(Visemes.SSS).first)
    }
}
