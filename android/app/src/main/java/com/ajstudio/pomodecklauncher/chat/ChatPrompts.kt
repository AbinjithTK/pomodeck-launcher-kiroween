package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.domain.CloudUsage
import com.ajstudio.pomodecklauncher.domain.Persona

/**
 * What a model call is built from: the new message, at most two short lines the person typed earlier, and goal text.
 * Threads are for reading only. Nothing from usage, the app list, limits or Pomo's own earlier replies goes in.
 */
object ChatPrompts {
    const val MAX_CONTEXT = 2
    const val CONTEXT_CHARS = 120
    const val MESSAGE_CHARS = 600

    /** The person's last typed lines before this one, newest last, trimmed. Pomo's replies are never used (they can hold usage numbers). */
    fun context(previousUserLines: List<String>): List<String> =
        previousUserLines.map { it.replace('\n', ' ').trim().take(CONTEXT_CHARS) }.filter { it.isNotEmpty() }.takeLast(MAX_CONTEXT)

    /** [usage] is the person's opt-in summary; null while the switch is off, which is the only way it stays out. */
    private fun body(message: String, previousUserLines: List<String>, goalText: String, usage: CloudUsage? = null): String {
        val ctx = context(previousUserLines)
        return (if (goalText.isBlank()) "" else goalText.trim() + "\n") +
            (if (usage == null) "" else usage.text + "\n") +
            (if (ctx.isEmpty()) "" else "Earlier the person typed:\n" + ctx.joinToString("\n") { "- $it" } + "\n") +
            "The person now typed: \"" + message.replace('\n', ' ').trim().take(MESSAGE_CHARS) + "\""
    }

    /** Lane 2: ask Nano for one JSON object. [goalText] comes from memory that may be used on the phone. */
    fun onDevice(message: String, previousUserLines: List<String>, goalText: String, registry: ToolRegistry): String =
        Persona.TEXT + "\nChoose one tool for the request, or just talk.\nTools:\n" + registry.promptList() +
            "\n- say(text): answer in at most 2 short sentences\n" +
            "Reply with ONE JSON object only, like {\"tool\":\"open_app\",\"args\":{\"app\":\"Maps\"}}. No other text.\n" +
            body(message, previousUserLines, goalText)

    /** Lane 3: the cloud picks a function call itself, so the prompt only needs the message and goal text. */
    fun cloud(message: String, previousUserLines: List<String>, goalText: String, usage: CloudUsage? = null): String =
        Persona.TEXT + "\nIf the request matches one of the functions, call it. Otherwise answer in at most 2 short sentences.\n" +
            body(message, previousUserLines, goalText, usage)

    /** The side panel never opens a web search. When the cloud asks for one, the same message is asked again as plain text. */
    fun cloudText(message: String, previousUserLines: List<String>, goalText: String, usage: CloudUsage? = null): String =
        Persona.TEXT + "\nAnswer in at most 2 short sentences.\n" + body(message, previousUserLines, goalText, usage)

    /** Tool names, descriptions and argument names sent as function declarations. Static text: no installed apps, no usage. */
    fun cloudDeclarations(registry: ToolRegistry): List<Triple<String, String, List<Param>>> =
        registry.tools.map { Triple(it.name, it.description, it.params) }

    /**
     * The agent's standing instructions (sent as the system instruction, not per message). Persona first, then how the functions work.
     * It says what the model is never told, so it does not pretend to know the person's apps or usage.
     */
    val AGENT_SYSTEM: String = Persona.TEXT + """
You are also the agent behind Pomo's chat, and you have functions that act on the phone. These rules replace the length rule above for real questions.
Call a function whenever a request needs one. You may use several functions in one step and several steps in a row, and you may call independent ones together.
A function that changes something does not run at once. The phone shows the person a Confirm card, and your result says waiting_for_confirmation. Do not call it again. After the last step, say in a sentence what you asked them to confirm.
You are never told which apps, widgets, notes, notifications or screen time the person has. Pass names exactly as the person said them and let the phone match them. Your function results are only a status word (done, shown_to_user, waiting_for_confirmation, invalid_arguments, unknown_tool, not_available, nothing_changed) and sometimes a count. The phone shows the person the details itself, so never claim you read them.
If a result says invalid_arguments or not_available, tell the person briefly what did not work. Never invent app names, numbers or results.
When the person asks a real question, answer it properly in your own words, as long as it needs. Keep it short only for small talk and for confirmations.
"""

    /** The one user message of an agent ask: the new message, at most two earlier typed lines and goal text. Same privacy as [cloud]. */
    fun agentUser(message: String, previousUserLines: List<String>, goalText: String, usage: CloudUsage? = null): String =
        body(message, previousUserLines, goalText, usage)

    fun tokens(prompt: String) = Persona.tokens(prompt)
}
