package com.ajstudio.pomodecklauncher.domain

/** One of PomoDeck's own timers. [id] is the start time, which is unique enough for one person's timers. */
data class PomoTimer(val id: Long, val until: Long, val label: String)

/** Timers as one stored line. A broken entry only loses itself. */
object TimerList {
    fun encode(l: List<PomoTimer>) = l.joinToString(";") { "${it.id}|${it.until}|${it.label.replace(';', ',').replace('|', '/')}" }

    fun decode(s: String?): List<PomoTimer> = s.orEmpty().split(";").mapNotNull { e ->
        val p = e.split("|")
        val id = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val until = p.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
        PomoTimer(id, until, p.getOrNull(2).orEmpty().ifBlank { "Timer" })
    }

    /** Still counting down, soonest first. */
    fun running(l: List<PomoTimer>, now: Long) = l.filter { it.until > now }.sortedBy { it.until }
}
