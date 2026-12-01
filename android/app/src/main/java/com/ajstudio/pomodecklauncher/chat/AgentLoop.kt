package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.ai.CloudFail

/** One turn of the cloud model: it talks, it asks for functions, or the call failed (and why). */
sealed class ModelTurn {
    class Text(val text: String) : ModelTurn()
    class Calls(val calls: List<ToolCall>) : ModelTurn()
    class Failed(val why: CloudFail) : ModelTurn()
}

/** What the model hears for one function call: only [CloudSafe] output. */
class FnResult(val tool: String, val json: Map<String, Any>)

/** The cloud side of the loop. The real one wraps a Firebase AI chat; tests use a script. */
interface AgentModel {
    suspend fun first(): ModelTurn
    suspend fun answer(results: List<FnResult>): ModelTurn
}

/**
 * The bounded agent loop (cloud only; function calling does not exist on the phone's own model).
 * Model call, run each function on the phone, give back [FnResult]s, repeat for at most [maxSteps] rounds of functions, then the model's final text.
 * Rules the loop enforces, whatever the model says:
 *  - a function that changes something is never run here: it becomes a Confirm card and the model hears "waiting_for_confirmation";
 *  - the model hears [CloudSafe] output only, never the text or cards the phone shows;
 *  - the same Confirm card is never posted twice;
 *  - an ask for more than [maxSteps] rounds ends with [End.Capped]. It is never silently looped on.
 */
class AgentLoop(private val core: ChatCore, private val maxSteps: Int = MAX_STEPS, private val maxCallsPerStep: Int = MAX_CALLS) {
    /** A message to show, in order. [asks] is true for a Confirm card. */
    class Posted(val text: String, val cardJson: String?, val asks: Boolean)

    sealed class End {
        class Text(val text: String) : End()
        class Failed(val why: CloudFail) : End()
        data object Capped : End()
    }

    class Outcome(val posted: List<Posted>, val end: End, val steps: Int, val modelCalls: Int)

    suspend fun run(model: AgentModel, chip: String): Outcome {
        val posted = ArrayList<Posted>()
        val seen = HashMap<String, FnResult>()
        var calls = 1
        var turn = model.first()
        var steps = 0
        while (true) {
            when (val t = turn) {
                is ModelTurn.Text -> return Outcome(posted, End.Text(t.text), steps, calls)
                is ModelTurn.Failed -> return Outcome(posted, End.Failed(t.why), steps, calls)
                is ModelTurn.Calls -> {
                    if (steps >= maxSteps) return Outcome(posted, End.Capped, steps, calls)
                    steps++
                    val results = ArrayList<FnResult>()
                    t.calls.forEachIndexed { i, call ->
                        if (i >= maxCallsPerStep) { results += FnResult(call.tool, CloudSafe.toMap(CloudResult("nothing_changed"))); return@forEachIndexed }
                        val key = call.tool + call.args.toSortedMap().toString()
                        // The same call twice is answered again, but never run or shown twice.
                        seen[key]?.let { results += it; return@forEachIndexed }
                        val s = core.handleForAgent(call, chip)
                        when (s) {
                            is ChatCore.AgentStep.Invalid -> posted += Posted(s.text, s.cardJson, false)
                            // A tool that draws its own cards (make_widget) says nothing here.
                            is ChatCore.AgentStep.Ran -> if (s.text.isNotBlank()) posted += Posted(s.text, s.cardJson, false)
                            is ChatCore.AgentStep.Queued -> posted += Posted(s.title, s.cardJson, true)
                        }
                        val r = FnResult(call.tool, CloudSafe.toMap(s.cloud))
                        seen[key] = r
                        results += r
                    }
                    turn = model.answer(results)
                    calls++
                }
            }
        }
    }

    companion object {
        const val MAX_STEPS = 6
        const val MAX_CALLS = 6
    }
}
