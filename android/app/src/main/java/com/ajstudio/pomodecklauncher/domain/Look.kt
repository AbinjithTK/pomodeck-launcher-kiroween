package com.ajstudio.pomodecklauncher.domain

/** The name under every app tile and dock icon: 12sp at least, one line, cut with an ellipsis. */
object TileText {
    const val MIN_SP = 12f
    const val MAX_LINES = 1
    private const val GUARD = 48

    /** One plain line: no line breaks or runs of spaces. The screen adds the ellipsis where the width ends. */
    fun clean(name: String): String {
        val one = name.replace(Regex("\\s+"), " ").trim()
        return if (one.length > GUARD) one.take(GUARD - 1) + "\u2026" else one
    }
}

enum class IconStyle { ONE_COLOUR, ORIGINAL }
enum class GhostMode { FADE, LEAVE }
enum class Side { RIGHT, LEFT }

/** How the home screen looks. Saved in the phone's own database (meta table), applied live. */
data class LookPrefs(
    val icons: IconStyle = IconStyle.ONE_COLOUR,
    val columns: Int = 4,
    val side: Side = Side.RIGHT,
    val ghosts: GhostMode = GhostMode.FADE,
    /** Ghost apps drift and show an outline. Off keeps them plain and still. */
    val halloween: Boolean = true,
    /** Sections is the default for page one; Grid is the classic layout. */
    val layout: HomeLayout = HomeLayout.SECTIONS,
    /** How many apps page one shows in Sections (4 to 12). */
    val sectionCap: Int = Sections.DEFAULT_CAP,
    /** The big time and the date line on the first page. Each can be hidden; both come back from the Deck. */
    val showClock: Boolean = true,
    val showDate: Boolean = true,
    /** The living graveyard behind home, and Pomo as a carved tomato. Off is the plain dark home. */
    val graveyard: Boolean = true,
) {
    fun toMap(): Map<String, String> = mapOf(
        "look.icons" to icons.name, "look.columns" to columns.toString(), "look.side" to side.name,
        "look.ghosts" to ghosts.name, "look.halloween" to if (halloween) "1" else "0",
        "look.layout" to layout.name, "look.sectionCap" to Sections.clampCap(sectionCap).toString(),
        "look.clock" to if (showClock) "1" else "0", "look.date" to if (showDate) "1" else "0",
        "look.graveyard" to if (graveyard) "1" else "0",
    )

    /** One tap to calm everything: no ghosts, no spooky style. Haunted apps are cleared by the caller. */
    fun hauntingOff() = copy(ghosts = GhostMode.LEAVE, halloween = false)

    companion object {
        val KEYS = listOf("look.icons", "look.columns", "look.side", "look.ghosts", "look.halloween", "look.layout", "look.sectionCap", "look.clock", "look.date", "look.graveyard")

        fun from(get: (String) -> String?): LookPrefs {
            val d = LookPrefs()
            return LookPrefs(
                icons = runCatching { IconStyle.valueOf(get("look.icons")!!) }.getOrDefault(d.icons),
                columns = if (get("look.columns") == "5") 5 else 4,
                side = runCatching { Side.valueOf(get("look.side")!!) }.getOrDefault(d.side),
                ghosts = runCatching { GhostMode.valueOf(get("look.ghosts")!!) }.getOrDefault(d.ghosts),
                halloween = get("look.halloween")?.let { it == "1" } ?: d.halloween,
                layout = runCatching { HomeLayout.valueOf(get("look.layout")!!) }.getOrDefault(d.layout),
                sectionCap = Sections.clampCap(get("look.sectionCap")?.toIntOrNull() ?: d.sectionCap),
                showClock = get("look.clock")?.let { it != "0" } ?: d.showClock,
                showDate = get("look.date")?.let { it != "0" } ?: d.showDate,
                graveyard = get("look.graveyard")?.let { it != "0" } ?: d.graveyard,
            )
        }
    }
}

/**
 * How tall the clock block on the first page is. Pure, so the layout rule is tested.
 * Both shown is the original block. With one or both hidden the apps below move up, and only the space the shown parts need stays.
 */
object ClockBlock {
    const val BOTH_DP = 156
    const val CLOCK_ONLY_DP = 132
    const val DATE_ONLY_DP = 52
    fun heightDp(showClock: Boolean, showDate: Boolean, tower: Boolean = false): Int = when {
        showClock && showDate -> BOTH_DP + if (tower) TOWER_EXTRA_DP else 0
        showClock -> CLOCK_ONLY_DP + if (tower) TOWER_EXTRA_DP else 0
        showDate -> DATE_ONLY_DP
        else -> 0
    }

    /** The fallen clock tower (graveyard look) is drawn about 18% larger so the time reads clearly. */
    const val TOWER_EXTRA_DP = 52

    const val HIDE_LINE = "Clock hidden. You can bring it back in Deck, under Look."
    const val HIDE_DATE_LINE = "Date hidden. You can bring it back in Deck, under Look."
    const val HIDE_BUTTON_LABEL = "Hide clock"
    const val UNDO = "Undo"
}