package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.ai.CloudFail
import com.ajstudio.pomodecklauncher.domain.GhostMode
import com.ajstudio.pomodecklauncher.domain.HomeLayout
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import com.ajstudio.pomodecklauncher.domain.Side
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolsTest {
    private val reg = ToolRegistry()
    private val byName = reg.tools.associateBy { it.name }

    private val mustExist = listOf(
        "open_app", "move_app", "hide_app", "unhide_app", "haunt_app", "unhaunt_app", "stop_all_haunting", "set_limit", "remove_limit", "list_limits",
        "usage_summary", "set_home_look", "set_clock_or_date", "rename_section", "list_sections", "create_section", "delete_section", "move_app_to_section", "reorder_sections", "set_switch", "open_settings", "show_notification_summary",
        "make_widget", "list_widgets", "put_widget_on_home", "remove_widget", "list_connections", "list_store", "add_connection",
        "timer", "alarm", "call", "note", "set_goal", "remember", "forget", "open_settings", "talk_to_pomo", "focus_round", "quiet_mode", "start_task", "search",
    )

    @Test fun `every capability the app has is a tool`() {
        for (n in mustExist) assertNotNull("missing tool $n", byName[n])
    }

    @Test fun `names are unique snake case and every tool and param is described`() {
        assertEquals(reg.tools.size, reg.tools.map { it.name }.toSet().size)
        for (t in reg.tools) {
            assertTrue("${t.name} name", Regex("[a-z][a-z_]{2,40}").matches(t.name))
            assertTrue("${t.name} description", t.description.length in 10..300)
            assertEquals("${t.name} params unique", t.params.size, t.params.map { it.name }.toSet().size)
            for (p in t.params) {
                assertTrue("${t.name}.${p.name} name", Regex("[a-z][a-z_]{0,30}").matches(p.name))
                assertTrue("${t.name}.${p.name} desc", p.desc.length in 3..400)
                assertEquals("${t.name}.${p.name} choices unique", p.choices.size, p.choices.toSet().size)
                assertTrue("${t.name}.${p.name} choices lower case", p.choices.all { it == it.lowercase() && it.isNotBlank() })
            }
        }
    }

    @Test fun `everything that changes the phone asks first and everything that only shows or opens does not`() {
        val mutating = listOf("move_app", "hide_app", "unhide_app", "haunt_app", "unhaunt_app", "stop_all_haunting", "set_limit", "remove_limit",
            "set_home_look", "set_clock_or_date", "rename_section", "create_section", "delete_section", "move_app_to_section", "reorder_sections", "set_switch", "quiet_mode", "focus_round", "talk_to_pomo",
            "put_widget_on_home", "remove_widget", "start_task", "remember", "forget", "note", "set_goal", "alarm", "call")
        for (n in mutating) assertTrue("$n must need Confirm", byName.getValue(n).needsConfirm)
        // A PomoDeck timer starts at once: it changes nothing else and is cancelled from its own notification.
        val showing = listOf("timer", "open_app", "usage_summary", "usage_week", "list_limits", "list_widgets", "list_connections", "list_store", "open_settings",
            "show_notification_summary", "add_connection", "make_widget", "search", "list_sections")
        for (n in showing) assertFalse("$n opens or shows only", byName.getValue(n).needsConfirm)
        // Anything not listed above is a new tool nobody classified.
        assertEquals(reg.tools.map { it.name }.toSet(), (mutating + showing).toSet())
    }

    @Test fun `choices are enforced before the tool runs`() {
        val env = StubEnv()
        assertNotNull(reg.validate(env, ToolCall("set_clock_or_date", mapOf("part" to "weather", "visible" to "off"))))
        assertNotNull(reg.validate(env, ToolCall("set_switch", mapOf("setting" to "format_phone", "on" to "on"))))
        assertNotNull(reg.validate(env, ToolCall("open_settings", mapOf("page" to "../../etc"))))
        assertNull(reg.validate(env, ToolCall("set_clock_or_date", mapOf("part" to "Clock", "visible" to "OFF"))))
        assertNull(reg.validate(env, ToolCall("open_settings", mapOf("page" to "privacy"))))
    }

    @Test fun `the cloud usage summary switch is not something the agent can flip`() {
        assertFalse(AgentChoices.SWITCHES.keys.any { it.contains("cloud") || it.contains("share") })
        assertTrue(AgentChoices.SWITCHES.keys.containsAll(listOf("read_aloud", "check_ins", "learn_from_week", "floating_pomo", "notification_summary")))
    }

    @Test fun `every look value changes the right field and nothing else`() {
        val base = LookPrefs()
        assertEquals(base.copy(columns = 5), AgentChoices.applyLook(base, "apps_per_row", "5"))
        assertEquals(base.copy(layout = HomeLayout.GRID), AgentChoices.applyLook(base, "home_layout", "grid"))
        assertEquals(base.copy(side = Side.LEFT), AgentChoices.applyLook(base, "pomo_side", "left"))
        assertEquals(base.copy(ghosts = GhostMode.LEAVE), AgentChoices.applyLook(base, "unused_apps", "leave"))
        assertEquals(base.copy(halloween = false), AgentChoices.applyLook(base, "spooky_look", "off"))
        assertEquals(base.copy(sectionCap = 8), AgentChoices.applyLook(base, "apps_on_page_one", "8"))
        assertNull(AgentChoices.applyLook(base, "apps_on_page_one", "99"))
        assertNull(AgentChoices.applyLook(base, "apps_per_row", "6"))
        assertNull(AgentChoices.applyLook(base, "wallpaper", "red"))
        for ((setting, values) in AgentChoices.LOOK) for (v in values) assertNotNull("$setting=$v", AgentChoices.applyLook(base, setting, v))
        assertEquals(base.copy(showClock = false), AgentChoices.applyClockDate(base, "clock", false))
        assertEquals(base.copy(showDate = false), AgentChoices.applyClockDate(base, "date", false))
        assertNull(AgentChoices.applyClockDate(base, "weather", false))
    }

    @Test fun `every Settings page the agent can open is a real page`() {
        val sections = com.ajstudio.pomodecklauncher.domain.SettingsSection.entries.map { it.name }.toSet()
        for ((id, p) in AgentChoices.PAGES) assertTrue("$id section", p.first in sections)
    }

    @Test fun `confirm cards say what will happen`() {
        val env = StubEnv()
        val (t1, _) = byName.getValue("hide_app").confirmText(env, mapOf("app" to "clock"))
        assertEquals("Hide Clock", t1)
        val (t2, _) = byName.getValue("set_clock_or_date").confirmText(env, mapOf("part" to "clock", "visible" to "off"))
        assertEquals("Hide the clock", t2)
        val (t3, d3) = byName.getValue("set_switch").confirmText(env, mapOf("setting" to "notification_summary", "on" to "on"))
        assertEquals("Turn summarise notifications on", t3)
        assertTrue(d3.contains("notification access"))
    }

    @Test fun `section tools check their input and say what they will do`() {
        val env = StubEnv()
        assertNotNull(reg.validate(env, ToolCall("create_section", emptyMap())))
        assertNull(reg.validate(env, ToolCall("create_section", mapOf("name" to "Play"))))
        assertEquals("New section Play", byName.getValue("create_section").confirmText(env, mapOf("name" to "Play")).first)
        assertNotNull(reg.validate(env, ToolCall("delete_section", mapOf("number" to "0"))))
        assertNull(reg.validate(env, ToolCall("delete_section", mapOf("number" to "2"))))
        assertTrue(byName.getValue("delete_section").confirmText(env, mapOf("number" to "2")).second.contains("nothing is uninstalled"))
        assertNotNull(reg.validate(env, ToolCall("reorder_sections", mapOf("number" to "1"))))
        assertNull(reg.validate(env, ToolCall("reorder_sections", mapOf("number" to "1", "position" to "3"))))
        assertNotNull(reg.validate(env, ToolCall("move_app_to_section", mapOf("app" to "zzzz", "number" to "1"))))
        assertTrue(byName.getValue("list_sections").needsConfirm.not())
    }

    @Test fun `connections and the store never take a key`() {
        val all = (byName.getValue("add_connection").params + byName.getValue("list_store").params + byName.getValue("list_connections").params)
        assertTrue(all.none { it.name.contains("secret") || it.name.contains("token") || it.name.contains("password") })
        assertFalse(byName.values.any { t -> t.params.any { it.name in setOf("key", "api_key", "secret", "token", "password") } })
    }

    @Test fun `put it on home works without a name and says so on the card`() {
        val env = StubEnv()
        assertNull(reg.validate(env, ToolCall("put_widget_on_home", emptyMap())))
        assertEquals("Put the new widget on home", byName.getValue("put_widget_on_home").confirmText(env, emptyMap()).first)
        assertEquals("Put Water on home", byName.getValue("put_widget_on_home").confirmText(env, mapOf("name" to "Water")).first)
        assertNotNull(reg.validate(env, ToolCall("remove_widget", emptyMap())))
    }

    @Test fun `making a widget draws its own cards, so the loop adds no message of its own`() = kotlinx.coroutines.test.runTest {
        val env = StubEnv()
        val phone = object : PhoneOps { override fun makeWidget(ask: String): String? = null }
        val e = object : ToolEnv by env { override val phone: PhoneOps = phone }
        val turns = listOf<ModelTurn>(ModelTurn.Calls(listOf(ToolCall("make_widget", mapOf("description" to "count my water")))), ModelTurn.Text("Started."))
        var i = 0
        val model = object : AgentModel {
            val heard = ArrayList<FnResult>()
            override suspend fun first() = turns[i++]
            override suspend fun answer(results: List<FnResult>): ModelTurn { heard += results; return turns[i++] }
        }
        val o = AgentLoop(ChatCore(ToolRegistry(), e)).run(model, "cloud")
        assertTrue(o.posted.isEmpty())
        assertEquals(mapOf("status" to "shown_to_user"), model.heard.single().json)
    }

    @Test fun `offline phrases that mean more than one thing go to the agent`() {
        assertTrue(ToolMap.isCompound("hide Clock and set a 20 minute limit on it"))
        assertTrue(ToolMap.isCompound("set a 20 minute limit on Instagram"))
        assertTrue(ToolMap.isCompound("make a water widget and put it on home"))
        assertFalse(ToolMap.isCompound("limit Instagram to 30 min"))
        assertFalse(ToolMap.isCompound("open Maps"))
        assertFalse(ToolMap.isCompound("note: milk and eggs and bread for tomorrow"))
        assertFalse(ToolMap.isCompound("set a timer for 5 min"))
    }
}

class CloudFailTest {
    @Test fun `failures are told apart by what really happened`() {
        assertEquals(CloudFail.DENIED, CloudFail.of(IllegalStateException("Error returned from API. code: 403 body: App attestation failed.")))
        assertEquals(CloudFail.DENIED, CloudFail.of(RuntimeException("outer", RuntimeException("PERMISSION_DENIED: API key not valid"))))
        assertEquals(CloudFail.OFFLINE, CloudFail.of(UnknownHostException("firebasevertexai.googleapis.com")))
        assertEquals(CloudFail.OFFLINE, CloudFail.of(RuntimeException("x", UnknownHostException("host"))))
        assertEquals(CloudFail.QUOTA, CloudFail.of(IllegalStateException("Quota exceeded for this project (429)")))
        assertEquals(CloudFail.MODEL, CloudFail.of(IllegalStateException("models/nope is not found for API version")))
        assertEquals(CloudFail.OTHER, CloudFail.of(IOException("weird")))
    }

    @Test fun `every failure has its own plain line and none sounds like an answer`() {
        val lines = CloudFail.entries.map { CloudFail.line(it) }
        assertEquals(CloudFail.entries.size, lines.toSet().size)
        assertTrue(lines.all { it.length in 20..160 && !it.contains("--") && !it.contains("->") })
    }
}

/** A small tool environment for the schema and card tests. */
internal class StubEnv : ToolEnv {
    override fun apps() = listOf(AppRef("Maps", "com.example.maps"), AppRef("Clock", "com.example.clock"))
    override fun open(app: AppRef) {}
    override fun planMove(app: AppRef, where: String) = MoveCheck(true, "")
    override fun move(app: AppRef, where: String) = MoveCheck(true, "")
    override fun setLimit(app: AppRef, minutes: Int) {}
    override fun usage() = UsageSummary(false, emptyList(), emptyList())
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
