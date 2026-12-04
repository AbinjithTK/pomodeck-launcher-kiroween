package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TowerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 4, 13, 45, 0, 0, zone).toInstant().toEpochMilli()
    private val min = 60_000L

    @Test fun focusComesFirst() {
        val m = TowerMarks(focusUntil = now + 10 * min, timers = listOf(now + 2 * min), alarmAt = now + 60 * min)
        assertEquals("Focus ends 13:55", Tower.line(m, now, zone))
        assertEquals(0.4f, Tower.focusLeft(m, now)!!, 0.001f)
    }

    @Test fun thenTheSoonestTimer() {
        val m = TowerMarks(timers = listOf(now + 30 * min, now + 4 * min + 1, now - min))
        assertEquals("Timer 5 min", Tower.line(m, now, zone))
        assertEquals(listOf(now + 4 * min + 1, now + 30 * min), Tower.timersLeft(m, now))
    }

    @Test fun thenAnAlarmWithinTwelveHours() {
        assertEquals("Alarm 19:30", Tower.line(TowerMarks(alarmAt = now + (5 * 60 + 45) * min), now, zone))
        assertEquals("Friday, 4 December", Tower.line(TowerMarks(alarmAt = now + 13 * 60 * min), now, zone))
    }

    @Test fun dateOnlyWhenShown() {
        assertNull(Tower.line(TowerMarks(), now, zone, showDate = false))
        assertNull(Tower.focusLeft(TowerMarks(focusUntil = now - 1), now))
    }

    @Test fun minutesReadPlainly() {
        assertEquals("under a minute", Tower.minutesLeft(30_000))
        assertEquals("1 min", Tower.minutesLeft(60_000))
        assertEquals("2 min", Tower.minutesLeft(60_001))
        assertEquals("1 h 5 min", Tower.minutesLeft(65 * min))
        assertEquals("2 h", Tower.minutesLeft(120 * min))
    }

    @Test fun anglesAndSpokenText() {
        assertEquals(270f, Tower.minuteAngle(now, zone), 0.01f)
        assertEquals("13:45. Focus ends 13:55", Tower.spoken(TowerMarks(focusUntil = now + 10 * min), now, zone))
    }

    @Test fun lampStaysInRange() {
        val cases = listOf(TowerMarks(), TowerMarks(focusUntil = now + min), TowerMarks(timers = listOf(now + 30_000)))
        for (m in cases) for (i in 0 until 500) assertTrue(Tower.lamp(m, now, i * 0.07f) in 0f..1f)
    }
}
