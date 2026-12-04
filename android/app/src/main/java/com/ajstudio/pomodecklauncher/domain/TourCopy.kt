package com.ajstudio.pomodecklauncher.domain

/** Every word of the ghost guide. Plain, short, asks and never orders. */
object TourCopy {
    const val WELCOME = "Hi, I am Pomo. This home screen looks after your focus, and your apps stay where you put them."
    const val SHOW = "Show me around"
    const val SKIP = "Skip, I will explore"
    const val NEXT = "Next"
    const val BACK = "Back"
    const val CLOSE = "Close the tour"
    const val NOT_NOW = "Not now"
    const val TRY_AGAIN = "Try again"
    const val START = "Start"
    const val MISSED = "That did not turn on yet. Want to try again?"

    const val HOME_ROLE = "Want me as your home screen? The home button will bring you here."
    const val HOME_ROLE_BTN = "Set as home"
    const val USAGE = "Can I see which apps you open? It powers headstones and focus nudges. It stays on this phone."
    const val USAGE_BTN = "Open Usage access"
    const val NOTIFS = "May I tell you when focus ends or a timer rings?"
    const val NOTIFS_BTN = "Allow notifications"

    const val TOWER = "Tap the clock tower to start a focus round. The dial shows your timers too."
    const val GRAVE = "Apps you have not opened in a while get a headstone. They still open with one tap."
    const val GRAVE_EXAMPLE = "An app you have not opened in 21 days"
    const val ASK = "Tap Ask Pomo to type or talk. Use plus to add a photo or screenshot."
    const val HOLD = "Try holding me. The green glow powers up my menu."
    const val HOLD_DONE = "That is it. Hold me any time for the quick menu."
    const val EDIT = "Hold empty space to edit your home. Your apps never move on their own."
    const val FINISH = "You are all set. Hold me any time."

    const val HINT_FOCUS = "Open for 5 min lets you in. Your focus round keeps going."
    const val HINT_HEADSTONE = "A headstone only means unused for a while. The app is fine."

    fun bubbles() = listOf(WELCOME, HOME_ROLE, USAGE, NOTIFS, MISSED, TOWER, GRAVE, ASK, HOLD, HOLD_DONE, EDIT, FINISH, HINT_FOCUS, HINT_HEADSTONE)
    fun all() = bubbles() + listOf(SHOW, SKIP, NEXT, BACK, CLOSE, NOT_NOW, TRY_AGAIN, START, HOME_ROLE_BTN, USAGE_BTN, NOTIFS_BTN, GRAVE_EXAMPLE, GhostTour.TOAST_TEXT)

    fun bubble(s: TourStep): String = when (s) {
        TourStep.WELCOME -> WELCOME; TourStep.HOME_ROLE -> HOME_ROLE; TourStep.USAGE -> USAGE; TourStep.NOTIFS -> NOTIFS
        TourStep.TOWER -> TOWER; TourStep.GRAVE -> GRAVE; TourStep.ASK -> ASK; TourStep.HOLD -> HOLD; TourStep.EDIT -> EDIT; TourStep.FINISH -> FINISH
    }

    fun stepName(s: TourStep): String = when (s) {
        TourStep.WELCOME -> "Welcome"; TourStep.HOME_ROLE -> "Home screen"; TourStep.USAGE -> "Usage access"; TourStep.NOTIFS -> "Notifications"
        TourStep.TOWER -> "Clock tower"; TourStep.GRAVE -> "Headstones"; TourStep.ASK -> "Ask Pomo"; TourStep.HOLD -> "Hold Pomo"
        TourStep.EDIT -> "Edit home"; TourStep.FINISH -> "All set"
    }
}
