package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.domain.Schema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeEnv : ToolEnv {
    val calls = ArrayList<String>()
    val maps = AppRef("Maps", "com.example.maps")
    val insta = AppRef("Instagram", "com.example.insta")
    override fun apps() = listOf(maps, insta, AppRef("Clock", "com.example.clock"))
    override fun open(app: AppRef) { calls += "open ${app.label}" }
    override fun planMove(app: AppRef, where: String) = MoveCheck(true, "")
    override fun move(app: AppRef, where: String): MoveCheck { calls += "move ${app.label} $where"; return MoveCheck(true, "") }
    override fun setLimit(app: AppRef, minutes: Int) { calls += "limit ${app.label} $minutes" }
    override fun usage() = UsageSummary(true, listOf(Triple("Instagram", "com.example.insta", 95)), listOf("Instagram has been open about 95 minutes in one go."))
    override fun startTask(goal: String) { calls += "task $goal" }
    override fun search(query: String) { calls += "search $query" }
    override fun remember(text: String) { calls += "remember $text" }
    override fun forget(query: String): Int { calls += "forget $query"; return 1 }
    override fun note(text: String) { calls += "note $text" }
    override fun setGoal(goal: String) { calls += "goal $goal" }
    override fun alarm(hour: Int, minute: Int, label: String) { calls += "alarm $hour:$minute" }
    override fun timer(minutes: Int, label: String) { calls += "timer $minutes" }
    override fun dial(who: String) { calls += "dial $who" }
}

class ToolJsonTest {
    private val reg = ToolRegistry()

    @Test fun `a valid call parses and keeps only the tool's own args`() {
        val p = ToolJson.parse("""{"tool":"set_limit","args":{"app":"Instagram","minutes":30,"extra":"x"}}""", reg) as ToolJson.Parsed.Ok
        assertEquals("set_limit", p.call.tool)
        assertEquals(mapOf("app" to "Instagram", "minutes" to "30"), p.call.args)
    }

    @Test fun `json wrapped in text or a fence still parses`() {
        val p = ToolJson.parse("Sure!\n```json\n{\"tool\":\"open_app\",\"args\":{\"app\":\"Maps\"}}\n```", reg)
        assertTrue(p is ToolJson.Parsed.Ok)
    }

    @Test fun `bad json, unknown tool and nested args are rejected`() {
        assertTrue(ToolJson.parse("open maps please", reg) is ToolJson.Parsed.Bad)
        assertTrue(ToolJson.parse("{\"tool\":\"open_app\",", reg) is ToolJson.Parsed.Bad)
        assertTrue(ToolJson.parse("""{"tool":"delete_everything","args":{}}""", reg) is ToolJson.Parsed.Bad)
        assertTrue(ToolJson.parse("""{"tool":"open_app","args":{"app":{"x":1}}}""", reg) is ToolJson.Parsed.Bad)
        assertTrue(ToolJson.parse("""{"tool":"open_app","args":["Maps"]}""", reg) is ToolJson.Parsed.Bad)
    }

    @Test fun `say is a plain answer`() {
        val p = ToolJson.parse("""{"tool":"say","args":{"text":"Hello there."}}""", reg) as ToolJson.Parsed.Say
        assertEquals("Hello there.", p.text)
        assertTrue(ToolJson.parse("""{"tool":"say","args":{}}""", reg) is ToolJson.Parsed.Bad)
    }

    @Test fun `wrong arg types and missing args fail validation`() {
        val env = FakeEnv()
        assertNotNull(reg.validate(env, ToolCall("set_limit", mapOf("app" to "Instagram", "minutes" to "lots"))))
        assertNotNull(reg.validate(env, ToolCall("set_limit", mapOf("app" to "Instagram", "minutes" to "0"))))
        assertNotNull(reg.validate(env, ToolCall("set_limit", mapOf("app" to "Instagram", "minutes" to "5000"))))
        assertNotNull(reg.validate(env, ToolCall("set_limit", mapOf("minutes" to "30"))))
        assertNotNull(reg.validate(env, ToolCall("open_app", mapOf("app" to "Nonexistent"))))
        assertNotNull(reg.validate(env, ToolCall("move_app", mapOf("app" to "Maps", "where" to "somewhere odd"))))
        assertNull(reg.validate(env, ToolCall("set_limit", mapOf("app" to "insta", "minutes" to "30"))))
        assertNull(reg.validate(env, ToolCall("move_app", mapOf("app" to "Maps", "where" to "beside Clock"))))
        assertEquals("unknown tool", reg.validate(env, ToolCall("nope", emptyMap())))
    }

    @Test fun `typed phrases the offline parser lacks`() {
        assertEquals(ToolCall("set_limit", mapOf("app" to "Instagram", "minutes" to "30")), ToolMap.fromText("limit Instagram to 30 min"))
        assertEquals(ToolCall("set_limit", mapOf("app" to "YouTube", "minutes" to "45")), ToolMap.fromText("Set a limit for YouTube to 45 minutes a day"))
        assertEquals("usage_summary", ToolMap.fromText("how much did I use my phone today")?.tool)
        assertEquals("usage_summary", ToolMap.fromText("show my screen time")?.tool)
        assertNull(ToolMap.fromText("open maps"))
        assertNull(ToolMap.fromText("set a timer for 5 min"))
    }
}

class CardJsonTest {
    @Test fun `a built card parses back with its children`() {
        val json = Cards.usage(listOf(("Maps" to "com.maps") to 12), listOf("note"), "on phone")
        val s = CardJson.parse(json)!!
        assertEquals("on phone", s.chip)
        assertFalse(s.isEmpty)
        assertEquals("Card", s.nodes[s.root]!!.component)
        assertTrue(s.nodes.values.any { it.component == "AppChip" })
    }

    @Test fun `unknown components and bad props render nothing`() {
        val json = """{"root":"r","components":[
            {"id":"r","component":"Column","children":["a","b","c","d"]},
            {"id":"a","component":"Text","text":"hello"},
            {"id":"b","component":"Video","src":"x"},
            {"id":"c","component":"Text"},
            {"id":"d","component":"Button","label":"Go","action":{"name":"open_app"}}]}"""
        val s = CardJson.parse(json)!!
        assertEquals(listOf("a", "d"), s.childrenOf("r").map { it.id })
        assertFalse(s.nodes.containsKey("b")); assertFalse(s.nodes.containsKey("c"))
    }

    @Test fun `a root that is unknown leaves an empty card, and non json gives null`() {
        assertTrue(CardJson.parse("""{"root":"x","components":[{"id":"x","component":"Hologram"}]}""")!!.isEmpty)
        assertNull(CardJson.parse("not json"))
        assertNull(CardJson.parse(null))
        assertEquals("cloud", CardJson.parse(Cards.chipOnly("cloud"))!!.chip)
    }

    @Test fun `a button action keeps its name and context`() {
        val s = CardJson.parse(Cards.confirm("T", "d", "Do", "set_limit", """{"app":"X"}""", null))!!
        val yes = CardJson.action(s.nodes[s.root]!!.props.getJSONObject("confirm"))!!
        assertEquals(Cards.CONFIRM_ACT, yes.name)
        assertEquals("set_limit", yes.context["tool"])
    }
}

class ConfirmBeforeChangeTest {
    private val args = mapOf(
        "move_app" to mapOf("app" to "Maps", "where" to "dock"),
        "set_limit" to mapOf("app" to "Instagram", "minutes" to "30"),
        "start_task" to mapOf("goal" to "write my essay"),
        "remember" to mapOf("text" to "I like tea"),
        "forget" to mapOf("query" to "tea"),
        "note" to mapOf("text" to "buy milk"),
        "set_goal" to mapOf("goal" to "finish the report"),
        "alarm" to mapOf("hour" to "7", "minute" to "30"),
        "call" to mapOf("who" to "Sam"),
    )

    @Test fun `a PomoDeck timer starts at once and says where it shows`() {
        val env = FakeEnv(); val core = ChatCore(ToolRegistry(), env)
        val s = core.handle(ToolCall("timer", mapOf("minutes" to "10", "label" to "Tea")), "on phone")
        assertTrue(s is ChatCore.Step.Reply)
        assertEquals(listOf("timer"), env.calls.map { it.substringBefore(' ').substringBefore('(') }.take(1))
        assertTrue((s as ChatCore.Step.Reply).text.contains("clock tower"))
    }

    @Test fun `every tool that changes something asks first and runs only on the button`() {
        for ((tool, a) in args) {
            val env = FakeEnv(); val core = ChatCore(ToolRegistry(), env)
            val first = core.handle(ToolCall(tool, a), "on phone")
            assertTrue("$tool should ask", first is ChatCore.Step.Ask)
            assertTrue("$tool ran before the button: ${env.calls}", env.calls.isEmpty())
            val s = CardJson.parse((first as ChatCore.Step.Ask).cardJson)!!
            assertEquals("Confirm", s.nodes[s.root]!!.component)
            core.confirmed(ToolCall(tool, a), "on phone")
            assertEquals("$tool should run once after the button", 1, env.calls.size)
        }
    }

    @Test fun `the confirming tools are exactly the ones that change things`() {
        val confirming = ToolRegistry(Tools.all).tools.filter { it.needsConfirm }.map { it.name }.toSet()
        assertEquals(args.keys, confirming)
        val readOnly = ToolRegistry(Tools.all).tools.filter { !it.needsConfirm }.map { it.name }.toSet()
        // timer is a PomoDeck timer now: it starts at once and is cancelled from its own notification.
        assertEquals(setOf("open_app", "usage_summary", "search", "timer"), readOnly)
    }

    @Test fun `confirming re-checks the call`() {
        val env = FakeEnv(); val core = ChatCore(ToolRegistry(), env)
        val s = core.confirmed(ToolCall("set_limit", mapOf("app" to "Instagram", "minutes" to "-3")), null)
        assertTrue(s is ChatCore.Step.Reply)
        assertTrue(env.calls.isEmpty())
    }

    @Test fun `usage summary is read only and returns a card`() {
        val env = FakeEnv(); val core = ChatCore(ToolRegistry(), env)
        val s = core.handle(ToolCall("usage_summary", emptyMap()), "on phone") as ChatCore.Step.Reply
        assertTrue(env.calls.isEmpty())
        assertTrue(CardJson.parse(s.cardJson)!!.nodes.values.any { it.component == "AppChip" })
    }
}

class CloudPrivacyTest {
    private val reg = ToolRegistry()

    @Test fun `no package name, minute count or usage label reaches a cloud request`() {
        val env = FakeEnv()
        val usage = env.usage()
        val prompt = ChatPrompts.cloud(
            "what should I do first", listOf("hello", "limit it", "plan my day"),
            "What Pomo remembers:\n- finish the report",
        )
        val decl = ChatPrompts.cloudDeclarations(reg).joinToString("\n") { (n, d, ps) -> n + d + ps.joinToString { it.name + it.desc } }
        val all = prompt + "\n" + decl
        for ((label, pkg, mins) in usage.top) { assertFalse(label, all.contains(label)); assertFalse(pkg, all.contains(pkg)); assertFalse("$mins", all.contains("$mins min")) }
        for (a in env.apps()) { assertFalse(a.label + " in declarations", decl.contains(a.label)); assertFalse(a.pkg, all.contains(a.pkg)) }
        assertFalse(all.contains("com.example"))
    }

    @Test fun `only the person's own earlier lines are used as context, at most two, trimmed`() {
        val ctx = ChatPrompts.context(listOf("one", "two", "three " + "x".repeat(300)))
        assertEquals(2, ctx.size)
        assertEquals("two", ctx[0])
        assertEquals(ChatPrompts.CONTEXT_CHARS, ctx[1].length)
    }

    @Test fun `the on-device prompt stays under the token budget with every tool listed`() {
        val p = ChatPrompts.onDevice("limit Instagram to 30 min", listOf("a".repeat(500), "b".repeat(500)), "What Pomo remembers:\n- " + "g".repeat(110), reg)
        assertTrue(p.length / 4 < 2_500)
        assertTrue(p.contains("set_limit(app, minutes)"))
    }
}

class SchemaV6Test {
    @Test fun `v5 to v6 only creates the agent tables and touches no existing table`() {
        val sql = Schema.upgrade(5, 6)
        assertEquals(5, sql.size)
        val joined = sql.joinToString("\n")
        for (t in listOf("threads(", "messages(", "limits(", "haunt_spot(")) assertTrue(t, joined.contains(t))
        for (t in listOf("events", "dodges", "haunted", "memories", "tasks", "layout")) assertFalse(t, joined.contains("TABLE IF NOT EXISTS $t("))
        assertTrue(sql.all { it.startsWith("CREATE TABLE IF NOT EXISTS") || it.startsWith("CREATE INDEX IF NOT EXISTS") })
        assertTrue(sql.none { listOf("DROP ", "DELETE ", "ALTER ", "UPDATE ", "INSERT ").any { k -> it.uppercase().contains(k) } })
    }

    @Test fun `delete all covers every agent table`() {
        assertEquals(setOf("threads", "messages", "limits", "haunt_spot"), Schema.AGENT_TABLES.toSet())
    }
}
