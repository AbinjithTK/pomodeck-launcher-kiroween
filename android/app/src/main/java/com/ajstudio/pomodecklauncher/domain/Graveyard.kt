package com.ajstudio.pomodecklauncher.domain

/**
 * The rules behind the graveyard theme, kept free of Android so they are tested.
 * An app is "laid to rest" once it has not been opened for [UNUSED_DAYS] days.
 */
object Graveyard {
    const val UNUSED_DAYS = 21
    const val DAY_MS = 24L * 60 * 60 * 1000

    /** What the home world does: nothing (plain home), one still frame, or slow motion. */
    enum class WorldMode { OFF, STILL, MOVING }

    fun worldMode(themeOn: Boolean, reducedMotion: Boolean): WorldMode = when {
        !themeOn -> WorldMode.OFF
        reducedMotion -> WorldMode.STILL
        else -> WorldMode.MOVING
    }

    /**
     * How bright the fallen clock tower's green light is at [t] seconds, 0 to 1.
     * Mostly a dim glow. Now and then, at no fixed rhythm, it stutters bright for a moment, like a failing lamp.
     */
    fun towerFlash(t: Float): Float {
        val slot = kotlin.math.floor(t / 0.11f).toInt()
        val burst = kotlin.math.floor(t / 2.2f).toInt()
        val inBurst = noise(burst) > 0.55f // a little under half of the 2.2 s windows hold a stutter
        val base = 0.18f + 0.06f * kotlin.math.sin(t * 1.3f)
        if (!inBurst) return base
        val start = noise(burst * 7 + 3) * 1.4f // where in the window the stutter begins
        val local = t - burst * 2.2f - start
        if (local < 0f || local > 0.55f) return base
        return if (noise(slot * 13 + 5) > 0.35f) 0.65f + 0.35f * noise(slot) else base
    }

    /** A repeatable 0..1 value for an integer, so the flicker looks random but tests can rely on it. */
    private fun noise(i: Int): Float {
        var x = i * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777215f
    }

    /** The frame loop runs only when the world moves and home is on screen. */
    fun shouldAnimate(mode: WorldMode, homeVisible: Boolean) = mode == WorldMode.MOVING && homeVisible

    /**
     * True when the app has gone unused long enough. [lastUsed] 0 means no open was found.
     * A recent install is never unused, and neither is an app the person chose to bring back.
     */
    fun isUnused(lastUsed: Long, installed: Long, now: Long, kept: Boolean = false): Boolean {
        if (kept) return false
        val cutoff = now - UNUSED_DAYS * DAY_MS
        if (installed > cutoff) return false
        return lastUsed < cutoff
    }

    /** True when the phone's usage history reaches back past the cut-off, so "not opened in 21 days" is known, not guessed. */
    fun historyLongEnough(earliest: Long, now: Long): Boolean = earliest <= now - UNUSED_DAYS * DAY_MS

    fun daysSince(lastUsed: Long, now: Long): Int? =
        if (lastUsed <= 0L) null else ((now - lastUsed) / DAY_MS).toInt().coerceAtLeast(0)

    /** [bytes] is app, data and cache together, or -1 when the phone would not say. */
    class Grave(val pkg: String, val label: String, val lastUsed: Long, val bytes: Long = -1L)

    /** "212 MB", "1.4 GB", "840 KB". Null when the size is not known. */
    fun sizeText(bytes: Long): String? {
        if (bytes < 0L) return null
        val kb = 1000.0; val mb = kb * 1000; val gb = mb * 1000
        return when {
            bytes >= gb -> String.format(java.util.Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> "${Math.round(bytes / mb)} MB"
            else -> "${Math.max(1L, Math.round(bytes / kb))} KB"
        }
    }

    /** The line under the title: how many apps rest here and the space they take together. */
    fun summary(graves: List<Grave>): String {
        val n = graves.size
        val apps = if (n == 1) "1 app rests here" else "$n apps rest here"
        val known = graves.filter { it.bytes >= 0L }
        if (known.isEmpty()) return "$apps."
        return "$apps, taking ${sizeText(known.sumOf { it.bytes })}."
    }

    /** Oldest first. Apps with no open found come first, since they have rested longest. */
    fun sorted(graves: List<Grave>): List<Grave> =
        graves.sortedWith(compareBy<Grave> { if (it.lastUsed <= 0L) 0 else 1 }.thenBy { it.lastUsed }.thenBy { it.label.lowercase() })

    /** The line on a gravestone. [format] turns a time into a date such as "3 March 2026". */
    fun lastOpenedText(lastUsed: Long, format: (Long) -> String): String =
        if (lastUsed <= 0L) "Not opened this year" else "Last opened " + format(lastUsed)

    const val NO_ACCESS = "The graveyard needs Usage access to see when apps were last opened. Turn it on and your unused apps will appear here."
    const val EMPTY = "No resting apps. Everything here was opened in the last 21 days."
}