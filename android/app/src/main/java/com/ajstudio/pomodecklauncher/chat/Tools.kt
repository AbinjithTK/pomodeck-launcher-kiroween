package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.actions.LocalParser
import com.ajstudio.pomodecklauncher.domain.LimitCopy
import com.ajstudio.pomodecklauncher.home.Reorder
import org.json.JSONException
import org.json.JSONObject

data class AppRef(val label: String, val pkg: String)
data class ToolCall(val tool: String, val args: Map<String, String>)
class MoveCheck(val ok: Boolean, val text: String)

/** [top] is (label, pkg, minutes) for today, read from the phone's own usage stats. It never goes into a model prompt. */
class UsageSummary(val hasAccess: Boolean, val top: List<Triple<String, String, Int>>, val notes: List<String>)

/** What the tools can do on the phone. The Android version is in ChatViewModel; tests use a fake. */
interface ToolEnv {
    fun apps(): List<AppRef>
    fun open(app: AppRef)
    /** Works out a move without doing it. */
    fun planMove(app: AppRef, where: String): MoveCheck
    /** Does the move through the same store and Undo as dragging. */
    fun move(app: AppRef, where: String): MoveCheck
    fun setLimit(app: AppRef, minutes: Int)
    fun usage(): UsageSummary
    /** False on a phone where the person has not turned on Usage access yet. */
    fun hasUsageAccess(): Boolean = true
    fun startTask(goal: String)
    fun search(query: String)
    fun remember(text: String)
    fun forget(query: String): Int
    fun note(text: String)
    fun setGoal(goal: String)
    fun alarm(hour: Int, minute: Int, label: String)
    fun timer(minutes: Int, label: String)
    fun dial(who: String)
    /** Settings, layout, widgets and connections. Default: nothing available (tests that do not need it ignore it). */
    val phone: PhoneOps get() = PhoneOps.None
}

/** [choices] non-empty means the value must be one of them (checked on the phone, and sent to the cloud as an enum). */
class Param(val name: String, val desc: String, val required: Boolean = true, val choices: List<String> = emptyList())
class ToolResult(val text: String, val cardJson: String? = null, val ok: Boolean = true)

/**
 * The only thing a tool run ever tells the cloud model. A fixed status word and an optional count, never text.
 * Anything the phone knows (usage, notifications, notes, memories, app and widget names) stays in [ToolResult] and is drawn on the phone.
 */
class CloudResult(val status: String, val count: Int? = null) {
    companion object {
        /** The statuses that exist. [CloudSafe] drops anything else. */
        val STATUSES = setOf("done", "shown_to_user", "waiting_for_confirmation", "invalid_arguments", "unknown_tool", "not_available", "nothing_changed")
        val DONE = CloudResult("done")
        val SHOWN = CloudResult("shown_to_user")
    }
}

/** Turns a [CloudResult] into the JSON the model gets back. Whitelist only. */
object CloudSafe {
    fun toMap(r: CloudResult): Map<String, Any> {
        val m = LinkedHashMap<String, Any>()
        m["status"] = if (r.status in CloudResult.STATUSES) r.status else "done"
        r.count?.takeIf { it in 0..999 }?.let { m["count"] = it }
        return m
    }
}

/** One thing Pomo can do. [needsConfirm] tools never run before the person presses the button on a Confirm card. */
abstract class Tool(val name: String, val description: String, val params: List<Param>, val needsConfirm: Boolean) {
    /** Null when the args are fine, else a short reason in plain words. */
    abstract fun validate(env: ToolEnv, args: Map<String, String>): String?
    /** Title and detail for the Confirm card. Only read when [needsConfirm]. */
    open fun confirmText(env: ToolEnv, args: Map<String, String>): Pair<String, String> = name to ""
    open val button = "Do it"
    abstract fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult

    /** What the cloud model hears after this tool ran. Never text from the phone. Default "done". */
    open fun cloudResult(env: ToolEnv, args: Map<String, String>, result: ToolResult): CloudResult = CloudResult.DONE

    fun signature() = name + "(" + params.joinToString(", ") { it.name + if (it.required) "" else "?" } + ")"
}

object AppMatch {
    /** Exact name, then start of the name, then start of a word, then inside. No fuzzy letters: this picks what gets changed. */
    fun find(apps: List<AppRef>, name: String): AppRef? {
        val q = name.trim().lowercase()
        if (q.isEmpty()) return null
        apps.firstOrNull { it.label.lowercase() == q }?.let { return it }
        apps.firstOrNull { it.label.lowercase().startsWith(q) }?.let { return it }
        apps.firstOrNull { l -> l.label.lowercase().split(' ', '-', '.', '_').any { it.startsWith(q) } }?.let { return it }
        return apps.firstOrNull { it.label.lowercase().contains(q) }
    }
}

/** "dock", "first", "page 2", "beside Maps": the one spelling tools and cards use. */
object Where {
    fun parse(s: String): Reorder.Spot? {
        val t = s.trim()
        val l = t.lowercase()
        val ask = if (l.startsWith("beside ") || l.startsWith("next to ") || l.startsWith("after "))
            "move x " + (if (l.startsWith("beside ")) "beside " + t.substring(7) else t)
        else "move x to $t"
        return LocalParser.moveAsk(ask)?.second
    }

    /** Canonical text for a spot, with a "beside" app resolved to a real label. Null when it cannot be understood. */
    fun normalize(apps: List<AppRef>, s: String): String? = when (val spot = parse(s)) {
        null -> null
        Reorder.Spot.Dock -> "dock"
        Reorder.Spot.First -> "first"
        is Reorder.Spot.Page -> "page ${spot.n}"
        is Reorder.Spot.Beside -> AppMatch.find(apps, spot.name)?.let { "beside ${it.label}" }
    }

    fun describe(w: String): String = when {
        w == "dock" -> "To the dock"
        w == "first" -> "To the first place on page 1"
        w.startsWith("page ") -> if ((w.removePrefix("page ").toIntOrNull() ?: 0) >= 20) "To the last page" else "To the start of $w"
        w.startsWith("beside ") -> "Next to " + w.removePrefix("beside ")
        else -> w
    }
}

private fun Map<String, String>.minutes(key: String, max: Int = 720): Int? = this[key]?.trim()?.toIntOrNull()?.takeIf { it in 1..max }
private fun Map<String, String>.text(key: String, max: Int = 200): String? = this[key]?.trim()?.takeIf { it.isNotEmpty() && it.length <= max }

/** The plain heading of the usage reply. Pomo's own sentence over it is written live (ChatViewModel.liveUsage). */
const val USAGE_HEAD = "Screen time today"

object Tools {
    private const val APP_P = "Name of the app, as the person says it"

    private class Open : Tool("open_app", "Open an app", listOf(Param("app", APP_P)), needsConfirm = false) {
        override fun validate(env: ToolEnv, args: Map<String, String>) =
            if (AppMatch.find(env.apps(), args["app"].orEmpty()) == null) "I can't find that app." else null
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val a = AppMatch.find(env.apps(), args["app"].orEmpty())!!
            env.open(a)
            return ToolResult("Opening ${a.label}.", Cards.chipOnly(chip.orEmpty()).takeIf { chip != null })
        }
    }

    private class Move : Tool("move_app", "Move one app on the home screen", listOf(Param("app", APP_P),
        Param("where", "dock, first, page N, or beside <other app>")), needsConfirm = true) {
        override val button = "Move"
        private fun parts(env: ToolEnv, args: Map<String, String>): Pair<AppRef, String>? {
            val a = AppMatch.find(env.apps(), args["app"].orEmpty()) ?: return null
            val w = Where.normalize(env.apps(), args["where"].orEmpty()) ?: return null
            return a to w
        }
        override fun validate(env: ToolEnv, args: Map<String, String>): String? {
            val (a, w) = parts(env, args) ?: return "I need an app and a place, like \"move Maps to the dock\"."
            val c = env.planMove(a, w)
            return if (c.ok) null else c.text
        }
        override fun confirmText(env: ToolEnv, args: Map<String, String>): Pair<String, String> {
            val (a, w) = parts(env, args)!!
            return "Move ${a.label}" to Where.describe(w)
        }
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val (a, w) = parts(env, args)!!
            val r = env.move(a, w)
            return if (r.ok) ToolResult("Moved ${a.label}.", Cards.moved(a.label, a.pkg, "Moved ${a.label}. ${Where.describe(w)}.", chip))
            else ToolResult(r.text)
        }
    }

    private class SetLimit : Tool("set_limit", "Set a daily time limit for an app", listOf(Param("app", APP_P),
        Param("minutes", "Minutes per day, 1 to 720")), needsConfirm = true) {
        override val button = "Set limit"
        override fun validate(env: ToolEnv, args: Map<String, String>): String? {
            if (AppMatch.find(env.apps(), args["app"].orEmpty()) == null) return "I can't find that app."
            return if (args.minutes("minutes") == null) "A limit needs a number of minutes, like 30." else null
        }
        override fun confirmText(env: ToolEnv, args: Map<String, String>): Pair<String, String> {
            val a = AppMatch.find(env.apps(), args["app"].orEmpty())!!
            return LimitCopy.title(a.label, args.minutes("minutes")!!) to
                LimitCopy.DETAIL
        }
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val a = AppMatch.find(env.apps(), args["app"].orEmpty())!!
            val m = args.minutes("minutes")!!
            env.setLimit(a, m)
            return ToolResult("Limit set for ${a.label}.", Cards.limitSet(a.label, a.pkg, m, true, chip, needsAccess = !env.hasUsageAccess()))
        }
    }

    private class Usage : Tool("usage_summary", "Show today's screen time (read only)", emptyList(), needsConfirm = false) {
        override fun validate(env: ToolEnv, args: Map<String, String>): String? = null
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val u = env.usage()
            if (!u.hasAccess) return ToolResult("I can only see screen time with Usage access. You can turn it on in the Deck.",
                Cards.note("Usage access is off, so I can't see screen time. You can turn it on in the Deck.", chip))
            return ToolResult(USAGE_HEAD, Cards.usage(u.top.map { (it.first to it.second) to it.third }, u.notes, chip))
        }
        override fun cloudResult(env: ToolEnv, args: Map<String, String>, result: ToolResult) = CloudResult.SHOWN
    }

    private class StartTask : Tool("start_task", "Make a plan for a goal and work through it", listOf(Param("goal", "What the person wants to get done")), needsConfirm = true) {
        override val button = "Start"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("goal") == null) "What should I work on?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) =
            "Work on: ${args.text("goal")}" to "Pomo plans this with its cloud helper. Only the goal is sent."
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.startTask(args.text("goal")!!)
            return ToolResult("On it. I'm making a plan.", Cards.note("On it. I'm making a plan for ${args.text("goal")}. You'll find it in the Deck.", chip))
        }
    }

    private class Search : Tool("search", "Search the web", listOf(Param("query", "What to look up")), needsConfirm = false) {
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("query") == null) "What should I look up?" else null
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.search(args.text("query")!!)
            return ToolResult("Searching.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class Remember : Tool("remember", "Remember a fact about the person", listOf(Param("text", "The fact")), needsConfirm = true) {
        override val button = "Remember"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("text") == null) "What should I remember?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = "Remember this" to args.text("text")!!
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.remember(args.text("text")!!); return ToolResult("I'll remember that.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class Forget : Tool("forget", "Forget something Pomo remembers", listOf(Param("query", "Words that match what to forget")), needsConfirm = true) {
        override val button = "Forget"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("query") == null) "What should I forget?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = "Forget this" to args.text("query")!!
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val n = env.forget(args.text("query")!!)
            return ToolResult(if (n == 0) "I don't have anything like that." else "Forgotten. That was $n ${if (n == 1) "thing" else "things"}.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class Note : Tool("note", "Save a note", listOf(Param("text", "The note")), needsConfirm = true) {
        override val button = "Save"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("text", 1000) == null) "What should the note say?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = "Save note" to args.text("text", 1000)!!
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.note(args.text("text", 1000)!!); return ToolResult("Saved.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class SetGoal : Tool("set_goal", "Set the person's goal", listOf(Param("goal", "The goal")), needsConfirm = true) {
        override val button = "Set"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("goal") == null) "What is the goal?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = "Set goal" to args.text("goal")!!
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.setGoal(args.text("goal")!!); return ToolResult("Got it: ${args.text("goal")}. I'll keep it in mind.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class Alarm : Tool("alarm", "Set an alarm in the clock app", listOf(Param("hour", "0 to 23"), Param("minute", "0 to 59"), Param("label", "Name", required = false)), needsConfirm = true) {
        override val button = "Set"
        private fun h(a: Map<String, String>) = a["hour"]?.trim()?.toIntOrNull()?.takeIf { it in 0..23 }
        private fun m(a: Map<String, String>) = a["minute"]?.trim()?.toIntOrNull()?.takeIf { it in 0..59 }
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (h(args) == null || m(args) == null) "I need a time, like 7:30." else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) =
            (args["label"]?.ifBlank { null } ?: "Alarm") + " at " + LocalParser.fmt(h(args)!!, m(args)!!) to "Sets an alarm in your clock app"
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.alarm(h(args)!!, m(args)!!, args["label"]?.ifBlank { null } ?: "Alarm"); return ToolResult("Opening your clock app.", chip?.let { Cards.chipOnly(it) })
        }
    }

    // PomoDeck's own timer, shown on the clock tower and in a notification. Harmless and easy to cancel, so it starts at once.
    private class Timer : Tool("timer", "Start one of PomoDeck's own timers (shown on the clock tower, cancel from its notification)", listOf(Param("minutes", "1 to 600"), Param("label", "Name", required = false)), needsConfirm = false) {
        override val button = "Start"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.minutes("minutes", 600) == null) "How many minutes?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) =
            "${args["label"]?.ifBlank { null } ?: "Timer"} for ${args.minutes("minutes", 600)} min" to "Shows on the clock tower"
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            val m = args.minutes("minutes", 600)!!
            val label = args["label"]?.ifBlank { null } ?: "Timer"
            env.timer(m, label); return ToolResult("$label set for $m min. It's on the clock tower.", chip?.let { Cards.chipOnly(it) })
        }
    }

    private class Call : Tool("call", "Open the phone app to call someone", listOf(Param("who", "Name")), needsConfirm = true) {
        override val button = "Open phone"
        override fun validate(env: ToolEnv, args: Map<String, String>) = if (args.text("who", 80) == null) "Who should I call?" else null
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = "Call ${args.text("who", 80)}" to "Opens your phone app"
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?): ToolResult {
            env.dial(args.text("who", 80)!!); return ToolResult("Opening your phone app.", chip?.let { Cards.chipOnly(it) })
        }
    }

    val all: List<Tool> = listOf(Open(), Move(), SetLimit(), Usage(), StartTask(), Search(), Remember(), Forget(), Note(), SetGoal(), Alarm(), Timer(), Call())
}

class ToolRegistry(val tools: List<Tool> = Tools.all + AgentTools.all) {
    private val byName = tools.associateBy { it.name }
    operator fun get(name: String): Tool? = byName[name]

    /** Checks a call from any lane: known tool, only its own args, each short, then the tool's own rules. Null means fine. */
    fun validate(env: ToolEnv, call: ToolCall): String? {
        val tool = byName[call.tool] ?: return "unknown tool"
        if (call.args.values.any { it.length > 1000 }) return "That is too long."
        for (p in tool.params) {
            if (p.required && call.args[p.name].isNullOrBlank()) return "I need ${p.name}."
            val v = call.args[p.name]?.trim()?.lowercase()
            if (p.choices.isNotEmpty() && !v.isNullOrEmpty() && v !in p.choices) return "${p.name} must be one of: ${p.choices.joinToString(", ")}."
        }
        return tool.validate(env, call.args)
    }

    /** One line per tool for the on-device prompt. */
    fun promptList() = tools.joinToString("\n") { "- ${it.signature()}: ${it.description}" }
}

/** Reads the one JSON object a model returns. Anything that is not a known tool with plain values is rejected. */
object ToolJson {
    sealed class Parsed {
        class Ok(val call: ToolCall) : Parsed()
        /** The model chose to just say something, as {"tool":"say","args":{"text":"..."}}. */
        class Say(val text: String) : Parsed()
        class Bad(val why: String) : Parsed()
    }

    const val SAY = "say"

    fun parse(raw: String, registry: ToolRegistry): Parsed {
        val s = raw.indexOf('{'); val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return Parsed.Bad("no json")
        val o = try { JSONObject(raw.substring(s, e + 1)) } catch (x: JSONException) { return Parsed.Bad("bad json") }
        val name = o.opt("tool") as? String ?: return Parsed.Bad("no tool")
        val argsObj = if (o.has("args")) (o.opt("args") as? JSONObject ?: return Parsed.Bad("bad args")) else JSONObject()
        val args = LinkedHashMap<String, String>()
        for (k in argsObj.keys()) {
            val v = argsObj.opt(k)
            if (v is JSONObject || v is org.json.JSONArray || v == JSONObject.NULL) return Parsed.Bad("bad args")
            args[k] = v.toString()
        }
        if (name == SAY) return args["text"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }?.let { Parsed.Say(it) } ?: Parsed.Bad("empty say")
        val tool = registry[name] ?: return Parsed.Bad("unknown tool")
        return Parsed.Ok(ToolCall(name, args.filterKeys { k -> tool.params.any { it.name == k } }))
    }
}

/** Turns what the offline parser understood into a tool call. Null for an action no tool covers. */
object ToolMap {
    private val limitRe = Regex("""^(?:set\s+(?:a\s+)?)?(?:time\s+)?limit\s+(?:for\s+|on\s+)?(.+?)\s+(?:to|at)\s+(\d{1,3})\s*(?:min|mins|minutes|m)?(?:\s+(?:a|per)\s+day|\s+daily)?[.!]?$""", RegexOption.IGNORE_CASE)
    private val usageRe = Regex("""\b(screen\s*time|phone\s*usage|usage\s+(?:summary|today)|how\s+(?:much|long)\b.*\b(?:used|use|spent|spend|on)\b.*\b(?:phone|today|apps?)\b)""", RegexOption.IGNORE_CASE)

    /** Phrases the offline parser does not know: setting a limit and asking for screen time. Checked before it, because "set ... 30 min" would read as a timer. */
    fun fromText(raw: String): ToolCall? {
        val t = raw.trim()
        limitRe.find(t)?.let { m ->
            return ToolCall("set_limit", mapOf("app" to m.groupValues[1].trim(), "minutes" to m.groupValues[2]))
        }
        if (usageRe.containsMatchIn(t)) return ToolCall("usage_summary", emptyMap())
        return null
    }

    private val compoundRe = Regex("""\b(and|then|also|after that|plus)\b|,|;""", RegexOption.IGNORE_CASE)
    private val limitWordRe = Regex("""\blimit""", RegexOption.IGNORE_CASE)

    /**
     * True for a request with more than one part, or a limit the strict phrase does not cover. The offline parser reads only one simple
     * command, so these go to the agent when there is one. A search or note keeps its own text: "note: milk and eggs" is one note.
     */
    fun isCompound(raw: String): Boolean {
        val t = raw.trim()
        val l = t.lowercase()
        if (listOf("note", "remember", "goal", "search", "google", "look up", "forget").any { l.startsWith("$it ") || l.startsWith("$it:") }) return false
        if (limitWordRe.containsMatchIn(t) && limitRe.find(t) == null) return true
        return compoundRe.containsMatchIn(t) && t.split(Regex("""\s+""")).size >= 5
    }

    fun fromAction(a: com.ajstudio.pomodecklauncher.actions.Action): ToolCall? = when (a) {
        is com.ajstudio.pomodecklauncher.actions.Action.OpenApp -> ToolCall("open_app", mapOf("app" to a.app.label))
        is com.ajstudio.pomodecklauncher.actions.Action.MoveApp -> ToolCall("move_app", mapOf("app" to a.app.label, "where" to spot(a.spot)))
        is com.ajstudio.pomodecklauncher.actions.Action.StartTask -> ToolCall("start_task", mapOf("goal" to a.goal))
        is com.ajstudio.pomodecklauncher.actions.Action.WebSearch -> ToolCall("search", mapOf("query" to a.query))
        is com.ajstudio.pomodecklauncher.actions.Action.Remember -> ToolCall("remember", mapOf("text" to a.text))
        is com.ajstudio.pomodecklauncher.actions.Action.Forget -> ToolCall("forget", mapOf("query" to a.query))
        is com.ajstudio.pomodecklauncher.actions.Action.Note -> ToolCall("note", mapOf("text" to a.text))
        is com.ajstudio.pomodecklauncher.actions.Action.SetGoal -> ToolCall("set_goal", mapOf("goal" to a.goal))
        is com.ajstudio.pomodecklauncher.actions.Action.Alarm -> ToolCall("alarm", mapOf("hour" to a.hour.toString(), "minute" to a.minute.toString(), "label" to a.label))
        is com.ajstudio.pomodecklauncher.actions.Action.Timer -> ToolCall("timer", mapOf("minutes" to a.minutes.toString(), "label" to a.label))
        is com.ajstudio.pomodecklauncher.actions.Action.Dial -> ToolCall("call", mapOf("who" to a.who))
    }

    private fun spot(s: Reorder.Spot) = when (s) {
        Reorder.Spot.Dock -> "dock"
        Reorder.Spot.First -> "first"
        is Reorder.Spot.Page -> "page ${s.n}"
        is Reorder.Spot.Beside -> "beside ${s.name}"
    }
}

/**
 * Decides what a validated call does. A tool that changes anything is never run here: it comes back as a
 * Confirm card, and only [confirmed] (the button) runs it, after checking the call again.
 */
class ChatCore(val registry: ToolRegistry, val env: ToolEnv) {
    sealed class Step {
        class Reply(val text: String, val cardJson: String?) : Step()
        class Ask(val text: String, val cardJson: String) : Step()
    }

    fun handle(call: ToolCall, chip: String?): Step {
        registry.validate(env, call)?.let { return Step.Reply(it, Cards.note(it, chip)) }
        val tool = registry[call.tool]!!
        if (!tool.needsConfirm) return run(tool, call, chip)
        val (title, detail) = tool.confirmText(env, call.args)
        val argsJson = JSONObject().also { o -> call.args.forEach { (k, v) -> o.put(k, v) } }.toString()
        return Step.Ask(title, Cards.confirm(title, detail, tool.button, call.tool, argsJson, chip))
    }

    fun confirmed(call: ToolCall, chip: String?): Step {
        registry.validate(env, call)?.let { return Step.Reply(it, Cards.note(it, chip)) }
        return run(registry[call.tool]!!, call, chip)
    }

    /** What one call from the cloud agent came to. The phone keeps the text and cards; [cloud] is all the model hears. */
    sealed class AgentStep(val cloud: CloudResult) {
        class Invalid(val text: String, val cardJson: String?, status: String = "invalid_arguments") : AgentStep(CloudResult(status))
        class Ran(val text: String, val cardJson: String?, cloud: CloudResult) : AgentStep(cloud)
        /** A tool that changes something: only a Confirm card exists. Nothing ran. */
        class Queued(val title: String, val cardJson: String) : AgentStep(CloudResult("waiting_for_confirmation"))
    }

    /** Same checks and the same Confirm gate as [handle], but keeps the cloud's view of the result apart from what the phone shows. */
    fun handleForAgent(call: ToolCall, chip: String?): AgentStep {
        val tool = registry[call.tool] ?: return AgentStep.Invalid("I can't do that.", Cards.note("I can't do that.", chip), "unknown_tool")
        registry.validate(env, call)?.let { return AgentStep.Invalid(it, Cards.note(it, chip)) }
        if (tool.needsConfirm) {
            val (title, detail) = tool.confirmText(env, call.args)
            val argsJson = JSONObject().also { o -> call.args.forEach { (k, v) -> o.put(k, v) } }.toString()
            return AgentStep.Queued(title, Cards.confirm(title, detail, tool.button, call.tool, argsJson, chip))
        }
        val r = tool.run(env, call.args, chip)
        return AgentStep.Ran(r.text, r.cardJson ?: chip?.let { Cards.chipOnly(it) }, tool.cloudResult(env, call.args, r))
    }

    private fun run(tool: Tool, call: ToolCall, chip: String?): Step {
        val r = tool.run(env, call.args, chip)
        return Step.Reply(r.text, r.cardJson ?: chip?.let { Cards.chipOnly(it) })
    }
}
