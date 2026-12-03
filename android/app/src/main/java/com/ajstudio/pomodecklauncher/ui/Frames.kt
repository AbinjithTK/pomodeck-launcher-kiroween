package com.ajstudio.pomodecklauncher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ajstudio.pomodecklauncher.domain.Graveyard
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the graveyard theme is on. Set from the saved look; read by Pomo's face wherever it is drawn. */
object GraveyardTheme {
    val on = MutableStateFlow(true)
}

/**
 * Seconds since this was first composed, advanced about 30 times a second while [active] and the screen is started.
 * Read it only inside a draw block, so a tick redraws one canvas and recomposes nothing.
 * When not active the value holds still at [still].
 */
@Composable
fun rememberSceneTime(active: Boolean, still: Float = 0f, frameMs: Long = 33L): State<Float> {
    val t = remember { mutableFloatStateOf(still) }
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, life) {
        if (!active) { t.floatValue = still; return@LaunchedEffect }
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (last == 0L) last = now
                    val dt = now - last
                    if (dt >= (frameMs - 1) * 1_000_000L) { t.floatValue += dt / 1e9f; last = now }
                }
            }
        }
    }
    return t
}

internal fun worldModeOf(themeOn: Boolean, still: Boolean) = Graveyard.worldMode(themeOn, still)
