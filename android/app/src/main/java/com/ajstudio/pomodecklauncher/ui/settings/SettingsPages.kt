package com.ajstudio.pomodecklauncher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ajstudio.pomodecklauncher.DeckState
import com.ajstudio.pomodecklauncher.HomeViewModel
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.domain.CloudSummary
import com.ajstudio.pomodecklauncher.domain.Days
import com.ajstudio.pomodecklauncher.domain.GhostMode
import com.ajstudio.pomodecklauncher.domain.HomePrompt
import com.ajstudio.pomodecklauncher.domain.Helper
import com.ajstudio.pomodecklauncher.domain.HelperAction
import com.ajstudio.pomodecklauncher.domain.Helpers
import com.ajstudio.pomodecklauncher.domain.IconStyle
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import com.ajstudio.pomodecklauncher.domain.MemRow
import com.ajstudio.pomodecklauncher.domain.PrivacyCopy
import com.ajstudio.pomodecklauncher.domain.SettingsMap
import com.ajstudio.pomodecklauncher.domain.Side
import com.ajstudio.pomodecklauncher.overlay.OverlayCopy
import com.ajstudio.pomodecklauncher.domain.VoiceCopy
import com.ajstudio.pomodecklauncher.ui.Bg
import com.ajstudio.pomodecklauncher.ui.ConnectionsDialog
import com.ajstudio.pomodecklauncher.ui.Green
import com.ajstudio.pomodecklauncher.ui.LimitsSection
import com.ajstudio.pomodecklauncher.ui.LimitsViewModel
import com.ajstudio.pomodecklauncher.ui.PomoText
import com.ajstudio.pomodecklauncher.ui.Separator
import com.ajstudio.pomodecklauncher.ui.Surface1
import com.ajstudio.pomodecklauncher.ui.Surface2
import com.ajstudio.pomodecklauncher.ui.TextMain
import com.ajstudio.pomodecklauncher.ui.TextMuted
import java.time.DayOfWeek

// ---------- 1. Home ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomePage(look: LookPrefs, hiddenCount: Int, isHome: Boolean, vm: HomeViewModel, open: (String) -> Unit) {
    Page {
        Card {
            SettingRow("home_app", status = if (HomePrompt.deckRow(isHome)) null else "PomoDeck is your home screen now.") {
                if (HomePrompt.deckRow(isHome)) PillButton("Turn on") { vm.requestHome() }
            }
            Rule()
            SettingRow("layout", below = {
                val sections = look.layout == com.ajstudio.pomodecklauncher.domain.HomeLayout.SECTIONS
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Sections", sections) { vm.setLook(look.copy(layout = com.ajstudio.pomodecklauncher.domain.HomeLayout.SECTIONS)) }
                    Chip("Grid", !sections) { vm.setLook(look.copy(layout = com.ajstudio.pomodecklauncher.domain.HomeLayout.GRID)) }
                }
                if (sections) {
                    Spacer(Modifier.height(16.dp))
                    Text(SettingsMap.byId("section_cap").label, style = PomoText.Body, color = TextMain)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4, 6, 8, 10, 12).forEach { n -> Chip("$n", look.sectionCap == n) { vm.setLook(look.copy(sectionCap = n)) } }
                    }
                }
            })
            Rule()
            SettingRow("icons", below = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Plain", look.icons == IconStyle.ONE_COLOUR) { vm.setLook(look.copy(icons = IconStyle.ONE_COLOUR)) }
                    Chip("As the app made them", look.icons == IconStyle.ORIGINAL) { vm.setLook(look.copy(icons = IconStyle.ORIGINAL)) }
                }
            })
            Rule()
            SettingRow("columns") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("4", look.columns == 4) { vm.setLook(look.copy(columns = 4)) }
                    Chip("5", look.columns == 5) { vm.setLook(look.copy(columns = 5)) }
                }
            }
            Rule()
            NavRow("hidden", status = if (hiddenCount == 0) "Nothing hidden right now." else "$hiddenCount hidden. Tap to show them again.") { open("hidden") }
            Rule()
            MoreRow(moreNames(com.ajstudio.pomodecklauncher.domain.SettingsSection.HOME)) { open("more") }
        }
    }
}

/** The labels of a section's More rows, as one plain line. */
internal fun moreNames(s: com.ajstudio.pomodecklauncher.domain.SettingsSection) =
    SettingsMap.moreRows(s).joinToString(", ") { it.label }.replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeMorePage(look: LookPrefs, vm: HomeViewModel) {
    Page {
        Card {
            SettingRow("show_clock") { Toggle(look.showClock, SettingsMap.byId("show_clock").label) { vm.setLook(look.copy(showClock = it)) } }
            Rule()
            SettingRow("show_date") { Toggle(look.showDate, SettingsMap.byId("show_date").label) { vm.setLook(look.copy(showDate = it)) } }
            Rule()
            SettingRow("graveyard_theme") { Toggle(look.graveyard, SettingsMap.byId("graveyard_theme").label) { vm.setLook(look.copy(graveyard = it)) } }
            Rule()
            HauntedHourRows(vm)
            Rule()
            SettingRow("backup", below = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Save", primary = false) { vm.onPickExport?.invoke() }
                    PillButton("Restore", primary = false) { vm.onPickImport?.invoke() }
                }
            })
            val note by vm.backupNote.collectAsStateWithLifecycle()
            LaunchedEffect(note) { if (note != null) { kotlinx.coroutines.delay(15_000); vm.backupNote.value = null } }
            note?.let { Body(it, Green); Spacer(Modifier.height(16.dp)) }
        }
    }
}

/** Haunted hour: a switch, when it starts (any time, 15 minute steps) and how long it lasts (7 to 12 hours). */
@Composable
private fun HauntedHourRows(vm: HomeViewModel) {
    val hh = vm.state.collectAsStateWithLifecycle().value.hh
    val context = androidx.compose.ui.platform.LocalContext.current
    SettingRow("haunted_hour") { Toggle(hh.enabled, SettingsMap.byId("haunted_hour").label) { vm.setHauntedHour(hh.copy(enabled = it)) } }
    if (!hh.enabled) return
    val hr = com.ajstudio.pomodecklauncher.domain.HauntedHour
    Rule()
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Body("Starts at ${hr.startText(hh)}")
        Small("Pick any time. It snaps to 15 minutes.")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Pick a time", primary = false) {
                android.app.TimePickerDialog(context, { _, h, m -> vm.setHauntedHour(hh.copy(startMinute = h * 60 + m)) }, hh.startMinute / 60, hh.startMinute % 60, true).show()
            }
            Chip("15 min earlier", false) { vm.setHauntedHour(hh.copy(startMinute = hh.startMinute - 15)) }
            Chip("15 min later", false) { vm.setHauntedHour(hh.copy(startMinute = hh.startMinute + 15)) }
        }
    }
    Rule()
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Body("Length ${hr.lengthText(hh.lengthMinutes)}")
        Small("Ends ${hr.endsAtText(hh)}. 7 hours is the shortest, 12 the longest.")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Shorter", false) { vm.setHauntedHour(hh.copy(lengthMinutes = hh.lengthMinutes - 30)) }
            Chip("Longer", false) { vm.setHauntedHour(hh.copy(lengthMinutes = hh.lengthMinutes + 30)) }
        }
    }
}

@Composable
internal fun HiddenPage(hidden: List<AppEntry>, vm: HomeViewModel) {
    Page {
        Small(SettingsMap.byId("hidden").help)
        Spacer(Modifier.height(16.dp))
        if (hidden.isEmpty()) Body("Nothing is hidden.", TextMuted)
        else Card {
            hidden.forEachIndexed { i, a ->
                if (i > 0) Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, style = PomoText.Body, color = TextMain, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    PillButton("Unhide", primary = false) { vm.unhide(a.key) }
                }
            }
        }
    }
}

// ---------- 2. Pomo ----------

@Composable
internal fun PomoPage(look: LookPrefs, deck: DeckState, vm: HomeViewModel, open: (String) -> Unit) {
    Page {
        Card {
            SettingRow("pomo_name", below = { PomoNameField(vm) })
            Rule()
            NavRow("pomo_side", status = if (look.side == Side.RIGHT) "On the right" else "On the left") { open("side") }
            Rule()
            SettingRow("speak") { Toggle(deck.speak, SettingsMap.byId("speak").label) { vm.setSpeak(it) } }
            Rule()
            SettingRow("checkins", status = if (deck.checkins && !deck.usageAccess) VoiceCopy.CHECKINS_NEEDS_ACCESS else null) {
                Toggle(deck.checkins, SettingsMap.byId("checkins").label) { vm.setCheckins(it) }
            }
            Rule()
            MoreRow(moreNames(com.ajstudio.pomodecklauncher.domain.SettingsSection.POMO)) { open("more") }
        }
    }
}

/** Rarer Pomo settings. Live voice moved to chat (a later slice adds the mic there). */
@Composable
internal fun PomoMorePage(deck: DeckState, open: (String) -> Unit) {
    Page {
        Card {
            NavRow("helpers", status = if (deck.helpers.isEmpty()) null else "${deck.helpers.size} set up") { open("helpers") }
            Rule()
            NavRow("memory") { open("memory") }
        }
        Spacer(Modifier.height(24.dp))
        Small(VoiceCopy.CHIP_LINE)
    }
}

@Composable
internal fun SidePage(look: LookPrefs, deck: DeckState, vm: HomeViewModel) {
    var askedPermission by remember { mutableStateOf(false) }
    val maker = android.os.Build.MANUFACTURER.lowercase()
    val xiaomi = maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
    Page {
        Card {
            SettingRow("pomo_side", below = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Left", look.side == Side.LEFT) { vm.setLook(look.copy(side = Side.LEFT)) }
                    Chip("Right", look.side == Side.RIGHT) { vm.setLook(look.copy(side = Side.RIGHT)) }
                }
            })
            Rule()
            SettingRow("overlay") { Toggle(deck.overlay, SettingsMap.byId("overlay").label) { askedPermission = it; vm.setOverlay(it) } }
            if (askedPermission && !deck.overlay) { Spacer(Modifier.height(8.dp)); Small(OverlayCopy.ASK_PERMISSION) }
            if (xiaomi) { Spacer(Modifier.height(8.dp)); Small(OverlayCopy.PHONE_STEPS) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NudgesPage(deck: DeckState, apps: List<AppEntry>, vm: HomeViewModel) {
    var building by remember { mutableStateOf(false) }
    Page {
        if (building) {
            Builder(apps, onSave = { vm.addHelper(it); building = false }, onCancel = { building = false })
        } else {
            Small(SettingsMap.byId("helpers").help)
            Spacer(Modifier.height(16.dp))
            if (deck.helpers.isEmpty()) Body("None yet.", TextMuted)
            deck.helpers.forEach { h ->
                Card(Modifier.padding(bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Helpers.sentence(h), style = PomoText.Body, color = if (h.enabled) TextMain else TextMuted,
                            modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Toggle(h.enabled, "Nudge on or off") { vm.setHelperOn(h.id, it) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.heightIn(min = 48.dp).clickable { vm.deleteHelper(h.id) }, contentAlignment = Alignment.CenterStart) {
                        Text("Remove", style = PomoText.Small, color = TextMuted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            PillButton("New nudge") { building = true }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Builder(apps: List<AppEntry>, onSave: (Helper) -> Unit, onCancel: () -> Unit) {
    var hour by remember { mutableStateOf(22) }
    var minute by remember { mutableStateOf(0) }
    var days by remember { mutableStateOf(Days.WEEKDAYS) }
    var action by remember { mutableStateOf(HelperAction.SAY) }
    var line by remember { mutableStateOf("Good night. Time to wind down.") }
    var app by remember { mutableStateOf<AppEntry?>(null) }
    var picking by remember { mutableStateOf(false) }

    val draft = Helper(0, hour, minute, days, action, if (action == HelperAction.ASK_REST) app?.label.orEmpty() else line.trim(),
        if (action == HelperAction.ASK_REST) app?.component?.packageName else null)
    val ok = Helpers.valid(draft)

    SectionTitle("Reads as")
    Text(if (ok) Helpers.sentence(draft) else "Pick a time, days and what Pomo does.", style = PomoText.Title, color = TextMain)

    SectionTitle("At")
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Stepper("%02d".format(hour), "hour", { hour = (hour + 1) % 24 }, { hour = (hour + 23) % 24 })
            Text(" : ", style = PomoText.Title, color = TextMuted)
            Stepper("%02d".format(minute), "minute", { minute = (minute + 5) % 60 }, { minute = (minute + 55) % 60 })
        }
    }

    SectionTitle("On")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Every day", days == Days.ALL) { days = Days.ALL }
        Chip("Weekdays", days == Days.WEEKDAYS) { days = Days.WEEKDAYS }
        Chip("Weekends", days == Days.WEEKEND) { days = Days.WEEKEND }
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DayOfWeek.entries.forEach { d ->
            Chip(d.name.take(1) + d.name.drop(1).take(2).lowercase(), d in days) { days = if (d in days) days - d else days + d }
        }
    }

    SectionTitle("Pomo will")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Say a line", action == HelperAction.SAY) { action = HelperAction.SAY }
        Chip("Show a card", action == HelperAction.CARD) { action = HelperAction.CARD }
        Chip("Ask to rest an app", action == HelperAction.ASK_REST) { action = HelperAction.ASK_REST }
    }
    Spacer(Modifier.height(12.dp))
    if (action == HelperAction.ASK_REST) {
        Card(Modifier.clickable { picking = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app?.label ?: "Choose an app", style = PomoText.Body, color = if (app == null) TextMuted else TextMain, modifier = Modifier.weight(1f))
                Text("Change", style = PomoText.Small, color = TextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Small("Pomo only asks. You choose whether the app rests.")
    } else {
        Card {
            BasicTextField(
                value = line, onValueChange = { line = it.take(120) },
                textStyle = PomoText.Body.copy(color = TextMain),
                cursorBrush = SolidColor(Green), modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    Spacer(Modifier.height(24.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton("Cancel", primary = false, onClick = onCancel)
        if (ok) PillButton("Add nudge") { onSave(draft) }
        else Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Text("Add nudge", style = PomoText.BodyStrong, color = TextMuted)
        }
    }
    if (picking) AppPicker(apps, onPick = { app = it; picking = false }, onDismiss = { picking = false })
}

@Composable
private fun Stepper(value: String, what: String, up: () -> Unit, down: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clickable(onClick = up).semantics { contentDescription = "More $what" }, contentAlignment = Alignment.Center) {
            Text("+", style = PomoText.Title, color = Green)
        }
        Text(value, style = PomoText.Display, color = TextMain)
        Box(Modifier.size(48.dp).clickable(onClick = down).semantics { contentDescription = "Less $what" }, contentAlignment = Alignment.Center) {
            Text("-", style = PomoText.Title, color = Green)
        }
    }
}

@Composable
private fun AppPicker(apps: List<AppEntry>, onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().height(440.dp).background(Surface1, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text("Choose an app", style = PomoText.Title, color = TextMain, modifier = Modifier.padding(bottom = 8.dp))
            LazyColumn {
                items(apps.sortedBy { it.label.lowercase() }, key = { it.key }) { a ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(a) }, contentAlignment = Alignment.CenterStart) {
                        Text(a.label, style = PomoText.Body, color = TextMain)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MemoryPage(deck: DeckState, vm: HomeViewModel) {
    var editing by remember { mutableStateOf<MemRow?>(null) }
    Page {
        Card {
            SettingRow("learn") { Toggle(deck.learn, SettingsMap.byId("learn").label) { vm.setLearn(it) } }
        }
        deck.memory.forEach { g ->
            SectionTitle(g.title)
            if (g.rows.isEmpty()) Small("Nothing here yet.")
            g.rows.forEach { r ->
                Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editing = r }.padding(vertical = 10.dp)) {
                    Body(r.text)
                    Small(r.source)
                }
                Rule()
            }
        }
        Spacer(Modifier.height(8.dp))
        Small("Tap a line to edit or forget it. Tell Pomo \u201Cremember: ...\u201D in search to add one.")
    }
    editing?.let { r ->
        var text by remember(r.id) { mutableStateOf(r.text) }
        Dialog(onDismissRequest = { editing = null }) {
            Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Text(if (r.editable) "Edit" else "Learned", style = PomoText.Title, color = TextMain)
                Spacer(Modifier.height(12.dp))
                if (r.editable) {
                    Box(Modifier.fillMaxWidth().background(Surface2, RoundedCornerShape(12.dp)).padding(14.dp)) {
                        BasicTextField(text, { text = it.take(300) }, textStyle = PomoText.Body.copy(color = TextMain),
                            cursorBrush = SolidColor(Green), modifier = Modifier.fillMaxWidth())
                    }
                } else Body(r.text)
                Spacer(Modifier.height(16.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (r.editable) PillButton("Save") { vm.editMemory(r.id, text); editing = null }
                    PillButton("Forget it", primary = false) { vm.forgetMemory(r.id); editing = null }
                    PillButton("Cancel", primary = false) { editing = null }
                }
            }
        }
    }
}

// ---------- 3. Focus and limits ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasksPage(deck: DeckState, vm: HomeViewModel) {
    Page {
        Small(SettingsMap.byId("tasks").help)
        Spacer(Modifier.height(16.dp))
        if (deck.tasks.isEmpty()) Body("Nothing yet. Type \u201Cprepare for Friday's exam\u201D in search to try one.", TextMuted)
        deck.tasks.forEach { tv ->
            Card(Modifier.padding(bottom = 12.dp)) {
                Text(tv.task.goal, style = PomoText.Title, color = TextMain)
                Text(tv.status, style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
                tv.plan?.let { Text(it, style = PomoText.Small, color = TextMain, modifier = Modifier.padding(top = 10.dp)) }
                tv.latest?.let { Text("Last check-in: $it", style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = 8.dp)) }
                val live = tv.task.state == com.ajstudio.pomodecklauncher.domain.TaskState.ACTIVE || tv.task.state == com.ajstudio.pomodecklauncher.domain.TaskState.PAUSED
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tv.ask?.let { a ->
                        Chip("Do it", true) { vm.doStep(a.id, skip = false) }
                        Chip("Skip", false) { vm.doStep(a.id, skip = true) }
                    }
                    if (live) {
                        val paused = tv.task.state == com.ajstudio.pomodecklauncher.domain.TaskState.PAUSED
                        Chip(if (paused) "Resume" else "Pause", false) { vm.pauseTask(tv.task.id, !paused) }
                        Chip("Stop", false) { vm.stopTask(tv.task.id) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LimitsPage(limits: LimitsViewModel, onOpenInsight: () -> Unit) {
    Page {
        Small(SettingsMap.byId("limits").help)
        LimitsSection(limits, onOpenInsight)
    }
}

@Composable
internal fun HauntPage(look: LookPrefs, hauntedCount: Int, vm: HomeViewModel) {
    Page {
        Small(SettingsMap.byId("haunt_status").help)
        Spacer(Modifier.height(8.dp))
        Body(if (hauntedCount == 0) "No app runs away right now." else "$hauntedCount ${if (hauntedCount == 1) "app runs" else "apps run"} away. Open anyway is always there.", TextMuted)
        Spacer(Modifier.height(16.dp))
        Card {
            SettingRow("haunt_off") { PillButton("Stop", primary = false) { vm.turnOffHaunting() } }
            Rule()
            SettingRow("ghosts", below = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Fade", look.ghosts == GhostMode.FADE) { vm.setLook(look.copy(ghosts = GhostMode.FADE)) }
                    Chip("Leave them", look.ghosts == GhostMode.LEAVE) { vm.setLook(look.copy(ghosts = GhostMode.LEAVE)) }
                }
            })
            Rule()
            SettingRow("halloween") { Toggle(look.halloween, SettingsMap.byId("halloween").label) { vm.setLook(look.copy(halloween = it)) } }
        }
    }
}

// ---------- 4. Widgets and connections ----------

@Composable
internal fun WidgetsPage(connectionCount: Int, open: (String) -> Unit) {
    var connections by remember { mutableStateOf(false) }
    Page {
        Card {
            NavRow("connections", status = if (connectionCount == 0) null else plainCount(connectionCount, "connection") + ". Keys stay on this phone.") { connections = true }
            Rule()
            NavRow("widget_privacy") { open("widget_privacy") }
            Rule()
            MoreRow(moreNames(com.ajstudio.pomodecklauncher.domain.SettingsSection.WIDGETS)) { open("more") }
        }
    }
    if (connections) ConnectionsDialog { connections = false }
}

/** Rarer widget settings. Tools are set per connection, so this opens the same Connections page. */
@Composable
internal fun WidgetsMorePage() {
    var connections by remember { mutableStateOf(false) }
    Page {
        Card { NavRow("tools") { connections = true } }
        Spacer(Modifier.height(24.dp))
        Small("Open a connection to turn each of its tools on or off.")
    }
    if (connections) ConnectionsDialog { connections = false }
}

/** A plain page of short lines, one dot each. */
@Composable
internal fun LinesPage(lines: List<String>, dot: androidx.compose.ui.graphics.Color, footer: String? = null) {
    Page {
        lines.forEach { Bullet(it, dot) }
        footer?.let { Spacer(Modifier.height(16.dp)); Small(it) }
    }
}

internal fun plainCount(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

@Composable
private fun Bullet(text: String, dot: androidx.compose.ui.graphics.Color) {
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 8.dp).size(7.dp).background(dot, CircleShape))
        Spacer(Modifier.width(12.dp))
        Body(text)
    }
}

// ---------- 5. Privacy and data ----------

@Composable
internal fun PrivacyPage(deck: DeckState, vm: HomeViewModel, open: (String) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Page {
        Card {
            NavRow("on_phone") { open("on_phone") }
            Rule()
            NavRow("cloud_text") { open("cloud_text") }
            Rule()
            SettingRow("usage_access", onClick = { vm.openUsageAccess() },
                status = if (deck.usageAccess) "On. Used for limits, check-ins and your week." else null) {
                Text(if (deck.usageAccess) "Manage" else "Turn on", style = PomoText.BodyStrong, color = Green)
            }
            Rule()
            SettingRow("cloud_summary") { Toggle(deck.cloudSummary, SettingsMap.byId("cloud_summary").label) { vm.setCloudSummary(it) } }
            Rule()
            MoreRow("Read what is sent, " + moreNames(com.ajstudio.pomodecklauncher.domain.SettingsSection.PRIVACY).lowercase()) { open("more") }
        }
        Spacer(Modifier.height(32.dp))
        SettingRow("delete_all") { PillButton("Delete", primary = false) { confirm = true } }
    }
    if (confirm) {
        Dialog(onDismissRequest = { confirm = false }) {
            Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Text("Delete everything?", style = PomoText.Title, color = TextMain)
                Spacer(Modifier.height(10.dp))
                Body(PrivacyCopy.DELETE_WARNING, TextMuted)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton("Delete", primary = false) { vm.deleteAll(); confirm = false }
                    PillButton("Keep it") { confirm = false }
                }
            }
        }
    }
}

/** Rarer privacy rows: the exact summary text and the counts of what is saved. */
@Composable
internal fun PrivacyMorePage(deck: DeckState, vm: HomeViewModel) {
    var seeSent by remember { mutableStateOf(false) }
    Page {
        Card {
            Row(Modifier.fillMaxWidth().heightIn(min = RowMin).clickable { seeSent = true }.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("Read what is sent", style = PomoText.Body, color = TextMain)
                    Text("The exact words of the short summary.", style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
                }
                Chevron()
            }
        }
        SectionTitle(SettingsMap.byId("stored").label)
        Card {
            PrivacyCopy.countLines(deck.counts).forEachIndexed { i, (name, n) ->
                if (i > 0) Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = PomoText.Body, color = TextMain, modifier = Modifier.weight(1f))
                    Text(n.toString(), style = PomoText.Body, color = TextMuted)
                }
            }
        }
    }
    if (seeSent) {
        val sent by produceState<String?>(null) { value = vm.cloudSummaryPreview() }
        Dialog(onDismissRequest = { seeSent = false }) {
            Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Text("What is sent", style = PomoText.Title, color = TextMain)
                Spacer(Modifier.height(10.dp))
                Small(CloudSummary.SEE_NOTE)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().background(Surface2, RoundedCornerShape(12.dp)).padding(14.dp)) {
                    Text(sent ?: "...", style = PomoText.Small, color = TextMain)
                }
                Spacer(Modifier.height(18.dp))
                PillButton(CloudSummary.CLOSE) { seeSent = false }
            }
        }
    }
}

// ---------- 6. About and help ----------

@Composable
internal fun AboutPage(vm: HomeViewModel, openVersion: () -> Unit) {
    Page {
        Card {
            SettingRow("replay") { PillButton("Replay", primary = false) { vm.onReplayIntro?.invoke() } }
            Rule()
            NavRow("version", onClick = openVersion)
        }
    }
}

@Composable
internal fun versionName(): String {
    val ctx = LocalContext.current
    return remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
}

@Composable
internal fun VersionPage() {
    Page {
        Card {
            Text("PomoDeck ${versionName()}", style = PomoText.Title, color = TextMain)
            Spacer(Modifier.height(12.dp))
            Body("The fonts are free to use under the SIL Open Font License. The full list of licences is in the NOTICE file that comes with the app source.", TextMuted)
        }
    }
}


// ---------- Summarise notifications (opt in, moved from the old Deck) ----------

@Composable
internal fun NotifPage(digest: com.ajstudio.pomodecklauncher.ui.DigestViewModel, apps: List<AppEntry>) {
    val ui by digest.ui.collectAsStateWithLifecycle()
    var primer by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { digest.refresh(apps) }
    LaunchedEffect(ui.view, ui.on, ui.selected) { saved = digest.savedCount() }
    Page {
        Card {
            SettingRow("notif", status = when {
                !ui.on -> null
                !ui.access -> com.ajstudio.pomodecklauncher.domain.NotifCopy.ROW_WAITING
                else -> com.ajstudio.pomodecklauncher.domain.NotifCopy.ROW_ON
            }) { Toggle(ui.on, SettingsMap.byId("notif").label) { if (it) primer = true else digest.setOn(false, apps) } }
            if (ui.on && !ui.access) {
                PillButton(com.ajstudio.pomodecklauncher.domain.NotifCopy.OPEN_SETTINGS) { digest.openAccessSettings() }
                Spacer(Modifier.height(16.dp))
            }
            if (ui.on) {
                Rule()
                val names = apps.filter { it.component.packageName in ui.selected }.map { it.label }.sorted()
                Row(Modifier.fillMaxWidth().heightIn(min = RowMin).clickable { picking = true }.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_TITLE, style = PomoText.Body, color = TextMain)
                        Text(if (names.isEmpty()) com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_NONE else names.joinToString(", "),
                            style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
                    }
                    Chevron()
                }
                Rule()
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    Text("$saved saved on this phone, kept 48 hours", style = PomoText.Body, color = TextMain)
                    Spacer(Modifier.height(12.dp))
                    PillButton(com.ajstudio.pomodecklauncher.domain.NotifCopy.DELETE, primary = false) { digest.deleteSaved(apps) }
                }
            }
        }
        if (ui.on) { Spacer(Modifier.height(16.dp)); Small(com.ajstudio.pomodecklauncher.domain.NotifCopy.SEEN_NOTE) }
    }
    if (primer) {
        Dialog(onDismissRequest = { primer = false }) {
            Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Text(com.ajstudio.pomodecklauncher.domain.NotifCopy.PRIMER_TITLE, style = PomoText.Title, color = TextMain)
                Spacer(Modifier.height(10.dp))
                Body(com.ajstudio.pomodecklauncher.domain.NotifCopy.PRIMER_BODY, TextMuted)
                Spacer(Modifier.height(18.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(com.ajstudio.pomodecklauncher.domain.NotifCopy.PRIMER_NO, primary = false) { primer = false }
                    PillButton(com.ajstudio.pomodecklauncher.domain.NotifCopy.PRIMER_YES) {
                        primer = false
                        digest.setOn(true, apps)
                        if (!ui.access) digest.openAccessSettings()
                    }
                }
            }
        }
    }
    if (picking) {
        var chosen by remember { mutableStateOf(ui.selected) }
        val sorted = remember(apps) { apps.sortedBy { it.label.lowercase() } }
        val byPkg = remember(apps) { apps.associateBy { it.component.packageName } }
        val suggested = ui.suggest.mapNotNull { byPkg[it] }
        @Composable fun AppRow(a: AppEntry) {
            val pkg = a.component.packageName
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = PomoText.Body, color = TextMain, modifier = Modifier.weight(1f))
                Toggle(pkg in chosen, a.label) { on -> chosen = if (on) chosen + pkg else chosen - pkg }
            }
        }
        Dialog(onDismissRequest = { picking = false }) {
            Column(Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Text(com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_TITLE, style = PomoText.Title, color = TextMain)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    if (suggested.isNotEmpty()) {
                        item { SectionTitle(com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_SUGGEST) }
                        items(suggested, key = { "s" + it.key }) { AppRow(it) }
                    }
                    item { SectionTitle(com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_ALL) }
                    items(sorted, key = { it.key }) { AppRow(it) }
                }
                Spacer(Modifier.height(14.dp))
                PillButton(com.ajstudio.pomodecklauncher.domain.NotifCopy.APPS_DONE) { digest.setApps(chosen, apps); picking = false }
            }
        }
    }
}
