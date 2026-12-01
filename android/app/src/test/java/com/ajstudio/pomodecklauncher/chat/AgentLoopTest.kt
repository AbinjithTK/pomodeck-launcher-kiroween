package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.ai.CloudFail
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class RecordingPhone : PhoneOps {
    val log = ArrayList<String>()
    var look = LookPrefs()
    override fun hide(app: AppRef, on: Boolean): String? { log += "hide ${app.label} $on"; return null }
    override fun haunt(app: AppRef, on: Boolean): String? { log += "haunt ${app.label} $on"; return null }
    override fun removeLimit(app: AppRef): String? { log += "removeLimit ${app.label}"; return null }
    override fun limits() = listOf("Instagram" to 30, "YouTube" to 45)
    override fun look() = look
    override fun setLook(look: LookPrefs): String? { log += "look ${look.showClock}"; this.look = look; return null }
    override fun widgetNames() = listOf("Water", "Mood")
    override fun makeWidget(ask: String): String? { log += "makeWidget"; return null }
    override fun putWidgetOnHome(name: String): String? { log += "put $name"; return null }
    override fun connectionNames() = listOf("My weather key service")
    override fun storeEntries() = listOf("Weather" to false, "News" to true)
    override fun openStore(name: String?): String? { log += "openStore $name"; return null }
    override fun setSwitch(id: String, on: Boolean): String? { log += "switch $id $on"; return null }
}

private class LoopEnv(val p: RecordingPhone = RecordingPhone()) : ToolEnv {
    val ran = ArrayList<String>()
    override val phone: PhoneOps = p
    val clock = AppRef("Clock", "com.example.clock")
    override fun apps() = listOf(AppRef("Maps", "com.example.maps"), clock, AppRef("Instagram", "com.example.insta"))
    override fun open(app: AppRef) { ran += "open ${app.label}" }
    override fun planMove(app: AppRef, where: String) = MoveCheck(true, "")
    override fun move(app: AppRef, where: String) = MoveCheck(true, "")
    override fun setLimit(app: AppRef, minutes: Int) { ran += "limit ${app.label} $minutes" }
    // Real-looking private data: it must never reach the model.
    override fun usage() = UsageSummary(true, listOf(Triple("Instagram", "com.example.insta", 95)), listOf("Instagram has been open about 95 minutes in one go."))
    override fun startTask(goal: String) {}
    override fun search(query: String) {}
    override fun remember(text: String) {}
    override fun forget(query: String) = 0
    override fun note(text: String) {}
    override fun setGoal(goal: String) {}
    override fun alarm(hour: Int, minute: Int, label: String) {}
    override fun timer(minutes: Int, label: String) {}
    override fun dial(who: String) {}
}

/** A model that plays a fixed list of turns and records what it was told. */
private class Script(private val turns: List<ModelTurn>) : AgentModel {
    var next = 0
    val heard = ArrayList<List<FnResult>>()
    override suspend fun first() = turns[next++]
    override suspend fun answer(results: List<FnResult>): ModelTurn { heard += results; return turns.getOrElse(next++) { turns.last() } }
}

private fun calls(vararg c: ToolCall) = ModelTurn.Calls(c.toList())

class AgentLoopTest {
    private fun loop(env: LoopEnv, max: Int = AgentLoop.MAX_STEPS) = AgentLoop(ChatCore(ToolRegistry(), env), max)

    @Test fun `a plain answer ends the loop with no tools`() = runTest {
        val m = Script(listOf(ModelTurn.Text("Hello there")))
        val o = loop(LoopEnv()).run(m, "cloud")
        assertEquals("Hello there", (o.end as AgentLoop.End.Text).text)
        assertEquals(0, o.steps); assertEquals(1, o.modelCalls); assertTrue(o.posted.isEmpty())
    }

    @Test fun `step cap stops a model that never stops asking for tools`() = runTest {
        val env = LoopEnv()
        val m = Script(listOf(calls(ToolCall("list_limits", emptyMap()))))   // repeats forever
        val o = loop(env).run(m, "cloud")
        assertTrue(o.end is AgentLoop.End.Capped)
        assertEquals(AgentLoop.MAX_STEPS, o.steps)
        assertEquals(6, o.steps)
        assertEquals("one model call to start and one after each of the 6 rounds", 7, o.modelCalls)
    }

    @Test fun `after the last allowed round the model still gets to give its final text`() = runTest {
        val rounds = List(6) { calls(ToolCall("list_widgets", mapOf("round" to "$it"))) }
        val m = Script(rounds + ModelTurn.Text("All done."))
        val o = loop(LoopEnv()).run(m, "cloud")
        assertEquals("All done.", (o.end as AgentLoop.End.Text).text)
        assertEquals(6, o.steps)
    }

    @Test fun `a tool that changes something never runs inside the loop`() = runTest {
        val env = LoopEnv()
        val m = Script(listOf(calls(ToolCall("hide_app", mapOf("app" to "Clock")), ToolCall("set_limit", mapOf("app" to "Clock", "minutes" to "20"))), ModelTurn.Text("Please confirm both.")))
        val o = loop(env).run(m, "cloud")
        assertTrue("nothing ran", env.p.log.isEmpty() && env.ran.isEmpty())
        assertEquals(2, o.posted.size)
        assertTrue(o.posted.all { it.asks && it.cardJson!!.contains("\"confirm\"") })
        assertEquals(listOf("waiting_for_confirmation", "waiting_for_confirmation"), m.heard.single().map { it.json["status"] })
        assertEquals("Please confirm both.", (o.end as AgentLoop.End.Text).text)
    }

    @Test fun `only the Confirm button runs it, through the same check`() {
        val env = LoopEnv()
        val core = ChatCore(ToolRegistry(), env)
        val step = core.handle(ToolCall("hide_app", mapOf("app" to "Clock")), "cloud")
        assertTrue(step is ChatCore.Step.Ask)
        assertTrue(env.p.log.isEmpty())
        core.confirmed(ToolCall("hide_app", mapOf("app" to "Clock")), "cloud")
        assertEquals(listOf("hide Clock true"), env.p.log)
        // A confirm with a bad app is refused again at the button.
        val bad = core.confirmed(ToolCall("hide_app", mapOf("app" to "Nope")), "cloud")
        assertTrue(bad is ChatCore.Step.Reply)
        assertEquals(1, env.p.log.size)
    }

    @Test fun `the same changing call asked twice makes one Confirm card`() = runTest {
        val c = ToolCall("haunt_app", mapOf("app" to "Instagram"))
        val m = Script(listOf(calls(c, c), calls(c), ModelTurn.Text("ok")))
        val o = loop(LoopEnv()).run(m, "cloud")
        assertEquals(1, o.posted.count { it.asks })
    }

    @Test fun `a read only tool runs at once and the model hears only a status and a count`() = runTest {
        val env = LoopEnv()
        val m = Script(listOf(calls(ToolCall("usage_summary", emptyMap()), ToolCall("list_limits", emptyMap()), ToolCall("list_widgets", emptyMap()),
            ToolCall("list_connections", emptyMap()), ToolCall("list_store", emptyMap())), ModelTurn.Text("There you go.")))
        val o = loop(env).run(m, "cloud")
        // The phone shows the details...
        assertTrue(o.posted.any { it.cardJson!!.contains("Instagram") })
        assertTrue(o.posted.any { it.cardJson!!.contains("Water") })
        // ...and the model hears none of them.
        val heard = m.heard.single()
        assertEquals(listOf("usage_summary", "list_limits", "list_widgets", "list_connections", "list_store"), heard.map { it.tool })
        assertEquals(listOf(mapOf("status" to "shown_to_user")) + listOf(2, 2, 1, 2).map { mapOf("status" to "shown_to_user", "count" to it) }, heard.map { it.json })
        val everything = heard.joinToString { it.json.toString() }
        for (secret in listOf("Instagram", "95", "Water", "Mood", "weather", "YouTube", "Weather")) assertFalse("$secret leaked", everything.contains(secret))
    }

    @Test fun `a tool result can only carry whitelisted words`() {
        assertEquals(mapOf("status" to "done"), CloudSafe.toMap(CloudResult("here are the user's notes: buy milk")))
        assertEquals(mapOf("status" to "done"), CloudSafe.toMap(CloudResult("Instagram 95 min", null)))
        assertEquals(mapOf("status" to "shown_to_user", "count" to 3), CloudSafe.toMap(CloudResult("shown_to_user", 3)))
        assertEquals(mapOf("status" to "shown_to_user"), CloudSafe.toMap(CloudResult("shown_to_user", 123456)))
        for (s in CloudResult.STATUSES) assertEquals(s, CloudSafe.toMap(CloudResult(s))["status"])
        assertTrue("no statuses with spaces or free text", CloudResult.STATUSES.all { Regex("[a-z_]+").matches(it) })
    }

    @Test fun `a tool that fails on the phone is reported as not available, without its text`() = runTest {
        val env = LoopEnv()
        val m = Script(listOf(calls(ToolCall("open_settings", mapOf("page" to "privacy"))), ModelTurn.Text("I could not open it.")))
        val o = loop(env).run(m, "cloud")   // RecordingPhone does not open settings: the default answers NOT_READY
        assertEquals("not_available", m.heard.single().single().json["status"])
        assertEquals(PhoneOps.NOT_READY, o.posted.single().text)
        assertFalse(m.heard.single().single().json.toString().contains("home screen"))
    }

    @Test fun `bad arguments and unknown tools come back as a status`() = runTest {
        val m = Script(listOf(calls(ToolCall("hide_app", mapOf("app" to "Nope")), ToolCall("format_phone", emptyMap()), ToolCall("set_home_look", mapOf("setting" to "icons", "value" to "purple"))), ModelTurn.Text("Sorry.")))
        val o = loop(LoopEnv()).run(m, "cloud")
        assertEquals(listOf("invalid_arguments", "unknown_tool", "invalid_arguments"), m.heard.single().map { it.json["status"] })
        assertTrue(o.posted.none { it.asks })
    }

    @Test fun `more calls than allowed in one round are not run`() = runTest {
        val env = LoopEnv()
        val many = List(9) { ToolCall("open_app", mapOf("app" to "Maps $it")) } // invalid names, so nothing opens either way
        val m = Script(listOf(calls(*many.toTypedArray()), ModelTurn.Text("x")))
        loop(env).run(m, "cloud")
        assertEquals(9, m.heard.single().size)
        assertEquals("nothing_changed", m.heard.single().last().json["status"])
    }

    @Test fun `a failed model call ends the loop with the reason and keeps what was posted`() = runTest {
        val m = Script(listOf(calls(ToolCall("list_widgets", emptyMap())), ModelTurn.Failed(CloudFail.DENIED)))
        val o = loop(LoopEnv()).run(m, "cloud")
        assertEquals(CloudFail.DENIED, (o.end as AgentLoop.End.Failed).why)
        assertEquals(1, o.posted.size)
        val first = AgentLoop(ChatCore(ToolRegistry(), LoopEnv())).run(Script(listOf(ModelTurn.Failed(CloudFail.OFFLINE))), "cloud")
        assertEquals(CloudFail.OFFLINE, (first.end as AgentLoop.End.Failed).why)
    }

    @Test fun `hide the clock and set a 20 minute limit on it, as two Confirm cards`() = runTest {
        val env = LoopEnv()
        val m = Script(listOf(calls(
            ToolCall("set_clock_or_date", mapOf("part" to "clock", "visible" to "off")),
            ToolCall("set_limit", mapOf("app" to "Clock", "minutes" to "20")),
        ), ModelTurn.Text("I asked you to confirm both.")))
        val o = loop(env).run(m, "cloud")
        assertEquals(2, o.posted.count { it.asks })
        assertTrue(env.p.log.isEmpty() && env.ran.isEmpty())
        val core = ChatCore(ToolRegistry(), env)
        core.confirmed(ToolCall("set_clock_or_date", mapOf("part" to "clock", "visible" to "off")), "cloud")
        core.confirmed(ToolCall("set_limit", mapOf("app" to "Clock", "minutes" to "20")), "cloud")
        assertEquals(listOf("look false"), env.p.log)
        assertEquals(listOf("limit Clock 20"), env.ran)
    }
}
