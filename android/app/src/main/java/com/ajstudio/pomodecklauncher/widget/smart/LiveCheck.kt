package com.ajstudio.pomodecklauncher.widget.smart

import com.ajstudio.pomodecklauncher.widget.Env
import com.ajstudio.pomodecklauncher.widget.RunResult
import com.ajstudio.pomodecklauncher.widget.SpecError
import com.ajstudio.pomodecklauncher.widget.WState
import com.ajstudio.pomodecklauncher.widget.WidgetCalc
import com.ajstudio.pomodecklauncher.widget.WidgetEngine
import com.ajstudio.pomodecklauncher.widget.WidgetSpec
import com.ajstudio.pomodecklauncher.widget.connector.CallFetcher
import com.ajstudio.pomodecklauncher.widget.connector.JsonMap
import java.time.ZoneId

/** One value a bound field really got from the live answer. */
data class Bound(val call: String, val target: String, val value: String)

/**
 * Runs a freshly written spec once against the live answers, on the phone, and says whether every field it binds came back with a value.
 * The fetcher is the same one a placed widget uses, so a pass here means the widget will draw real numbers. Pure: the fetcher comes in.
 */
object LiveCheck {
    class Result(val errors: List<SpecError>, val state: WState?, val bound: List<Bound>, val rendered: List<String>) {
        val ok get() = errors.isEmpty() && state != null
    }

    /** [connsUsed] are the connection refs that must appear in the spec (the ones chosen for this idea). */
    fun run(spec: WidgetSpec, connsUsed: Set<String>, fetcher: CallFetcher, now: Long, zone: ZoneId = ZoneId.systemDefault()): Result {
        val errors = ArrayList<SpecError>()
        if (spec.calls.isEmpty()) return Result(listOf(SpecError("E_LIVE", "$.calls", "the widget makes no call, so it shows no live data")), null, emptyList(), emptyList())
        val usedRefs = spec.connectors.map { it.ref }.toSet()
        for (c in connsUsed - usedRefs) errors += SpecError("E_LIVE", "$.connectors", "the chosen connection $c is not used")
        val actions = spec.steps.filter { it.op == "call" }.map { it.action }.distinct()
        for (c in spec.calls) if (spec.steps.none { it.op == "call" && it.call == c.id }) errors += SpecError("E_LIVE", "$.calls.${c.id}", "no action runs call ${c.id}")
        if (actions.isEmpty()) return Result(errors + SpecError("E_LIVE", "$.steps", "no action has a call step"), null, emptyList(), emptyList())
        var state = WidgetEngine.initial(spec)
        for (a in actions) {
            when (val r = WidgetEngine.run(spec, state, a, null, emptyMap(), now, zone, fetcher)) {
                is RunResult.Failed -> errors += SpecError("E_LIVE", "$.steps.$a", failure(r.code))
                is RunResult.Ok -> state = r.state
            }
        }
        val bound = ArrayList<Bound>()
        if (errors.isEmpty()) for (c in spec.calls) for (e in c.map.mapNotNull { JsonMap.parseEntry(it) }) {
            if (e.table == null) {
                val v = state.vars[e.target].orEmpty()
                bound += Bound(c.id, "var." + e.target, v)
                if (v.isBlank()) errors += SpecError("E_LIVE", "$.calls.${c.id}.map", "var.${e.target} came back empty")
            } else {
                val rows = state.rows(e.table)
                bound += Bound(c.id, e.table + "." + e.target, rows.firstOrNull()?.data?.get(e.target).orEmpty())
                if (rows.isEmpty()) errors += SpecError("E_LIVE", "$.calls.${c.id}.map", "table ${e.table} got no rows")
            }
        }
        if (errors.isNotEmpty()) return Result(errors, null, bound, emptyList())
        return Result(emptyList(), state, bound, rendered(spec, state, now, zone))
    }

    /** The text of every Text and Stat component with its slots filled from the live state, to show (and log) what the person will see. */
    fun rendered(spec: WidgetSpec, state: WState, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<String> {
        val env = Env(spec, state, emptyMap(), now, zone)
        return spec.components.filter { it.component == "Text" || it.component == "Stat" }.mapNotNull { c ->
            val body = c.text?.let { runCatching { WidgetCalc.fmt(it, env) }.getOrNull() } ?: return@mapNotNull null
            if (c.label.isNullOrBlank()) body else c.label + ": " + body
        }
    }

    private fun failure(code: String) = when (code) {
        "C_UNEXPECTED", "UNEXPECTED" -> "the answer did not have a field the map reads (check the pointers against the real shape)"
        "C_NEEDS_CONN", "NEEDS_CONN" -> "the call names a connection that is not saved"
        else -> "the call failed ($code)"
    }
}
