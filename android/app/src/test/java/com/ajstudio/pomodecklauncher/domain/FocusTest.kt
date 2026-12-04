package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTest {
    private val min = 60_000L
    private val now = 1_000_000_000L
    private val apps = listOf(
        FocusApp("com.instagram.android", "Instagram", weekMs = 300 * min),
        FocusApp("com.google.android.youtube", "YouTube", category = 2, weekMs = 200 * min),
        FocusApp("com.king.candy", "Candy", category = 0),
        FocusApp("com.slack", "Slack", category = 7, weekMs = 500 * min),
        FocusApp("com.whatsapp", "WhatsApp", weekMs = 400 * min),
        FocusApp("com.android.dialer", "Phone", essential = true, weekMs = 900 * min),
        FocusApp("com.notes", "Notes", weekMs = 5 * min),
    )

    @Test fun suggestedTakesPullAppsThenHeavyNeverEssentialOrWork() {
        val s = Focus.suggested(apps)
        assertEquals(listOf("com.instagram.android", "com.google.android.youtube", "com.king.candy", "com.whatsapp"), s)
        assertFalse("com.android.dialer" in s); assertFalse("com.slack" in s); assertFalse("com.notes" in s)
    }

    @Test fun savedListWinsAndDropsGoneOrEssentialApps() {
        assertEquals(setOf("com.notes"), Focus.waitingList(setOf("com.notes", "com.android.dialer", "com.gone"), apps))
        assertEquals(emptySet<String>(), Focus.waitingList(emptySet(), apps)) // chose none: none wait
        assertEquals(Focus.suggested(apps).toSet(), Focus.waitingList(null, apps)) // never chose: suggestions
    }

    @Test fun onlyWaitingAppsDuringARoundStop() {
        val r = Focus.start(25, setOf("com.instagram.android"), now)
        assertTrue(Focus.gate(r, "com.instagram.android", now + min) is Focus.Gate.Wait)
        assertEquals(Focus.Gate.Open, Focus.gate(r, "com.notes", now + min))
        assertEquals(Focus.Gate.Open, Focus.gate(r, "com.instagram.android", now + 26 * min)) // round over
        assertEquals(Focus.Gate.Open, Focus.gate(null, "com.instagram.android", now))
    }

    @Test fun passOpensForFiveMinutesButNotPastTheRound() {
        val r = Focus.start(25, setOf("a"), now)
        val p = Focus.pass(r, "a", now + min)
        assertEquals(Focus.Gate.Open, Focus.gate(p, "a", now + 5 * min))
        assertTrue(Focus.gate(p, "a", now + 7 * min) is Focus.Gate.Wait)
        val late = Focus.pass(r, "a", now + 23 * min)
        assertEquals(r.until, late.passes["a"])
    }

    @Test fun extendAddsFiveMinutes() {
        val r = Focus.start(25, emptySet(), now)
        assertEquals(r.until + 5 * min, Focus.extend(r, now + min).until)
    }

    @Test fun nudgesAreSpacedOut() {
        val r = Focus.start(25, setOf("a"), now)
        assertTrue(Focus.shouldNudge(r, "a", now + min, emptyMap()))
        assertFalse(Focus.shouldNudge(r, "a", now + 2 * min, mapOf("a" to now + min)))
        assertTrue(Focus.shouldNudge(r, "a", now + 6 * min, mapOf("a" to now + min)))
        assertFalse(Focus.shouldNudge(r, "b", now + min, emptyMap()))
        assertFalse(Focus.shouldNudge(r, null, now + min, emptyMap()))
    }

    @Test fun storageRoundTripsAndSurvivesJunk() {
        val r = Focus.pass(Focus.start(25, setOf("a.b", "c.d"), now), "a.b", now + min)
        assertEquals(r, Focus.decode(Focus.encode(r)))
        assertNull(Focus.decode("junk")); assertNull(Focus.decode(null))
        assertEquals(setOf("x"), Focus.decodeList("x,"))
    }

    @Test fun shareAndCopy() {
        val r = Focus.start(20, emptySet(), now)
        assertEquals(0.5f, r.leftShare(now + 10 * min), 0.001f)
        assertEquals("Instagram is waiting. 10 min of focus left.", FocusCopy.nudge("Instagram", 10 * min))
        listOf(FocusCopy.PICK_HINT, FocusCopy.NONE_WAIT, FocusCopy.doneLine(25)).forEach { assertFalse(it.contains('\u2014')) }
    }
}
