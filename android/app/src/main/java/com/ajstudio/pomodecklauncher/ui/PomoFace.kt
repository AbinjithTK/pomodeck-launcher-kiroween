package com.ajstudio.pomodecklauncher.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.Loop
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.domain.FaceMood
import com.ajstudio.pomodecklauncher.domain.FaceMoods
import com.ajstudio.pomodecklauncher.domain.FaceSignal
import com.ajstudio.pomodecklauncher.domain.Mood
import com.ajstudio.pomodecklauncher.domain.Visemes
import kotlinx.coroutines.delay

/** The old artboard's own background colour, so the circle and the animation meet without a seam. */
val PomoBack = Color(0xFF101119)

/** The new face file is used automatically when res/raw/pomo_launcher.riv exists in the build. */
object FaceBackend {
    fun newFaceRes(c: Context): Int = c.resources.getIdentifier("pomo_launcher", "raw", c.packageName)
    fun hasNewFace(c: Context) = newFaceRes(c) != 0
}

/**
 * Pomo's animated face. Two backends behind one call:
 * new face (pomo_launcher.riv, ViewModel1 with mood, mouth, talking) when the file is in the build,
 * otherwise the old pomo.riv with its four clips.
 * If Rive cannot load, a plain red circle stands in.
 */
@Composable
fun PomoFace(mood: Mood?, size: Dp, modifier: Modifier = Modifier, asking: Boolean = false, live: Boolean = true) {
    val graveyard by GraveyardTheme.on.collectAsState()
    if (graveyard) {
        val mouth by FaceSignal.mouth.collectAsState()
        val talking by FaceSignal.talking.collectAsState()
        val liveOn by FaceSignal.listening.collectAsState()
        val look = FaceMoods.pick(mood, asking, listening = liveOn && mouth == Visemes.REST && !talking)
        PumpkinPomoFace(look, size, modifier, live && !reducedMotion())
    } else RivePomoFace(mood, size, modifier, asking, live)
}

@Composable
private fun RivePomoFace(mood: Mood?, size: Dp, modifier: Modifier, asking: Boolean, live: Boolean) {
    val context = LocalContext.current
    val newRes = remember { FaceBackend.newFaceRes(context) }
    val view = remember {
        runCatching {
            RiveAnimationView(context).apply {
                if (newRes != 0) setRiveResource(newRes, autoplay = true, autoBind = true, fit = Fit.CONTAIN) // default artboard and state machine, so the file can be swapped
                else setRiveResource(R.raw.pomo, artboardName = "Pomo", autoplay = false, fit = Fit.COVER)
            }
        }.getOrNull()
    }
    val mouth by FaceSignal.mouth.collectAsState()
    val talking by FaceSignal.talking.collectAsState()
    val liveOn by FaceSignal.listening.collectAsState()
    // Listening look only while Pomo is not the one moving its mouth.
    val look = FaceMoods.pick(mood, asking, listening = liveOn && mouth == Visemes.REST && !talking)

    val liveNow = androidx.compose.runtime.rememberUpdatedState(live)
    val shape = if (newRes != 0) Modifier else Modifier.clip(CircleShape).background(PomoBack)
    Box(modifier.requiredSize(size).then(shape), contentAlignment = Alignment.Center) {
        if (view == null) {
            Box(Modifier.requiredSize(size * 0.7f).background(PomoRed, CircleShape))
        } else {
            // The original face file has no mouth input. Speaking is shown by the bubble layer's slow word-paced sway, never per letter.
            AndroidView(factory = { view }, modifier = Modifier.requiredSize(if (newRes != 0) size else size * 1.3f))
        }
    }
    // The looping clip must not run while the launcher is in the background.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(view, life, look, newRes) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            val v = view ?: return@LifecycleEventObserver
            if (newRes != 0) return@LifecycleEventObserver
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> runCatching { v.pause() }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> if (liveNow.value) runCatching { v.stop(); v.play(FaceMoods.oldClip(look), Loop.LOOP) }
                else -> {}
            }
        }
        life.addObserver(obs)
        onDispose { life.removeObserver(obs) }
    }
    LaunchedEffect(view, look, newRes, live) {
        val v = view ?: return@LaunchedEffect
        if (newRes != 0) {
            // The contract: set values after the first frame, or the defaults overwrite them.
            delay(60)
            applyNew(v, look, mouth, talking)
        } else if (live) runCatching { v.stop(); v.play(FaceMoods.oldClip(look), Loop.LOOP) }
        else runCatching { v.pause() } // idle or animations off: the clip holds its frame and the draw loop stops
    }
    LaunchedEffect(view, mouth, talking, newRes) {
        val v = view ?: return@LaunchedEffect
        if (newRes != 0) applyNew(v, look, mouth, talking)
    }
}

private fun applyNew(v: RiveAnimationView, look: FaceMood, mouth: Int, talking: Boolean) {
    val vm = runCatching { v.controller.activeArtboard?.viewModelInstance }.getOrNull() ?: return
    // Each property on its own: a file may add more (blink, gaze) or miss one, and that must not stop the rest.
    runCatching { vm.getNumberProperty("mood").value = look.id.toFloat() }
    runCatching { vm.getNumberProperty("mouth").value = mouth.toFloat() }
    runCatching { vm.getBooleanProperty("talking").value = talking }
}
