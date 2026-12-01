package com.ajstudio.pomodecklauncher.domain

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStopTest {
    @Test fun `a pause never ends a session while the foreground service holds the microphone`() {
        assertNull(LiveStop.onActivityPause(keepAliveRunning = true))
    }

    @Test fun `a pause with no keep-alive ends it and says why`() {
        assertEquals(StopReason.LEFT_SCREEN, LiveStop.onActivityPause(keepAliveRunning = false))
    }

    @Test fun `every stop reason has its own plain line and only two come from the person`() {
        val lines = StopReason.entries.map { it.text }
        assertEquals(lines.size, lines.toSet().size)
        assertEquals(setOf(StopReason.USER_TAP, StopReason.NOTIFICATION), StopReason.entries.filter { it.byPerson }.toSet())
    }
}

class HoldCueTest {
    @Test fun `progress runs from 0 to 1 over the hold and stays inside`() {
        assertEquals(0f, HoldCue.progress(0, 500), 0f)
        assertEquals(0.5f, HoldCue.progress(250, 500), 0.001f)
        assertEquals(1f, HoldCue.progress(500, 500), 0f)
        assertEquals(1f, HoldCue.progress(5_000, 500), 0f)
        assertEquals(0f, HoldCue.progress(-10, 500), 0f)
        assertEquals(1f, HoldCue.progress(10, 0), 0f)
    }

    @Test fun `pressure swells a little and flattens a little, never more than the caps`() {
        val (x0, y0) = HoldCue.squash(0f, reduced = false)
        assertEquals(1f, x0, 0f); assertEquals(1f, y0, 0f)
        val (x1, y1) = HoldCue.squash(1f, reduced = false)
        assertEquals(1f + HoldCue.SWELL, x1, 0.0001f)
        assertEquals(1f - HoldCue.SQUASH, y1, 0.0001f)
        val (xo, yo) = HoldCue.squash(9f, reduced = false)
        assertEquals(x1, xo, 0f); assertEquals(y1, yo, 0f)
        assertTrue(x1 <= 1.07f && y1 >= 0.95f)
    }

    @Test fun `reduced motion keeps the shape and drops the pop`() {
        assertEquals(1f to 1f, HoldCue.squash(1f, reduced = true))
        assertEquals(0f, HoldCue.popBump(0.5f, reduced = true), 0f)
    }

    @Test fun `ticks come at each quarter and the last one is the threshold`() {
        assertEquals(0, HoldCue.ticksDue(0.1f))
        assertEquals(1, HoldCue.ticksDue(0.26f))
        assertEquals(2, HoldCue.ticksDue(0.5f))
        assertEquals(3, HoldCue.ticksDue(0.8f))
        assertEquals(HoldCue.TICKS, HoldCue.ticksDue(1f))
    }

    @Test fun `the pop is one smooth bump out and back with no wobble`() {
        assertEquals(0f, HoldCue.popBump(0f, false), 0.0001f)
        assertEquals(HoldCue.POP_BUMP, HoldCue.popBump(0.5f, false), 0.0001f)
        assertEquals(0f, HoldCue.popBump(1f, false), 0.0001f)
        var prev = 0f; var peaked = false
        for (i in 0..20) {
            val v = HoldCue.popBump(i / 20f, false)
            if (v < prev - 1e-6f) peaked = true else assertFalse("rises again after falling", peaked && v > prev + 1e-6f)
            assertTrue(v >= -1e-6f)
            prev = v
        }
    }
}

class QuickMenuLiveTest {
    private val z = ZoneId.of("UTC")
    @Test fun `while live the Talk item says Listening and is on`() {
        val talk = QuickMenu.items(QuickState(now = 1_000, zone = z, live = true)).first { it.id == QuickId.TALK }
        assertEquals("Listening", talk.state)
        assertTrue(talk.on)
        val idle = QuickMenu.items(QuickState(now = 1_000, zone = z)).first { it.id == QuickId.TALK }
        assertEquals("", idle.state)
        assertFalse(idle.on)
    }
}
