package com.ajstudio.pomodecklauncher.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/** The real controls the tour points at. Each one reports where it is on screen while it is drawn. */
enum class CoachId { TOWER, GRAVE, ASK, POMO }

/** Measured bounds of the tour's targets, in root coordinates. Nothing here is a fixed position. */
object CoachMarks {
    val rects = mutableStateMapOf<CoachId, Rect>()
}

/** Reports this element's real bounds to [CoachMarks] while it is on screen, and forgets them when it leaves. */
fun Modifier.coachTarget(id: CoachId, enabled: Boolean = true): Modifier = if (!enabled) this else composed {
    DisposableEffect(id) { onDispose { CoachMarks.rects.remove(id) } }
    onGloballyPositioned {
        if (!it.isAttached) return@onGloballyPositioned
        val r = it.boundsInRoot()
        // A control on a page that is not showing (a headstone two pages over) must not replace one that is.
        if (r.right > 0f && r.left < it.findRootCoordinates().size.width) CoachMarks.rects[id] = r
    }
}
