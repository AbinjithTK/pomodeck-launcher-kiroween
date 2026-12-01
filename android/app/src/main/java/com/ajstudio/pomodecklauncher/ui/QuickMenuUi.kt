package com.ajstudio.pomodecklauncher.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.domain.QuickId
import com.ajstudio.pomodecklauncher.domain.QuickItem
import com.ajstudio.pomodecklauncher.domain.QuickKind
import com.ajstudio.pomodecklauncher.domain.QuickMenu
import com.ajstudio.pomodecklauncher.domain.QuickState
import kotlinx.coroutines.delay

/**
 * What the Pomo quick menu needs from the app: the current state and one callback.
 * [layout] and [items] are written by the menu while it is open so a release over an item can pick it.
 */
class QuickMenuHost(val state: QuickState, val onPick: (QuickId) -> Unit, val onOpen: () -> Unit = {}) {
    var layout: QuickMenu.Layout? = null
    var items: List<QuickItem> = emptyList()

    /** The item under a point in layer dp, or null. */
    fun itemAt(x: Float, y: Float): QuickItem? {
        val l = layout ?: return null
        return QuickMenu.hit(l, x, y)?.let { items.getOrNull(it) }
    }
}

private val Tile = Color(0xFF141922)
private val Muted = Color(0xFF8B95A5)
private val Scrim = Color(0x99040507)

/** The menu on home: an arc of buttons next to Pomo, or a list at large text or with a screen reader. The items spring out from Pomo. */
@Composable
internal fun PomoQuickMenu(
    open: Boolean,
    host: QuickMenuHost,
    anchorXdp: Float,
    anchorYdp: Float,
    widthDp: Float,
    heightDp: Float,
    still: Boolean,
    onChoose: (QuickItem) -> Unit,
    onClose: () -> Unit,
) {
    // Opening is one spring that settles once (a little past 1, then back). Closing is a short fade.
    val p by animateFloatAsState(
        if (open) 1f else 0f,
        if (still) snap() else if (open) spring(dampingRatio = 0.8f, stiffness = 420f) else tween(140),
        label = "quickmenu",
    )
    if (!open && p == 0f) return
    val ctx = LocalContext.current
    val reader = remember(open) { (ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true }
    val fontScale = LocalDensity.current.fontScale
    val items = remember(host.state) { QuickMenu.items(host.state) }
    val layout = remember(host.state, anchorXdp, anchorYdp, widthDp, heightDp, fontScale, reader) {
        QuickMenu.arc(QuickMenu.LayoutInput(widthDp, heightDp, QuickMenu.Insets(), anchorXdp, anchorYdp, fontScale, reader, items.size))
    }
    host.layout = layout
    host.items = items
    BackHandler(enabled = open) { onClose() }
    // Close after 8 seconds without a choice. Not with a screen reader on: that person closes it on purpose.
    LaunchedEffect(open, host.state) { if (open && !reader) { delay(8_000); onClose() } }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = p.coerceIn(0f, 1f) }
            .semantics { contentDescription = "Pomo quick menu, ${items.size} items" },
    ) {
        Box(Modifier.fillMaxSize().background(Scrim).pointerInput(Unit) { detectTapGestures { onClose() } })
        layout.slots.forEachIndexed { n, slot ->
            val item = items[n]
            val on = item.on
            val tint = if (on) Green else TextMain
            // Each item leaves Pomo a little after the one before it. With reduced motion they simply appear.
            val k = if (still) p.coerceIn(0f, 1f) else (p * 1.18f - n * 0.04f).coerceIn(0f, 1.06f)
            fun at(from: Float, to: Float) = (from + (to - from) * k).dp
            val pop = Modifier.graphicsLayer {
                val s = 0.4f + 0.6f * k.coerceAtMost(1f)
                scaleX = s; scaleY = s; alpha = k.coerceIn(0f, 1f)
            }
            val a11y = Modifier.semantics(mergeDescendants = true) {
                contentDescription = item.description
                role = if (item.kind == QuickKind.SWITCH) Role.Switch else Role.Button
                if (item.kind == QuickKind.SWITCH) toggleableState = if (on) ToggleableState.On else ToggleableState.Off
            }
            if (layout.mode == QuickMenu.Mode.LIST) {
                Row(
                    Modifier.offset(at(anchorXdp - slot.touch.w / 2, slot.touch.l), at(anchorYdp - slot.touch.h / 2, slot.touch.t))
                        .size(slot.touch.w.dp, slot.touch.h.dp).then(pop)
                        .clip(RoundedCornerShape(28.dp)).background(Tile)
                        .border(if (on) 2.dp else 0.dp, if (on) Green else Color.Transparent, RoundedCornerShape(28.dp))
                        .then(a11y).clickable(role = Role.Button) { onChoose(item) }
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuickItemGlyph(item.id, tint, Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(item.label, color = TextMain, style = PomoText.BodyStrong)
                    Spacer(Modifier.weight(1f))
                    if (item.state.isNotEmpty()) Text(item.state, color = if (on) Green else Muted, style = PomoText.Small)
                }
            } else {
                Box(
                    Modifier.offset(at(anchorXdp - slot.button.w / 2, slot.button.l), at(anchorYdp - slot.button.h / 2, slot.button.t))
                        .size(slot.button.w.dp, slot.button.h.dp).then(pop)
                        .clip(CircleShape).background(Tile)
                        .border(if (on) 2.dp else 1.dp, if (on) Green else Separator, CircleShape)
                        .then(a11y).clickable(role = Role.Button) { onChoose(item) },
                    contentAlignment = Alignment.Center,
                ) { QuickItemGlyph(item.id, tint, Modifier.size(26.dp)) }
                Box(
                    Modifier.offset(slot.label.l.dp, slot.label.t.dp).size(slot.label.w.dp, slot.label.h.dp)
                        .graphicsLayer { alpha = ((k - 0.55f) / 0.45f).coerceIn(0f, 1f) }
                        .clickable { onChoose(item) },
                    contentAlignment = if (slot.label.l > slot.button.l) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Text(
                        if (item.state.isEmpty()) item.label else item.label + " " + item.state,
                        color = if (on) Green else TextMain, style = PomoText.Small, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    )
                }
            }
        }
    }
}
