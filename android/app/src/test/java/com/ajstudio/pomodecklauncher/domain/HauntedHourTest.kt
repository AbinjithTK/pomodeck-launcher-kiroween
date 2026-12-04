package com.ajstudio.pomodecklauncher.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HauntedHourTest {
    private val z = ZoneId.of("Asia/Kolkata")
    private fun at(d: Int, h: Int, m: Int = 0): Instant = LocalDateTime.of(2026, 12, d, h, m).atZone(z).toInstant()
    private val on = HauntedSettings(enabled = true)

    @Test fun defaultWindowIs2200To0500() {
        assertEquals(1320, on.startMinute); assertEquals(420, on.lengthMinutes)
        assertEquals("05:00", HauntedHour.endsAtText(on))
        assertFalse(HauntedSettings().enabled)
    }

    @Test fun sevenHoursIsTheMinimumAndTwelveTheMaximum() {
        assertEquals(420, HauntedHour.clampLength(60))
        assertEquals(420, HauntedHour.clampLength(419))
        assertEquals(720, HauntedHour.clampLength(2000))
        assertEquals(420, HauntedSettings(lengthMinutes = 30).fixed().lengthMinutes)
        val read = HauntedSettings.from(mapOf(HauntedHour.K_LEN to "100", HauntedHour.K_ON to "1")::get)
        assertEquals(420, read.lengthMinutes)
        assertEquals("420", HauntedSettings(lengthMinutes = 10).toMap()[HauntedHour.K_LEN])
    }

    @Test fun startSnapsToFifteenMinutesAndWrapsTheDay() {
        assertEquals(1335, HauntedHour.clampStart(1340))
        assertEquals(0, HauntedHour.clampStart(1440))
        assertEquals(1425, HauntedHour.clampStart(-10))
    }

    @Test fun windowCrossesMidnight() {
        assertFalse(HauntedHour.isActive(on, at(4, 21, 59), z))
        assertTrue(HauntedHour.isActive(on, at(4, 22, 0), z))
        assertTrue(HauntedHour.isActive(on, at(4, 23, 59), z))
        assertTrue(HauntedHour.isActive(on, at(5, 0, 1), z))
        assertTrue(HauntedHour.isActive(on, at(5, 4, 59), z))
        assertFalse(HauntedHour.isActive(on, at(5, 5, 0), z))
        assertFalse(HauntedHour.isActive(on, at(5, 12, 0), z))
    }

    @Test fun offIsNeverActive() {
        assertFalse(HauntedHour.isActive(on.copy(enabled = false), at(4, 23), z))
    }

    @Test fun anyStartAndLongerWindows() {
        val s = on.copy(startMinute = 20 * 60 + 15, lengthMinutes = 12 * 60)
        assertEquals("08:15", HauntedHour.endsAtText(s))
        assertTrue(HauntedHour.isActive(s, at(5, 8, 0), z))
        assertFalse(HauntedHour.isActive(s, at(5, 8, 15), z))
        val daytime = on.copy(startMinute = 9 * 60, lengthMinutes = 420)
        assertTrue(HauntedHour.isActive(daytime, at(4, 15, 59), z))
        assertFalse(HauntedHour.isActive(daytime, at(4, 16, 0), z))
    }

    @Test fun notTonightSkipsOnlyTheCurrentNight() {
        val tonight = at(4, 23, 30)
        val skipped = HauntedHour.skipTonight(on, tonight, z)
        assertFalse(HauntedHour.isActive(skipped, tonight, z))
        // Past midnight is still the same night.
        assertFalse(HauntedHour.isActive(skipped, at(5, 1, 0), z))
        // The next night haunts again.
        assertTrue(HauntedHour.isActive(skipped, at(5, 22, 30), z))
        assertTrue(skipped.enabled)
    }

    @Test fun skipOutsideTheHourChangesNothing() {
        assertEquals(on, HauntedHour.skipTonight(on, at(4, 12), z))
    }

    @Test fun intensityBuildsOverTwentyMinutes() {
        assertEquals(0f, HauntedHour.intensity(on, at(4, 21, 0), z), 0f)
        assertEquals(0f, HauntedHour.intensity(on, at(4, 22, 0), z), 0.001f)
        assertEquals(0.5f, HauntedHour.intensity(on, at(4, 22, 10), z), 0.001f)
        assertEquals(1f, HauntedHour.intensity(on, at(4, 22, 20), z), 0f)
        assertEquals(1f, HauntedHour.intensity(on, at(5, 3, 0), z), 0f)
    }

    @Test fun settingsRoundTrip() {
        val s = HauntedSettings(true, 23 * 60, 600, "2026-12-04")
        assertEquals(s, HauntedSettings.from(s.toMap()::get))
        assertEquals(HauntedSettings(), HauntedSettings.from { null })
    }

    @Test fun essentialsNeverHaunt() {
        for (l in listOf("Phone", "Messages", "Camera", "Clock", "Maps", "Settings", "PomoDeck")) assertTrue(l, HauntedHour.isEssential(l, "x.y"))
        assertTrue(HauntedHour.isEssential("Calls", "com.google.android.dialer"))
        assertTrue(HauntedHour.isEssential("Time", "com.google.android.deskclock"))
        assertFalse(HauntedHour.isEssential("Videos", "com.example.video"))
    }

    @Test fun offerOnlyLateAndOnlyOnce() {
        assertFalse(HauntedHour.shouldOffer(on, false, at(4, 23), z))
        assertFalse(HauntedHour.shouldOffer(HauntedSettings(), true, at(4, 23), z))
        assertFalse(HauntedHour.shouldOffer(HauntedSettings(), false, at(4, 21, 29), z))
        assertTrue(HauntedHour.shouldOffer(HauntedSettings(), false, at(4, 21, 30), z))
        assertTrue(HauntedHour.shouldOffer(HauntedSettings(), false, at(5, 2, 0), z))
        assertFalse(HauntedHour.shouldOffer(HauntedSettings(), false, at(5, 9, 0), z))
    }

    @Test fun staticNeverFlashesMoreThanThreeTimesASecondAndStaysFaint() {
        var worst = 0
        var peak = 0f
        for (sec in 0 until 600) {
            var flashes = 0
            var prev = false
            for (k in 0 until 100) {
                val a = HauntedHour.staticBurst(sec + k / 100f, 1f)
                peak = maxOf(peak, a)
                val lit = a > 0f
                if (lit && !prev) flashes++
                prev = lit
            }
            worst = maxOf(worst, flashes)
        }
        assertTrue("worst $worst", worst <= 3)
        assertTrue("peak $peak", peak <= 0.16f)
        assertEquals(0f, HauntedHour.staticBurst(3f, 0f), 0f)
    }

    @Test fun threeTransitionsAreUsed() {
        assertEquals(setOf(0, 1, 2), (0 until 100).map { HauntedHour.transitionFor(it) }.toSet())
    }

    // ---- wandering ----

    private fun sample(seed: Long, seconds: Int = 120, stepMs: Int = 50): List<GhostWander.Pose> {
        val t = GhostTrack(seed)
        return (0..seconds * 1000 step stepMs).map { t.at(it.toLong()) }
    }

    @Test fun sameSeedSamePath() {
        assertEquals(sample(5L, 20), sample(5L, 20))
        assertNotEquals(sample(5L, 20), sample(6L, 20))
    }

    @Test fun pathsStayInBoundsExceptOnPurposeExits() {
        for (seed in 1L..40L) for (p in sample(seed)) {
            if (p.phase == GhostWander.Phase.WANDER) assertTrue("seed $seed $p", p.inBounds)
            if (!p.inBounds) assertTrue("seed $seed $p", p.phase != GhostWander.Phase.WANDER)
            assertTrue(p.x in -0.13f..1.13f && p.y in -0.13f..1.13f)
        }
    }

    @Test fun ghostsDoLeaveSometimes() {
        val leaving = (1L..20L).count { s -> sample(s).any { it.phase == GhostWander.Phase.AWAY } }
        assertTrue("only $leaving of 20 left", leaving >= 15)
    }

    @Test fun offScreenTimeIsTwoToSixSeconds() {
        for (seed in 1L..40L) {
            val ps = sample(seed, 200)
            var run = 0
            var runs = 0
            ps.forEachIndexed { i, p ->
                if (!p.inBounds) run += 50
                if ((p.inBounds || i == ps.lastIndex) && run > 0) {
                    if (i != ps.lastIndex) { assertTrue("seed $seed off $run ms", run in 2000..6000); runs++ }
                    run = 0
                }
            }
        }
    }

    @Test fun neverStillForMoreThanAboutFourTenthsOfASecondWhileOnScreen() {
        for (seed in 1L..30L) {
            val ps = sample(seed, 120, 50)
            // 8 samples = 400 ms of path length.
            for (i in 0 until ps.size - 8) {
                if (ps.subList(i, i + 9).any { !it.inBounds }) continue
                var len = 0f
                for (k in i until i + 8) len += hypot(ps[k + 1].x - ps[k].x, ps[k + 1].y - ps[k].y)
                // A ghost that has just come back lingers over a cell, slowly, so the floor is lower than mid-flight speed.
                assertTrue("seed $seed at ${i * 50} ms moved $len", len > 0.02f)
            }
        }
    }

    @Test fun everyAppIsOnScreenWithinSixSeconds() {
        for (seed in 1L..60L) {
            val t = GhostTrack(seed)
            var start = 0L
            while (start < 120_000) {
                val seen = (start..start + 6000 step 50).any { t.at(it).inBounds }
                assertTrue("seed $seed from $start", seen)
                start += 1000
            }
        }
    }

    @Test fun stillModeSwapsPlacesAsAPermutation() {
        val a = GhostWander.stillCells(3L, 0, 16)
        val b = GhostWander.stillCells(3L, 1, 16)
        assertEquals((0 until 16).toSet(), a.toSet())
        assertEquals((0 until 16).toSet(), b.toSet())
        assertFalse(a.contentEquals(b))
        assertTrue(a.contentEquals(GhostWander.stillCells(3L, 0, 16)))
    }
}
