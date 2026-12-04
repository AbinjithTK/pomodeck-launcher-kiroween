package com.ajstudio.pomodecklauncher.domain

import com.ajstudio.pomodecklauncher.domain.HauntedHour.Grab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HauntedDialTest {
    private val s = HauntedSettings(enabled = true) // 22:00, 7 h

    @Test fun anglesAndMinutesRoundTripAndSnap() {
        assertEquals(0, HauntedHour.minuteAtAngle(0f))
        assertEquals(720, HauntedHour.minuteAtAngle(180f))
        assertEquals(1320, HauntedHour.minuteAtAngle(330f))
        assertEquals(0, HauntedHour.minuteAtAngle(359.9f))
        assertEquals(15, HauntedHour.minuteAtAngle(3.2f))
        assertEquals(330f, HauntedHour.angleOf(1320), 0.01f)
    }

    @Test fun wrapDeltaTakesTheShortWayRoundMidnight() {
        assertEquals(30, HauntedHour.wrapDelta(1425, 15))
        assertEquals(-30, HauntedHour.wrapDelta(15, 1425))
        assertEquals(60, HauntedHour.wrapDelta(60, 120))
    }

    @Test fun bodyDragMovesTheWholeWindowAcrossMidnight() {
        val r = HauntedHour.drag(s, Grab.BODY, 120, 300) // 3 h later
        assertEquals(60, r.settings.startMinute)
        assertEquals(420, r.settings.lengthMinutes)
        assertFalse(r.hitLimit)
        assertEquals("01:00 to 08:00 \u00B7 7 h", HauntedHour.rangeText(r.settings))
    }

    @Test fun endDragLengthensAndStopsAtTwelveHours() {
        val r = HauntedHour.drag(s, Grab.END, 300, 420) // end 05:00 to 07:00
        assertEquals(540, r.settings.lengthMinutes)
        assertEquals(1320, r.settings.startMinute)
        val far = HauntedHour.drag(s, Grab.END, 300, 300 + 700)
        assertEquals(720, far.settings.lengthMinutes); assertTrue(far.hitLimit)
    }

    @Test fun shrinkingBelowSevenHoursStopsAndSaysSo() {
        val r = HauntedHour.drag(s, Grab.END, 300, 240)
        assertEquals(420, r.settings.lengthMinutes); assertTrue(r.hitLimit)
        val st = HauntedHour.drag(s, Grab.START, 1320, 1380) // start later
        assertEquals(420, st.settings.lengthMinutes); assertEquals(1320, st.settings.startMinute); assertTrue(st.hitLimit)
    }

    @Test fun startDragEarlierKeepsTheEnd() {
        val r = HauntedHour.drag(s, Grab.START, 1320, 1200) // 20:00
        assertEquals(1200, r.settings.startMinute)
        assertEquals(540, r.settings.lengthMinutes)
        assertEquals(HauntedHour.endMinute(s), HauntedHour.endMinute(r.settings))
    }

    @Test fun dragsSnapToFifteenMinutes() {
        val r = HauntedHour.drag(s, Grab.BODY, 0, 7)
        assertEquals(1320, r.settings.startMinute)
        assertEquals(1335, HauntedHour.drag(s, Grab.BODY, 0, 9).settings.startMinute)
    }

    @Test fun accessibilityStepsAreFifteenMinutes() {
        assertEquals(1335, HauntedHour.nudge(s, Grab.BODY, true).settings.startMinute)
        assertEquals(435, HauntedHour.nudge(s, Grab.END, true).settings.lengthMinutes)
        assertTrue(HauntedHour.nudge(s, Grab.END, false).hitLimit)
        assertEquals(1305, HauntedHour.nudge(s, Grab.START, false).settings.startMinute)
    }

    @Test fun coversHandlesMidnight() {
        assertTrue(HauntedHour.covers(s, 23 * 60)); assertTrue(HauntedHour.covers(s, 60)); assertFalse(HauntedHour.covers(s, 300)); assertFalse(HauntedHour.covers(s, 12 * 60))
    }
}
