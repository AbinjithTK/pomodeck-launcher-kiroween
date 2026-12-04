package com.ajstudio.pomodecklauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ajstudio.pomodecklauncher.HomeState
import com.ajstudio.pomodecklauncher.actions.Plan
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.domain.Finder
import com.ajstudio.pomodecklauncher.domain.HauntTracker
import com.ajstudio.pomodecklauncher.domain.Mood
import kotlinx.coroutines.delay

/**
 * Swipe down on the home screen (or tap Pomo) and this slides in with the keyboard up.
 * Pomo runs it: its picks for this hour sit on top, and while you type, Pomo's row shows
 * what it would do with your words (set a timer, call someone, or just ask it).
 * Haunted apps still slip away here, so search is not a way around them.
 */
@Composable
fun AllAppsSheet(
    visible: Boolean,
    state: HomeState,
    preview: (String) -> Plan?,
    onRunPlan: (Plan) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onAddHome: (AppEntry) -> Unit,
    onTapHaunted: (AppEntry) -> HauntTracker.Result,
    onClose: () -> Unit,
    still: Boolean,
    onOpenDeck: () -> Unit,
) {
    BackHandler(enabled = visible) { onClose() }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it / 6 } +
            fadeIn(androidx.compose.animation.core.tween(260)),
        exit = slideOutVertically(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it / 6 } +
            fadeOut(androidx.compose.animation.core.tween(200)),
    ) {
        var q by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) { delay(120); runCatching { focus.requestFocus(); keyboard?.show() } }

        // PomoDeck's own entry is left out of the list and search: you are already here. The phone's Settings app stays.
        val self = androidx.compose.ui.platform.LocalContext.current.packageName
        val all = remember(state.all, state.hidden) { state.all.filter { it.key !in state.hidden && it.component.packageName != self }.sortedBy { it.label.lowercase() } }
        val onHome = remember(state.apps, state.dock, state.favMode) { if (state.favMode) (state.apps + state.dock).toSet() else all.toSet() }
        // An app lives in one place: once it is on home or in the dock, the drawer list leaves it out. Search still finds
        // every app, because a search is for finding, wherever the app sits.
        val drawer = remember(all, onHome, state.favMode) { if (state.favMode) all.filter { it !in onHome } else all }
        val results = remember(all, drawer, q, state.launches) {
            if (q.isBlank()) drawer else Finder.search(all, q, { state.launches[it.key] ?: 0 }) { it.label }
        }
        val plan = remember(q) { preview(q) }
        val picks = remember(drawer, state.picks) { state.picks.mapNotNull { p -> drawer.firstOrNull { it.component.packageName == p } } }

        fun close() { q = ""; keyboard?.hide(); onClose() }
        // Pomo's bubble opens over the sheet: put the keyboard away so it is not in the way.
        val longPress: (AppEntry) -> Unit = { keyboard?.hide(); onLongPress(it) }
        fun open(app: AppEntry) {
            if (app.component.packageName in state.haunted) { onTapHaunted(app) } else { close(); onLaunch(app) }
        }

        Column(Modifier.fillMaxSize().grainBackground().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            // Header: drag it up to close.
            var pull by remember { mutableFloatStateOf(0f) }
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(onDragEnd = { if (pull < -120f) close(); pull = 0f }) { _, d -> pull += d }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).background(Surface1, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
                    if (q.isEmpty()) Text("Search apps", color = TextMuted, style = PomoText.Body)
                    BasicTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        textStyle = PomoText.Body.copy(color = TextMain),
                        cursorBrush = SolidColor(Green),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            when {
                                plan != null -> { onRunPlan(plan); close() }
                                results.isNotEmpty() && q.isNotBlank() -> open(results.first())
                            }
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                Text("Close", color = TextMuted, style = PomoText.BodyStrong,
                    modifier = Modifier.clickable { close() }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(state.look.columns),
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // PomoDeck's own Settings row only shows when someone searches for it; it lives in Pomo's hold menu.
                if (q.isNotBlank() && ("settings".contains(q.trim().lowercase()) || "deck".contains(q.trim().lowercase()))) {
                    item(span = { GridItemSpan(state.look.columns) }) { PomoRow("Settings", "Look, Pomo, limits and privacy", "Open") { onOpenDeck() } }
                }
                if (q.isNotBlank()) {
                    item(span = { GridItemSpan(state.look.columns) }) {
                        if (plan != null) PomoRow(plan.title, plan.detail, plan.button) { onRunPlan(plan); close() }
                    }
                } else if (picks.isNotEmpty()) {
                    item(span = { GridItemSpan(state.look.columns) }) { Label("Pomo picks for now", null) }
                    items(picks, key = { "pick" + it.key }) { Tile(it, state, still, it in onHome, ::open, longPress, onAddHome, onTapHaunted) }
                }
                item(span = { GridItemSpan(state.look.columns) }) {
                    Label(if (q.isBlank()) "All apps" else if (results.isEmpty()) "No apps match" else "Apps", null)
                }
                items(results, key = { it.key }) { Tile(it, state, still, it in onHome, ::open, longPress, onAddHome, onTapHaunted) }
                item(span = { GridItemSpan(state.look.columns) }) { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun Tile(
    app: AppEntry, state: HomeState, still: Boolean, onHome: Boolean, open: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit, onAddHome: (AppEntry) -> Unit, onTapHaunted: (AppEntry) -> HauntTracker.Result,
) {
    Box(Modifier.fillMaxWidth().then(HauntFx.jitter(app.key.hashCode())), contentAlignment = Alignment.TopCenter) {
        val pkg = app.component.packageName
        if (pkg in state.haunted) HauntedTile(app, onTap = { onTapHaunted(app) }, onLongPress = { onLongPress(app) }, still = still)
        else AppTile(app, showLabel = true, ghost = pkg in state.ghosts && !state.look.graveyard, grave = pkg in state.ghosts && state.look.graveyard, still = still,
            original = state.look.icons == com.ajstudio.pomodecklauncher.domain.IconStyle.ORIGINAL, halloween = state.look.halloween, onLongClick = { onLongPress(app) }) { open(app) }
        // No plus badge on the tiles: adding an app to home is in its long-press menu ("Add to home").
    }
}

@Composable
private fun Label(title: String, sub: String?) {
    Column(Modifier.padding(start = 4.dp, top = 8.dp)) {
        Text(title, style = PomoText.BodyStrong, color = TextMain)
        if (sub != null) Text(sub, style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun PomoRow(title: String, detail: String, button: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = PomoText.BodyStrong, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, style = PomoText.Small, color = TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.size(10.dp))
        Text(button, style = PomoText.BodyStrong, color = Bg,
            modifier = Modifier.background(Green, RoundedCornerShape(99.dp)).padding(horizontal = 14.dp, vertical = 8.dp))
    }
}
