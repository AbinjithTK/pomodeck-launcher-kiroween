package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostTourTest {
    private val none = TourPerms(home = false, usage = false, notifs = false, notifsAsk = true)
    private val all = TourPerms(home = true, usage = true, notifs = true, notifsAsk = true)

    @Test fun fullTourWhenNothingGranted() = assertEquals(TourStep.values().toList(), GhostTour.steps(none))

    @Test fun grantedPermissionsAreSkipped() {
        assertEquals(
            listOf(TourStep.WELCOME, TourStep.TOWER, TourStep.GRAVE, TourStep.SWIPE, TourStep.HOLD, TourStep.EDIT, TourStep.FINISH),
            GhostTour.steps(all),
        )
        val s = GhostTour.steps(none.copy(usage = true))
        assertFalse(TourStep.USAGE in s); assertTrue(TourStep.HOME_ROLE in s); assertTrue(TourStep.NOTIFS in s)
    }

    @Test fun notificationsNeverAskedBelowAndroid13() = assertFalse(TourStep.NOTIFS in GhostTour.steps(none.copy(notifsAsk = false)))

    @Test fun backAndNext() {
        val s = GhostTour.steps(all)
        assertEquals(TourStep.TOWER, GhostTour.next(TourStep.WELCOME, s))
        assertNull(GhostTour.next(TourStep.FINISH, s))
        assertNull(GhostTour.prev(TourStep.WELCOME, s))
        assertEquals(TourStep.WELCOME, GhostTour.prev(TourStep.TOWER, s))
        assertEquals(TourStep.HOLD, GhostTour.prev(TourStep.EDIT, s))
    }

    @Test fun dotsJumpToAnyExistingStep() {
        val s = GhostTour.steps(all)
        assertEquals(TourStep.EDIT, GhostTour.jump(TourStep.EDIT, s))
        assertEquals(TourStep.WELCOME, GhostTour.jump(TourStep.WELCOME, s))
        assertNull(GhostTour.jump(TourStep.USAGE, s))
    }

    @Test fun grantingTheCurrentStepMovesOn() {
        val after = GhostTour.steps(none.copy(usage = true))
        assertEquals(TourStep.NOTIFS, GhostTour.settle(TourStep.USAGE, after))
        assertEquals(TourStep.TOWER, GhostTour.settle(TourStep.NOTIFS, GhostTour.steps(all)))
        assertEquals(TourStep.TOWER, GhostTour.settle(TourStep.TOWER, after))
    }

    @Test fun nextLocksOnlyDuringTheStepAnimation() {
        assertFalse(GhostTour.nextEnabled(0)); assertFalse(GhostTour.nextEnabled(399))
        assertTrue(GhostTour.nextEnabled(400)); assertTrue(GhostTour.nextEnabled(5_000))
    }

    @Test fun skipMarksDoneAndExplainsReplayOnlyOnce() {
        val first = GhostTour.end(toastShownBefore = false)
        assertTrue(first.markDone); assertEquals("You can replay the tour in Settings", first.toast)
        val again = GhostTour.end(toastShownBefore = true)
        assertTrue(again.markDone); assertNull(again.toast)
    }

    @Test fun returningWithoutGrantOffersAnotherTryNeverBlocks() {
        assertEquals(GhostTour.Back.MOVE_ON, GhostTour.afterSettings(true))
        assertEquals(GhostTour.Back.ASK_AGAIN, GhostTour.afterSettings(false))
    }

    @Test fun doneKeyIsTheOldOnboardingKeySoExistingUsersSkipTheTour() = assertEquals(Onboarding.DONE, GhostTour.DONE)

    @Test fun replayStartsFromTheTopAndKeepsHintsSeen() {
        val store = HashMap<String, String>()
        val hints = TourHints({ store[it] }, { k, v -> store[k] = v })
        assertTrue(hints.takeOnce(TourHint.HEADSTONE))
        store.remove(GhostTour.DONE) // replay clears the done mark only
        assertEquals(TourStep.WELCOME, GhostTour.steps(none).first())
        assertFalse(hints.shouldShow(TourHint.HEADSTONE))
    }

    @Test fun eachHintShowsOnce() {
        val store = HashMap<String, String>()
        val hints = TourHints({ store[it] }, { k, v -> store[k] = v })
        assertTrue(hints.shouldShow(TourHint.FOCUS_STOP))
        assertTrue(hints.takeOnce(TourHint.FOCUS_STOP))
        assertFalse(hints.takeOnce(TourHint.FOCUS_STOP))
        assertTrue(hints.takeOnce(TourHint.HEADSTONE))
        assertFalse(hints.shouldShow(TourHint.HEADSTONE))
    }

    @Test fun cardGoesOppositeTheTarget() {
        assertTrue(GhostTour.cardBelow(200f, 2000f))
        assertFalse(GhostTour.cardBelow(1700f, 2000f))
    }

    @Test fun offScreenOrTinyTargetsAreNotUsed() {
        assertTrue(GhostTour.usable(10f, 10f, 200f, 120f, 1080f, 2400f))
        assertFalse(GhostTour.usable(1100f, 10f, 1300f, 120f, 1080f, 2400f)) // on another page
        assertFalse(GhostTour.usable(10f, 10f, 12f, 12f, 1080f, 2400f))
    }

    @Test fun tourCopyIsPlain() {
        TourCopy.all().forEach { s ->
            assertFalse(s, listOf("\u2014", "\u2013", "\u2192", "->", "=>").any { s.contains(it) })
            assertFalse(s, Regex("instagram|youtube|google|whatsapp|android", RegexOption.IGNORE_CASE).containsMatchIn(s))
        }
        TourCopy.bubbles().forEach { s -> assertTrue(s, s.split(Regex("(?<=[.?!])\\s+")).all { it.split(' ').size <= 16 }) }
    }
}
