package com.ajstudio.pomodecklauncher.domain

/** The steps of the ghost guide, in order. The first and last always show; a permission step shows only while it is still needed. */
enum class TourStep(val perm: Boolean = false, val onHome: Boolean = false) {
    WELCOME, HOME_ROLE(perm = true), USAGE(perm = true), NOTIFS(perm = true),
    TOWER(onHome = true), GRAVE(onHome = true), SWIPE(onHome = true), HOLD(onHome = true), EDIT(onHome = true), FINISH,
}

/** What is already granted, read from the real phone state. [notifsAsk] is false below Android 13, where nothing needs asking. */
data class TourPerms(val home: Boolean, val usage: Boolean, val notifs: Boolean, val notifsAsk: Boolean)

/** A tip shown once, the first time its moment comes up. */
enum class TourHint(val key: String) { FOCUS_STOP("tour.hint.focus_stop"), HEADSTONE("tour.hint.headstone") }

/** Pure rules of the ghost guide. No Android types; the view model and screen only draw and store what these decide. */
object GhostTour {
    const val DONE = Onboarding.DONE
    const val TOAST_KEY = "tour.toast_shown"
    const val TOAST_TEXT = "You can replay the tour in Settings"

    /** The steps for this phone now. A permission step is dropped when it is granted or not needed. */
    fun steps(p: TourPerms): List<TourStep> = TourStep.values().filter {
        when (it) {
            TourStep.HOME_ROLE -> !p.home
            TourStep.USAGE -> !p.usage
            TourStep.NOTIFS -> p.notifsAsk && !p.notifs
            else -> true
        }
    }

    fun next(cur: TourStep, steps: List<TourStep>): TourStep? = steps.firstOrNull { it.ordinal > cur.ordinal }
    fun prev(cur: TourStep, steps: List<TourStep>): TourStep? = steps.lastOrNull { it.ordinal < cur.ordinal }

    /** Where the person lands when the step they were on is gone (just granted): the next one, else the last. */
    fun settle(cur: TourStep, steps: List<TourStep>): TourStep = if (cur in steps) cur else next(cur, steps) ?: steps.last()

    /** A dot jumps to any step that exists. */
    fun jump(to: TourStep, steps: List<TourStep>): TourStep? = to.takeIf { it in steps }

    /** Next is free except while a step animation is mid-flight (under [LOCK_MS]). */
    const val LOCK_MS = 400L
    fun nextEnabled(sinceStepMs: Long): Boolean = sinceStepMs >= LOCK_MS

    /** Skip and close end the tour the same way: marked done, and a one-time line says how to replay it. */
    data class End(val markDone: Boolean, val toast: String?)
    fun end(toastShownBefore: Boolean) = End(markDone = true, toast = if (toastShownBefore) null else TOAST_TEXT)

    /** Back from system settings: granted moves on, not granted offers Try again or Not now. Never blocks. */
    enum class Back { MOVE_ON, ASK_AGAIN }
    fun afterSettings(granted: Boolean) = if (granted) Back.MOVE_ON else Back.ASK_AGAIN

    /** Where the coach card sits: below a target in the top half, above one in the bottom half. */
    fun cardBelow(targetCenterY: Float, rootHeight: Float): Boolean = targetCenterY < rootHeight / 2f

    /** A rect is usable only when it sits wholly on screen with a real size. A headstone on another page is not. */
    fun usable(l: Float, t: Float, r: Float, b: Float, w: Float, h: Float): Boolean =
        r - l >= 8f && b - t >= 8f && l >= -1f && t >= -1f && r <= w + 1f && b <= h + 1f
}

/** Show-once tips. [get] and [set] read and write the app's small key value store. */
class TourHints(private val get: (String) -> String?, private val set: (String, String) -> Unit) {
    fun shouldShow(h: TourHint) = get(h.key) == null
    fun markSeen(h: TourHint) { set(h.key, "1") }
    /** True the first time only: shows and marks in one step. */
    fun takeOnce(h: TourHint): Boolean = shouldShow(h).also { if (it) markSeen(h) }
}
