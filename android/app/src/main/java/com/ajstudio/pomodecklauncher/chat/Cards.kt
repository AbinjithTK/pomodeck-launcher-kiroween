package com.ajstudio.pomodecklauncher.chat

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Cards in the A2UI shape: a flat list of components {id, component, ...props, children:[ids]} and a root id.
 * This is our own small subset, parsed with org.json. The model never writes a card; Kotlin builders below do.
 * An unknown component, or one with bad props, is dropped and renders nothing. A button carries an
 * action name that maps to a Kotlin handler, never code.
 */
data class CardAction(val name: String, val context: Map<String, String> = emptyMap())

class CardNode(val id: String, val component: String, val props: JSONObject, val children: List<String>)

class Surface(val root: String?, val nodes: Map<String, CardNode>, val chip: String? = null) {
    /** The nodes below [id] that can be drawn, in order. Cycles and very deep trees stop at [MAX_DEPTH]. */
    fun childrenOf(id: String): List<CardNode> = nodes[id]?.children?.mapNotNull { nodes[it] }.orEmpty()
    val isEmpty get() = root == null || nodes[root] == null

    companion object { const val MAX_DEPTH = 6 }
}

object CardJson {
    const val TEXT = "Text"; const val BUTTON = "Button"; const val ROW = "Row"; const val COLUMN = "Column"
    const val LIST = "List"; const val CARD = "Card"; const val APP_CHIP = "AppChip"; const val TOGGLE = "Toggle"; const val CONFIRM = "Confirm"
    /** A live widget: only the widget id is stored, so a message never holds a stale spec. */
    const val WIDGET = "Widget"
    val KNOWN = setOf(TEXT, BUTTON, ROW, COLUMN, LIST, CARD, APP_CHIP, TOGGLE, CONFIRM, WIDGET)
    private val CONTAINERS = setOf(ROW, COLUMN, LIST, CARD)

    /** Null when the text is not JSON at all. A surface with no root is valid: it only carries the chip. */
    fun parse(json: String?): Surface? {
        if (json.isNullOrBlank()) return null
        return try {
            val o = JSONObject(json)
            val chip = o.optString("chip", "").ifBlank { null }
            val arr = o.optJSONArray("components") ?: return Surface(null, emptyMap(), chip)
            val nodes = LinkedHashMap<String, CardNode>()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optString("id", ""); val comp = c.optString("component", "")
                if (id.isEmpty() || comp !in KNOWN || !validProps(comp, c)) continue
                val kids = c.optJSONArray("children")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it, "").ifEmpty { null } } }.orEmpty()
                nodes.putIfAbsent(id, CardNode(id, comp, c, kids))
            }
            // Drop references to nodes that were dropped or that are not containers.
            val clean = nodes.mapValues { (_, n) ->
                CardNode(n.id, n.component, n.props, if (n.component in CONTAINERS) n.children.filter { it in nodes } else emptyList())
            }
            val root = o.optString("root", "").ifEmpty { null }?.takeIf { it in clean }
            Surface(root, clean, chip)
        } catch (e: JSONException) { null }
    }

    private fun validProps(comp: String, c: JSONObject): Boolean = when (comp) {
        TEXT -> c.optString("text", "").isNotEmpty() && c.opt("text") is String
        BUTTON -> c.opt("label") is String && c.optJSONObject("action")?.optString("name", "")?.isNotEmpty() == true
        APP_CHIP -> c.opt("label") is String && c.opt("pkg") is String
        TOGGLE -> c.opt("label") is String && c.opt("on") is Boolean && c.optJSONObject("action")?.optString("name", "")?.isNotEmpty() == true
        CONFIRM -> c.opt("title") is String && c.optJSONObject("confirm")?.optString("name", "")?.isNotEmpty() == true &&
            c.optJSONObject("cancel")?.optString("name", "")?.isNotEmpty() == true
        WIDGET -> c.opt("wid") is String && c.optString("wid", "").isNotEmpty()
        else -> true
    }

    fun action(o: JSONObject?): CardAction? {
        o ?: return null
        val name = o.optString("name", "").ifEmpty { return null }
        val ctx = o.optJSONObject("context")
        val map = LinkedHashMap<String, String>()
        ctx?.keys()?.forEach { k -> map[k] = ctx.optString(k, "") }
        return CardAction(name, map)
    }

    fun encode(a: CardAction): JSONObject = JSONObject().put("name", a.name).apply {
        if (a.context.isNotEmpty()) put("context", JSONObject().also { c -> a.context.forEach { (k, v) -> c.put(k, v) } })
    }
}

/** Assembles a surface. Ids are generated in order, so the stored JSON is the same every time for the same card. */
class CardBuilder {
    private val arr = JSONArray()
    private var n = 0
    private fun next() = "c" + (n++)

    private fun add(component: String, props: JSONObject.() -> Unit = {}, children: List<String> = emptyList()): String {
        val id = next()
        arr.put(JSONObject().put("id", id).put("component", component).apply(props).apply {
            if (children.isNotEmpty()) put("children", JSONArray(children))
        })
        return id
    }

    fun text(t: String, muted: Boolean = false) = add(CardJson.TEXT, { put("text", t); if (muted) put("muted", true) })
    fun button(label: String, action: CardAction, primary: Boolean = false) =
        add(CardJson.BUTTON, { put("label", label); put("action", CardJson.encode(action)); if (primary) put("primary", true) })
    fun appChip(label: String, pkg: String) = add(CardJson.APP_CHIP, { put("label", label); put("pkg", pkg); put("action", CardJson.encode(CardAction(Cards.OPEN_APP, mapOf("pkg" to pkg)))) })
    fun toggle(label: String, on: Boolean, action: CardAction) = add(CardJson.TOGGLE, { put("label", label); put("on", on); put("action", CardJson.encode(action)) })
    fun confirm(title: String, detail: String, yes: String, yesAction: CardAction, no: String, noAction: CardAction) =
        add(CardJson.CONFIRM, {
            put("title", title); put("detail", detail)
            put("confirm", CardJson.encode(yesAction).put("label", yes)); put("cancel", CardJson.encode(noAction).put("label", no))
        })
    fun widget(wid: String) = add(CardJson.WIDGET, { put("wid", wid) })
    fun row(vararg kids: String) = add(CardJson.ROW, children = kids.toList())
    fun column(vararg kids: String) = add(CardJson.COLUMN, children = kids.toList())
    fun list(kids: List<String>) = add(CardJson.LIST, children = kids)
    fun card(vararg kids: String) = add(CardJson.CARD, children = kids.toList())

    fun build(root: String, chip: String? = null): String =
        JSONObject().put("root", root).put("components", arr).apply { if (chip != null) put("chip", chip) }.toString()
}

/** The Kotlin card builders. Each takes local data only and returns the JSON stored with the message. */
object Cards {
    const val CONFIRM_ACT = "confirm"
    const val CANCEL = "cancel"
    const val OPEN_APP = "open_app"
    const val UNDO_LAYOUT = "undo_layout"
    const val LIMIT_ON = "limit_toggle"
    const val SEND_ONCE = "send_once"
    const val KEEP_HERE = "keep_here"
    const val OPEN_ACCESS = "open_access"
    const val OPEN_INSIGHT = "open_insight"
    const val WIDGET_SEND = "widget_send"
    const val WIDGET_TEMPLATE = "widget_template"
    const val WIDGET_USE = "widget_use"
    const val SMART_SEND = "smart_send"

    /**
     * One yes for a widget built from live data: what goes (the words, and the shape of each answer), and what is added (store connections without a key).
     * The context holds the typed words, the chosen entry ids and the city, so a restart still works.
     */
    fun smartSend(ask: String, ids: List<String>, city: String, title: String, detail: String): String {
        val b = CardBuilder()
        val ctx = mapOf("text" to ask.take(200), "ids" to ids.joinToString(","), "city" to city)
        val c = b.confirm(title, detail, "Build", CardAction(SMART_SEND, ctx), "Keep it here", CardAction(KEEP_HERE, mapOf("kind" to "smart", "text" to ask.take(200))))
        return b.build(c)
    }

    /** A live widget with a small Source line under it. */
    fun widgetWithSources(wid: String, sources: List<String>, chip: String?): String {
        val b = CardBuilder()
        val kids = arrayListOf(b.widget(wid))
        if (sources.isNotEmpty()) kids += b.text("Source: " + sources.joinToString(" \u00B7 "), muted = true)
        return b.build(b.card(*kids.toTypedArray()), chip)
    }

    /** A live widget card. [chip] is where it came from (on phone or cloud). */
    fun widget(wid: String, chip: String?): String { val b = CardBuilder(); return b.build(b.widget(wid), chip) }

    /** "Send this to Pomo?": the exact words that go, and what else goes. [kind] is build or change. */
    fun widgetSend(kind: String, wid: String, text: String, title: String, detail: String): String {
        val b = CardBuilder()
        val c = b.confirm(title, detail, "Send", CardAction(WIDGET_SEND, mapOf("kind" to kind, "wid" to wid, "text" to text)), "Keep it here", CardAction(KEEP_HERE, mapOf("kind" to kind, "text" to text.take(200))))
        return b.build(c)
    }

    /** The templates as buttons, for when the idea stays on the phone. */
    fun widgetTemplates(line: String, ask: String, ids: List<Pair<String, String>>): String {
        val b = CardBuilder()
        val buttons = ids.map { (id, title) -> b.button(title, CardAction(WIDGET_TEMPLATE, mapOf("id" to id, "ask" to ask.take(120)))) }
        return b.build(b.card(b.text(line), b.column(*buttons.toTypedArray())))
    }

    /** Going back to a version would hide entries: ask first. */
    fun widgetHides(wid: String, rev: Int, what: String): String {
        val b = CardBuilder()
        val ctx = mapOf("wid" to wid, "rev" to rev.toString(), "ack" to "1")
        val c = b.confirm("This hides your entries for $what.", "They stay on this phone. Going forward to a version that has them shows them again.", "Hide them", CardAction(WIDGET_USE, ctx), "Keep it as it was", CardAction(CANCEL))
        return b.build(c)
    }

    fun chipOnly(chip: String): String = JSONObject().put("chip", chip).toString()

    /** Shown before any tool that changes something. [argsJson] is the validated args, so Confirm re-validates the same call. */
    fun confirm(title: String, detail: String, button: String, tool: String, argsJson: String, chip: String?): String {
        val b = CardBuilder()
        val ctx = mapOf("tool" to tool, "args" to argsJson)
        val c = b.confirm(title, detail, button, CardAction(CONFIRM_ACT, ctx), "Cancel", CardAction(CANCEL))
        return b.build(c, chip)
    }

    /** "Send just this question?" for a phone with no on-device model. [text] is kept in the button so a restart still works. */
    fun consent(text: String, detail: String): String {
        val b = CardBuilder()
        val c = b.confirm("Send just this question?", detail, "Send", CardAction(SEND_ONCE, mapOf("text" to text)), "Keep it here", CardAction(KEEP_HERE))
        return b.build(c)
    }

    fun note(text: String, chip: String? = null): String {
        val b = CardBuilder()
        return b.build(b.card(b.text(text)), chip)
    }

    fun moved(label: String, pkg: String, line: String, chip: String?): String {
        val b = CardBuilder()
        val c = b.card(b.text(line), b.row(b.appChip(label, pkg), b.button("Undo", CardAction(UNDO_LAYOUT))))
        return b.build(c, chip)
    }

    fun limitSet(label: String, pkg: String, minutes: Int, enabled: Boolean, chip: String?, needsAccess: Boolean = false): String {
        val b = CardBuilder()
        val kids = arrayListOf(
            b.text("$label: $minutes min a day"),
            b.toggle("Limit on", enabled, CardAction(LIMIT_ON, mapOf("pkg" to pkg, "minutes" to minutes.toString(), "on" to (!enabled).toString()))),
            b.text("It only adds a pause when you open it from home. Open anyway is always there.", muted = true),
        )
        if (needsAccess) {
            kids += b.text(com.ajstudio.pomodecklauncher.domain.LimitCopy.NEEDS_ACCESS, muted = true)
            kids += b.button("Turn on Usage access", CardAction(OPEN_ACCESS), primary = true)
        }
        val c = b.card(*kids.toTypedArray())
        return b.build(c, chip)
    }

    fun usage(lines: List<Pair<Pair<String, String>, Int>>, notes: List<String>, chip: String?, heading: String = "Screen time today"): String {
        val b = CardBuilder()
        val items = lines.map { (app, mins) -> b.row(b.appChip(app.first, app.second), b.text("$mins min")) }
        val kids = ArrayList<String>()
        kids += b.text(heading)
        if (items.isEmpty()) kids += b.text("Nothing to show yet.", muted = true) else kids += b.list(items)
        notes.forEach { kids += b.text(it, muted = true) }
        kids += b.button("More detail", CardAction(OPEN_INSIGHT))
        return b.build(b.card(*kids.toTypedArray()), chip)
    }
}
