package com.ajstudio.pomodecklauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ajstudio.pomodecklauncher.DeckState
import com.ajstudio.pomodecklauncher.HomeViewModel
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.PrivacyCopy
import com.ajstudio.pomodecklauncher.domain.SettingsMap
import com.ajstudio.pomodecklauncher.domain.SettingsSection
import com.ajstudio.pomodecklauncher.ui.Green
import com.ajstudio.pomodecklauncher.ui.LimitsViewModel
import com.ajstudio.pomodecklauncher.ui.PomoText
import com.ajstudio.pomodecklauncher.ui.TextMain
import com.ajstudio.pomodecklauncher.ui.TextMuted
import com.ajstudio.pomodecklauncher.ui.Tokens
import com.ajstudio.pomodecklauncher.ui.grainBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One plain line under each section on the top Settings list. Says what is inside, not its state. */
internal fun sectionLine(s: SettingsSection) = when (s) {
    SettingsSection.HOME -> "Layout, icons, graveyard theme, hidden apps"
    SettingsSection.POMO -> "Name, read aloud, nudges"
    SettingsSection.FOCUS -> "Goals, time limits, notifications"
    SettingsSection.WIDGETS -> "Services your widgets read from"
    SettingsSection.PRIVACY -> "What stays here, what is sent"
    SettingsSection.ABOUT -> "Show the intro again, version"
}

/**
 * Settings: six sections, nothing else on the first screen. A section page shows the few settings
 * most people change, with rarer ones under More. Back always goes up one level.
 */
@Composable
fun SettingsScreen(vm: HomeViewModel, limits: LimitsViewModel, digest: com.ajstudio.pomodecklauncher.ui.DigestViewModel, onOpenInsight: () -> Unit, onClose: () -> Unit, start: Pair<String, String?>? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val deck by vm.deck.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf<String?>(start?.first) }
    var sub by rememberSaveable { mutableStateOf<String?>(start?.second) }
    val current = section?.let { SettingsSection.valueOf(it) }
    // Haunted hour opened straight from the top list: Back returns to the top list.
    var fromTop by rememberSaveable { mutableStateOf(start?.second == "haunted_hour") }
    LaunchedEffect(section, sub) { vm.refreshDeck() }
    fun up() {
        if (fromTop && sub == "haunted_hour") { fromTop = false; sub = null; section = null }
        else if (sub != null) sub = null else if (section != null) section = null else onClose()
    }
    BackHandler { up() }

    val ctx = LocalContext.current.applicationContext
    val connectionCount by produceState(0, section) {
        value = withContext(Dispatchers.IO) { runCatching { SqliteUsageStore.get(ctx).connections().size }.getOrDefault(0) }
    }
    val hidden = state.all.filter { it.key in state.hidden }
    val open: (String) -> Unit = { sub = it }

    val title = when {
        sub == "more" -> "More"
        sub != null -> subTitle(sub!!)
        current != null -> current.title
        else -> "Settings"
    }

    Box(Modifier.fillMaxSize().grainBackground()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 8.dp, top = 8.dp).heightIn(min = Tokens.MinTouch).clickable(role = Role.Button) { up() }
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BackChevron()
                Spacer(Modifier.width(8.dp))
                Text(if (current != null) "Back" else "Close", style = PomoText.Body, color = TextMain)
            }
            Text(title, style = PomoText.Title, color = TextMain,
                modifier = Modifier.padding(start = Tokens.Space.S5, end = Tokens.Space.S5, top = Tokens.Space.S2, bottom = Tokens.Space.S5))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    current == null -> SectionList(state, onHaunted = { fromTop = true; section = SettingsSection.HOME.name; sub = "haunted_hour" }) { section = it.name }
                    sub == "haunted_hour" -> HauntedHourPage(vm)
                    sub == "hidden" -> HiddenPage(hidden, vm)
                    sub == "side" -> SidePage(state.look, deck, vm)
                    sub == "helpers" -> NudgesPage(deck, state.all, vm)
                    sub == "memory" -> MemoryPage(deck, vm)
                    sub == "tasks" -> TasksPage(deck, vm)
                    sub == "limits" -> LimitsPage(limits, onOpenInsight)
                    sub == "haunt" -> HauntPage(state.look, state.haunted.size, vm)
                    sub == "version" -> VersionPage()
                    sub == "notif" -> NotifPage(digest, state.all)
                    sub == "widget_privacy" -> LinesPage(PrivacyCopy.widgetLines, CloudBlue)
                    sub == "on_phone" -> LinesPage(PrivacyCopy.onPhone, Green)
                    sub == "cloud_text" -> LinesPage(PrivacyCopy.cloudLines, CloudBlue, PrivacyCopy.CLOUD_NEVER)
                    sub == "more" -> when (current) {
                        SettingsSection.HOME -> HomeMorePage(state.look, vm, open)
                        SettingsSection.POMO -> PomoMorePage(deck, open)
                        SettingsSection.WIDGETS -> WidgetsMorePage()
                        else -> PrivacyMorePage(deck, vm)
                    }
                    else -> when (current) {
                        SettingsSection.HOME -> HomePage(state.look, hidden.size, deck.isHome, vm, open)
                        SettingsSection.POMO -> PomoPage(state.look, deck, vm, open)
                        SettingsSection.FOCUS -> FocusPage(deck, state.haunted.size, onOpenInsight, open)
                        SettingsSection.WIDGETS -> WidgetsPage(connectionCount, open)
                        SettingsSection.PRIVACY -> PrivacyPage(deck, vm, open)
                        SettingsSection.ABOUT -> AboutPage(vm) { sub = "version" }
                    }
                }
            }
        }
    }
}

private fun subTitle(sub: String) = when (sub) {
    "side" -> SettingsMap.byId("pomo_side").label
    "helpers" -> SettingsMap.byId("helpers").label
    "haunt" -> SettingsMap.byId("haunt_status").label
    "haunted_hour" -> SettingsMap.byId("haunted_hour").label
    "hidden", "memory", "tasks", "limits", "version", "notif", "widget_privacy", "on_phone", "cloud_text" -> SettingsMap.byId(sub).label
    else -> "Settings"
}

/** Settings' top list: one card, a row per section with its glyph, what is inside, and a chevron. Haunted hour has its own row. */
@Composable
private fun SectionList(state: com.ajstudio.pomodecklauncher.HomeState, onHaunted: () -> Unit, onOpen: (SettingsSection) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Tokens.Space.S4)) {
        Card {
            SettingsSection.entries.forEachIndexed { i, s ->
                if (i > 0) Rule()
                MenuRow(s.title, sectionLine(s), { SectionGlyph(s) }) { onOpen(s) }
                // Haunted hour sits right after Home, with its state.
                if (s == SettingsSection.HOME) {
                    Rule()
                    MenuRow(SettingsMap.byId("haunted_hour").label, "Ghost apps at night. " + hauntedStatus(state.hh), { MoonGlyph() }, onHaunted)
                }
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun MenuRow(title: String, line: String, glyph: @Composable () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = Tokens.Space.S3),
        verticalAlignment = Alignment.CenterVertically) {
        glyph()
        Spacer(Modifier.width(Tokens.Space.S4))
        Column(Modifier.weight(1f).padding(end = Tokens.Space.S3)) {
            Text(title, style = PomoText.BodyStrong, color = TextMain)
            Text(line, style = PomoText.Small, color = TextMuted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = Tokens.Space.S1))
        }
        Chevron()
    }
}

@Composable
private fun FocusPage(deck: DeckState, runningAway: Int, onOpenInsight: () -> Unit, open: (String) -> Unit) {
    Page {
        Card {
            NavRow("tasks", status = if (deck.tasks.isEmpty()) null else plainCount(deck.tasks.size, "goal")) { open("tasks") }
            Rule()
            NavRow("limits") { open("limits") }
            Rule()
            NavRow("usage_page", onClick = onOpenInsight)
            Rule()
            NavRow("notif") { open("notif") }
            Rule()
            NavRow("haunt_status", status = if (runningAway == 0) null else plainCount(runningAway, "app") + " running away now") { open("haunt") }
        }
    }
}
