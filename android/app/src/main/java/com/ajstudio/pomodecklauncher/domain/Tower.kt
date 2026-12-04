package com.ajstudio.pomodecklauncher.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What the fallen clock tower on home shows besides the time, kept free of Android so it is tested.
 * Everything that runs on a clock in the app meets here: the focus round, task timers and the next alarm.
 */
data class TowerMarks(
    /** End of the running focus round, 0 when none. */
    val focusUntil: Long = 0,
    /** When each running task timer ends. */
    val timers: List<Long> = emptyList(),
    /** The next alarm on the phone, 0 when none. */
    val alarmAt: Long = 0,
    /** When the running focus round started, 0 when unknown. */
    val focusStart: Long = 0,
    /** End of a break inside the focus round, 0 when none. The ring shows paused while it is in the future. */
    val breakUntil: Long = 0,
)

object Tower {
    const val FOCUS_MS = QuickMenu.FOCUS_MINUTES * 60_000L
    /** An alarm further away than this is not shown, so the tower is not about tomorrow all evening. */
    const val ALARM_WINDOW_MS = 12 * 60 * 60_000L

    private val hm = DateTimeFormatter.ofPattern("HH:mm")
    private val day = DateTimeFormatter.ofPattern("EEEE, d MMMM")

    fun focusRunning(m: TowerMarks, now: Long) = m.focusUntil > now

    /** Share of the focus round still to go, 1 at the start and 0 at the end. Null with no round. */
    fun focusLeft(m: TowerMarks, now: Long): Float? {
        if (!focusRunning(m, now)) return null
        val length = if (m.focusStart in 1 until m.focusUntil) m.focusUntil - m.focusStart else FOCUS_MS
        return ((m.focusUntil - now).toFloat() / length).coerceIn(0f, 1f)
    }

    /** Running timers, soonest first. */
    fun timersLeft(m: TowerMarks, now: Long): List<Long> = m.timers.filter { it > now }.sorted()

    fun alarmSoon(m: TowerMarks, now: Long) = m.alarmAt > now && m.alarmAt - now <= ALARM_WINDOW_MS

    /** The small line carved under the time. The focus round comes first, then the soonest timer, then an alarm, then the date. */
    fun line(m: TowerMarks, now: Long, zone: ZoneId, showDate: Boolean = true): String? {
        fun at(t: Long) = hm.format(Instant.ofEpochMilli(t).atZone(zone))
        if (focusRunning(m, now)) return "Focus ends " + at(m.focusUntil)
        // Only a timer ending within the hour; a wait for tomorrow is not a timer to show under the time.
        timersLeft(m, now).firstOrNull { it - now <= 3_600_000L }?.let { return "Timer " + minutesLeft(it - now) }
        if (alarmSoon(m, now)) return "Alarm " + at(m.alarmAt)
        return if (showDate) day.format(Instant.ofEpochMilli(now).atZone(zone)) else null
    }

    /** "under a minute", "1 min", "12 min", "1 h 5 min". Rounded up, so it never says 0 while still running. */
    fun minutesLeft(ms: Long): String {
        if (ms < 60_000L) return "under a minute"
        val m = ((ms + 59_999L) / 60_000L).toInt()
        return if (m < 60) "$m min" else "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "")
    }

    /** Where a moment sits on the minute dial, in degrees clockwise from twelve. */
    fun minuteAngle(t: Long, zone: ZoneId): Float {
        val z = Instant.ofEpochMilli(t).atZone(zone)
        return (z.minute + z.second / 60f) * 6f
    }

    /** What TalkBack reads for the tower. */
    fun spoken(m: TowerMarks, now: Long, zone: ZoneId): String {
        val time = hm.format(Instant.ofEpochMilli(now).atZone(zone))
        val extra = line(m, now, zone, showDate = true)
        return if (extra == null) time else "$time. $extra"
    }

    /**
     * The tower's green lamp, 0 to 1. During a focus round it burns steady with a slow breath.
     * In the last minute of a timer it beats quickly. Otherwise it is the failing lamp: dim, now and then a stutter.
     */
    fun lamp(m: TowerMarks, now: Long, t: Float): Float {
        if (focusRunning(m, now)) return 0.62f + 0.12f * kotlin.math.sin(t * 1.6f)
        val soon = timersLeft(m, now).firstOrNull()
        if (soon != null && soon - now < 60_000L) return 0.45f + 0.45f * (0.5f + 0.5f * kotlin.math.sin(t * 9f))
        return Graveyard.towerFlash(t)
    }
}
