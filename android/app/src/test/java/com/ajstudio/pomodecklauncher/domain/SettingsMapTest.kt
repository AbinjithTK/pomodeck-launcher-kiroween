package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.6 S1: every old Deck setting lives in exactly one of six sections, in plain words. */
class SettingsMapTest {
    private val all = SettingsMap.entries

    @Test fun everyOldSettingAppearsExactlyOnce() {
        val ids = all.map { it.id }
        assertEquals("duplicate ids", ids.size, ids.toSet().size)
        assertTrue("missing: ${SettingsMap.OLD_IDS - ids.toSet()}", ids.containsAll(SettingsMap.OLD_IDS))
        assertEquals("only Version, the Graveyard theme and Haunted hour are new", setOf("version", "graveyard_theme", "haunted_hour"), (ids - SettingsMap.OLD_IDS.toSet()).toSet())
        assertEquals(35, SettingsMap.OLD_IDS.size)
        assertTrue("live voice moved to chat", "live" !in ids)
    }

    @Test fun sixSectionsEachWithAtMostFiveRowsBeforeMore() {
        assertEquals(6, SettingsSection.entries.size)
        SettingsSection.entries.forEach { s ->
            val n = SettingsMap.rows(s).size
            assertTrue("$s has $n rows", n in 1..SettingsMap.MAX_ROWS)
        }
    }

    @Test fun pomoPageIsFourRowsPlusMore() {
        assertEquals(listOf("pomo_name", "pomo_side", "speak", "checkins"), SettingsMap.rows(SettingsSection.POMO).map { it.id })
        assertEquals(listOf("helpers", "memory"), SettingsMap.moreRows(SettingsSection.POMO).map { it.id })
    }

    @Test fun moreRowsSitOnTheSectionPageOnly() {
        all.filter { it.more }.forEach { assertTrue("${it.id} is under More and has a parent", it.parent == null) }
        assertTrue("Delete everything must stay in sight", !SettingsMap.byId("delete_all").more)
        assertTrue(!SettingsMap.byId("hidden").more && !SettingsMap.byId("replay").more)
    }

    @Test fun parentsExistAndShareTheSection() {
        all.filter { it.parent != null }.forEach { e ->
            val p = all.single { it.id == e.parent }
            assertEquals(p.section, e.section)
            assertTrue(p.parent == null)
        }
    }

    @Test fun helpIsOneShortLineInPlainWords() {
        all.forEach { e ->
            assertTrue("${e.id} help too long", e.help.length <= SettingsMap.MAX_HELP)
            assertTrue(e.label.isNotBlank() && e.help.isNotBlank())
            listOf(e.label, e.help).forEach { t ->
                assertTrue("${e.id}: dash or arrow in '$t'", t.none { it == '\u2014' || it == '\u2013' || it == '\u2192' })
                // "Haunted hour" is the feature's own name, so only that row may say haunt.
                assertTrue("${e.id}: old word in '$t'", listOf("Deck", "haunt", "dodge", "cloud").filter { e.id != "haunted_hour" || it != "haunt" }.none { t.contains(it, ignoreCase = true) })
            }
        }
    }
}
