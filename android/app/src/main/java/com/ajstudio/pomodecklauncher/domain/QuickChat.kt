package com.ajstudio.pomodecklauncher.domain

import com.ajstudio.pomodecklauncher.widget.TemplateMatch

/** What a button under a quick answer does. */
enum class QuickAct { DRAW_WIDGET, CLOSE }

data class QuickButton(val label: String, val act: QuickAct, val primary: Boolean = false)

/**
 * One answer in the bubble. [msgId] points at the chat message that holds the text and card (read live, so a Confirm
 * that gets answered updates in place). An answer made on the phone without the chat has no [msgId].
 */
data class QuickAnswer(val text: String, val msgId: Long? = null, val buttons: List<QuickButton> = emptyList())

/** [file] is an attached picture or document (a path in the app's cache), shown with the question and sent with it. */
data class QuickTurn(val id: Long, val question: String, val answer: QuickAnswer? = null, val file: String? = null, val fileIsImage: Boolean = true)

/** A picture, screenshot or document waiting in the field to go with the next message. */
data class QuickFile(val path: String, val name: String, val isImage: Boolean)

/** The bubble's own chat. Memory only: the words are saved in the day's quick thread by the chat, not here. */
data class QuickChatState(
    val open: Boolean = false,
    val turns: List<QuickTurn> = emptyList(),
    val busy: Boolean = false,
    /** The day's quick thread, known once the first answer is back. */
    val threadId: Long? = null,
    /** The words of a widget ask, carried to the draw flow. */
    val widgetText: String? = null,
    val nextId: Long = 1,
    /** Attached and not yet sent. */
    val file: QuickFile? = null,
)

/** Every change to [QuickChatState] is a pure function, so each step can be tested without a phone. */
object QuickChat {
    /** The bubble keeps the whole talk (it scrolls); only the oldest drop off a long one. */
    const val MAX_TURNS = 40
    const val WIDGET_CUSTOM = "No ready-made template fits that, so I can build it from your words. Draw a box where you want it. I will ask before anything is sent."
    const val DRAW_IT = "Draw it"
    const val BUILD_IT = "Draw it"
    /** How long a send may wait before the bubble gives up and says so. */
    const val GIVE_UP_MS = 60_000L

    fun open(s: QuickChatState) = s.copy(open = true)

    /**
     * Closing (Back, a tap outside, the close button) only hides the bubble. The talk stays, so opening Pomo again
     * picks up where it was, and an answer that arrives while it is hidden is waiting there. Only [newChat] clears it.
     */
    fun close(s: QuickChatState) = s.copy(open = false)

    /** "New": a fresh talk in the bubble. The old one is saved in the day's quick thread in the full chat. */
    fun newChat(s: QuickChatState) = QuickChatState(open = s.open, nextId = s.nextId)

    fun attach(s: QuickChatState, f: QuickFile) = s.copy(file = f)
    fun detach(s: QuickChatState) = s.copy(file = null)

    /**
     * A question goes in, with the attached file if there is one. Nothing happens while one is still waiting,
     * or when there is neither text nor a file. A file alone is sent with a short ask so the model knows what to do.
     */
    fun send(s: QuickChatState, text: String): QuickChatState {
        val t = text.trim().ifEmpty { if (s.file != null) (if (s.file.isImage) "What's in this picture?" else "What's in this file?") else "" }
        if (t.isEmpty() || s.busy) return s
        val turn = QuickTurn(s.nextId, t, file = s.file?.path, fileIsImage = s.file?.isImage ?: true)
        return s.copy(turns = (s.turns + turn).takeLast(MAX_TURNS), busy = true, nextId = s.nextId + 1, file = null)
    }

    /** The chat answered the waiting question. A late answer after the bubble closed is dropped. */
    fun reply(s: QuickChatState, threadId: Long, msgId: Long?, text: String): QuickChatState {
        val i = s.turns.indexOfLast { it.answer == null }
        if (i < 0) return s
        val line = text.ifBlank { Warm.CANT_REACH }
        return s.copy(turns = s.turns.mapIndexed { k, t -> if (k == i) t.copy(answer = QuickAnswer(line, msgId)) else t }, busy = false, threadId = threadId)
    }

    /** Offline, busy, over quota, or no answer in time: one friendly line, and the bubble is free again. */
    fun fail(s: QuickChatState, line: String = Warm.CANT_REACH): QuickChatState {
        val i = s.turns.indexOfLast { it.answer == null }
        if (i < 0) return s.copy(busy = false)
        return s.copy(turns = s.turns.mapIndexed { k, t -> if (k == i) t.copy(answer = QuickAnswer(line)) else t }, busy = false)
    }

    /** An answer Pomo works out without the chat: the question and the answer arrive together. */
    fun local(s: QuickChatState, question: String, answer: QuickAnswer, widgetText: String? = null): QuickChatState {
        if (s.busy) return s
        return s.copy(turns = (s.turns + QuickTurn(s.nextId, question.trim(), answer)).takeLast(MAX_TURNS), nextId = s.nextId + 1, widgetText = widgetText)
    }

    /** "Open full chat" keeps the thread: this is the one it opens. Null until there is one, so the chat opens as usual. */
    fun threadForFullChat(s: QuickChatState): Long? = s.threadId

    private val VERBS = Regex("\\b(make|build|create|add|start|set up|need|want|give)\\b")
    private val NOUNS = Regex("\\b(tracker|counter|checklist|widget)s?\\b")

    /** "make me a calorie tracker", "add a water counter", "a widget for my shopping list". Rules only; no model runs. */
    fun isWidgetAsk(text: String): Boolean {
        val t = text.lowercase()
        return Regex("\\bwidgets?\\b").containsMatchIn(t) || (VERBS.containsMatchIn(t) && NOUNS.containsMatchIn(t))
    }

    /** The answer for a widget ask: a template that fits, or an offer to build it from the words (after a box is drawn and the person says Send). */
    fun widgetAnswer(text: String): QuickAnswer {
        val m = TemplateMatch.match(text)
        return if (m != null) QuickAnswer("I can start that as a ${m.id.title}. Draw a box where you want it.",
            buttons = listOf(QuickButton(DRAW_IT, QuickAct.DRAW_WIDGET, primary = true), QuickButton("Not now", QuickAct.CLOSE)))
        else QuickAnswer(WIDGET_CUSTOM,
            buttons = listOf(QuickButton(BUILD_IT, QuickAct.DRAW_WIDGET, primary = true), QuickButton("Not now", QuickAct.CLOSE)))
    }
}
