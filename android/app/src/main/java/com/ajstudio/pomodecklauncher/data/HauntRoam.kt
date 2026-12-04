package com.ajstudio.pomodecklauncher.data

import android.content.Context
import com.ajstudio.pomodecklauncher.domain.HauntMove
import com.ajstudio.pomodecklauncher.home.Reorder
import com.ajstudio.pomodecklauncher.domain.LookPrefs

/**
 * Haunted apps wander a little on their own. Rules only, no model, nothing leaves the phone. Called from the
 * background check-in worker (battery not low). Only apps the person haunted move, at most
 * [HauntMove.MAX_ROAMS_PER_DAY] times a day, and the person's Undo is never touched. Each one slips into a gap
 * between two other apps (the others shift along). The home screen also roams when it is shown and a roam is due
 * (same counter), because some phones stop background work.
 * It needs the page size the home screen last reported; without it nothing moves.
 */
object HauntRoam {
    const val KEY_CAPS = "home.caps"
    const val KEY_ROAMS = "haunt.roams"
    private const val KEY_BASE = "haunt.base"

    /** Returns how many apps moved. Call off the main thread. */
    fun run(c: Context, now: Long = System.currentTimeMillis(), rnd: kotlin.random.Random = kotlin.random.Random.Default): Int {
        val store = SqliteUsageStore.get(c)
        val haunted = store.haunted()
        if (haunted.isEmpty()) return 0
        val roams = HauntMove.decode(store.meta(KEY_ROAMS))
        if (!HauntMove.roamDue(roams, now)) return 0
        val caps = decodeCaps(store.meta(KEY_CAPS)) ?: return 0
        val layouts = LayoutStore<AppEntry>(store, key = { it.key })
        val every = Apps.load(c)
        val res = layouts.resolve(every, Apps.dock(c, every))
        val look = LookPrefs.from(store::meta)
        var grid = res.grid
        var moved = 0
        val before = grid
        for (pkg in haunted.sorted()) {
            val app = grid.firstOrNull { it.component.packageName == pkg } ?: continue
            // Sections (on any page): a roam stays inside the app's own section, so no section changes size.
            val secs = if (com.ajstudio.pomodecklauncher.home.sectionsOn(look, res.favs)) com.ajstudio.pomodecklauncher.domain.Sections.fit(
                com.ajstudio.pomodecklauncher.domain.Sections.decode(store.meta(com.ajstudio.pomodecklauncher.domain.Sections.KEY)), minOf(caps.first, grid.size),
                caps.secMax.takeIf { it > 0 } ?: Int.MAX_VALUE) else emptyList()
            val i = grid.indexOf(app)
            val within = com.ajstudio.pomodecklauncher.domain.Sections.placeOf(secs, i)?.first?.let { com.ajstudio.pomodecklauncher.domain.Sections.rangeOf(secs, it) }
            HauntMove.flee(grid, app, caps, rnd, within)?.let { grid = it.second; moved++ }
        }
        if (moved == 0) return 0
        // The original order is stored once, before the first move.
        if (store.meta(KEY_BASE).isNullOrEmpty()) store.setMeta(KEY_BASE, HauntMove.encodeBase(before.map { it.key }))
        layouts.replace(Resolved(grid, res.dock, res.essentials, res.favs))
        store.setMeta(KEY_ROAMS, HauntMove.encode(roams, now))
        return moved
    }

    /** Saved page sizes: "first,rest" in Grid; "first,rest,secMax,lead..." when Sections cut the first pages. */
    fun encodeCaps(c: Reorder.Caps): String =
        if (c.lead.isEmpty() && c.secMax == 0) "${c.first},${c.rest}" else (listOf(c.first, c.rest, c.secMax) + c.lead).joinToString(",")

    /** Reads [encodeCaps], and the older "first,rest". Null when it is missing or broken. */
    fun decodeCaps(s: String?): Reorder.Caps? {
        val n = s?.split(",")?.map { it.trim().toIntOrNull() ?: return null } ?: return null
        if (n.size < 2 || n[1] <= 0) return null
        return if (n.size == 2) Reorder.Caps(n[0], n[1]) else Reorder.Caps(n[0], n[1], lead = n.drop(3), secMax = n[2])
    }
}
