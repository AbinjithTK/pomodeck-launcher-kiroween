package com.ajstudio.pomodecklauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.domain.Focus
import com.ajstudio.pomodecklauncher.domain.FocusApp
import com.ajstudio.pomodecklauncher.domain.FocusCopy
import com.ajstudio.pomodecklauncher.focus.FocusStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The clock, advanced once a second while shown. */
@Composable
private fun ticking(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000L - now % 1000L) } }
    return now
}

@Composable
private fun Button(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
            .then(if (primary) Modifier.background(Green) else Modifier.border(1.dp, Separator, shape))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = PomoText.BodyStrong, color = if (primary) Color(0xFF04120C) else TextMain, textAlign = TextAlign.Center) }
}

@Composable
private fun Glyph(app: AppEntry?, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val ctx = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, app?.component) {
        value = if (app == null) null else withContext(Dispatchers.Default) { Apps.icon(ctx, app, TextMain.toArgb(), original = false) }
    }
    Box(Modifier.size(size + 12.dp).background(Surface2, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(size * 0.7f)) }
    }
}

/**
 * The one place to start, see and end a focus round. Opened by tapping the clock tower, by Focus in Pomo's
 * hold menu, and by Another round when one ends. Idle: pick a length, see which apps will wait, change them,
 * start. Running: time left, when it ends, 5 more min and End focus.
 */
@Composable
fun FocusSheet(all: List<AppEntry>, onStart: (Int, Set<String>) -> Unit, onEnd: () -> Unit, onExtend: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val round by FocusStore.round.collectAsState()
    var picking by remember { mutableStateOf(false) }
    BackHandler { if (picking) picking = false else onClose() }
    val now = ticking()
    val running = round?.running(now) == true
    // Apps and the first list, read off the main thread.
    val apps by produceState<List<FocusApp>?>(null, all) { value = withContext(Dispatchers.IO) { FocusStore.apps(ctx, all) } }
    var waiting by remember { mutableStateOf<Set<String>?>(null) }
    var minutes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(apps) {
        val a = apps ?: return@LaunchedEffect
        if (waiting == null) waiting = withContext(Dispatchers.IO) { Focus.waitingList(FocusStore.savedList(ctx), a) }
        if (minutes == null) minutes = withContext(Dispatchers.IO) { FocusStore.lastLength(ctx) }
    }
    val access = remember(picking) { Ghosts.hasAccess(ctx) }
    val byPkg = remember(all) { all.associateBy { it.component.packageName } }

    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(MutableInteractionSource(), null, onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Surface1)
                .clickable(MutableInteractionSource(), null) {}
                .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
        ) {
            if (picking && apps != null) {
                Picker(apps!!, waiting.orEmpty(), byPkg, onDone = { waiting = it; picking = false })
                return@Column
            }
            Text(FocusCopy.TITLE, style = PomoText.Title, color = TextMain)
            Spacer(Modifier.height(16.dp))
            val r = round
            if (running && r != null) {
                Text(FocusCopy.running(r.leftMs(now)), style = PomoText.Display, color = Green,
                    modifier = Modifier.semantics { contentDescription = FocusCopy.running(r.leftMs(now)) })
                Text(FocusCopy.endsAt(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(r.until))), style = PomoText.Body, color = TextMuted)
                Spacer(Modifier.height(16.dp))
                WaitingRow(r.waiting, byPkg, null)
                Spacer(Modifier.height(20.dp))
                Button(FocusCopy.EXTEND, primary = false, onClick = onExtend)
                Spacer(Modifier.height(8.dp))
                Button(FocusCopy.END, primary = false, onClick = onEnd)
            } else {
                // Length: a row of chips; the last used length is picked.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Focus.LENGTHS.forEach { m ->
                        val on = (minutes ?: Focus.DEFAULT_MIN) == m
                        val shape = RoundedCornerShape(99.dp)
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                                .then(if (on) Modifier.background(Green.copy(alpha = 0.16f)).border(1.5.dp, Green, shape) else Modifier.background(Surface2))
                                .clickable(role = Role.RadioButton) { minutes = m }
                                .semantics { stateDescription = if (on) "Selected" else "Not selected" },
                            contentAlignment = Alignment.Center,
                        ) { Text(FocusCopy.lengthChip(m), style = PomoText.BodyStrong, color = if (on) Green else TextMain) }
                    }
                }
                Spacer(Modifier.height(20.dp))
                WaitingRow(waiting.orEmpty(), byPkg) { picking = true }
                if (!access) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(FocusCopy.NO_ACCESS, style = PomoText.Small, color = TextMuted, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(FocusCopy.TURN_ON, style = PomoText.BodyStrong, color = Green,
                            modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(role = Role.Button) { ctx.startActivity(Ghosts.accessIntent(ctx)) }
                                .padding(horizontal = 12.dp, vertical = 12.dp))
                    }
                }
                Spacer(Modifier.height(20.dp))
                val view = androidx.compose.ui.platform.LocalView.current
                Button(FocusCopy.START, primary = true) { Haptics.start(view); onStart(minutes ?: Focus.DEFAULT_MIN, waiting.orEmpty()) }
            }
        }
    }
}

/** "Apps that wait": their icons, how many, and Change when it can be changed. */
@Composable
private fun WaitingRow(waiting: Set<String>, byPkg: Map<String, AppEntry>, onChange: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(FocusCopy.WAITING, style = PomoText.BodyStrong, color = TextMain, modifier = Modifier.weight(1f))
        if (onChange != null) Text(FocusCopy.CHANGE, style = PomoText.BodyStrong, color = Green,
            modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(role = Role.Button, onClick = onChange).padding(horizontal = 12.dp, vertical = 12.dp))
    }
    Spacer(Modifier.height(8.dp))
    val shown = waiting.mapNotNull { byPkg[it] }.sortedBy { it.label.lowercase() }
    if (shown.isEmpty()) Text(FocusCopy.NONE_WAIT, style = PomoText.Small, color = TextMuted)
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        shown.take(5).forEach { Glyph(it, 28.dp) }
        if (shown.size > 5) Text("+${shown.size - 5}", style = PomoText.BodyStrong, color = TextMuted)
    }
}

/** Every app that can wait, with a check. Essentials are not listed. Done keeps the choice for next time. */
@Composable
private fun Picker(apps: List<FocusApp>, chosen: Set<String>, byPkg: Map<String, AppEntry>, onDone: (Set<String>) -> Unit) {
    var sel by remember { mutableStateOf(chosen) }
    val list = remember(apps) {
        val s = Focus.suggested(apps).toSet()
        apps.filter { !it.essential }.sortedWith(compareByDescending<FocusApp> { it.pkg in chosen }.thenByDescending { it.pkg in s }.thenBy { it.label.lowercase() })
    }
    Text(FocusCopy.PICK_TITLE, style = PomoText.Title, color = TextMain)
    Spacer(Modifier.height(6.dp))
    Text(FocusCopy.PICK_HINT, style = PomoText.Small, color = TextMuted)
    Spacer(Modifier.height(12.dp))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
        items(list, key = { it.pkg }) { a ->
            val on = a.pkg in sel
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Checkbox) { sel = if (on) sel - a.pkg else sel + a.pkg }
                    .semantics { stateDescription = if (on) "Waits" else "Opens as usual" }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(byPkg[a.pkg], 24.dp)
                Spacer(Modifier.width(12.dp))
                Text(a.label, style = PomoText.Body, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val shape = RoundedCornerShape(8.dp)
                Box(Modifier.size(26.dp).clip(shape).then(if (on) Modifier.background(Green) else Modifier.border(1.5.dp, TextMuted, shape)), contentAlignment = Alignment.Center) {
                    if (on) Text("\u2713", style = PomoText.BodyStrong, color = Color(0xFF04120C))
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Button("Done", primary = true) { onDone(sel) }
}

/**
 * The short stop when a waiting app is opened during a round. Keep focusing is first and biggest;
 * opening it for 5 minutes is right under it, and End focus and open is there too. Nothing is ever locked.
 */
@Composable
fun FocusHoldScreen(app: AppEntry, onKeep: () -> Unit, onPass: () -> Unit, onEnd: () -> Unit) {
    BackHandler(onBack = onKeep)
    val round by FocusStore.round.collectAsState()
    val now = ticking()
    val left = round?.leftMs(now) ?: 0L
    // The round ended while this was open: open the app, nothing is waiting any more.
    LaunchedEffect(round?.running(now)) { if (round?.running(System.currentTimeMillis()) != true) onPass() }
    // Two soft knocks as the stop appears: the app is at the door, waiting.
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(app.component) { Haptics.knock(view) }
    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            TourHintChip(com.ajstudio.pomodecklauncher.domain.TourHint.FOCUS_STOP, com.ajstudio.pomodecklauncher.domain.TourCopy.HINT_FOCUS, autoHideMs = 10_000)
            Spacer(Modifier.height(12.dp))
            SpookyPomoFace(com.ajstudio.pomodecklauncher.domain.Mood.CALM, 132.dp)
            Spacer(Modifier.height(20.dp))
            Glyph(app, 30.dp)
            Spacer(Modifier.height(16.dp))
            Text(FocusCopy.holdTitle(app.label), style = PomoText.Title, color = TextMain, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(FocusCopy.holdLine(left), style = PomoText.Body, color = Green, textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Button(FocusCopy.KEEP, primary = true, onClick = onKeep)
            Spacer(Modifier.height(8.dp))
            Button(FocusCopy.passButton(app.label), primary = false, onClick = onPass)
            Spacer(Modifier.height(4.dp))
            Text("End focus and open", style = PomoText.Small, color = TextMuted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(99.dp)).clickable(role = Role.Button, onClick = onEnd).padding(vertical = 14.dp))
            Spacer(Modifier.height(8.dp))
        }
    }
}
