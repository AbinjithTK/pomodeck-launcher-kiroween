package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.ai.AiDiag
import com.ajstudio.pomodecklauncher.ai.HybridAi

/**
 * Diagnostics build only (debug, or -PaiDiag=true): runs the real cloud agent loop with fixed test sentences against a stand-in phone,
 * so the model, the function calls and the results going back can be seen in logcat without any tap. Nothing from the real phone is used,
 * nothing on the real phone changes, and a changing tool can only ever reach its Confirm card here.
 */
object AgentDiag {
    private class DiagPhone : PhoneOps {
        val ran = ArrayList<String>()
        override fun hide(app: AppRef, on: Boolean): String? { ran += "hide"; return null }
        override fun setLook(look: com.ajstudio.pomodecklauncher.domain.LookPrefs): String? { ran += "look"; return null }
        override fun limits() = listOf("Clock" to 20)
        override fun widgetNames() = listOf("Water")
        override fun makeWidget(ask: String): String? { ran += "makeWidget"; return null }
        override fun putWidgetOnHome(name: String): String? { ran += "put"; return null }
        override fun openSettings(page: String): String? { ran += "settings:$page"; return null }
    }

    private class DiagEnv(val p: DiagPhone) : ToolEnv {
        override val phone: PhoneOps = p
        override fun apps() = listOf(AppRef("Clock", "diag.clock"), AppRef("Maps", "diag.maps"), AppRef("Instagram", "diag.insta"))
        override fun open(app: AppRef) { p.ran += "open" }
        override fun planMove(app: AppRef, where: String) = MoveCheck(true, "")
        override fun move(app: AppRef, where: String): MoveCheck { p.ran += "move"; return MoveCheck(true, "") }
        override fun setLimit(app: AppRef, minutes: Int) { p.ran += "limit" }
        override fun usage() = UsageSummary(true, listOf(Triple("Instagram", "diag.insta", 95)), emptyList())
        override fun startTask(goal: String) { p.ran += "task" }
        override fun search(query: String) { p.ran += "search" }
        override fun remember(text: String) { p.ran += "remember" }
        override fun forget(query: String) = 0
        override fun note(text: String) { p.ran += "note" }
        override fun setGoal(goal: String) { p.ran += "goal" }
        override fun alarm(hour: Int, minute: Int, label: String) { p.ran += "alarm" }
        override fun timer(minutes: Int, label: String) { p.ran += "timer" }
        override fun dial(who: String) { p.ran += "dial" }
    }

    val PROMPTS = listOf(
        "hide Clock and set a 20 minute limit on it",
        "make a water widget and put it on home",
        "how many widgets and limits do I have, and what is a good way to focus for an hour?",
    )

    suspend fun run() {
        if (!AiDiag.on) return
        for (prompt in PROMPTS) {
            val phone = DiagPhone()
            val env = DiagEnv(phone)
            val registry = ToolRegistry()
            val model = HybridAi.cloudAgent(ChatPrompts.agentUser(prompt, emptyList(), ""), registry, panelMode = false)
            if (model == null) { AiDiag.d { "agentdiag: no agent (cloud off)" }; return }
            val heard = ArrayList<String>()
            val spy = object : AgentModel {
                override suspend fun first() = model.first()
                override suspend fun answer(results: List<FnResult>): ModelTurn { heard += results.map { it.tool + "=" + it.json }; return model.answer(results) }
            }
            val o = AgentLoop(ChatCore(registry, env)).run(spy, "cloud")
            val end = when (val e = o.end) { is AgentLoop.End.Text -> "text(${e.text.length}): " + e.text.replace('\n', ' ').take(120); is AgentLoop.End.Failed -> "failed ${e.why}"; AgentLoop.End.Capped -> "capped" }
            AiDiag.d { "agentdiag: '$prompt' steps=${o.steps} modelCalls=${o.modelCalls} cards=${o.posted.map { (if (it.asks) "CONFIRM:" else "") + it.text.take(40) }} heard=$heard ranOnPhone=${phone.ran} end=$end" }
        }
    }
}
