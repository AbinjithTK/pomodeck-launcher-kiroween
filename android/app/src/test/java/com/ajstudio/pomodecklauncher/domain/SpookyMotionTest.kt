package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpookyMotionTest {
    private fun frames(step: Float = 0.02f, n: Int = 3000) = (0 until n).map { it * step }

    @Test fun everythingStaysInRange() {
        for (m in listOf(null, Mood.CALM, Mood.HAPPY, Mood.SLEEPY, Mood.SPOOKY, Mood.CONCERNED)) for (t in frames()) {
            val p = SpookyMotion.pose(t, m, asking = t % 7 < 2, listening = false, talking = true, viseme = (t.toInt() % 8))
            assertTrue(p.glow in 0f..1f); assertTrue(p.blink in 0f..1f); assertTrue(p.mouth in 0f..1f)
            assertTrue(p.cracks in 0f..1f); assertTrue(kotlin.math.abs(p.breathe) <= 0.02f); assertTrue(p.hop >= 0f)
        }
    }

    @Test fun blinksNowAndThenNotAllTheTime() {
        val shut = frames().count { SpookyMotion.blink(it) > 0.5f }
        // 60 s of frames: about 9 blinks, each shut for about 10 frames. Never zero, never most of the time.
        assertTrue("frames shut: $shut", shut in 30..200)
    }

    @Test fun mouthMovesOnlyWhileTalking() {
        assertEquals(0f, SpookyMotion.pose(1f, Mood.TALK, false, false, talking = false, viseme = Visemes.AAH).mouth, 0f)
        assertEquals(1f, SpookyMotion.pose(1f, Mood.TALK, false, false, talking = true, viseme = Visemes.AAH).mouth, 0f)
        assertEquals(0f, SpookyMotion.mouthOpen(Visemes.REST), 0f)
    }

    @Test fun moodsShowInTheLight() {
        val sleepy = frames().map { SpookyMotion.pose(it, Mood.SLEEPY, false, false, false, Visemes.REST).glow }.average()
        val happy = frames().map { SpookyMotion.pose(it, Mood.HAPPY, false, false, false, Visemes.REST).glow }.average()
        assertTrue(happy > sleepy + 0.3)
        assertTrue(frames().any { SpookyMotion.pose(it, Mood.HAPPY, false, false, false, Visemes.REST).hop > 0.02f })
        assertTrue(frames().all { SpookyMotion.pose(it, Mood.CALM, false, false, false, Visemes.REST).hop == 0f })
    }

    @Test fun thinkingLeaksLightThroughTheCracks() {
        assertTrue(frames().all { SpookyMotion.pose(it, Mood.CALM, asking = false, listening = false, talking = false, viseme = 4).cracks == 0f })
        assertTrue(frames().map { SpookyMotion.pose(it, Mood.CALM, asking = true, listening = false, talking = false, viseme = 4).cracks }.average() > 0.4)
    }
}
