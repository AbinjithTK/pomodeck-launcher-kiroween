package com.ajstudio.pomodecklauncher.domain

/**
 * Focus rounds, the pure part. A round is a length of time in which the apps the person picked "wait":
 * opening one shows a short stop with Keep focusing first and a 5 minute pass second. Nothing is ever locked,
 * the round can be ended at any time, and the phone, messages, camera, clock and maps never wait.
 * The Android side (data/FocusStore.kt, focus/FocusService.kt) supplies apps, usage and time.
 */
data class FocusRound(
    val start: Long = 0,
    val until: Long = 0,
    /** Packages that wait during this round. */
    val waiting: Set<String> = emptySet(),
    /** Package to the moment its 5 minute pass ends. */
    val passes: Map<String, Long> = emptyMap(),
    /** While this is in the future the round is on a break: no app waits and nobody is nudged. */
    val breakUntil: Long = 0,
) {
    fun onBreak(now: Long) = breakUntil > now
    fun running(now: Long) = until > now && start in 1..now
    fun leftMs(now: Long) = (until - now).coerceAtLeast(0)
    fun lengthMs() = (until - start).coerceAtLeast(1)
    /** Share still to go, 1 at the start and 0 at the end. */
    fun leftShare(now: Long) = (leftMs(now).toFloat() / lengthMs()).coerceIn(0f, 1f)
}

/** One installed app, as much as the focus picker needs to know. */
data class FocusApp(
    val pkg: String,
    val label: String,
    /** Android's app category (ApplicationInfo.category), -1 when the app sets none. */
    val category: Int = -1,
    /** Time on screen in the last 7 days; 0 without Usage access. */
    val weekMs: Long = 0,
    /** Phone, messages, camera, clock, maps, settings and PomoDeck: these never wait. */
    val essential: Boolean = false,
)

object Focus {
    val LENGTHS = listOf(15, 25, 45, 60)
    const val DEFAULT_MIN = 25
    const val PASS_MS = 5 * 60_000L
    const val EXTEND_MS = 5 * 60_000L
    const val BREAK_MS = 5 * 60_000L
    /** How often the round looks at what is on screen, only while a round runs. */
    const val WATCH_MS = 15_000L
    /** At most one nudge per app per this long, so a person is never nagged. */
    const val NUDGE_GAP_MS = 4 * 60_000L

    // Android's ApplicationInfo.CATEGORY_* values, copied so this file stays free of Android.
    private const val GAME = 0; private const val VIDEO = 2; private const val SOCIAL = 4; private const val NEWS = 5
    private val PULL = setOf(GAME, VIDEO, SOCIAL, NEWS)
    /** Apps that set no category but are known to pull people in. Matched as whole package parts. */
    private val KNOWN = listOf(
        "instagram", "facebook", "youtube", "tiktok", "musically", "snapchat", "twitter", "reddit", "netflix",
        "primevideo", "hotstar", "jiocinema", "mxplayer", "pinterest", "threads", "linkedin", "discord", "twitch",
        "sharechat", "moj", "josh", "roposo", "9gag", "quora", "tumblr",
    )

    private fun known(pkg: String): Boolean {
        val parts = pkg.lowercase().split('.', '_')
        return KNOWN.any { k -> parts.any { it == k || it.startsWith(k) } }
    }

    /**
     * The first list a person sees when they have never chosen: apps that pull attention by category or name,
     * then the most used non-essential apps of the week. At most [max]. Essentials are never in it.
     */
    fun suggested(apps: List<FocusApp>, max: Int = 8): List<String> {
        val pool = apps.filter { !it.essential }
        val pull = pool.filter { it.category in PULL || known(it.pkg) }.sortedByDescending { it.weekMs }
        val heavy = pool.filter { it.weekMs >= 30 * 60_000L && it !in pull && it.category != 7 /* productivity */ }
            .sortedByDescending { it.weekMs }
        return (pull + heavy).map { it.pkg }.distinct().take(max)
    }

    /** The saved list, minus apps that are gone or essential. Falls back to [suggested] when nothing saved is left. */
    fun waitingList(saved: Set<String>?, apps: List<FocusApp>): Set<String> {
        val ok = apps.filter { !it.essential }.map { it.pkg }.toSet()
        val kept = saved?.filter { it in ok }?.toSet()
        return if (saved != null) kept.orEmpty() else suggested(apps).toSet()
    }

    sealed class Gate {
        object Open : Gate()
        data class Wait(val leftMs: Long) : Gate()
    }

    /** Should opening [pkg] stop for a moment? Only during a round, only for a waiting app without a live pass. */
    fun gate(round: FocusRound?, pkg: String, now: Long): Gate {
        if (round == null || !round.running(now) || round.onBreak(now)) return Gate.Open
        if (pkg !in round.waiting) return Gate.Open
        if ((round.passes[pkg] ?: 0L) > now) return Gate.Open
        return Gate.Wait(round.leftMs(now))
    }

    fun start(minutes: Int, waiting: Set<String>, now: Long) =
        FocusRound(now, now + minutes.coerceIn(1, 180) * 60_000L, waiting)

    /** A 5 minute break: nothing waits until [BREAK_MS] has passed, and the round ends that much later. One break at a time. */
    fun takeBreak(r: FocusRound, now: Long): FocusRound =
        if (!r.running(now) || r.onBreak(now)) r else r.copy(breakUntil = now + BREAK_MS, until = r.until + BREAK_MS)

    /** The break is over: the round goes on as before. */
    fun endBreak(r: FocusRound) = r.copy(breakUntil = 0)

    /** True once a break has run out and has not been closed yet. */
    fun breakOver(r: FocusRound, now: Long) = r.breakUntil in 1..now

    fun extend(r: FocusRound, now: Long) = r.copy(until = maxOf(r.until, now) + EXTEND_MS)

    /** A 5 minute pass for one app, never past the end of the round. */
    fun pass(r: FocusRound, pkg: String, now: Long) = r.copy(passes = r.passes + (pkg to minOf(now + PASS_MS, r.until)))

    /**
     * Seen in the foreground during the round without a pass: nudge, unless this app was nudged within [NUDGE_GAP_MS].
     * [lastNudge] maps package to the time of its last nudge.
     */
    fun shouldNudge(round: FocusRound?, pkg: String?, now: Long, lastNudge: Map<String, Long>): Boolean {
        if (pkg == null || gate(round, pkg, now) !is Gate.Wait) return false
        return now - (lastNudge[pkg] ?: 0L) >= NUDGE_GAP_MS
    }

    /** "12 min", "under a minute", "1 h 5 min". Rounded up so a running round never reads 0. */
    fun left(ms: Long): String = Tower.minutesLeft(ms)

    // Storage: one line each, so a broken value only loses itself.
    fun encode(r: FocusRound): String =
        listOf(r.start, r.until, r.waiting.joinToString(","), r.passes.entries.joinToString(",") { "${it.key}=${it.value}" }, r.breakUntil).joinToString("|")

    fun decode(s: String?): FocusRound? {
        if (s.isNullOrBlank()) return null
        val p = s.split("|")
        if (p.size < 2) return null
        val start = p[0].toLongOrNull() ?: return null
        val until = p[1].toLongOrNull() ?: return null
        val waiting = p.getOrNull(2)?.split(",")?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val passes = p.getOrNull(3)?.split(",")?.mapNotNull { e ->
            val i = e.lastIndexOf('='); if (i <= 0) null else e.substring(i + 1).toLongOrNull()?.let { e.substring(0, i) to it }
        }?.toMap().orEmpty()
        return FocusRound(start, until, waiting, passes, p.getOrNull(4)?.toLongOrNull() ?: 0L)
    }

    fun encodeList(s: Set<String>) = s.sorted().joinToString(",")
    fun decodeList(s: String?): Set<String>? = s?.split(",")?.filter { it.isNotBlank() }?.toSet()
}

/** Words for focus, plain and short. */
object FocusCopy {
    const val TITLE = "Focus"
    const val START = "Start focus"
    const val END = "End focus"
    const val EXTEND = "5 more min"
    const val KEEP = "Keep focusing"
    const val WAITING = "Apps that wait"
    const val CHANGE = "Change"
    const val NONE_WAIT = "No apps wait. Pomo just keeps time and stays quiet."
    const val NO_ACCESS = "Apps opened from a notification are only noticed with Usage access."
    const val TURN_ON = "Turn on"
    const val PICK_TITLE = "Which apps should wait?"
    const val PICK_HINT = "They open after a short stop while you focus. Phone, messages, camera, clock and maps never wait."
    fun lengthChip(m: Int) = "$m min"
    fun running(leftMs: Long) = Focus.left(leftMs) + " left"
    fun endsAt(hhmm: String) = "Ends $hhmm"
    fun holdTitle(label: String) = "$label can wait"
    fun holdLine(leftMs: Long) = Focus.left(leftMs) + " of focus left."
    fun passButton(label: String) = "Open $label for 5 min"
    fun nudge(label: String, leftMs: Long) = "$label is waiting. " + Focus.left(leftMs) + " of focus left."
    const val NUDGE_BACK = "Back to focus"
    const val NUDGE_PASS = "5 more min"
    const val DONE = "Focus done"
    fun doneLine(minutes: Int) = "$minutes min of focus. Nice work."
    const val ANOTHER = "Another round"
    const val BREAK = "Take 5"
    const val ENDED_EARLY = "Focus ended."
    const val BREAK_MENU = "Break 5 min"
    fun breakLine(hhmm: String) = "Break, back to focus at $hhmm"
    const val BREAK_SAY = "Break for 5 min. Nothing waits. I will say when focus is back."
    const val BACK = "Back to focus."
}
