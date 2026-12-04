package com.ajstudio.pomodecklauncher.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Haunted hour: at night the apps on home turn into restless ghosts so it feels like time to sleep.
 * It is a visual layer only. The saved order, sections, dock and undo history never change, essentials never haunt,
 * every app can still be opened, and "Not tonight" ends it until the next night. Off until the person turns it on.
 */
data class HauntedSettings(
    val enabled: Boolean = false,
    /** Minute of the day the hour starts (0 to 1439), any time, 15 minute steps. */
    val startMinute: Int = HauntedHour.DEFAULT_START,
    /** Length in minutes, 420 (7 h) to 720 (12 h). */
    val lengthMinutes: Int = HauntedHour.DEFAULT_LEN,
    /** The night (its start date, ISO) the person said "Not tonight" to. */
    val skippedNight: String? = null,
) {
    /** The same settings with the start snapped to 15 minutes and the length held between 7 and 12 hours. */
    fun fixed() = copy(startMinute = HauntedHour.clampStart(startMinute), lengthMinutes = HauntedHour.clampLength(lengthMinutes))

    fun toMap(): Map<String, String> = mapOf(
        HauntedHour.K_ON to if (enabled) "1" else "0",
        HauntedHour.K_START to HauntedHour.clampStart(startMinute).toString(),
        HauntedHour.K_LEN to HauntedHour.clampLength(lengthMinutes).toString(),
        HauntedHour.K_SKIP to (skippedNight ?: ""),
    )

    companion object {
        fun from(get: (String) -> String?) = HauntedSettings(
            enabled = get(HauntedHour.K_ON) == "1",
            startMinute = HauntedHour.clampStart(get(HauntedHour.K_START)?.toIntOrNull() ?: HauntedHour.DEFAULT_START),
            lengthMinutes = HauntedHour.clampLength(get(HauntedHour.K_LEN)?.toIntOrNull() ?: HauntedHour.DEFAULT_LEN),
            skippedNight = get(HauntedHour.K_SKIP)?.takeIf { it.isNotBlank() },
        )
    }
}

object HauntedHour {
    const val MIN_LEN = 420
    const val MAX_LEN = 720
    const val STEP = 15
    const val DEFAULT_START = 22 * 60
    const val DEFAULT_LEN = 420
    /** The hour builds up over this many minutes after it starts. */
    const val RAMP_MIN = 20

    const val K_ON = "haunt.hh.on"
    const val K_START = "haunt.hh.start"
    const val K_LEN = "haunt.hh.len"
    const val K_SKIP = "haunt.hh.skip"
    const val K_OFFERED = "haunt.hh.offered"
    const val K_SAID = "haunt.hh.said"

    const val OFFER_LINE = "Want a haunted hour at night to nudge you to sleep?"
    const val START_LINE = "It's haunted hour. The apps get restless now. Time to rest?"
    const val NOT_TONIGHT = "Not tonight"

    fun clampLength(minutes: Int) = minutes.coerceIn(MIN_LEN, MAX_LEN)
    fun clampStart(minute: Int) = (((minute % 1440) + 1440) % 1440 / STEP) * STEP

    fun clock(minuteOfDay: Int): String { val m = ((minuteOfDay % 1440) + 1440) % 1440; return "%02d:%02d".format(m / 60, m % 60) }
    fun startText(s: HauntedSettings) = clock(s.startMinute)
    /** The time the hour ends, e.g. "05:00". */
    fun endsAtText(s: HauntedSettings) = clock(s.startMinute + s.lengthMinutes)
    fun lengthText(minutes: Int): String { val m = clampLength(minutes); return if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min" }
    fun pillText(s: HauntedSettings) = "Haunted hour until ${endsAtText(s)}"

    /** Minutes into tonight's window (0 at the start), from the local time of day. */
    fun minutesIn(s: HauntedSettings, minuteOfDay: Int): Int { val f = s.fixed(); return ((minuteOfDay - f.startMinute) % 1440 + 1440) % 1440 }
    /** How much of the window has passed, 0 to 1. */
    fun progress(s: HauntedSettings, minuteOfDay: Int): Float = (minutesIn(s, minuteOfDay).toFloat() / s.fixed().lengthMinutes).coerceIn(0f, 1f)
    /** The live card's second line, e.g. "Ends 05:30, 4 h 18 min left". */
    fun liveDetail(s: HauntedSettings, minuteOfDay: Int): String {
        val left = (s.fixed().lengthMinutes - minutesIn(s, minuteOfDay)).coerceAtLeast(0)
        val l = if (left >= 60) "${left / 60} h ${left % 60} min" else "$left min"
        return "Ends ${endsAtText(s)}, $l left"
    }

    /** The start date of the night this instant falls in, or null when it is outside the window (skipped or not). */
    fun nightOf(s: HauntedSettings, now: Instant, zone: ZoneId): LocalDate? {
        val f = s.fixed()
        val today = now.atZone(zone).toLocalDate()
        for (d in listOf(today, today.minusDays(1))) {
            val start = d.atStartOfDay(zone).plusMinutes(f.startMinute.toLong()).toInstant()
            val end = start.plusSeconds(f.lengthMinutes * 60L)
            if (!now.isBefore(start) && now.isBefore(end)) return d
        }
        return null
    }

    const val COOL_MENU = "Cool down 5 min"
    const val COOL_MS = 5 * 60_000L
    /** After a cool down the build up takes about a minute instead of 20. */
    const val RESUME_RAMP_MS = 60_000L

    // ---- 24 h dial: drag maths (pure). Minutes of the day, 0 at the top, clockwise. ----

    /** Which part of the dial a drag moves. */
    enum class Grab { START, END, BODY }

    /** Minute of the day at a dial angle in degrees (0 at the top, clockwise), snapped to 15 minutes. */
    fun minuteAtAngle(deg: Float): Int { val d = ((deg % 360f) + 360f) % 360f; return clampStart(Math.round(d / 360f * 1440f / STEP) * STEP) }
    fun angleOf(minute: Int): Float = (((minute % 1440) + 1440) % 1440) / 1440f * 360f

    /** Shortest signed distance in minutes from [a] to [b] around the day (-720..720). */
    fun wrapDelta(a: Int, b: Int): Int { var d = (b - a) % 1440; if (d > 720) d -= 1440; if (d < -720) d += 1440; return d }

    /** The end handle sits at start + length. */
    fun endMinute(s: HauntedSettings) = ((s.startMinute + s.lengthMinutes) % 1440)

    data class DragResult(val settings: HauntedSettings, val hitLimit: Boolean)

    /**
     * Applies a drag to [s]. [grabbedAt] is the minute under the finger when the drag began on the original [s0], [now] is the
     * minute under it now. BODY moves the whole window. START and END change the length, which stops at 7 h (and 12 h):
     * [hitLimit] is true when the finger asked for more than the rule allows, for the resist tick and the hint.
     */
    fun drag(s0: HauntedSettings, grab: Grab, grabbedAt: Int, now: Int): DragResult {
        val d = wrapDelta(grabbedAt, now)
        val snap = { m: Int -> Math.round(m / STEP.toFloat()) * STEP }
        return when (grab) {
            Grab.BODY -> DragResult(s0.copy(startMinute = clampStart(s0.startMinute + snap(d))), false)
            Grab.END -> {
                val want = s0.lengthMinutes + snap(d)
                val len = clampLength(want)
                DragResult(s0.copy(lengthMinutes = len), want != len)
            }
            Grab.START -> {
                val want = s0.lengthMinutes - snap(d)
                val len = clampLength(want)
                val end = s0.startMinute + s0.lengthMinutes
                DragResult(s0.copy(startMinute = clampStart(end - len), lengthMinutes = len), want != len)
            }
        }
    }

    /** One accessibility step of 15 minutes on a handle. */
    fun nudge(s: HauntedSettings, grab: Grab, up: Boolean): DragResult {
        val step = if (up) STEP else -STEP
        val start = s.startMinute
        return when (grab) {
            Grab.BODY -> drag(s, grab, start, start + step)
            Grab.START -> drag(s, grab, start, start + step)
            Grab.END -> drag(s, grab, endMinute(s), endMinute(s) + step)
        }
    }

    /** Is [minute] inside the window? */
    fun covers(s: HauntedSettings, minute: Int): Boolean { val off = ((minute - s.startMinute) % 1440 + 1440) % 1440; return off < s.lengthMinutes }

    /** "22:00 to 05:00 · 7 h" */
    fun rangeText(s: HauntedSettings) = "${startText(s)} to ${endsAtText(s)} \u00B7 ${lengthText(s.lengthMinutes)}"
    const val MIN_HINT = "7 hours at least"
    const val MAX_HINT = "12 hours at most"

    /** Calm: a cool down is running. */
    fun calm(coolUntil: Long, nowMs: Long) = coolUntil > nowMs
    fun startCool(nowMs: Long) = nowMs + COOL_MS
    fun calmLeftSec(coolUntil: Long, nowMs: Long) = ((coolUntil - nowMs + 999) / 1000).coerceAtLeast(0)
    fun calmText(coolUntil: Long, nowMs: Long): String { val s = calmLeftSec(coolUntil, nowMs); return "Calm for %d:%02d".format(s / 60, s % 60) }

    /** Strength 0..1 with a cool down in mind: 0 while calm, then a one minute build up, then the usual ramp. */
    fun intensity(s: HauntedSettings, now: Instant, zone: ZoneId, coolUntil: Long): Float {
        val base = intensity(s, now, zone)
        if (coolUntil <= 0L) return base
        val ms = now.toEpochMilli()
        if (ms < coolUntil) return 0f
        val since = ms - coolUntil
        return if (since < RESUME_RAMP_MS) minOf(base, since.toFloat() / RESUME_RAMP_MS).let { if (base > 0f) it else 0f } else base
    }

    fun isActive(s: HauntedSettings, now: Instant, zone: ZoneId): Boolean {
        if (!s.enabled) return false
        val night = nightOf(s, now, zone) ?: return false
        return night.toString() != s.skippedNight
    }

    /** 0 at the start, 1 after [RAMP_MIN] minutes. 0 outside the hour. */
    fun intensity(s: HauntedSettings, now: Instant, zone: ZoneId): Float {
        if (!isActive(s, now, zone)) return 0f
        val night = nightOf(s, now, zone)!!
        val start = night.atStartOfDay(zone).plusMinutes(s.fixed().startMinute.toLong()).toInstant()
        val min = (now.epochSecond - start.epochSecond) / 60f
        return (min / RAMP_MIN).coerceIn(0f, 1f)
    }

    /** "Not tonight": skips only the night we are in. The next night is untouched. */
    fun skipTonight(s: HauntedSettings, now: Instant, zone: ZoneId): HauntedSettings =
        s.copy(skippedNight = nightOf(s, now, zone)?.toString() ?: s.skippedNight)

    /** The id of the night, for "said once a night" markers. */
    fun nightId(s: HauntedSettings, now: Instant, zone: ZoneId) = nightOf(s, now, zone)?.toString()

    /** Pomo offers it once, the first time home is shown after 21:30 (and before 05:00), while it is off. */
    fun shouldOffer(s: HauntedSettings, offered: Boolean, now: Instant, zone: ZoneId): Boolean {
        if (s.enabled || offered) return false
        val z = now.atZone(zone)
        val m = z.hour * 60 + z.minute
        return m >= 21 * 60 + 30 || m < 5 * 60
    }

    private val ESSENTIAL_WORDS = listOf("phone", "dialer", "message", "messaging", "messenger", "sms", "mms", "camera", "clock", "maps", "settings", "pomodeck")

    /** Phone, messages, camera, clock, maps, settings and PomoDeck never haunt. */
    fun isEssential(label: String, pkg: String): Boolean {
        val l = label.lowercase().trim()
        val p = pkg.lowercase()
        if (l in setOf("phone", "messages", "messaging", "camera", "clock", "maps", "settings", "pomodeck", "pomodeck launcher")) return true
        return ESSENTIAL_WORDS.any { p.contains(it) }
    }

    /**
     * A rare burst of screen static: a few frames at low strength. At most 2 flashes in a burst and at most one burst in
     * every 7 seconds, so never more than 3 flashes in any second. Returns 0 when nothing shows.
     */
    fun staticBurst(tSec: Float, intensity: Float): Float {
        if (intensity <= 0.05f) return 0f
        val win = floor(tSec / 7f).toInt()
        if (hash01(win, 11) > 0.55f * intensity + 0.1f) return 0f
        val start = hash01(win, 12) * 6f
        val local = tSec - win * 7f - start
        if (local < 0f || local > 0.3f) return 0f
        val frame = (local / 0.1f).toInt()
        if (frame == 1) return 0f
        return (0.07f + 0.07f * hash01(win, 13 + frame)) * intensity
    }

    /** Fog thickness multiplier and vignette pulse (0 to 1), slow. */
    fun vignettePulse(tSec: Float, intensity: Float): Float = intensity * (0.5f + 0.5f * kotlin.math.sin(tSec * 0.7f))

    fun hash01(a: Int, b: Int): Float {
        var x = a * 374761393 + b * 668265263
        x = (x xor (x ushr 13)) * 1274126177
        return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777215f
    }

    /** Which of three spooky transitions an opening app gets. */
    fun transitionFor(seed: Int): Int = (hash01(seed, 99) * 3f).toInt().coerceIn(0, 2)
}

/** The random paths haunted ghosts take. Positions are 0..1 across the page, in the area the ghost's centre can reach. */
/** A ghost that swells toward the screen now and then. */
object GhostDepth {
    const val WINDOW = 2.6f
    const val LEN = 1.7f
    /** 0 to 1: how far ghost [index] of [count] has swelled at [t] seconds. At most two ghosts at once. */
    fun swell(t: Float, index: Int, count: Int): Float {
        if (count < 3) return 0f
        var best = 0f
        for (lane in 0..1) {
            val shifted = t + lane * 1.3f
            val w = kotlin.math.floor(shifted / WINDOW).toInt()
            if (HauntedHour.hash01(w, 40 + lane) > 0.65f) continue
            val pick = (HauntedHour.hash01(w, 50 + lane) * count).toInt().coerceIn(0, count - 1)
            if (pick != index) continue
            val local = shifted - w * WINDOW - HauntedHour.hash01(w, 60 + lane) * (WINDOW - LEN)
            if (local < 0f || local > LEN) continue
            val x = local / LEN
            val e = if (x < 0.5f) x * 2f else (1f - x) * 2f
            best = maxOf(best, e * e * (3f - 2f * e))
        }
        return best
    }
    const val MAX_SCALE = 2.0f
}

object GhostWander {
    enum class Phase { WANDER, LEAVING, AWAY, ENTERING }

    /** [vx] and [vy] are per second, used for the bank angle. */
    data class Pose(val x: Float, val y: Float, val phase: Phase, val vx: Float, val vy: Float) {
        val inBounds get() = x in 0f..1f && y in 0f..1f
    }

    private class Seg(val t0: Long, val t1: Long, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val phase: Phase)

    /** A deterministic wandering path for one ghost. Ask for any time; it extends itself in order. */
    class Track(seed: Long) {
        private val rnd = Random(seed)
        private val segs = ArrayList<Seg>()
        private var end = 0L
        private var cx = rnd.nextFloat()
        private var cy = rnd.nextFloat()
        private var pvx = 0f
        private var pvy = 0f
        private var last = 0

        private fun add(dur: Long, x1: Float, y1: Float, phase: Phase) {
            segs += Seg(end, end + dur, cx, cy, x1, y1, phase)
            if (phase == Phase.WANDER || phase == Phase.ENTERING) { val d = dur / 1000f; pvx = (x1 - cx) / d; pvy = (y1 - cy) / d }
            end += dur; cx = x1; cy = y1
        }

        private fun wander() {
            var nx = rnd.nextFloat(); var ny = rnd.nextFloat()
            for (i in 0 until 8) {
                nx = rnd.nextFloat(); ny = rnd.nextFloat()
                val dx = nx - cx; val dy = ny - cy
                val d = hypot(dx, dy)
                // Far enough to keep moving, and not straight back where it came from.
                if (d > 0.22f && (pvx * dx + pvy * dy) > -0.3f * d * hypot(pvx, pvy).coerceAtLeast(0.01f)) break
            }
            if (hypot(nx - cx, ny - cy) < 0.22f) {
                // No good pick in 8 tries: head across the page instead of dithering in place.
                val r = rnd.nextFloat()
                nx = (if (cx < 0.5f) cx + 0.3f + 0.2f * r else cx - 0.3f - 0.2f * r).coerceIn(0f, 1f)
            }
            val d = hypot(nx - cx, ny - cy).coerceAtLeast(0.05f)
            val speed = 0.38f + 0.3f * rnd.nextFloat()
            add((d / speed * 1000f).toLong().coerceAtLeast(500L), nx, ny, Phase.WANDER)
        }

        private fun outside(edge: Int, along: Float): Pair<Float, Float> = when (edge) {
            0 -> -0.12f to along
            1 -> 1.12f to along
            2 -> along to -0.12f
            else -> along to 1.12f
        }

        private fun extend() {
            if (segs.isEmpty()) { wander(); return }
            val lastSeg = segs.last()
            when (lastSeg.phase) {
                Phase.WANDER -> {
                    // A ghost sometimes slips off the screen, but never in its first 2.5 s.
                    if (end > 2500 && rnd.nextFloat() < 0.22f) {
                        val (ox, oy) = outside(rnd.nextInt(4), rnd.nextFloat())
                        add((hypot(ox - cx, oy - cy) / 0.55f * 1000f).toLong().coerceIn(300L, 1200L), ox, oy, Phase.LEAVING)
                    } else wander()
                }
                Phase.LEAVING -> add(2100L + rnd.nextInt(2700), cx, cy, Phase.AWAY)
                Phase.AWAY -> {
                    val (ox, oy) = outside(rnd.nextInt(4), rnd.nextFloat())
                    cx = ox; cy = oy
                    val ex = 0.1f + 0.8f * rnd.nextFloat(); val ey = 0.1f + 0.8f * rnd.nextFloat()
                    add((hypot(ex - cx, ey - cy) / 0.55f * 1000f).toLong().coerceIn(300L, 1200L), ex, ey, Phase.ENTERING)
                }
                Phase.ENTERING -> wander()
            }
        }

        fun at(tMs: Long): Pose {
            val t = tMs.coerceAtLeast(0L)
            while (end <= t || segs.isEmpty()) extend()
            if (last >= segs.size || segs[last].t0 > t) last = 0
            while (segs[last].t1 <= t) last++
            val s = segs[last]
            val d = (s.t1 - s.t0).toFloat()
            val f = ((t - s.t0) / d).coerceIn(0f, 1f)
            val vx = (s.x1 - s.x0) / (d / 1000f); val vy = (s.y1 - s.y0) / (d / 1000f)
            return Pose(s.x0 + (s.x1 - s.x0) * f, s.y0 + (s.y1 - s.y0) * f, s.phase, if (s.phase == Phase.AWAY) 0f else vx, if (s.phase == Phase.AWAY) 0f else vy)
        }
    }

    /** With animations off ghosts sit in random cells and swap every few seconds. Returns the cell each of [n] ghosts takes in [slot]. */
    fun stillCells(seed: Long, slot: Int, n: Int): IntArray {
        val cells = IntArray(n) { it }
        val r = Random(seed * 31 + slot)
        for (i in n - 1 downTo 1) { val j = r.nextInt(i + 1); val t = cells[i]; cells[i] = cells[j]; cells[j] = t }
        return cells
    }

    /** Seconds each still arrangement lasts. */
    const val STILL_SLOT_MS = 4000L

    fun speed(p: Pose) = abs(p.vx) + abs(p.vy)
}
