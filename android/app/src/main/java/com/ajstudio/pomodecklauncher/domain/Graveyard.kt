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

    fun daysSince(lastUsed: Long, now: Long): Int? =
        if (lastUsed <= 0L) null else ((now - lastUsed) / DAY_MS).toInt().coerceAtLeast(0)

    class Grave(val pkg: String, val label: String, val lastUsed: Long)

    /** Oldest first. Apps with no open found come first, since they have rested longest. */
    fun sorted(graves: List<Grave>): List<Grave> =
        graves.sortedWith(compareBy<Grave> { if (it.lastUsed <= 0L) 0 else 1 }.thenBy { it.lastUsed }.thenBy { it.label.lowercase() })

    /** The line on a gravestone. [format] turns a time into a date such as "3 March 2026". */
    fun lastOpenedText(lastUsed: Long, format: (Long) -> String): String =
        if (lastUsed <= 0L) "Not opened in a long time" else "Last opened " + format(lastUsed)

    const val NO_ACCESS = "The graveyard needs Usage access to see when apps were last opened. Turn it on and your unused apps will appear here."
    const val EMPTY = "No resting apps. Everything here was opened in the last 21 days."
}