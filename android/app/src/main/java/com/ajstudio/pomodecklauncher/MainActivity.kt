package com.ajstudio.pomodecklauncher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import com.ajstudio.pomodecklauncher.ui.settings.SettingsScreen
import com.ajstudio.pomodecklauncher.ui.Sans
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()
    private val chatVm: com.ajstudio.pomodecklauncher.chat.ChatViewModel by viewModels()
    private val limitsVm: com.ajstudio.pomodecklauncher.ui.LimitsViewModel by viewModels()
    private val widgetsVm: com.ajstudio.pomodecklauncher.ui.WidgetsViewModel by viewModels()
    private val usageVm: com.ajstudio.pomodecklauncher.ui.UsageViewModel by viewModels()
    private val digestVm: com.ajstudio.pomodecklauncher.ui.DigestViewModel by viewModels()
    private val obVm: com.ajstudio.pomodecklauncher.ui.GhostTourViewModel by viewModels()

    private var openChatRoute: ((com.ajstudio.pomodecklauncher.overlay.ChatRoute) -> Unit)? = null
    private var pendingRoute: com.ajstudio.pomodecklauncher.overlay.ChatRoute? = null
    /** Android Settings opens Settings through APPLICATION_PREFERENCES (the gear next to the app). */
    private var openDeck: (() -> Unit)? = null
    private var pendingDeck = false

    private val notifPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        vm.notificationsAnswered(it)
    }

    private val micPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        vm.micAnswered(it)
    }

    private val homeResult = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { vm.refreshDeck() }
    private val exportFile = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportTo) }
    private val importFile = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { it?.let(vm::importFrom) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm.onRequestHome = {
            runCatching { homeResult.launch(com.ajstudio.pomodecklauncher.data.HomeRole.requestIntent(this)) }
                .onFailure { runCatching { startActivity(com.ajstudio.pomodecklauncher.data.HomeRole.settingsIntent()) } }
        }
        obVm.bind(vm)
        vm.onPickExport = { exportFile.launch("pomodeck-layout.json") }
        vm.onPickImport = { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        vm.onDataCleared = { widgetsVm.dataCleared() }
        vm.digestText = { apps -> digestVm.bubbleText(apps) }
        vm.onRequestMic = { micPermission.launch(android.Manifest.permission.RECORD_AUDIO) }
        vm.hasMic = { checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        vm.onRequestNotifications = { notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        // Dark system bars with light icons, to match the true-dark home screen.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            // One font and one type scale for everything below: home, Deck, chat, usage, pause, onboarding, checklist.
            com.ajstudio.pomodecklauncher.ui.PomoTheme {
            val state by vm.state.collectAsStateWithLifecycle()
            val quickState by vm.quick.collectAsStateWithLifecycle()
            val chatUi by chatVm.ui.collectAsStateWithLifecycle()
            var deckOpen by remember { mutableStateOf(false) }
            /** Counts openings so every open of Settings starts at its list of six sections. */
            var settingsOpens by remember { mutableStateOf(0) }
            var chatOpen by remember { mutableStateOf(false) }
            var settingsStart by remember { mutableStateOf<Pair<String, String?>?>(null) }
            // Debug builds only (see takeHauntDebug): open Settings at its top list or at Haunted hour.
            val dbgSettings by debugSettings.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(dbgSettings) {
                val d = dbgSettings ?: return@LaunchedEffect
                debugSettings.value = null
                vm.refreshDeck()
                settingsStart = if (d == "haunted") "HOME" to "haunted_hour" else null
                settingsOpens++; deckOpen = true
            }
            var insightOpen by remember { mutableStateOf(false) }
            var pause by remember { mutableStateOf<Pair<com.ajstudio.pomodecklauncher.data.AppEntry, com.ajstudio.pomodecklauncher.domain.LimitGate.Result.Pause>?>(null) }
            var focusOpen by remember { mutableStateOf(false) }
            val shotConsent = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
                val data = r.data
                if (r.resultCode == RESULT_OK && data != null) com.ajstudio.pomodecklauncher.chat.Capture.start(this@MainActivity, r.resultCode, data)
                else vm.openAsk() // said no: back to the bubble as it was
            }
            val shot by com.ajstudio.pomodecklauncher.chat.Capture.shot.collectAsStateWithLifecycle()
            val shotFailed by com.ajstudio.pomodecklauncher.chat.Capture.failed.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(shotFailed) {
                if (shotFailed) { com.ajstudio.pomodecklauncher.chat.Capture.failed.value = false
                    android.widget.Toast.makeText(this@MainActivity, "The screenshot didn't work. Try again.", android.widget.Toast.LENGTH_SHORT).show(); vm.openAsk() }
            }
            // A timer started from chat, a widget or a task shows on the clock tower at once.
            val timers by com.ajstudio.pomodecklauncher.focus.PomoTimers.all.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(timers) { vm.refreshQuickMenu() }
            var focusHold by remember { mutableStateOf<com.ajstudio.pomodecklauncher.data.AppEntry?>(null) }
            androidx.compose.runtime.DisposableEffect(Unit) {
                vm.onOpenFocus = { focusOpen = true }
                vm.quickFile = { f -> chatVm.nextFile = f }
                vm.onFocusHold = { app -> focusHold = app }
                vm.onOpenChat = { chatOpen = true }
                openChatRoute = { r -> chatVm.startThread = r.threadId; if (chatOpen) chatVm.open() else chatOpen = true }
                pendingRoute?.let { pendingRoute = null; openChatRoute?.invoke(it) }
                openDeck = { vm.refreshDeck(); settingsOpens++; deckOpen = true }
                if (pendingDeck) { pendingDeck = false; openDeck?.invoke() }
                vm.onPause = { app, r -> pause = app to r }
                vm.onReplayIntro = { deckOpen = false; obVm.replay() }
                chatVm.onOpenInsight = { insightOpen = true }
                vm.liveTools = chatVm.liveTools()
                chatVm.onLiveCard = { tid -> runOnUiThread { chatVm.startThread = tid; chatOpen = true } }
                chatVm.hooks = object : com.ajstudio.pomodecklauncher.chat.HomeHooks {
                    private fun ui(b: () -> Unit) = runOnUiThread(b)
                    override fun reload() = ui { vm.reloadFromStore() }
                    override fun haunt(pkg: String, on: Boolean) = ui { vm.hauntFromUsage(pkg, on) }
                    override fun stopHaunting() = ui { vm.turnOffHaunting() }
                    override fun renameSection(index: Int, name: String) = vm.renameSection(index, name)
                    override fun sectionsInfo() = vm.sectionsInfo()
                    override fun createSection(name: String, pkgs: List<String>) = vm.createSection(name, pkgs)
                    override fun deleteSection(index: Int) = vm.deleteSection(index)
                    override fun moveAppToSection(pkg: String, index: Int) = vm.moveAppToSection(pkg, index)
                    override fun moveSectionTo(from: Int, to: Int) = vm.moveSectionTo(from, to)
                    override fun setSwitch(id: String, on: Boolean) = ui {
                        when (id) {
                            "read_aloud" -> vm.setSpeak(on)
                            "check_ins" -> vm.setCheckins(on)
                            "learn_from_week" -> vm.setLearn(on)
                            "floating_pomo" -> vm.setOverlay(on)
                            "notification_summary" -> digestVm.setOn(on, vm.state.value.all)
                        }
                    }
                    override fun quick(id: com.ajstudio.pomodecklauncher.domain.QuickId) = ui { vm.quickPick(id) }
                    override fun openSettings(section: String, sub: String?) = ui { chatOpen = false; vm.refreshDeck(); settingsStart = section to sub; settingsOpens++; deckOpen = true }
                    override fun sayDigest() = ui { chatOpen = false; vm.sayDigest() }
                    override fun openConnections() = ui { chatOpen = false; widgetsVm.connectionsOpen = true }
                    override fun openStore(name: String?) = ui { chatOpen = false; widgetsVm.storeOpen = true }
                }
                vm.onOpenThread = { tid -> chatVm.startThread = tid; chatOpen = true }
                vm.onStartWidget = { words -> widgetsVm.startAddWith(words) }
                // The bubble's quick chat uses the chat's lanes. A web search is answered in place, never opened in a browser.
                vm.quickAsker = { q, done -> chatVm.panelMode = true; chatVm.panelAsk(q) { tid, last -> chatVm.panelMode = false; done(tid, last) } }
                onDispose { vm.onReplayIntro = null; openDeck = null; vm.onOpenThread = null; vm.onStartWidget = null; vm.quickAsker = null; openChatRoute = null; vm.onOpenChat = null; vm.onPause = null; vm.onOpenFocus = null; vm.onFocusHold = null; chatVm.onOpenInsight = null; chatVm.hooks = null; chatVm.onLiveCard = null; vm.liveTools = null }
            }
            // A launcher has nowhere to go "back" to; Back just closes Pomo's bubble.
            BackHandler(enabled = !deckOpen && !chatOpen && !insightOpen && pause == null && !focusOpen && focusHold == null) {
                // Back closes the widget sheet or the half drawn box first, then edit mode, then Pomo's bubble.
                if (widgetsVm.mode != com.ajstudio.pomodecklauncher.ui.WMode.Idle) widgetsVm.cancel() else if (state.editing) vm.setEditing(false) else vm.dismiss()
            }
            HomeScreen(
                state = state,
                onLaunch = vm::launch,
                onHauntedNotTonight = vm::hauntedNotTonight,
                onLongPress = vm::longPress,
                onTapHaunted = vm::tapHaunted,
                onAction = vm::act,
                onDismiss = vm::dismiss,
                onSubmit = vm::submit,
                onAsk = vm::openAsk,
                onAddHome = vm::addToHome,
                onLongPressInSearch = { vm.longPress(it, fromSearch = true) },
                preview = vm::preview,
                onRunPlan = vm::runPlan,
                onOpenDeck = { vm.refreshDeck(); settingsOpens++; deckOpen = true },
                onHopFlip = vm::hopFlip, onHopDone = vm::hopDone,
                quick = com.ajstudio.pomodecklauncher.ui.QuickBridge(
                    state = quickState,
                    message = { id -> chatUi.messages.firstOrNull { it.id == id } },
                    send = vm::quickSend,
                    onCard = { id, a -> chatVm.onCardAction(id, a) },
                    act = vm::quickAct,
                    openFull = vm::quickOpenFull,
                    close = vm::dismiss,
                    attach = vm::quickAttach,
                    detach = vm::quickDetach,
                    newChat = vm::quickNew,
                    // The bubble steps aside so it is not in the picture; Android asks before anything is captured.
                    screenshot = { vm.dismiss(); runCatching { shotConsent.launch(com.ajstudio.pomodecklauncher.chat.Capture.consentIntent(this@MainActivity)) } },
                ),
                quickMenu = run {
                    val menuState by vm.quickMenu.collectAsStateWithLifecycle()
                    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshQuickMenu() }
                    remember(menuState) {
                        com.ajstudio.pomodecklauncher.ui.QuickMenuHost(
                            state = menuState,
                            onPick = { id -> if (id == com.ajstudio.pomodecklauncher.domain.QuickId.SETTINGS) { vm.refreshDeck(); deckOpen = true } else vm.quickPick(id) },
                            onOpen = vm::refreshQuickMenu,
                        )
                    }
                },
                widgets = widgetsVm,
                digest = digestVm,
                onHideClock = vm::hideClock,
                onStopTalk = { vm.stopLive(com.ajstudio.pomodecklauncher.domain.StopReason.USER_TAP) },
                onGraveChanged = vm::refreshApps,
                edit = remember { com.ajstudio.pomodecklauncher.home.EditActions(start = { vm.setEditing(true) }, commit = vm::commitLayout, undo = vm::undoLayout, done = { vm.setEditing(false) }, caps = vm::setCaps) },
                onRenameSection = { i, n -> vm.sectionTell(vm.renameSection(i, n)) },
                sectionOps = remember { com.ajstudio.pomodecklauncher.home.SectionOps(
                    create = { n, p -> vm.sectionTell(vm.createSection(n, p)) }, delete = { vm.sectionTell(vm.deleteSection(it)) },
                    move = { i, d -> vm.sectionTell(vm.moveSection(i, d)) }, drop = { p, k -> vm.sectionTell(vm.dropOnSection(p, k)) }) },
            )
            com.ajstudio.pomodecklauncher.ui.GhostTourScreen(obVm)
            if (deckOpen) androidx.compose.runtime.key(settingsOpens) { SettingsScreen(vm, limitsVm, digestVm, onOpenInsight = { insightOpen = true }, onClose = { deckOpen = false; settingsStart = null }, start = settingsStart) }
            if (chatOpen) com.ajstudio.pomodecklauncher.chat.ChatScreen(chatVm, onClose = {
                chatOpen = false
                // The chat can move apps, change the goal or start a task: show them.
                vm.refreshApps(); vm.reloadGoal(); vm.runTasks()
            })
            if (insightOpen) com.ajstudio.pomodecklauncher.ui.UsageScreen(usageVm, limitsVm, isHaunted = vm::isHaunted, onHaunt = vm::hauntFromUsage, onClose = { insightOpen = false })
            pause?.let { (app, r) ->
                com.ajstudio.pomodecklauncher.ui.PauseScreen(app.label, r.usedMin, r.limitMin, app.component.packageName,
                    onOpenAnyway = { pause = null; Apps.launch(this@MainActivity, app) },
                    onNotNow = { pause = null })
            }
            if (focusOpen) com.ajstudio.pomodecklauncher.ui.FocusSheet(
                all = state.all,
                onStart = { m, w -> focusOpen = false; vm.startFocus(m, w) },
                onEnd = { focusOpen = false; vm.endFocus() },
                onExtend = { vm.extendFocus() },
                onClose = { focusOpen = false },
            )
            shot?.let { p ->
                com.ajstudio.pomodecklauncher.ui.MarkupScreen(p,
                    onAdd = { f -> com.ajstudio.pomodecklauncher.chat.Capture.shot.value = null; runCatching { java.io.File(p).delete() }; vm.quickAttach(f); vm.openAsk() },
                    onCancel = { com.ajstudio.pomodecklauncher.chat.Capture.shot.value = null; runCatching { java.io.File(p).delete() }; vm.openAsk() })
            }
            focusHold?.let { app ->
                com.ajstudio.pomodecklauncher.ui.FocusHoldScreen(app,
                    onKeep = { focusHold = null },
                    onPass = { focusHold = null; vm.focusPass(app) },
                    onEnd = { focusHold = null; vm.endFocus(); Apps.launch(this@MainActivity, app) })
            }
            }
        }
    }

    override fun onPause() {
        // A pause alone no longer ends Talk (a popup or the shade pauses the launcher too); see HomeViewModel.onActivityPause.
        vm.onActivityPause()
        com.ajstudio.pomodecklauncher.overlay.OverlayControl.setLauncherInFront(false)
        super.onPause()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeChatRoute(intent)
        takeDeckRoute(intent)
        takeFocusRoute(intent)
        takeTourDebug(intent)
        takeHauntDebug(intent)
    }

    /** "Another round" on the focus done notification opens the focus sheet. */
    private fun takeFocusRoute(intent: android.content.Intent?) {
        if (intent?.action != com.ajstudio.pomodecklauncher.focus.FocusService.ACTION_AGAIN) return
        intent.action = android.content.Intent.ACTION_MAIN
        getSystemService(android.app.NotificationManager::class.java)?.cancel(7303)
        vm.onOpenFocus?.invoke()
    }

    /** Debug builds only. */
    private fun takeTourDebug(intent: android.content.Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        if (intent?.hasExtra("tourStep") != true) return
        val n = intent.getIntExtra("tourStep", -1); intent.removeExtra("tourStep")
        obVm.debugStep(n)
    }

    /** Debug builds only: --es settingsAt top|haunted opens Settings there. */
    private val debugSettings = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** Debug builds only: am start ... --ez hauntNow true forces haunted hour; false ends it. */
    private fun takeHauntDebug(intent: android.content.Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        intent?.getStringExtra("settingsAt")?.let { debugSettings.value = it; intent.removeExtra("settingsAt") }
        if (intent?.getBooleanExtra("allApps", false) == true) { intent.removeExtra("allApps"); com.ajstudio.pomodecklauncher.ui.HomeDebug.openAll.value = true }
        if (intent?.hasExtra("hauntNow") != true) return
        val on = intent.getBooleanExtra("hauntNow", false); intent.removeExtra("hauntNow")
        vm.debugHauntNow(on)
    }

    private fun takeDeckRoute(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_APPLICATION_PREFERENCES) return
        intent.action = android.content.Intent.ACTION_MAIN
        openDeck?.invoke() ?: run { pendingDeck = true }
    }

    /** The floating Pomo asks for the chat through extras. Unknown or missing extras do nothing. */
    private fun takeChatRoute(intent: android.content.Intent?) {
        intent ?: return
        val r = com.ajstudio.pomodecklauncher.overlay.ChatRoute.from(
            if (intent.hasExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_OPEN_CHAT)) intent.getBooleanExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_OPEN_CHAT, false) else null,
            if (intent.hasExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_THREAD)) intent.getLongExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_THREAD, 0L) else null,
        )
        intent.removeExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_OPEN_CHAT)
        intent.removeExtra(com.ajstudio.pomodecklauncher.overlay.ChatRoute.EXTRA_THREAD)
        r ?: return
        openChatRoute?.invoke(r) ?: run { pendingRoute = r }
    }

    override fun onResume() {
        super.onResume()
        com.ajstudio.pomodecklauncher.overlay.OverlayControl.setLauncherInFront(true)
        // On-device inference only runs while the app is in the foreground, which is
        // exactly when a launcher is showing. Prepare Pomo's line here.
        vm.onHomeShown()
        vm.settleFocus()
        obVm.onResumed()
        vm.refreshApps()
        digestVm.refresh(vm.state.value.all)
        com.ajstudio.pomodecklauncher.data.LimitNotifier.runAsync(this)
        takeChatRoute(intent)
        takeDeckRoute(intent)
        takeHauntDebug(intent)
    }
}
