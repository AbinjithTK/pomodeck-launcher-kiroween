package com.ajstudio.pomodecklauncher.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Every buzz in PomoDeck, in one place, each tied to one moment so it means something:
 *  - [charge] while Pomo is held: a rising swell under the green glow.
 *  - [burst] when the hold opens the menu: a firm thud as the light bursts.
 *  - [start] a focus round begins: one crisp click, like a lock turning.
 *  - [knock] a waiting app is opened during focus: two soft knocks, "someone's at the door".
 *  - [rise] a headstone app is opened: a low rumble, the app rising from its grave.
 *  - [tick] the clock tower is tapped: one light tick.
 *  - [chime] a round ends: three rising pulses, felt even with the phone face down.
 * Touch haptics follow the person's own Touch feedback setting; nothing buzzes when it is off.
 * Rich patterns use the phone's haptic primitives when it has them, else a plain click.
 */
object Haptics {
    private fun on(c: Context) = runCatching { Settings.System.getInt(c.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }.getOrDefault(true)

    private fun vibrator(c: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
    }.getOrNull()?.takeIf { it.hasVibrator() }

    /** Plays a composition of primitives when all are supported, else [fallback] on the view. */
    private fun compose(v: View, fallback: Int, build: (VibrationEffect.Composition) -> Unit, vararg prims: Int) {
        if (!on(v.context)) return
        val vib = vibrator(v.context)
        if (Build.VERSION.SDK_INT >= 30 && vib != null && vib.areAllPrimitivesSupported(*prims)) {
            val comp = VibrationEffect.startComposition().also(build)
            runCatching { vib.vibrate(comp.compose()) }.onFailure { v.performHapticFeedback(fallback) }
        } else v.performHapticFeedback(fallback)
    }

    private fun plain(v: View, c: Int) { if (on(v.context)) v.performHapticFeedback(c) }

    fun tick(v: View) { if (on(v.context)) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }

    fun charge(v: View) = if (Build.VERSION.SDK_INT >= 30) compose(v, HapticFeedbackConstants.CLOCK_TICK,
        { it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.5f) }, VibrationEffect.Composition.PRIMITIVE_SLOW_RISE)
        else tick(v)

    fun burst(v: View) = if (Build.VERSION.SDK_INT >= 30) compose(v, HapticFeedbackConstants.LONG_PRESS, {
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.9f)
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.4f, 60)
    }, VibrationEffect.Composition.PRIMITIVE_THUD, VibrationEffect.Composition.PRIMITIVE_TICK)
        else plain(v, HapticFeedbackConstants.LONG_PRESS)

    fun start(v: View) {
        if (!on(v.context)) return
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun knock(v: View) = if (Build.VERSION.SDK_INT >= 30) compose(v, HapticFeedbackConstants.VIRTUAL_KEY, {
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f, 140)
    }, VibrationEffect.Composition.PRIMITIVE_CLICK)
        else plain(v, HapticFeedbackConstants.VIRTUAL_KEY)

    fun rise(v: View) = if (Build.VERSION.SDK_INT >= 30) compose(v, HapticFeedbackConstants.LONG_PRESS, {
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.35f)
        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.6f, 20)
    }, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, VibrationEffect.Composition.PRIMITIVE_THUD)
        else plain(v, HapticFeedbackConstants.LONG_PRESS)

    /** The end of a round. Used from the focus service, so it works with the screen off. Follows ringer and Do not disturb through the channel. */
    val CHIME_PATTERN = longArrayOf(0, 60, 120, 80, 120, 140)
    val CHIME_AMPS = intArrayOf(0, 90, 0, 150, 0, 230)

    /** One light buzz, felt without looking: focus is back after a break. */
    fun light(c: Context) {
        val vib = vibrator(c) ?: return
        runCatching { vib.vibrate(VibrationEffect.createOneShot(35, if (vib.hasAmplitudeControl()) 90 else VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    fun chime(c: Context) {
        val vib = vibrator(c) ?: return
        val am = c.getSystemService(android.media.AudioManager::class.java)
        if (am?.ringerMode == android.media.AudioManager.RINGER_MODE_SILENT) return
        runCatching {
            if (Build.VERSION.SDK_INT >= 30 && vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK, VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_THUD))
                vib.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.6f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.8f, 160)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f, 180).compose())
            else vib.vibrate(VibrationEffect.createWaveform(CHIME_PATTERN, if (vib.hasAmplitudeControl()) CHIME_AMPS else IntArray(CHIME_AMPS.size) { if (it % 2 == 1) 255 else 0 }, -1))
        }
    }
}
