package com.ajstudio.pomodecklauncher.domain

/** Why a live voice session ended. Every stop names one, and diagnosis builds log it. */
enum class StopReason(val text: String, val byPerson: Boolean) {
    USER_TAP("the person tapped Stop or Talk", true),
    NOTIFICATION("the Stop button on the notification", true),
    SERVER_END("the cloud ended the session", false),
    START_FAILED("the session did not start", false),
    LEFT_SCREEN("the launcher left the screen and nothing keeps the microphone alive", false),
    DESTROYED("the app's view model was cleared", false),
    REPLACED("a new session started", false),
    ERROR("the session failed", false),
}

/**
 * What ends a session. The launcher is paused by anything that covers it (a permission box, the notification shade,
 * the USB popup, another app), so a pause alone never ends a session. It ends only when no foreground service holds the microphone.
 */
object LiveStop {
    fun onActivityPause(keepAliveRunning: Boolean): StopReason? = if (keepAliveRunning) null else StopReason.LEFT_SCREEN
}

/** The press-and-hold cue on Pomo. Pure, so the timing and the limits are tested. */
object HoldCue {
    const val SWELL = 0.06f
    const val SQUASH = 0.04f
    const val POP_BUMP = 0.06f
    const val TICKS = 4

    /** 0 when the finger goes down, 1 at the hold threshold. */
    fun progress(elapsedMs: Long, holdMs: Long): Float =
        if (holdMs <= 0L) 1f else (elapsedMs.toFloat() / holdMs).coerceIn(0f, 1f)

    /** Slightly wider and flatter as pressure builds (scaleX, scaleY). Reduced motion keeps the shape. */
    fun squash(progress: Float, reduced: Boolean): Pair<Float, Float> {
        if (reduced) return 1f to 1f
        val p = progress.coerceIn(0f, 1f)
        return (1f + SWELL * p) to (1f - SQUASH * p)
    }

    /** How many light ticks have been due by [progress]: one at each quarter, the last one at the threshold. */
    fun ticksDue(progress: Float): Int = (progress.coerceIn(0f, 1f) * TICKS).toInt().coerceIn(0, TICKS)

    /** One smooth bump out and back after the pop: up to +6 percent, no wobble. */
    fun popBump(t: Float, reduced: Boolean): Float {
        if (reduced) return 0f
        val x = t.coerceIn(0f, 1f)
        return POP_BUMP * kotlin.math.sin(Math.PI.toFloat() * x)
    }
}
