package com.ajstudio.pomodecklauncher.domain

/** The six Settings sections, in list order. */
enum class SettingsSection(val title: String) {
    HOME("Home"),
    POMO("Pomo"),
    FOCUS("Focus and limits"),
    WIDGETS("Widgets and connections"),
    PRIVACY("Privacy and data"),
    ABOUT("About and help"),
}

/**
 * One row of Settings. [parent] is null for a row on its section page. A row with a parent lives
 * inside the page that parent opens. [more] rows are rarer or technical and sit on the section's More page.
 * [help] is one line, 90 characters or fewer.
 */
data class SettingsEntry(val id: String, val section: SettingsSection, val label: String, val help: String, val parent: String? = null, val more: Boolean = false)

/** Every old Deck setting, mapped to a section with a plain name. A unit test checks each id appears once. */
object SettingsMap {
    /** Rows shown on a section page before its More row. */
    const val MAX_ROWS = 5
    const val MAX_HELP = 90

    /** The old controls (docs/design/v16-simple-ui.md, 3.1). The new Version row is not in this list. */
    val OLD_IDS = listOf(
        "home_app", "layout", "section_cap", "icons", "columns", "hidden", "backup", "show_clock", "show_date",
        "pomo_name", "pomo_side", "overlay", "speak", "checkins", "learn", "memory", "helpers",
        "tasks", "limits", "usage_page", "notif", "haunt_status", "haunt_off", "ghosts", "halloween",
        "usage_access", "cloud_summary", "connections", "tools", "widget_privacy", "on_phone", "cloud_text",
        "stored", "delete_all", "replay",
    )

    val entries: List<SettingsEntry> = listOf(
        SettingsEntry("home_app", SettingsSection.HOME, "Use as my home screen", "Your phone asks you first. You can switch back in its settings."),
        SettingsEntry("layout", SettingsSection.HOME, "Home layout", "Sections groups your apps. Grid shows them all in rows."),
        SettingsEntry("section_cap", SettingsSection.HOME, "Apps on page one", "How many apps the first section shows.", parent = "layout"),
        SettingsEntry("icons", SettingsSection.HOME, "Icons", "Plain (one colour) or as each app made them."),
        SettingsEntry("columns", SettingsSection.HOME, "Apps per row", "4 or 5."),
        SettingsEntry("hidden", SettingsSection.HOME, "Hidden apps", "Hold an app, tap More, then Hide. They always show here."),
        SettingsEntry("backup", SettingsSection.HOME, "Save or restore your home", "Keeps app order, favourites, look and simple widgets. Never usage, chats or keys.", more = true),

        SettingsEntry("show_clock", SettingsSection.HOME, "Show clock", "Hold the clock on home to hide it.", more = true),
        SettingsEntry("show_date", SettingsSection.HOME, "Show date", "With clock and date off, your apps move up.", more = true),
        SettingsEntry("graveyard_theme", SettingsSection.HOME, "Graveyard theme", "Night graveyard behind your apps, and a carved tomato Pomo. Off is the plain dark home.", more = true),

        SettingsEntry("haunted_hour", SettingsSection.HOME, "Haunted hour", "At night your apps turn into restless ghosts. Open one any time, or tap Not tonight.", more = true),

        SettingsEntry("pomo_name", SettingsSection.POMO, "Pomo's name", "Pomo answers to this. Stays on this phone."),
        SettingsEntry("pomo_side", SettingsSection.POMO, "Where Pomo sits", "Left or right of home."),
        SettingsEntry("overlay", SettingsSection.POMO, "Pomo on top of other apps", "A small Pomo floats over other apps. Hide it from its notification.", parent = "pomo_side"),
        SettingsEntry("speak", SettingsSection.POMO, "Read answers aloud", "Uses this phone's voice. Nothing leaves the phone."),
        // "live" (Talk to Pomo) moved to chat: the full chat gets the mic in a later slice.
        SettingsEntry("checkins", SettingsSection.POMO, "Gentle check-ins", "Pomo may leave one line when you open home. Needs screen time access."),
        SettingsEntry("helpers", SettingsSection.POMO, "Daily nudges", "A nudge makes Pomo say a line, show a card or ask. It never locks anything.", more = true),
        SettingsEntry("memory", SettingsSection.POMO, "What Pomo remembers", "Tap a line to change or forget it.", more = true),
        SettingsEntry("learn", SettingsSection.POMO, "Let Pomo learn from my week", "Off means Pomo stops learning and ignores what it learned.", parent = "memory"),

        SettingsEntry("tasks", SettingsSection.FOCUS, "Goals Pomo is helping with", "Type a goal in search to start one."),
        SettingsEntry("limits", SettingsSection.FOCUS, "App time limits", "When you open a limited app from home, Pomo asks first. Open anyway is always there."),
        SettingsEntry("usage_page", SettingsSection.FOCUS, "Your screen time", "Today, and more about this week."),
        SettingsEntry("notif", SettingsSection.FOCUS, "Summarise notifications", "A short note on what came in, from apps you pick. Stays on this phone."),
        SettingsEntry("haunt_status", SettingsSection.FOCUS, "Apps that run away", "Resting apps run from your finger. Three quick taps open one."),
        SettingsEntry("haunt_off", SettingsSection.FOCUS, "Stop all running away", "Apps stay put.", parent = "haunt_status"),
        SettingsEntry("ghosts", SettingsSection.FOCUS, "Apps you stopped using", "Fade them, or leave them as they are.", parent = "haunt_status"),
        SettingsEntry("halloween", SettingsSection.FOCUS, "Spooky look for unused apps", "Faded apps drift and show an outline. Off keeps them plain.", parent = "haunt_status"),

        SettingsEntry("connections", SettingsSection.WIDGETS, "Connections", "Services your widgets read from. Keys stay on this phone."),
        SettingsEntry("tools", SettingsSection.WIDGETS, "Tools a connection can use", "Turn each tool on or off. Ones that change things ask first.", more = true),
        SettingsEntry("widget_privacy", SettingsSection.WIDGETS, "What widgets send", "Four short lines about what leaves this phone."),

        SettingsEntry("on_phone", SettingsSection.PRIVACY, "Stays on this phone", "What Pomo keeps here and never sends."),
        SettingsEntry("cloud_text", SettingsSection.PRIVACY, "Can use the internet", "What Pomo sends, and when."),
        SettingsEntry("usage_access", SettingsSection.PRIVACY, "Screen time access", "Lets Pomo count app time on this phone. Needed for limits and check-ins."),
        SettingsEntry("cloud_summary", SettingsSection.PRIVACY, "Share a short summary", "Only on a phone with no on-phone model. You can read the exact words first."),
        SettingsEntry("stored", SettingsSection.PRIVACY, "What is saved now", "How much Pomo keeps on this phone.", more = true),
        SettingsEntry("delete_all", SettingsSection.PRIVACY, "Delete everything", "Removes everything listed here. Cannot be undone."),

        SettingsEntry("replay", SettingsSection.ABOUT, "Replay the tour", "Pomo walks you around your home again. Nothing changes."),
        SettingsEntry("version", SettingsSection.ABOUT, "Version and licences", "The version number and the open licences of fonts and models."),
    )

    fun rows(section: SettingsSection) = entries.filter { it.section == section && it.parent == null && !it.more }
    fun moreRows(section: SettingsSection) = entries.filter { it.section == section && it.parent == null && it.more }
    fun children(parent: String) = entries.filter { it.parent == parent }
    fun byId(id: String) = entries.first { it.id == id }
}
