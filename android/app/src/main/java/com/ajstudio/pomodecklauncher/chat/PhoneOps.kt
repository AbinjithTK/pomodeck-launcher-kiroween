package com.ajstudio.pomodecklauncher.chat

import com.ajstudio.pomodecklauncher.domain.GhostMode
import com.ajstudio.pomodecklauncher.domain.HomeLayout
import com.ajstudio.pomodecklauncher.domain.IconStyle
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import com.ajstudio.pomodecklauncher.domain.Sections
import com.ajstudio.pomodecklauncher.domain.Side

/**
 * What the agent tools can do on the phone beyond [ToolEnv]: the settings, layout, widgets and connections. Every call returns
 * null when it worked, or a short plain reason. The Android version is in ChatViewModel and uses the same view model code as the
 * screens. Tests use a fake. A function that the running screens must perform answers [NOT_READY] when home is not open.
 */
interface PhoneOps {
    fun isHidden(app: AppRef): Boolean = false
    fun hide(app: AppRef, on: Boolean): String? = NOT_READY
    fun haunt(app: AppRef, on: Boolean): String? = NOT_READY
    fun stopAllHaunting(): String? = NOT_READY
    /** Label and minutes per day, for the limits that exist. Shown on the phone, never sent anywhere. */
    fun limits(): List<Pair<String, Int>> = emptyList()
    fun removeLimit(app: AppRef): String? = NOT_READY
    fun look(): LookPrefs = LookPrefs()
    fun setLook(look: LookPrefs): String? = NOT_READY
    fun renameSection(number: Int, name: String): String? = NOT_READY
    /** Section names with the apps in each, for showing on the phone. Null when home is not open. */
    fun sections(): List<Pair<String, List<String>>>? = null
    fun createSection(name: String, apps: List<AppRef>): String? = NOT_READY
    fun deleteSection(number: Int): String? = NOT_READY
    fun moveAppToSection(app: AppRef, number: Int): String? = NOT_READY
    /** Both numbers count from 1. */
    fun reorderSection(number: Int, position: Int): String? = NOT_READY
    fun switchOn(id: String): Boolean = false
    fun setSwitch(id: String, on: Boolean): String? = NOT_READY
    fun quietOn(): Boolean = false
    fun setQuiet(on: Boolean): String? = NOT_READY
    fun focusOn(): Boolean = false
    fun setFocus(on: Boolean): String? = NOT_READY
    fun talk(): String? = NOT_READY
    fun openSettings(page: String): String? = NOT_READY
    fun showDigest(): String? = NOT_READY
    /** Minutes over the last 7 days for the apps used most, as (label, minutes). Null when Usage access is off. Shown on the phone, never sent anywhere. */
    fun weekUsage(): List<Pair<String, Int>>? = null
    fun widgetNames(): List<String> = emptyList()
    fun makeWidget(ask: String): String? = NOT_READY
    fun putWidgetOnHome(name: String): String? = NOT_READY
    fun removeWidget(name: String): String? = NOT_READY
    fun connectionNames(): List<String> = emptyList()
    /** Store entries: name and whether it is already added. */
    fun storeEntries(): List<Pair<String, Boolean>> = emptyList()
    /** Opens the screen where the person types the key. A key is never an argument and never leaves that screen. */
    fun openConnections(): String? = NOT_READY
    fun openStore(name: String?): String? = NOT_READY

    companion object {
        const val NOT_READY = "That needs the home screen open. Open Pomo from home and ask again."
        val None: PhoneOps = object : PhoneOps {}
    }
}

/** What only the running home screen can do. MainActivity wires it to the real view models; the chat never holds screen state itself. */
interface HomeHooks {
    /** Re-read look, sections, hidden apps, haunted apps, goal and the app list from the phone's store, and redraw home. */
    fun reload()
    fun haunt(pkg: String, on: Boolean)
    fun stopHaunting()
    /** [index] counts from 0. */
    fun renameSection(index: Int, name: String): String? = PhoneOps.NOT_READY
    fun sectionsInfo(): List<Pair<String, List<String>>> = emptyList()
    fun createSection(name: String, pkgs: List<String>): String? = PhoneOps.NOT_READY
    fun deleteSection(index: Int): String? = PhoneOps.NOT_READY
    fun moveAppToSection(pkg: String, index: Int): String? = PhoneOps.NOT_READY
    fun moveSectionTo(from: Int, to: Int): String? = PhoneOps.NOT_READY
    fun setSwitch(id: String, on: Boolean)
    fun quick(id: com.ajstudio.pomodecklauncher.domain.QuickId)
    fun openSettings(section: String, sub: String?)
    fun sayDigest()
    fun openConnections()
    fun openStore(name: String?)
}

/** The fixed choices the agent tools accept. Pure, so every spelling is tested. */
object AgentChoices {
    /** Switches the agent may flip (each behind a Confirm card). The cloud usage summary is left out on purpose: that one is the person's own choice in Settings. */
    val SWITCHES = linkedMapOf(
        "read_aloud" to "Read answers aloud",
        "check_ins" to "Gentle check-ins",
        "learn_from_week" to "Let Pomo learn from my week",
        "floating_pomo" to "Pomo on top of other apps",
        "notification_summary" to "Summarise notifications",
    )

    /** Settings pages the agent may open, id to (section, sub page). */
    val PAGES: Map<String, Pair<String, String?>> = linkedMapOf(
        "home" to ("HOME" to null), "hidden_apps" to ("HOME" to "hidden"), "pomo" to ("POMO" to null), "where_pomo_sits" to ("POMO" to "side"),
        "daily_nudges" to ("POMO" to "helpers"), "memory" to ("POMO" to "memory"), "focus_and_limits" to ("FOCUS" to null),
        "goals" to ("FOCUS" to "tasks"), "limits" to ("FOCUS" to "limits"), "notifications" to ("FOCUS" to "notif"),
        "running_away_apps" to ("FOCUS" to "haunt"), "widgets_and_connections" to ("WIDGETS" to null), "privacy" to ("PRIVACY" to null),
        "what_is_sent" to ("PRIVACY" to "cloud_text"), "about" to ("ABOUT" to null),
    )

    val LOOK: Map<String, List<String>> = linkedMapOf(
        "icons" to listOf("one_colour", "original"),
        "apps_per_row" to listOf("4", "5"),
        "home_layout" to listOf("sections", "grid"),
        "apps_on_page_one" to (4..12).map { it.toString() },
        "pomo_side" to listOf("left", "right"),
        "unused_apps" to listOf("fade", "leave"),
        "spooky_look" to listOf("on", "off"),
    )

    val QUICK = listOf("on", "off")

    /** The new look, or null when the setting or value is not one of the choices. */
    fun applyLook(look: LookPrefs, setting: String, value: String): LookPrefs? {
        val v = value.trim().lowercase()
        if (v !in (LOOK[setting.trim().lowercase()] ?: return null)) return null
        return when (setting.trim().lowercase()) {
            "icons" -> look.copy(icons = if (v == "original") IconStyle.ORIGINAL else IconStyle.ONE_COLOUR)
            "apps_per_row" -> look.copy(columns = v.toInt())
            "home_layout" -> look.copy(layout = if (v == "grid") HomeLayout.GRID else HomeLayout.SECTIONS)
            "apps_on_page_one" -> look.copy(sectionCap = Sections.clampCap(v.toInt()))
            "pomo_side" -> look.copy(side = if (v == "left") Side.LEFT else Side.RIGHT)
            "unused_apps" -> look.copy(ghosts = if (v == "leave") GhostMode.LEAVE else GhostMode.FADE)
            "spooky_look" -> look.copy(halloween = v == "on")
            else -> null
        }
    }

    fun applyClockDate(look: LookPrefs, part: String, visible: Boolean): LookPrefs? = when (part.trim().lowercase()) {
        "clock" -> look.copy(showClock = visible)
        "date" -> look.copy(showDate = visible)
        else -> null
    }
}
