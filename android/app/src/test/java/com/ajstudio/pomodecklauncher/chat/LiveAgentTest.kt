package com.ajstudio.pomodecklauncher.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Rec {
    val posts = ArrayList<Triple<String, String?, Boolean>>()
    val labels = ArrayList<String?>()
    val ran = ArrayList<String>()
}

private class LiveEnv(val r: Rec) : ToolEnv {
    override val phone: PhoneOps = object : PhoneOps {
        override fun hide(app: AppRef, on: Boolean): String? { r.ran += "hide ${app.label}"; return null }
        override fun widgetNames() = listOf("Water", "Mood")
        override fun weekUsage() = listOf("Instagram" to 640, "YouTube" to 210)
    }
    override fun apps() = listOf(AppRef("Clock", "com.example.clock"), AppRef("Instagram", "com.example.insta"))
    override fun open(app: AppRef) { r.ran += "open ${app.label}" }
    override fun planMove(app: AppRef, where: String) = MoveCheck(true, "")
    override fun move(app: AppRef, where: String) = MoveCheck(true, "")
    override fun setLimit(app: AppRef, minutes: Int) { r.ran += "limit" }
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

class LiveAgentTest {
    private fun agent(r: Rec) = LiveAgent(ChatCore(ToolRegistry(), LiveEnv(r)), { t, c, a -> r.posts += Triple(t, c, a) }, { r.labels += it })

    @Test fun `open Clock runs, the pill says what Pomo is doing, and the model hears only done`() {
        val r = Rec()
        val out = agent(r).handle(ToolCall("open_app", mapOf("app" to "clock")))
        assertEquals(listOf("open Clock"), r.ran)
        assertEquals(listOf("Opening clock", null), r.labels)
        assertEquals("open_app", out.tool)
        assertEquals(mapOf("status" to "done"), out.json)
    }

    @Test fun `a tool that changes something only puts a card up and the model is told to wait`() {
        val r = Rec()
        val out = agent(r).handle(ToolCall("hide_app", mapOf("app" to "Clock")))
        assertTrue("nothing ran", r.ran.isEmpty())
        assertEquals(mapOf("status" to "waiting_for_confirmation"), out.json)
        val p = r.posts.single()
        assertTrue(p.third)
        assertTrue(p.second!!.contains("\"confirm\""))
        assertEquals("Putting a card up to confirm", r.labels.first())
    }

    @Test fun `what goes back never holds usage, names or card text`() {
        val r = Rec()
        val a = agent(r)
        val back = listOf(
            a.handle(ToolCall("usage_summary", emptyMap())), a.handle(ToolCall("usage_week", emptyMap())),
            a.handle(ToolCall("list_widgets", emptyMap())), a.handle(ToolCall("hide_app", mapOf("app" to "Instagram"))),
        )
        assertEquals(listOf(mapOf("status" to "shown_to_user"), mapOf("status" to "shown_to_user", "count" to 2), mapOf("status" to "shown_to_user", "count" to 2), mapOf("status" to "waiting_for_confirmation")), back.map { it.json })
        val all = back.joinToString { it.json.toString() }
        for (secret in listOf("Instagram", "640", "95", "Water", "YouTube", "minutes")) assertFalse("$secret leaked", all.contains(secret))
        // The phone shows the person the details.
        assertTrue(r.posts.any { it.second!!.contains("640") })
    }

    @Test fun `unknown tools and bad arguments are a status, not a crash`() {
        val r = Rec()
        val a = agent(r)
        assertEquals("unknown_tool", a.handle(ToolCall("format_phone", emptyMap())).json["status"])
        assertEquals("invalid_arguments", a.handle(ToolCall("open_app", mapOf("app" to "Nope"))).json["status"])
        assertNull(r.labels.last())
    }

    @Test fun `a tool that throws is reported as not available and clears the pill`() {
        val r = Rec()
        val boom = object : ToolEnv by LiveEnv(r) { override fun open(app: AppRef) { error("boom") } }
        val out = LiveAgent(ChatCore(ToolRegistry(), boom), { _, _, _ -> }, { r.labels += it }).handle(ToolCall("open_app", mapOf("app" to "Clock")))
        assertEquals("not_available", out.json["status"])
        assertNull(r.labels.last())
    }

    @Test fun `every tool of the chat has a pill label`() {
        for (t in ToolRegistry().tools) {
            val l = LiveLabels.doing(ToolCall(t.name, emptyMap()))
            assertTrue("${t.name} -> $l", l.isNotBlank() && l.length <= 40)
        }
        assertEquals("Making a widget", LiveLabels.doing(ToolCall("make_widget", mapOf("description" to "a secret idea"))))
        assertEquals("Opening Clock", LiveLabels.doing(ToolCall("open_app", mapOf("app" to "Clock"))))
        assertFalse(LiveLabels.doing(ToolCall("make_widget", mapOf("description" to "a secret idea"))).contains("secret"))
    }

    @Test fun `the voice is told what to say about a card`() {
        assertTrue(LiveAgent.INSTRUCTIONS.contains("I put a card up for you to confirm"))
        assertTrue(LiveAgent.INSTRUCTIONS.contains("waiting_for_confirmation"))
    }
}
