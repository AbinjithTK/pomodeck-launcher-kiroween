package com.ajstudio.pomodecklauncher.chat

/** What the listening pill says while a tool runs. Short, plain, and built only from what the person said to open or make. */
object LiveLabels {
    fun doing(call: ToolCall): String {
        fun app() = call.args["app"]?.trim()?.take(24).orEmpty()
        return when (call.tool) {
            "open_app" -> "Opening " + app().ifEmpty { "the app" }
            "make_widget" -> "Making a widget"
            "put_widget_on_home" -> "Putting a widget on home"
            "remove_widget" -> "Removing a widget"
            "list_widgets", "list_connections", "list_store", "list_limits" -> "Looking"
            "usage_summary", "usage_week" -> "Reading your screen time"
            "show_notification_summary" -> "Reading your notifications"
            "open_settings" -> "Opening Settings"
            "add_connection" -> "Opening connections"
            "hide_app", "unhide_app", "haunt_app", "unhaunt_app", "stop_all_haunting", "set_limit", "remove_limit", "move_app",
            "set_clock_or_date", "set_home_look", "rename_section", "set_switch", "quiet_mode", "focus_round", "talk_to_pomo",
            "remember", "forget", "note", "set_goal", "alarm", "timer", "call", "start_task" -> "Putting a card up to confirm"
            "search" -> "Searching"
            else -> "Working"
        }
    }

    const val LISTENING = "Listening"
}

/**
 * The tools of the Live voice. The same registry and the same Confirm gate as chat ([ChatCore.handleForAgent]), and the same fixed words
 * going back to the model ([CloudSafe]). Cards (a Confirm card, a list) are handed to [post] to be shown on screen; their text never goes back.
 * [doing] drives the label on the listening pill and is cleared when the call is done.
 */
class LiveAgent(
    private val core: ChatCore,
    private val post: (text: String, cardJson: String?, asks: Boolean) -> Unit,
    private val doing: (String?) -> Unit,
    private val chip: String = "cloud",
) {
    fun handle(call: ToolCall): FnResult {
        doing(LiveLabels.doing(call))
        try {
            val s = core.handleForAgent(call, chip)
            when (s) {
                is ChatCore.AgentStep.Invalid -> post(s.text, s.cardJson, false)
                is ChatCore.AgentStep.Ran -> if (s.text.isNotBlank()) post(s.text, s.cardJson, false)
                is ChatCore.AgentStep.Queued -> post(s.title, s.cardJson, true)
            }
            return FnResult(call.tool, CloudSafe.toMap(s.cloud))
        } catch (e: Exception) {
            return FnResult(call.tool, CloudSafe.toMap(CloudResult("not_available")))
        } finally {
            doing(null)
        }
    }

    companion object {
        /** Added to the voice's own instructions, so it says the right thing about a card. */
        const val INSTRUCTIONS = """
You can act on the phone with your functions. Call one when the person asks for something it covers.
A function that changes something does not run at once. The phone puts a card on the screen for the person to confirm, and your result says waiting_for_confirmation. Then say one short sentence: "I put a card up for you to confirm."
You are never told which apps, widgets, notes, notifications or screen time the person has. Say names exactly as the person did. Your function results are only a status word and sometimes a count, so never claim to have read details; the phone shows them.
If a result says invalid_arguments or not_available, say briefly what did not work. Never invent results.
"""
    }
}
