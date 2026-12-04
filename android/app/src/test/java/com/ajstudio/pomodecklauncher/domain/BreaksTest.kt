package com.ajstudio.pomodecklauncher.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreaksTest {
    private val z = ZoneId.of("Asia/Kolkata")
    private fun at(d: Int, h: Int, m: Int = 0): Instant = LocalDateTime.of(2026, 12, d, h, m).atZone(z).toInstant()
    private val on = HauntedSettings(enabled = true)

    @Test fun coolDownIsCalmForFiveMinutesThenBuildsUpInAboutAMinute() {
        val now = at(5, 2, 0)
        val until = HauntedHour.startCool(now.toEpochMilli())
        assertEquals(now.toEpochMilli() + 300_000, until)
        assertTrue(HauntedHour.calm(until, now.toEpochMilli() + 299_000))
        assertFalse(HauntedHour.calm(until, until))
        assertEquals(0f, HauntedHour.intensity(on, now.plusSeconds(100), z, until), 0f)
        assertEquals(0.5f, HauntedHour.intensity(on, Instant.ofEpochMilli(until + 30_000), z, until), 0.01f)
        assertEquals(1f, HauntedHour.intensity(on, Instant.ofEpochMilli(until + 61_000), z, until), 0f)
    }

    @Test fun coolDownDoesNothingOutsideTheHourAndCanBeUsedAgain() {
        val noon = at(5, 12, 0)
        assertEquals(0f, HauntedHour.intensity(on, noon, z, noon.toEpochMilli() - 1000), 0f)
        val u1 = HauntedHour.startCool(at(5, 1, 0).toEpochMilli())
        val u2 = HauntedHour.startCool(u1 + 1000)
        assertTrue(u2 > u1)
    }

    @Test fun calmTextCountsDown() {
        assertEquals("Calm for 5:00", HauntedHour.calmText(300_000, 0))
        assertEquals("Calm for 0:01", HauntedHour.calmText(300_000, 299_001))
    }

    @Test fun swellsAreRareSmoothAndNeverMoreThanTwoAtOnce() {
        val count = 12
        var peak = 0f
        var seen = false
        var t = 0f
        while (t < 300f) {
            val n = (0 until count).count { GhostDepth.swell(t, it, count) > 0f }
            assertTrue("$n at $t", n <= 2)
            for (i in 0 until count) { val s = GhostDepth.swell(t, i, count); peak = maxOf(peak, s); if (s > 0f) seen = true }
            t += 0.05f
        }
        assertTrue(seen)
        assertEquals(1f, peak, 0.02f)
        // Smooth: no jump between 20 ms frames.
        for (i in 0 until count) { var prev = GhostDepth.swell(0f, i, count); var tt = 0f; while (tt < 120f) { val s = GhostDepth.swell(tt, i, count); assertTrue(kotlin.math.abs(s - prev) < 0.12f); prev = s; tt += 0.02f } }
    }

    private fun round(now: Long) = Focus.start(25, setOf("com.insta"), now)

    @Test fun breakLiftsTheStopAndMovesTheEndFiveMinutesLater() {
        val now = 1_000_000L
        val r = round(now)
        assertTrue(Focus.gate(r, "com.insta", now + 1000) is Focus.Gate.Wait)
        val b = Focus.takeBreak(r, now + 60_000)
        assertEquals(r.until + 300_000, b.until)
        assertEquals(now + 60_000 + 300_000, b.breakUntil)
        assertTrue(Focus.gate(b, "com.insta", now + 120_000) is Focus.Gate.Open)
        assertFalse(Focus.shouldNudge(b, "com.insta", now + 120_000, emptyMap()))
        // After the break, waiting again.
        val after = b.breakUntil + 1
        assertTrue(Focus.breakOver(b, after))
        assertTrue(Focus.gate(Focus.endBreak(b), "com.insta", after) is Focus.Gate.Wait)
    }

    @Test fun onlyOneBreakAtATimeAndNoneOutsideARound() {
        val now = 5_000_000L
        val r = round(now)
        val b = Focus.takeBreak(r, now + 1000)
        assertEquals(b, Focus.takeBreak(b, now + 2000))
        val ended = r.until + 10
        assertEquals(r, Focus.takeBreak(r, ended))
    }

    @Test fun breakSurvivesStorage() {
        val b = Focus.takeBreak(round(10_000L), 20_000L)
        assertEquals(b, Focus.decode(Focus.encode(b)))
        assertEquals(0L, Focus.decode(Focus.encode(round(10_000L)))!!.breakUntil)
        assertEquals("Break, back to focus at 10:45", FocusCopy.breakLine("10:45"))
    }

    @Test fun menuOffersBreakOnlyWhileFocusRunsAndCoolOnlyDuringTheHour() {
        val now = 1_000_000L
        fun ids(s: QuickState) = QuickMenu.items(s).map { it.id }
        val idle = QuickState(now, z)
        assertFalse(QuickId.BREAK in ids(idle)); assertFalse(QuickId.COOL in ids(idle))
        val focus = QuickState(now, z, focusUntil = now + 600_000)
        assertTrue(QuickId.BREAK in ids(focus))
        assertFalse(QuickId.BREAK in ids(focus.copy(focusBreakUntil = now + 100_000)))
        assertTrue(QuickId.COOL in ids(idle.copy(hauntedOn = true)))
        assertEquals(now + 100_000, focus.copy(focusBreakUntil = now + 100_000).marks.breakUntil)
    }
}
