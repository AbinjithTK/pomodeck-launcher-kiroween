package com.ajstudio.pomodecklauncher.domain

/** Every word the first-run screens show. One place, so one test can check them all. Plain words, no dashes, no arrows. */
object OnboardingCopy {
    val GOALS = listOf(
        ObGoal("scroll", "Less scrolling", "Fewer reasons to open apps by habit", "scrolling less", Mood.CONCERNED),
        ObGoal("focus", "Focus", "Quiet when you need to work", "focusing", Mood.TALK),
        ObGoal("sleep", "Sleeping better", "Calmer evenings", "sleeping better", Mood.SLEEPY),
        ObGoal("tasks", "Getting tasks done", "Break a goal into small steps", "getting tasks done", Mood.HAPPY),
        ObGoal("find", "Finding things fast", "Search apps in one swipe", "finding things fast", Mood.TALK),
        ObGoal("time", "Seeing my screen time", "Needs Usage access, your call", "seeing their screen time", Mood.CONCERNED),
    )

    const val HELLO_TITLE = "A home screen that helps you get things done"
    const val HELLO_BODY = "Your apps stay where you put them. Pomo is here if you want a hand."
    const val HELLO_BUTTON = "Set it up (about 2 minutes)"
    const val HELLO_SKIP = "Use it as it is"
    const val HELLO_BUBBLE = "Hi. I live on your home screen."

    const val NAME_TITLE = "What should I be called?"
    const val NAME_BODY = "Pick any name. You can change it later in the Deck."
    const val NAME_NOTE = "Stays on this phone."
    val NAME_CHIPS = listOf("Pomo", "Moss", "Kit")

    const val HELP_TITLE = "What would you like a hand with?"
    const val HELP_BODY = "Pick any. I will use this to set up your home."

    const val LOOK_TITLE = "How should home look?"
    const val LOOK_BODY = "Try them. The picture changes as you tap."
    const val LOOK_ICONS_NOTE = "One colour is calmer to look at."

    const val APPS_TITLE = "Which apps belong on home?"
    const val APPS_BODY = "Everything else is one swipe down. Nothing is deleted."
    const val APPS_FULL = "That is plenty. Remove one to add another."
    const val APPS_FAILED = "I could not read your apps. I will leave your home as it is."

    const val ANSWER_TITLE = "Ask me something"
    const val ANSWER_BODY = "Tap one. I answer on this phone when I can."
    const val ANSWER_NO_ACCESS = "I can only see screen time with Usage access. You can turn it on later."
    const val ANSWER_GENERIC = "I can help you get things done, find an app, or keep an eye on your screen time. Just ask."
    const val ASK_CLOUD = "Send just this question?"
    const val ASK_SEND = "Send"
    const val ASK_KEEP = "Keep it here"

    const val HAUNT_TITLE = "Some apps run away from you"
    const val HAUNT_BODY = "Try to catch the one with the ring."
    const val HAUNT_AFTER = "That is what haunted means. You choose which apps do it."
    const val HAUNT_OPEN = "Opening it would leave setup. Not now."

    const val ASK_FIRST_TITLE_NOTE = "Each one is your call."
    const val NOT_NOW = "Not now"

    const val HOME_SETTING_UP = "Setting up"
    const val HOME_OPEN = "Open my home"
    const val HOME_SKIPPED_NOTE = "You can turn that on in the Deck whenever you like."
    const val HOME_FAILED = "I left your home as it was. You can add apps from All apps."
    const val ALL_SET = "All set."
    const val UNDO_LABEL = "Undo your onboarding home"

    const val CHECK_APPS = "Choose your home apps"
    const val CHECK_NAME = "Give me a name"
    const val CHECK_ASK = "Ask me one thing"
    const val CHECK_HAUNT = "Haunt an app"
    const val CHECK_LIMIT = "Set a limit on one app"
    const val CHECK_HOME = "Choose home in settings"
    const val CHECK_HIDE = "Hide checklist"

    const val REPLAY_TITLE = "Replay the tour"
    const val REPLAY_SUB = "Pomo walks you around your home again. Nothing changes."
    const val NAME_ROW = "Pomo's name"
    const val PRIVACY_LINE = "Your Pomo name and your answers in setup stay on this phone."

    class PrimerCopy(val title: String, val body: String, val button: String, val preview: String)

    fun primer(p: Primer): PrimerCopy = when (p) {
        Primer.HOME -> PrimerCopy("Make this your home screen", "So the home button brings you here. You can switch back in your phone settings any time.", "Choose in settings", "Home")
        Primer.USAGE -> PrimerCopy("See your screen time", "Pomo can show what you used today. It stays on this phone.", "Open settings", "Example")
        Primer.OVERLAY -> PrimerCopy("Keep Pomo within reach", "A small Pomo floats over other apps. Tap it to ask. Hide it any time.", "Turn on", "Pomo")
        Primer.NOTIF -> PrimerCopy("A nudge when a step is ready", "Only for tasks you start, and check-ins you turn on.", "Allow notifications", "Your first step is ready")
        Primer.MIC -> PrimerCopy("Talk instead of typing", "Voice is only heard while you hold the button.", "Allow microphone", "Ask")
    }

    /** What a tapped chip on screen 6 asks. Generic text, no personal data. [local] is tried on the phone's rules first. */
    class Chip(val goal: String, val text: String, val local: Boolean = false)

    val CHIPS = listOf(
        Chip("scroll", "Help me scroll less"),
        Chip("focus", "Help me focus for 25 minutes"),
        Chip("sleep", "Wind down tonight"),
        Chip("tasks", "Break down: plan my week"),
        Chip("find", "Open camera", local = true),
        Chip("time", "How is my screen time?"),
    )
    val CHIP_NONE = Chip("", "What can you do?")

    /** The chips for the goals, in the fixed goal order, at most three. None picked gives the one generic chip. */
    fun chipsFor(goals: List<String>): List<Chip> {
        val picked = CHIPS.filter { it.goal in goals }.take(3)
        return picked.ifEmpty { listOf(CHIP_NONE) }
    }

    /** The plain answer to a chip when no model can run, or the person chose Keep it here. */
    fun answerFallback(goal: String?): String = when (goal) {
        "scroll" -> "Moving distracting apps off page one helps. Want me to suggest which ones?"
        "focus" -> "A short quiet round is a good start. Want to try 25 minutes?"
        "sleep" -> "A calmer evening starts with fewer apps in reach. We can set that up together."
        "tasks" -> "Tell me the goal and I will split it into small steps."
        "find" -> "Swipe down on home and type a few letters. I will find the app."
        "time" -> ANSWER_NO_ACCESS
        else -> ANSWER_GENERIC
    }

    /** Every string above, for the copy test. */
    fun all(): List<String> = buildList {
        addAll(listOf(HELLO_TITLE, HELLO_BODY, HELLO_BUTTON, HELLO_SKIP, HELLO_BUBBLE, NAME_TITLE, NAME_BODY, NAME_NOTE, HELP_TITLE, HELP_BODY,
            LOOK_TITLE, LOOK_BODY, LOOK_ICONS_NOTE, APPS_TITLE, APPS_BODY, APPS_FULL, APPS_FAILED, ANSWER_TITLE, ANSWER_BODY, ANSWER_NO_ACCESS,
            ANSWER_GENERIC, ASK_CLOUD, ASK_SEND, ASK_KEEP, HAUNT_TITLE, HAUNT_BODY, HAUNT_AFTER, HAUNT_OPEN, ASK_FIRST_TITLE_NOTE, NOT_NOW,
            HOME_SETTING_UP, HOME_OPEN, HOME_SKIPPED_NOTE, HOME_FAILED, ALL_SET, UNDO_LABEL, CHECK_APPS, CHECK_NAME, CHECK_ASK, CHECK_HAUNT,
            CHECK_LIMIT, CHECK_HOME, CHECK_HIDE, REPLAY_TITLE, REPLAY_SUB, NAME_ROW, PRIVACY_LINE))
        addAll(NAME_CHIPS)
        GOALS.forEach { add(it.label); add(it.sub); add(it.phrase) }
        Primer.values().forEach { p -> primer(p).let { add(it.title); add(it.body); add(it.button); add(it.preview) } }
        CHIPS.forEach { add(it.text) }
        add(CHIP_NONE.text)
        listOf("scroll", "focus", "sleep", "tasks", "find", "time", null).forEach { add(answerFallback(it)) }
        ObLine.values().forEach { add(Onboarding.fallbackLine(it, "Moss", "focus")); add(Onboarding.fallbackLine(it, Onboarding.DEFAULT_NAME, null)) }
    }
}
