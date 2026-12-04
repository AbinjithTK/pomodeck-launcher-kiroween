package com.ajstudio.pomodecklauncher.domain

/** Milliseconds per typed character in the bubble, about 40 a second. */
const val TYPE_MS = 25L

/** How Pomo's face looks while a line is showing. */
enum class Mood { CALM, TALK, HAPPY, SLEEPY, SPOOKY, CONCERNED }

/**
 * Why Pomo is speaking. Higher [priority] wins the one speech bubble.
 * Something the user asked for beats a reaction, which beats a notice, which beats small talk.
 */
enum class Kind(val priority: Int) { IDLE(1), NOTICE(2), REACTION(3), REPLY(4), PROMPT(5) }

/** What a button in the speech bubble does. The view model carries it out. */
sealed class SayAction {
    data class OpenApp(val pkg: String) : SayAction()
    data class Haunt(val pkg: String) : SayAction()
    data class Unhaunt(val pkg: String) : SayAction()
    data class BringBack(val pkg: String) : SayAction()
    data class LayToRest(val pkg: String) : SayAction()
    /** The "More" step of a long-press: shortcuts, App info, Uninstall. */
    data class More(val pkg: String) : SayAction()
    data class AppInfo(val pkg: String) : SayAction()
    data class Uninstall(val pkg: String) : SayAction()
    data class Shortcut(val pkg: String, val id: String) : SayAction()
    /** Ask Android to make PomoDeck the home app. */
    object AskHome : SayAction()
    data class Hide(val key: String) : SayAction()
    data class Unhide(val key: String) : SayAction()
    object TurnOnGhosts : SayAction()
    object DismissGhostOffer : SayAction()
    /** Pomo offered a haunted hour at night: turn it on. */
    object HauntedHourOn : SayAction()
    object ConfirmPlan : SayAction()
    object ApplyInsight : SayAction()
    object Dismiss : SayAction()
    object EditHome : SayAction()
    /** Opens the focus sheet, ready to start another round. */
    object OpenFocus : SayAction()
    /** Take back the last home change (the 24 hour Undo). */
    object UndoLayout : SayAction()
    /** The first Sections line's Undo: the look goes back to Grid. */
    object SectionsUndo : SayAction()
    data class MoveSection(val pkg: String) : SayAction()
    data class MoveTo(val pkg: String, val section: Int) : SayAction()
    /** Bring back the clock that was just hidden with a long-press. */
    object ShowClock : SayAction()
    data class AddHome(val pkg: String) : SayAction()
    data class RemoveHome(val pkg: String) : SayAction()
    object ApplyLayout : SayAction()
    /** Pomo asked to show notifications; the user said yes or "Not now" (never ask again). */
    object AskNotifications : SayAction()
    /** The person chose to send one typed question to the cloud, or to keep it on the phone. */
    object SendAsk : SayAction()
    object KeepAsk : SayAction()
    object SkipNotifications : SayAction()
    /** Pomo's one-time offer of the usage summary switch: turn it on, or Not now. */
    object CloudSummaryOn : SayAction()
    object CloudSummaryNotNow : SayAction()
    /** The user agreed to, or skipped, an app step of a task. */
    data class TaskDo(val stepId: Long) : SayAction()
    data class TaskSkip(val stepId: Long) : SayAction()
}

data class SayButton(val label: String, val action: SayAction, val primary: Boolean = false)

/**
 * One thing Pomo says in the bubble beside it.
 * [chip] is the real answer source ("on phone" or "cloud"), or null when not an AI answer.
 * [ttlMs] null means it stays until the user answers or dismisses it.
 */
data class Say(
    val text: String,
    val kind: Kind,
    val at: Long,
    val buttons: List<SayButton> = emptyList(),
    val mood: Mood = Mood.TALK,
    val chip: String? = null,
    val ttlMs: Long? = null,
    /** True for a line that already waited for the one before it to finish typing. */
    val fromWait: Boolean = false,
) {
    fun alive(now: Long) = ttlMs == null || now - at < ttlMs

    /** How long the bubble takes to type this line out. */
    fun typingMs() = text.length * TYPE_MS
}

/**
 * The lines waiting to be said. Pure, so it can be tested.
 * Each kind keeps only its newest line; the bubble shows the highest-priority live one.
 */
class SpeechQueue {
    private val items = LinkedHashMap<Kind, Say>()

    fun say(s: Say) { items[s.kind] = s }

    fun current(now: Long): Say? {
        items.values.removeAll { !it.alive(now) }
        return items.values.maxWithOrNull(compareBy<Say>({ it.kind.priority }, { it.at }))
    }

    fun dismiss(kind: Kind) { items.remove(kind) }

    /** Earliest moment a shown line runs out, so the caller knows when to look again. */
    fun nextExpiry(now: Long): Long? =
        items.values.mapNotNull { s -> s.ttlMs?.let { s.at + it } }.filter { it > now }.minOrNull()
}

/**
 * Plain function text for the haunt prompts. It shows at once so the buttons make sense; Pomo's own sentence
 * is written live ([LineKind.HAUNT_OFFER] and friends) and replaces it when one arrives.
 */
object HauntBase {
    fun offer(label: String) = "Haunt $label?"
    fun haunted(label: String) = "$label is haunted."
    fun resting(label: String, msLeft: Long): String {
        val min = ((msLeft + 59_999) / 60_000).coerceAtLeast(1)
        return "$label is resting for $min more min."
    }
    fun minLeft(msLeft: Long) = ((msLeft + 59_999) / 60_000).coerceAtLeast(1)
    fun on(label: String) = "Haunting is on for $label."
    fun off(label: String) = "Haunting is off for $label."
    fun ghost(label: String) = "Bring back $label?"
}
