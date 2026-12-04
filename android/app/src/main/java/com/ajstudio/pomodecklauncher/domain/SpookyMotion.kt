package com.ajstudio.pomodecklauncher.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * How the spooky Pomo moves at time [t], kept free of Android so it is tested.
 * Every motion says something: breathing means alive, the lantern glow inside is its mood,
 * the mouth light opens with speech, a slow blink and the glow sputter are its quiet idle,
 * light leaking from the cracks means it is thinking, and a hop means happy.
 */
data class SpookyPose(
    /** Squash and stretch from breathing: height is 1 + breathe, width is 1 - breathe / 2. */
    val breathe: Float = 0f,
    /** Leaves sway, in degrees. */
    val sway: Float = 0f,
    /** Brightness of the light inside, 0..1. */
    val glow: Float = 0.8f,
    /** How far the eyes are squeezed shut for a blink, 0 open (as drawn) to 1 squeezed. */
    val blink: Float = 0f,
    /** How open the lit mouth is, 0 at rest to 1 wide. */
    val mouth: Float = 0f,
    /** Upward hop, as a share of the face height. */
    val hop: Float = 0f,
    /** Head tilt, in degrees, positive leans right. */
    val tilt: Float = 0f,
    /** Light leaking through the cracks, 0..1. */
    val cracks: Float = 0f,
    /** Fog drift, as a share of the face width. */
    val fog: Float = 0f,
)

object SpookyMotion {
    /** How wide the mouth opens for each mouth shape (see [Visemes]). */
    fun mouthOpen(viseme: Int): Float = when (viseme) {
        Visemes.AAH -> 1f
        Visemes.OOO -> 0.8f
        Visemes.EEE -> 0.55f
        Visemes.LLL -> 0.45f
        Visemes.THH -> 0.4f
        Visemes.SSS -> 0.3f
        Visemes.FFF -> 0.25f
        else -> 0f
    }

    fun pose(t: Float, mood: Mood?, asking: Boolean, listening: Boolean, talking: Boolean, viseme: Int): SpookyPose {
        val breathe = 0.018f * sin(t * 2f * PI.toFloat() / 3.6f)
        val sway = 3.2f * sin(t * 1.3f) + 1.2f * sin(t * 0.47f + 1f)
        // A lantern: a steady base, a small shimmer, and now and then a sputter where it dips and catches again.
        val shimmer = 0.06f * sin(t * 7.3f) * sin(t * 2.9f + 0.4f)
        val sputter = sputter(t)
        val base = when {
            listening -> 0.95f
            mood == Mood.HAPPY -> 0.95f
            mood == Mood.SLEEPY -> 0.45f
            mood == Mood.CONCERNED -> 0.6f
            mood == Mood.SPOOKY -> 0.9f
            else -> 0.78f
        }
        val glow = if (listening) (0.85f + 0.12f * sin(t * 3.2f)) else (base + shimmer - 0.5f * sputter).coerceIn(0.15f, 1f)
        val blink = blink(t)
        val mouth = if (talking) mouthOpen(viseme) else 0f
        val hop = if (mood == Mood.HAPPY) 0.045f * abs(sin(t * PI.toFloat() / 0.55f)) * hopEnvelope(t) else 0f
        val tilt = when {
            asking -> 7f + 1.5f * sin(t * 1.1f)
            mood == Mood.CONCERNED -> -4f
            else -> 1.2f * sin(t * 0.6f)
        }
        // Thinking: light seeps through the cracks in a slow pulse. Spooky mood shows it faintly all the time.
        val cracks = when {
            asking -> 0.55f + 0.35f * sin(t * 2.4f)
            mood == Mood.SPOOKY -> 0.25f + 0.15f * sin(t * 1.7f)
            else -> 0f
        }.coerceIn(0f, 1f)
        val fog = 0.03f * sin(t * 0.21f) + 0.015f * sin(t * 0.53f + 2f)
        return SpookyPose(breathe, sway, glow, blink, mouth, hop, tilt, cracks, fog)
    }

    /** A blink about every 5 to 8 seconds: 0.18 s to squeeze, 0.22 s to open. */
    fun blink(t: Float): Float {
        val slot = floor(t / 6.5f).toInt()
        val at = slot * 6.5f + 1f + noise(slot) * 4f
        val u = t - at
        return when {
            u < 0f || u > 0.40f -> 0f
            u < 0.18f -> u / 0.18f
            else -> 1f - (u - 0.18f) / 0.22f
        }
    }

    /** 0..1. In about a third of 9-second windows the lantern dips once, quickly, and catches again. */
    fun sputter(t: Float): Float {
        val slot = floor(t / 9f).toInt()
        if (noise(slot * 3 + 1) > 0.35f) return 0f
        val at = slot * 9f + 1f + noise(slot * 5 + 2) * 6f
        val u = t - at
        if (u < 0f || u > 0.6f) return 0f
        return exp(-((u - 0.12f) * (u - 0.12f)) / 0.004f) + 0.6f * exp(-((u - 0.36f) * (u - 0.36f)) / 0.003f)
    }

    /** Hops come in a short burst of two, then rest. */
    private fun hopEnvelope(t: Float): Float {
        val u = t % 4f
        return if (u < 1.1f) 1f else 0f
    }

    private fun noise(i: Int): Float {
        var x = i * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777215f
    }
}
