package com.ajstudio.pomodecklauncher.chat

/**
 * The tools the cloud agent has beyond the first thirteen: layout, hidden and haunted apps, limits, home look, clock and date,
 * switches, Settings pages, quick menu actions, widgets and connections. Each one calls [PhoneOps] (the same view model code as the screens).
 * Every one that changes something has [Tool.needsConfirm] and only runs behind the Confirm card.
 * Names of apps, widgets and connections are said by the person and matched on the phone; the model is never told what is installed.
 */
object AgentTools {
    private const val APP_P = "Name of the app, as the person says it"

    private class Fn(
        name: String, description: String, params: List<Param>, needsConfirm: Boolean,
        override val button: String = "Do it",
        private val check: (ToolEnv, Map<String, String>) -> String? = { _, _ -> null },
        private val title: (ToolEnv, Map<String, String>) -> Pair<String, String> = { _, _ -> name to "" },
        private val cloud: ((ToolEnv, Map<String, String>, ToolResult) -> CloudResult)? = null,
        private val act: (ToolEnv, Map<String, String>, String?) -> ToolResult,
    ) : Tool(name, description, params, needsConfirm) {
        override fun validate(env: ToolEnv, args: Map<String, String>) = check(env, args)
        override fun confirmText(env: ToolEnv, args: Map<String, String>) = title(env, args)
        override fun run(env: ToolEnv, args: Map<String, String>, chip: String?) = act(env, args, chip)
        override fun cloudResult(env: ToolEnv, args: Map<String, String>, result: ToolResult): CloudResult =
            cloud?.invoke(env, args, result) ?: if (result.ok) CloudResult.DONE else CloudResult("not_available")
    }

    private fun Map<String, String>.v(k: String) = this[k]?.trim()?.lowercase().orEmpty()
    private fun Map<String, String>.s(k: String, max: Int = 120) = this[k]?.trim()?.takeIf { it.isNotEmpty() && it.length <= max }
    private fun app(env: ToolEnv, a: Map<String, String>) = AppMatch.find(env.apps(), a["app"].orEmpty())
    private fun noApp(env: ToolEnv, a: Map<String, String>) = if (app(env, a) == null) "I can't find that app." else null
    private fun said(text: String, chip: String?, ok: Boolean = true) = ToolResult(text, Cards.note(text, chip), ok)
    private fun outcome(err: String?, okText: String, chip: String?) = if (err == null) said(okText, chip) else said(err, chip, ok = false)
    private fun onOff(a: Map<String, String>, k: String) = a.v(k) == "on" || a.v(k) == "yes" || a.v(k) == "true"
    private val ON_OFF = listOf("on", "off")

    private val appTools = listOf(
        Fn("hide_app", "Hide an app from the home screen. It stays in search and in Settings, Hidden apps.", listOf(Param("app", APP_P)), true, "Hide",
            check = { e, a -> noApp(e, a) },
            title = { e, a -> "Hide ${app(e, a)!!.label}" to "It stays in search. You can bring it back in Settings, under Hidden apps." },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.hide(x, true), "${x.label} is hidden.", c) }),
        Fn("unhide_app", "Bring a hidden app back to the home screen.", listOf(Param("app", APP_P)), true, "Show",
            check = { e, a -> noApp(e, a) },
            title = { e, a -> "Show ${app(e, a)!!.label} again" to "" },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.hide(x, false), "${x.label} is back.", c) }),
        Fn("haunt_app", "Make an app run away from the person's finger, to help them use it less. Three quick taps still open it.", listOf(Param("app", APP_P)), true, "Haunt it",
            check = { e, a -> noApp(e, a) },
            title = { e, a -> "Haunt ${app(e, a)!!.label}" to "It runs away from your finger. Three quick taps open it." },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.haunt(x, true), "${x.label} is haunted.", c) }),
        Fn("unhaunt_app", "Stop an app running away.", listOf(Param("app", APP_P)), true, "Stop haunting",
            check = { e, a -> noApp(e, a) },
            title = { e, a -> "Stop haunting ${app(e, a)!!.label}" to "" },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.haunt(x, false), "${x.label} stays put now.", c) }),
        Fn("stop_all_haunting", "Stop every app running away and turn the spooky look off.", emptyList(), true, "Stop all",
            title = { _, _ -> "Stop all running away" to "Apps stay put and the ghosts go." },
            act = { e, _, c -> outcome(e.phone.stopAllHaunting(), "Nothing runs away now.", c) }),
        Fn("remove_limit", "Remove the daily time limit of an app.", listOf(Param("app", APP_P)), true, "Remove limit",
            check = { e, a -> noApp(e, a) },
            title = { e, a -> "Remove the limit for ${app(e, a)!!.label}" to "" },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.removeLimit(x), "Limit removed for ${x.label}.", c) }),
        Fn("list_limits", "Show the person their time limits on the phone. You are told only how many.", emptyList(), false,
            cloud = { e, _, _ -> CloudResult("shown_to_user", e.phone.limits().size) },
            act = { e, _, c ->
                val l = e.phone.limits()
                val text = if (l.isEmpty()) "You have no time limits." else l.joinToString("\n") { "${it.first}: ${it.second} min a day" }
                ToolResult("Your time limits", Cards.note(text, c))
            }),
    )

    private val usageTools = listOf(
        Fn("usage_week", "Show the person their screen time for the last 7 days as a card on the phone, for questions like how was my week. You are told only how many apps were listed.", emptyList(), false,
            cloud = { e, _, _ -> val w = e.phone.weekUsage(); if (w == null) CloudResult("not_available") else CloudResult("shown_to_user", w.size) },
            act = { e, _, c ->
                val w = e.phone.weekUsage()
                if (w == null) said("I can only see screen time with Usage access. You can turn it on in Settings.", c, false)
                else ToolResult("This week", Cards.usage(w.map { (it.first to "") to it.second }, if (w.isEmpty()) listOf("Nothing to show yet.") else emptyList(), c, "Screen time, last 7 days"))
            }),
    )

    private val lookTools = listOf(
        Fn("set_clock_or_date", "Show or hide the big clock or the date line on the first page.",
            listOf(Param("part", "clock or date", choices = listOf("clock", "date")), Param("visible", "on to show, off to hide", choices = ON_OFF)), true, "Apply",
            title = { _, a -> (if (onOff(a, "visible")) "Show the ${a.v("part")}" else "Hide the ${a.v("part")}") to "You can change it back in Settings, under Home." },
            act = { e, a, c ->
                val next = AgentChoices.applyClockDate(e.phone.look(), a.v("part"), onOff(a, "visible"))
                if (next == null) said("I can't change that.", c, false)
                else outcome(e.phone.setLook(next), "The ${a.v("part")} is ${if (onOff(a, "visible")) "showing" else "hidden"}.", c)
            }),
        Fn("set_home_look", "Change how home looks: icons, apps per row, home layout, apps on page one, which side Pomo sits, unused apps, spooky look.",
            listOf(Param("setting", "Which setting", choices = AgentChoices.LOOK.keys.toList()),
                Param("value", "The new value: icons one_colour or original; apps_per_row 4 or 5; home_layout sections or grid; apps_on_page_one 4 to 12; pomo_side left or right; unused_apps fade or leave; spooky_look on or off")),
            true, "Apply",
            check = { e, a -> if (AgentChoices.applyLook(e.phone.look(), a.v("setting"), a.v("value")) == null) "That value does not fit that setting." else null },
            title = { _, a -> "Set ${a.v("setting").replace('_', ' ')} to ${a.v("value").replace('_', ' ')}" to "You can change it back in Settings." },
            act = { e, a, c ->
                val next = AgentChoices.applyLook(e.phone.look(), a.v("setting"), a.v("value"))
                if (next == null) said("I can't change that.", c, false) else outcome(e.phone.setLook(next), "Done.", c)
            }),
        Fn("rename_section", "Rename a section on the first page. Sections are numbered from 1.", listOf(Param("number", "Section number, from 1"), Param("name", "The new name")), true, "Rename",
            check = { _, a -> if (a.v("number").toIntOrNull()?.let { it in 1..8 } != true) "Which section? Give a number from 1 to 8." else if (a.s("name", 24) == null) "What should it be called?" else null },
            title = { _, a -> "Rename section ${a.v("number")}" to a.s("name", 24).orEmpty() },
            act = { e, a, c -> outcome(e.phone.renameSection(a.v("number").toInt(), a.s("name", 24)!!), "Renamed.", c) }),
        Fn("list_sections", "Show the person their home sections and the apps in each. You are told only how many sections there are.", emptyList(), false,
            cloud = { e, _, _ -> val l = e.phone.sections(); if (l == null) CloudResult("not_available") else CloudResult("shown_to_user", l.size) },
            act = { e, _, c ->
                val l = e.phone.sections()
                if (l == null) said(PhoneOps.NOT_READY, c, false)
                else ToolResult("Your sections", Cards.note(if (l.isEmpty()) "Home has no sections." else l.mapIndexed { i, s -> "${i + 1}. ${s.first}: ${s.second.joinToString(", ").ifEmpty { "empty" }}" }.joinToString("\n"), c))
            }),
        Fn("create_section", "Make a new section on the first page, with the apps the person named in it if they named any. Apps stay on home and are never uninstalled.",
            listOf(Param("name", "The section name"), Param("apps", "App names, separated by commas, to put in it", required = false)), true, "Create",
            check = { _, a -> if (a.s("name", 24) == null) "What should the section be called?" else null },
            title = { _, a -> "New section ${a.s("name", 24).orEmpty()}" to (a.s("apps", 200)?.let { "With $it. " }.orEmpty() + "You can undo it.") },
            act = { e, a, c ->
                val found = a.s("apps", 200)?.split(",")?.mapNotNull { AppMatch.find(e.apps(), it) }.orEmpty().distinct()
                outcome(e.phone.createSection(a.s("name", 24)!!, found), "Section ${a.s("name", 24)} is ready.", c)
            }),
        Fn("delete_section", "Delete a section. Its apps stay on home in an Unsorted row. Nothing is uninstalled. Sections are numbered from 1.", listOf(Param("number", "Section number, from 1")), true, "Delete",
            check = { _, a -> if (a.v("number").toIntOrNull()?.let { it in 1..8 } != true) "Which section? Give a number from 1 to 8." else null },
            title = { _, a -> "Delete section ${a.v("number")}" to "Its apps stay on home and nothing is uninstalled. You can undo it." },
            act = { e, a, c -> outcome(e.phone.deleteSection(a.v("number").toInt()), "The section is gone. Its apps are still on home.", c) }),
        Fn("move_app_to_section", "Put an app into a section on the first page. Sections are numbered from 1.", listOf(Param("app", APP_P), Param("number", "Section number, from 1")), true, "Move",
            check = { e, a -> noApp(e, a) ?: if (a.v("number").toIntOrNull()?.let { it in 1..8 } != true) "Which section? Give a number from 1 to 8." else null },
            title = { e, a -> "Move ${app(e, a)!!.label} to section ${a.v("number")}" to "You can undo it." },
            act = { e, a, c -> val x = app(e, a)!!; outcome(e.phone.moveAppToSection(x, a.v("number").toInt()), "${x.label} moved.", c) }),
        Fn("reorder_sections", "Move a section to a new place in the list. Both numbers count from 1. Its apps go with it.", listOf(Param("number", "Section number now, from 1"), Param("position", "The place it should take, from 1")), true, "Move",
            check = { _, a -> if (a.v("number").toIntOrNull()?.let { it in 1..8 } != true || a.v("position").toIntOrNull()?.let { it in 1..8 } != true) "Give the section number and the new place, from 1 to 8." else null },
            title = { _, a -> "Move section ${a.v("number")} to place ${a.v("position")}" to "You can undo it." },
            act = { e, a, c -> outcome(e.phone.reorderSection(a.v("number").toInt(), a.v("position").toInt()), "Sections reordered.", c) }),
    )

    private val switchTools = listOf(
        Fn("set_switch", "Turn one of Pomo's switches on or off: read_aloud, check_ins, learn_from_week, floating_pomo, notification_summary.",
            listOf(Param("setting", "Which switch", choices = AgentChoices.SWITCHES.keys.toList()), Param("on", "on or off", choices = ON_OFF)), true, "Apply",
            title = { _, a -> "Turn ${AgentChoices.SWITCHES[a.v("setting")]?.lowercase().orEmpty()} ${if (onOff(a, "on")) "on" else "off"}" to
                (if (a.v("setting") == "notification_summary") "Android also asks you to allow notification access." else "") },
            act = { e, a, c ->
                val id = a.v("setting")
                outcome(e.phone.setSwitch(id, onOff(a, "on")), "${AgentChoices.SWITCHES[id]} is ${if (onOff(a, "on")) "on" else "off"}.", c)
            }),
        Fn("quiet_mode", "Turn Quiet on or off. Quiet keeps Pomo from speaking for a while.", listOf(Param("on", "on or off", choices = ON_OFF)), true, "Apply",
            title = { _, a -> "Turn Quiet ${if (onOff(a, "on")) "on" else "off"}" to "" },
            act = { e, a, c -> outcome(e.phone.setQuiet(onOff(a, "on")), "Quiet is ${if (onOff(a, "on")) "on" else "off"}.", c) }),
        Fn("focus_round", "Start or end a 25 minute focus round.", listOf(Param("on", "on to start, off to end", choices = ON_OFF)), true, "Apply",
            title = { _, a -> (if (onOff(a, "on")) "Start a 25 minute focus round" else "End the focus round") to "" },
            act = { e, a, c -> outcome(e.phone.setFocus(onOff(a, "on")), if (onOff(a, "on")) "Focus round started." else "Focus round ended.", c) }),
        Fn("talk_to_pomo", "Start live voice, so the person can talk. It uses the microphone and sends their voice to the cloud.", emptyList(), true, "Talk",
            title = { _, _ -> "Talk with Pomo" to "Your voice goes to the cloud while you talk." },
            act = { e, _, c -> outcome(e.phone.talk(), "Okay, I'm listening.", c) }),
        Fn("open_settings", "Open a page of Settings for the person.", listOf(Param("page", "Which page", choices = AgentChoices.PAGES.keys.toList())), false,
            act = { e, a, c -> outcome(e.phone.openSettings(a.v("page")), "Opening Settings.", c) }),
        Fn("show_notification_summary", "Show the person the summary of their notifications, written on the phone. You never see it.", emptyList(), false,
            cloud = { _, _, r -> if (r.ok) CloudResult.SHOWN else CloudResult("not_available") },
            act = { e, _, c -> outcome(e.phone.showDigest(), "Here is what came in.", c) }),
    )

    private val widgetTools = listOf(
        Fn("make_widget", "Make a widget from the person's words, for example a water counter. Simple ones appear at once; others need the person to agree to send the idea first. If they also want it on home, call put_widget_on_home in your next step.",
            listOf(Param("description", "What the widget should do, in the person's words")), false,
            check = { _, a -> if (a.s("description", 300) == null) "What should the widget do?" else null },
            cloud = { _, _, r -> if (r.ok) CloudResult.SHOWN else CloudResult("not_available") },
            act = { e, a, c -> val err = e.phone.makeWidget(a.s("description", 300)!!); if (err == null) ToolResult("", chip(c)) else said(err, c, false) }),
        Fn("list_widgets", "Show the person their widgets. You are told only how many.", emptyList(), false,
            cloud = { e, _, _ -> CloudResult("shown_to_user", e.phone.widgetNames().size) },
            act = { e, _, c ->
                val l = e.phone.widgetNames()
                ToolResult("Your widgets", Cards.note(if (l.isEmpty()) "You have no widgets yet." else l.joinToString("\n"), c))
            }),
        Fn("put_widget_on_home", "Put one of the person's widgets on the home screen. Leave the name empty for the widget they just made. A widget that is still being built cannot be put yet.",
            listOf(Param("name", "Name of the widget, as the person says it; empty for the newest one", required = false)), true, "Put on home",
            title = { _, a -> (a.s("name")?.let { "Put $it on home" } ?: "Put the new widget on home") to "It goes to the first free place." },
            act = { e, a, c -> outcome(e.phone.putWidgetOnHome(a.s("name").orEmpty()), "Putting it on home.", c) }),
        Fn("remove_widget", "Remove one of the person's widgets.", listOf(Param("name", "Name of the widget, as the person says it")), true, "Remove",
            check = { _, a -> if (a.s("name") == null) "Which widget?" else null },
            title = { _, a -> "Remove ${a.s("name")}" to "Removed widgets can be brought back for a day." },
            act = { e, a, c -> outcome(e.phone.removeWidget(a.s("name")!!), "Removed.", c) }),
    )

    private val connectionTools = listOf(
        Fn("list_connections", "Show the person their connections (services their widgets read from). You are told only how many.", emptyList(), false,
            cloud = { e, _, _ -> CloudResult("shown_to_user", e.phone.connectionNames().size) },
            act = { e, _, c ->
                val l = e.phone.connectionNames()
                ToolResult("Your connections", Cards.note(if (l.isEmpty()) "You have no connections yet." else l.joinToString("\n"), c))
            }),
        Fn("list_store", "Show the ready-made connections in the store. You are told only how many.", emptyList(), false,
            cloud = { e, _, _ -> CloudResult("shown_to_user", e.phone.storeEntries().size) },
            act = { e, _, c ->
                val l = e.phone.storeEntries()
                ToolResult("The store", Cards.note(if (l.isEmpty()) "The store is empty." else l.joinToString("\n") { it.first + if (it.second) " (added)" else "" }, c))
            }),
        Fn("add_connection", "Open the screen where the person adds a connection or picks one from the store. The person types any key there. Keys are never sent to you.",
            listOf(Param("store_name", "A store entry to start from, if the person named one", required = false)), false,
            act = { e, a, c ->
                val n = a.s("store_name")
                outcome(if (n != null) e.phone.openStore(n) else e.phone.openConnections(), "I opened it. You type the key there. I never see it.", c)
            }),
    )

    private fun chip(c: String?) = c?.let { Cards.chipOnly(it) }

    val all: List<Tool> = appTools + usageTools + lookTools + switchTools + widgetTools + connectionTools
}
