package com.ajstudio.pomodecklauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ajstudio.pomodecklauncher.actions.Action
import com.ajstudio.pomodecklauncher.actions.ActionRunner
import com.ajstudio.pomodecklauncher.actions.LocalParser
import com.ajstudio.pomodecklauncher.actions.Plan
import com.ajstudio.pomodecklauncher.ai.HybridAi
import com.ajstudio.pomodecklauncher.ai.Pomo
import com.ajstudio.pomodecklauncher.ai.Source
import com.ajstudio.pomodecklauncher.agents.AgentRunner
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.home.UsageMeter
import com.ajstudio.pomodecklauncher.home.Reorder
import com.ajstudio.pomodecklauncher.data.Memory
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.data.TaskNotifier
import com.ajstudio.pomodecklauncher.data.TaskRunner
import com.ajstudio.pomodecklauncher.domain.AskConsent
import com.ajstudio.pomodecklauncher.domain.VoiceCopy
import com.ajstudio.pomodecklauncher.domain.VoiceSwitch
import com.ajstudio.pomodecklauncher.voice.PomoSpeaker
import com.ajstudio.pomodecklauncher.voice.VoiceSession
import com.ajstudio.pomodecklauncher.domain.Warm
import com.ajstudio.pomodecklauncher.domain.DataCounts
import com.ajstudio.pomodecklauncher.domain.StepAction
import com.ajstudio.pomodecklauncher.domain.StepKind
import com.ajstudio.pomodecklauncher.domain.StepState
import com.ajstudio.pomodecklauncher.domain.TaskEngine
import com.ajstudio.pomodecklauncher.domain.TaskItem
import com.ajstudio.pomodecklauncher.domain.TaskState
import com.ajstudio.pomodecklauncher.domain.TaskStep
import com.ajstudio.pomodecklauncher.domain.TaskTemplates
import com.ajstudio.pomodecklauncher.domain.TaskPrompts
import com.ajstudio.pomodecklauncher.domain.TaskText
import com.ajstudio.pomodecklauncher.domain.CloudSummary
import com.ajstudio.pomodecklauncher.domain.DeleteAll
import com.ajstudio.pomodecklauncher.domain.Dodge
import com.ajstudio.pomodecklauncher.domain.GhostMode
import com.ajstudio.pomodecklauncher.domain.Helper
import com.ajstudio.pomodecklauncher.domain.HelperAction
import com.ajstudio.pomodecklauncher.domain.Helpers
import com.ajstudio.pomodecklauncher.domain.LearnSwitch
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import com.ajstudio.pomodecklauncher.domain.MemGroup
import com.ajstudio.pomodecklauncher.domain.MemoryView
import com.ajstudio.pomodecklauncher.ai.LiveAi
import com.ajstudio.pomodecklauncher.domain.HauntBase
import com.ajstudio.pomodecklauncher.domain.LineKind
import com.ajstudio.pomodecklauncher.domain.HauntTracker
import com.ajstudio.pomodecklauncher.domain.Insight
import com.ajstudio.pomodecklauncher.domain.Kind
import com.ajstudio.pomodecklauncher.overlay.OverlayControl
import com.ajstudio.pomodecklauncher.overlay.OverlayState
import com.ajstudio.pomodecklauncher.domain.Learning
import com.ajstudio.pomodecklauncher.domain.MemKind
import com.ajstudio.pomodecklauncher.domain.Recall
import com.ajstudio.pomodecklauncher.domain.Route
import com.ajstudio.pomodecklauncher.domain.goal
import com.ajstudio.pomodecklauncher.domain.Mood
import com.ajstudio.pomodecklauncher.domain.QuickAct
import com.ajstudio.pomodecklauncher.domain.QuickChat
import com.ajstudio.pomodecklauncher.domain.QuickChatState
import com.ajstudio.pomodecklauncher.domain.Say
import com.ajstudio.pomodecklauncher.domain.SayAction
import com.ajstudio.pomodecklauncher.domain.SayButton
import com.ajstudio.pomodecklauncher.domain.SpeechQueue
import com.ajstudio.pomodecklauncher.domain.SuggestedAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.Calendar

/** A haunted app is moving from grid index [from] to [to] over the spots in [peeks]. [fresh]: its icon turns into the ghost on the way. */
data class Hop(val id: Int, val pkg: String, val from: Int, val to: Int, val peeks: List<Int>, val fresh: Boolean)

data class HomeState(
    /** What the home grid shows: the favourites when [favMode] is on, else every app outside the dock. */
    val apps: List<AppEntry> = emptyList(),
    /** Every installed app, sorted. Commands, search, the haunt picker and ghosts read this, not [apps]. */
    val all: List<AppEntry> = emptyList(),
    /** Home shows only favourites. */
    val favMode: Boolean = false,
    /** Pomo's bubble is open with its ask field. */
    val askOpen: Boolean = false,
    val dock: List<AppEntry> = emptyList(),
    /** What Pomo is saying in the bubble right now, if anything. */
    val say: Say? = null,
    val asking: Boolean = false,
    val goal: String = "",
    /** packageName -> last used time, for apps shown as ghosts. */
    val ghosts: Map<String, Long> = emptyMap(),
    /** Apps the user chose to haunt: they slip away from the finger before opening. */
    val haunted: Set<String> = emptySet(),
    /** The haunt move that just happened, for the trip animation only. The grid already holds the new order. */
    val hop: Hop? = null,
    /** Packages Pomo suggests at the top of search, from your own usage around this hour. */
    val picks: List<String> = emptyList(),
    /** How the home screen looks, from the Deck. */
    val look: LookPrefs = LookPrefs(),
    /** Haunted hour settings, and the debug-only force switch. */
    val hh: com.ajstudio.pomodecklauncher.domain.HauntedSettings = com.ajstudio.pomodecklauncher.domain.HauntedSettings(),
    val hhForce: Boolean = false,
    /** End of a "Cool down 5 min"; 0 when none. Kept in memory only. */
    val hhCoolUntil: Long = 0,
    /** Saved section names and sizes for page one (Sections layout). Fitted to the apps before use. */
    val sections: List<com.ajstudio.pomodecklauncher.domain.Sec> = emptyList(),
    /** Edit mode: the person is arranging the home screen. */
    val editing: Boolean = false,
    val essentials: List<com.ajstudio.pomodecklauncher.data.Essential> = com.ajstudio.pomodecklauncher.data.Essential.default(),
    /** There is a change from the last 24 hours to take back. */
    val undoAvailable: Boolean = false,
    /** Names the change Undo reverses, e.g. "Undo hide Ask Pomo". */
    val undoLabel: String = com.ajstudio.pomodecklauncher.home.UndoLabel.GENERIC,
    /** Today's time on screen per package, as a share of an hour. Empty without Usage access. Stays on the phone. */
    val usage: Map<String, Float> = emptyMap(),
    /** Packages used a lot today: outlined in red on home. */
    val heavy: Set<String> = emptySet(),
    /** Apps the person hid (saved names). Out of home and search; the Deck always lists them with Unhide. */
    val hidden: Set<String> = emptySet(),
    /** How often each app was opened from here (saved name to count). Local only. */
    val launches: Map<String, Int> = emptyMap(),
)

/** One "Working on" card in the Deck. */
data class TaskView(
    val task: TaskItem,
    val status: String,
    /** An app step waiting for the user to do or skip it. */
    val ask: TaskStep?,
    val plan: String?,
    val latest: String?,
    /** A cloud step failed and will be tried again later. */
    val retrying: Boolean = false,
)

/** Everything the Deck shows. Loaded when the Deck opens and after each change. */
data class DeckState(
    val helpers: List<Helper> = emptyList(),
    val memory: List<MemGroup> = emptyList(),
    val counts: DataCounts = DataCounts(0, 0, 0, 0, 0, 0),
    val learn: Boolean = true,
    /** The usage summary may go to the cloud with a line or an answer. Off until the person turns it on. */
    val cloudSummary: Boolean = false,
    val usageAccess: Boolean = false,
    val tasks: List<TaskView> = emptyList(),
    /** "Show Pomo over other apps" is on. */
    val overlay: Boolean = false,
    /** Quiet check-ins (rules only, on the phone) are on. */
    val checkins: Boolean = false,
    /** Replies are read aloud with the phone's own voice. */
    val speak: Boolean = false,
    /** A Live voice session is running (cloud). Never saved: off at every start. */
    val live: Boolean = false,
    /** A short warm line under the Live voice switch, when it could not start. */
    val liveNote: String? = null,
    /** PomoDeck is the phone's home app. */
    val isHome: Boolean = true,
)

/** A line with an Undo button stays this long unless a touch elsewhere closes it first. */
internal const val UNDO_LINE_MS = 10_000L
private const val UNDO_LABEL_KEY = "layout.undo_label"
private const val SEC_UNDO_KEY = "home.sections.undo"
private const val FAV_SEEDED_KEY = "layout.fav_seeded"
        private const val BASE_KEY = "haunt.base"
private const val APPS_CACHE_KEY = "apps.cache"

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val store = SqliteUsageStore.get(app)
    private val tracker = HauntTracker()
    private val spotStore = com.ajstudio.pomodecklauncher.data.SqliteHauntSpots(store).also { sp ->
        // v1.3 kept a drawing cell here. From v1.5 the same table holds the cell an app had before it was haunted,
        // so old rows mean something else: clear them once.
        if (store.meta("haunt.v15") != "1") { sp.spots().keys.forEach(sp::clearSpot); store.setMeta("haunt.v15", "1") }
    }
    private val layouts = com.ajstudio.pomodecklauncher.data.LayoutStore<AppEntry>(store, key = { it.key })
    private val speech = SpeechQueue()
    private var plan: Plan? = null
    private var insight: Insight? = null
    /** Set while the "haunt it?" offer from a long-press is showing, so accept and dismiss can be learned. */
    private var hauntOffer = false
    init {
        // A build briefly let a long press on the clock tower hide the clock by accident. Bring it back once.
        if (store.meta("tower.clock_back") != "1") {
            store.setMeta("look.clock", "1")
            store.setMeta("tower.clock_back", "1")
        }
    }
    private val _state = MutableStateFlow(HomeState(goal = store.goal(), haunted = store.haunted(), look = LookPrefs.from(store::meta), hh = com.ajstudio.pomodecklauncher.domain.HauntedSettings.from(store::meta), sections = com.ajstudio.pomodecklauncher.domain.Sections.decode(store.meta(com.ajstudio.pomodecklauncher.domain.Sections.KEY)), hidden = layouts.hidden(), launches = com.ajstudio.pomodecklauncher.domain.LaunchCounts.decode(store.meta(com.ajstudio.pomodecklauncher.domain.LaunchCounts.KEY))))

    /** What Pomo remembers that may go in a prompt which can reach the cloud: goal text only. */
    private suspend fun cloudMemory(prompt: String) =
        withContext(Dispatchers.IO) { Recall.pick(store.all(), prompt, Route.CLOUD_POSSIBLE) }

    private fun learn(key: String, accepted: Boolean) {
        runCatching { LearnSwitch.record(LearnSwitch.isOn(store::meta), store, key, accepted, System.currentTimeMillis()) }
    }
    val state: StateFlow<HomeState> = _state

    // --- Speech bubble ---
    private var expiryJob: Job? = null

    private fun say(s: Say) {
        // Quiet holds unasked chatter. REPLY and PROMPT still come through. shortcut: only this gate for now, overlay lines and check-ins are slice G2.
        if (s.kind != Kind.REPLY && s.kind != Kind.PROMPT && com.ajstudio.pomodecklauncher.domain.Quiet.active(quietUntil, System.currentTimeMillis())) return
        // A line that is still typing is finished before an equal or lower one replaces it.
        val now = System.currentTimeMillis()
        val cur = speech.current(now)
        if (cur != null && s.kind.priority <= cur.kind.priority && !s.fromWait) {
            val left = cur.at + cur.typingMs() - now
            if (left > 0) { viewModelScope.launch { delay(left + 150); say(s.copy(at = System.currentTimeMillis(), fromWait = true)) }; return }
        }
        speech.say(s); publish()
        if (speakOn && s.kind == Kind.REPLY && s.text != THINKING) speaker?.speak(s.text)
    }

    private fun say(
        text: String, kind: Kind, buttons: List<SayButton> = emptyList(),
        mood: Mood = Mood.TALK, chip: String? = null, ttlMs: Long? = null,
    ) = say(Say(text, kind, System.currentTimeMillis(), buttons, mood, chip, ttlMs))

    private fun publish() {
        val now = System.currentTimeMillis()
        _state.value = _state.value.copy(say = speech.current(now))
        expiryJob?.cancel()
        speech.nextExpiry(now)?.let { at ->
            expiryJob = viewModelScope.launch { delay(at - now + 50); publish() }
        }
    }

    /** The user closed the bubble (tap outside, Back, or a "Not now" button). */
    fun dismiss() {
        speaker?.stop()
        // Hiding the bubble keeps the talk and any answer still on its way; only New clears it.
        if (_quick.value.open) _quick.value = QuickChat.close(_quick.value)
        if (_state.value.askOpen) _state.value = _state.value.copy(askOpen = false)
        _state.value.say?.let { s ->
            if (s.kind == Kind.REPLY) plan = null
            if (s.kind == Kind.NOTICE) insight?.let { learn(Learning.insightKey(it.kind), false); insight = null }
            if (s.kind == Kind.PROMPT && hauntOffer) learn(Learning.HAUNT_OFFER, false)
            if (s.kind == Kind.PROMPT) { hauntOffer = false; pendingAsk = null }
            speech.dismiss(s.kind)
        }
        publish()
    }

    /** A button in the bubble was pressed. */
    fun act(a: SayAction) {
        val app = { pkg: String -> _state.value.all.firstOrNull { it.component.packageName == pkg } }
        when (a) {
            is SayAction.OpenApp -> { dismiss(); app(a.pkg)?.let { openAnyway(it) } }
            is SayAction.Haunt -> {
                if (hauntOffer) learn(Learning.HAUNT_OFFER, true)
                hauntOffer = false
                dismiss(); app(a.pkg)?.let { setHaunted(it, true) }
            }
            is SayAction.Unhaunt -> { dismiss(); app(a.pkg)?.let { setHaunted(it, false) } }
            is SayAction.BringBack -> { dismiss(); app(a.pkg)?.let { bringBack(it) } }
            is SayAction.More -> app(a.pkg)?.let { showMore(it) }
            is SayAction.AppInfo -> { dismiss(); ctx.startActivity(com.ajstudio.pomodecklauncher.data.AppShortcuts.infoIntent(a.pkg)) }
            is SayAction.Uninstall -> { dismiss(); ctx.startActivity(Ghosts.uninstallIntent(a.pkg)) }
            is SayAction.Shortcut -> { dismiss(); com.ajstudio.pomodecklauncher.data.AppShortcuts.start(ctx, a.pkg, a.id) }
            is SayAction.LayToRest -> { dismiss(); ctx.startActivity(Ghosts.uninstallIntent(a.pkg)) }
            SayAction.TurnOnGhosts -> { dismiss(); ctx.startActivity(Ghosts.accessIntent(ctx)) }
            SayAction.DismissGhostOffer -> { Ghosts.dismissOffer(ctx); dismiss() }
            SayAction.HauntedHourOn -> { dismiss(); setHauntedHour(_state.value.hh.copy(enabled = true)) }
            SayAction.ConfirmPlan -> confirmPlan()
            SayAction.ApplyInsight -> applyInsight()
            SayAction.Dismiss -> dismiss()
            SayAction.AskHome -> { dismiss(); requestHome() }
            is SayAction.Hide -> { dismiss(); setHidden(a.key, true) }
            is SayAction.Unhide -> { dismiss(); setHidden(a.key, false) }
            SayAction.EditHome -> { dismiss(); setEditing(true) }
            SayAction.OpenFocus -> { dismiss(); onOpenFocus?.invoke() }
            SayAction.UndoLayout -> { dismiss(); undoLayout() }
            SayAction.SectionsUndo -> { dismiss(); setLook(com.ajstudio.pomodecklauncher.domain.Sections.undoIntro(_state.value.look)) }
            is SayAction.MoveSection -> showSectionChoices(a.pkg)
            is SayAction.MoveTo -> { dismiss(); moveToSection(a.pkg, a.section) }
            SayAction.ShowClock -> { dismiss(); setLook(_state.value.look.copy(showClock = true)) }
            is SayAction.AddHome -> { dismiss(); app(a.pkg)?.let { addToHome(it) } }
            is SayAction.RemoveHome -> { dismiss(); app(a.pkg)?.let { removeFromHome(it) } }
            SayAction.ApplyLayout -> applyLayout()
            SayAction.SendAsk -> { val q = pendingAsk; pendingAsk = null; dismiss(); if (q != null) sendAsk(q) }
            SayAction.KeepAsk -> dismiss()
            SayAction.AskNotifications -> { dismiss(); askNotifications() }
            SayAction.SkipNotifications -> { store.setMeta(TaskNotifier.DECLINED, "1"); dismiss() }
            SayAction.CloudSummaryOn -> {
                dismiss(); setCloudSummary(true)
                say(CloudSummary.TURNED_ON, Kind.REACTION, mood = Mood.HAPPY, ttlMs = 6_000)
            }
            SayAction.CloudSummaryNotNow -> { viewModelScope.launch(Dispatchers.IO) { store.setMeta(CloudSummary.OFFERED, "1") }; dismiss() }
            is SayAction.TaskDo -> { dismiss(); doStep(a.stepId, skip = false) }
            is SayAction.TaskSkip -> { dismiss(); doStep(a.stepId, skip = true) }
        }
    }

    // --- Apps ---
    private var loadingApps = false
    private var refreshAgain = false
    private var seedReady = false
    private var seedJob: Job? = null
    fun refreshApps() {
        if (loadingApps) return
        loadingApps = true
        viewModelScope.launch {
            // Cold start: the saved names and arrangement draw the grid before the phone's own app list returns.
            if (_state.value.all.isEmpty()) {
                val early = withContext(Dispatchers.Default) {
                    val saved = layouts.load()
                    val cached = com.ajstudio.pomodecklauncher.domain.StartupOrder.decodeCache(store.meta(APPS_CACHE_KEY)).mapNotNull { (label, key) ->
                        android.content.ComponentName.unflattenFromString(com.ajstudio.pomodecklauncher.domain.AppKey.flat(key))
                            ?.let { AppEntry(label, it, com.ajstudio.pomodecklauncher.domain.AppKey.work(key)) }
                    }
                    if (saved?.dock == null || cached.isEmpty()) null
                    else { val hide = layouts.hidden(); layouts.resolve(cached.filter { it.key !in hide }, emptyList()) to cached }
                }
                if (early != null && _state.value.all.isEmpty()) {
                    val (res, cached) = early
                    _state.value = _state.value.copy(apps = res.grid, all = cached, favMode = res.favs, dock = res.dock, essentials = res.essentials)
                    com.ajstudio.pomodecklauncher.data.Startup.grid(res.grid.size)
                    warmIcons(res.dock, res.grid)
                }
            }
            val every = withContext(Dispatchers.Default) { Apps.load(ctx) }
            var seeded = false
            val (r, ghosts, undo) = withContext(Dispatchers.Default) {
                val hide = layouts.hidden()
                val shown = every.filter { it.key !in hide }
                var res = layouts.resolve(shown, Apps.dock(ctx, shown))
                // First run after the update: favourites are page 1 and the dock exactly as they are. Once, never again.
                // shortcut: needs the page size, which the screen reports after it is laid out; until then the old pages show.
                val c = caps
                // A new phone waits for first-run setup, which chooses the favourites itself.
                if (!res.favs && c != null && seedReady && store.meta(FAV_SEEDED_KEY) != "1" && !com.ajstudio.pomodecklauncher.data.ObGate.pending(store)) {
                    val next = com.ajstudio.pomodecklauncher.data.Resolved(Reorder.pages(res.grid, c)[0], res.dock, res.essentials, favs = true)
                    layouts.commit(res, next)
                    store.setMeta(UNDO_LABEL_KEY, "Undo favourites home")
                    store.setMeta(FAV_SEEDED_KEY, "1")
                    res = next; seeded = true
                }
                Triple(res, Ghosts.find(ctx, every), layouts.undoAvailable())
            }
            rawGhosts = ghosts
            val hiddenNow = layouts.hidden()
            warmIcons(r.dock, r.grid)
            viewModelScope.launch(Dispatchers.IO) { store.setMeta(APPS_CACHE_KEY, com.ajstudio.pomodecklauncher.domain.StartupOrder.encodeCache(every.map { it.label to it.key })) }
            _state.value = _state.value.copy(hidden = hiddenNow, apps = r.grid, all = every, favMode = r.favs, dock = r.dock, essentials = r.essentials, undoAvailable = undo, undoLabel = if (undo) (store.meta(UNDO_LABEL_KEY) ?: com.ajstudio.pomodecklauncher.home.UndoLabel.GENERIC) else com.ajstudio.pomodecklauncher.home.UndoLabel.GENERIC, ghosts = ghostsShown())
            loadingApps = false
            com.ajstudio.pomodecklauncher.data.Startup.grid(r.grid.size)
            if (rebaseAfterRefresh) { rebaseAfterRefresh = false; if (_state.value.haunted.isNotEmpty()) saveBase(_state.value.apps) }
            maybeRoam()
            refreshPicks()
            // Not over the grid on the very first visit: the offer waits for the second time home is shown.
            if (onboarding) { publish() } else if (!seeded && com.ajstudio.pomodecklauncher.domain.HomePrompt.shouldAsk(com.ajstudio.pomodecklauncher.data.HomeRole.isHome(ctx), store.meta(com.ajstudio.pomodecklauncher.domain.HomePrompt.ASKED_KEY) == "1", homeVisits)) {
                store.setMeta(com.ajstudio.pomodecklauncher.domain.HomePrompt.ASKED_KEY, "1")
                say(
                    com.ajstudio.pomodecklauncher.domain.HomePrompt.LINE, Kind.NOTICE,
                    listOf(SayButton("Make it home", SayAction.AskHome, primary = true), SayButton("Not now", SayAction.Dismiss)),
                    mood = Mood.CALM,
                )
            } else if (hauntedStartLine()) {
                // said in hauntedStartLine
            } else if (com.ajstudio.pomodecklauncher.domain.HauntedHour.shouldOffer(_state.value.hh, store.meta(com.ajstudio.pomodecklauncher.domain.HauntedHour.K_OFFERED) == "1", java.time.Instant.now(), java.time.ZoneId.systemDefault())) {
                store.setMeta(com.ajstudio.pomodecklauncher.domain.HauntedHour.K_OFFERED, "1")
                say(
                    com.ajstudio.pomodecklauncher.domain.HauntedHour.OFFER_LINE, Kind.NOTICE,
                    listOf(SayButton("Turn on", SayAction.HauntedHourOn, primary = true), SayButton("Not now", SayAction.Dismiss)),
                    mood = Mood.SLEEPY,
                )
            } else if (homeVisits >= 2 && !Ghosts.hasAccess(ctx) && !Ghosts.offerDismissed(ctx) && _state.value.look.ghosts == GhostMode.FADE) {
                say(
                    "Want apps you stopped using to fade into ghosts? I'd need Usage access. It stays on this phone.",
                    Kind.NOTICE,
                    listOf(SayButton("Turn on", SayAction.TurnOnGhosts, primary = true), SayButton("Not now", SayAction.DismissGhostOffer)),
                    mood = Mood.CALM,
                )
            } else {
                if (insight == null) speech.dismiss(Kind.NOTICE)
                publish()
            }
            if (seeded) say(
                "All apps are one swipe down.", Kind.REACTION,
                listOf(SayButton("OK", SayAction.Dismiss, primary = true), SayButton("Show all apps on home", SayAction.UndoLayout)),
                mood = Mood.CALM,
            )
            if (refreshAgain) { refreshAgain = false; refreshApps() }
        }
    }

    fun launch(app: AppEntry) {
        // Local counts for search ranking. No Usage access, nothing leaves the phone.
        val counts = com.ajstudio.pomodecklauncher.domain.LaunchCounts.bump(_state.value.launches, app.key)
        _state.value = _state.value.copy(launches = counts)
        viewModelScope.launch(Dispatchers.IO) { store.setMeta(com.ajstudio.pomodecklauncher.domain.LaunchCounts.KEY, com.ajstudio.pomodecklauncher.domain.LaunchCounts.encode(counts)) }
        // During a focus round, an app on the waiting list stops for a moment first.
        val hold = com.ajstudio.pomodecklauncher.domain.Focus.gate(com.ajstudio.pomodecklauncher.focus.FocusStore.round.value, app.component.packageName, System.currentTimeMillis())
        if (hold is com.ajstudio.pomodecklauncher.domain.Focus.Gate.Wait && onFocusHold != null) { onFocusHold?.invoke(app); return }
        when (val r = com.ajstudio.pomodecklauncher.data.LimitCheck.check(ctx, app.component.packageName)) {
            is com.ajstudio.pomodecklauncher.domain.LimitGate.Result.Pause -> onPause?.invoke(app, r) ?: Apps.launch(ctx, app)
            com.ajstudio.pomodecklauncher.domain.LimitGate.Result.Allow -> Apps.launch(ctx, app)
        }
    }

    /** Set by MainActivity: the short focus stop for a waiting app. With none set the app simply opens. */
    var onFocusHold: ((AppEntry) -> Unit)? = null
    /** Set by MainActivity: opens the focus sheet (start, or the running round). */
    var onOpenFocus: (() -> Unit)? = null

    /** The 5 minute pass from the focus stop: this app opens freely for 5 minutes. */
    fun focusPass(app: AppEntry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.focus.FocusStore.pass(ctx, app.component.packageName) }
            Apps.launch(ctx, app)
        }
    }

    fun startFocus(minutes: Int, waiting: Set<String>) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            com.ajstudio.pomodecklauncher.focus.FocusStore.saveList(ctx, waiting)
            com.ajstudio.pomodecklauncher.focus.FocusStore.start(ctx, minutes, waiting)
        }
        quietUntil = withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY)) }
        refreshQuickMenu()
        say("$minutes minutes. I will stay quiet.", Kind.REPLY, ttlMs = 4_000)
    }

    fun endFocus() = viewModelScope.launch {
        withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.focus.FocusStore.end(ctx, early = true) }
        quietUntil = withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY)) }
        refreshQuickMenu()
        say(com.ajstudio.pomodecklauncher.domain.FocusCopy.ENDED_EARLY, Kind.REPLY, ttlMs = 4_000)
    }

    fun extendFocus() = viewModelScope.launch {
        withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.focus.FocusStore.extend(ctx) }
        refreshQuickMenu()
    }

    /** Back on home: close a round that ran out while away, and say so once. */
    fun settleFocus() = viewModelScope.launch {
        val done = withContext(Dispatchers.IO) {
            // Timers keep counting in their own service; start it again if the phone stopped it.
            if (com.ajstudio.pomodecklauncher.focus.PomoTimers.load(ctx).isNotEmpty()) com.ajstudio.pomodecklauncher.focus.TimerService.start(ctx)
            com.ajstudio.pomodecklauncher.focus.FocusStore.settle(ctx)
        }
        refreshQuickMenu()
        if (done != null) say(com.ajstudio.pomodecklauncher.domain.FocusCopy.doneLine(done), Kind.REACTION,
            listOf(SayButton(com.ajstudio.pomodecklauncher.domain.FocusCopy.ANOTHER, SayAction.OpenFocus, primary = true),
                SayButton(com.ajstudio.pomodecklauncher.domain.FocusCopy.BREAK, SayAction.Dismiss)), mood = Mood.HAPPY)
    }

    /** Set by MainActivity to show the pause screen. With none set the app simply opens. */
    var onPause: ((AppEntry, com.ajstudio.pomodecklauncher.domain.LimitGate.Result.Pause) -> Unit)? = null

    /** Set by MainActivity: shows the full chat. Tapping Pomo opens it. */
    var onOpenChat: (() -> Unit)? = null

    /** The chat may have changed the goal. */
    fun reloadGoal() { _state.value = _state.value.copy(goal = store.goal()) }

    /** The chat's agent changed settings, hidden apps, limits or the layout in the store: re-read what the home screen shows and redraw. */
    fun reloadFromStore() {
        viewModelScope.launch {
            val (look, secs, haunted) = withContext(Dispatchers.IO) {
                Triple(LookPrefs.from(store::meta), com.ajstudio.pomodecklauncher.domain.Sections.decode(store.meta(com.ajstudio.pomodecklauncher.domain.Sections.KEY)), store.haunted())
            }
            _state.value = _state.value.copy(look = look, sections = secs, haunted = haunted, goal = store.goal(),
                ghosts = if (look.ghosts == GhostMode.FADE) rawGhosts else emptyMap())
            if (loadingApps) refreshAgain = true else refreshApps()
        }
    }

    // --- Search (swipe down, or tap Pomo) ---
    private fun refreshPicks() {
        viewModelScope.launch {
            val s = _state.value
            val picks = withContext(Dispatchers.IO) {
                runCatching {
                    val now = System.currentTimeMillis()
                    val sessions = com.ajstudio.pomodecklauncher.domain.Sessionizer.build(store.events(now - 14 * 86_400_000L, now), now)
                    val skip = s.haunted + s.ghosts.keys + s.dock.map { it.component.packageName } + ctx.packageName
                    val installed = s.all.map { it.component.packageName }.toSet()
                    com.ajstudio.pomodecklauncher.domain.Finder.picks(
                        sessions.filter { it.pkg in installed }, java.time.ZoneId.systemDefault(),
                        Calendar.getInstance().get(Calendar.HOUR_OF_DAY), skip,
                    )
                }.getOrDefault(emptyList())
            }
            _state.value = _state.value.copy(picks = picks)
        }
    }

    /** What Pomo would do with the typed words, shown as the top row while typing. */
    fun preview(q: String): Plan? =
        if (q.trim().length < 3) null else LocalParser.parse(q, _state.value.all)

    /** The user tapped Pomo's row in search: do it now, no second confirm. */
    fun runPlan(p: Plan) { plan = p; confirmPlan() }

    private var lastLineAt = 0L
    private var homeVisits = 0

    /** Deck: Replay intro. Set by the activity. */
    var onReplayIntro: (() -> Unit)? = null

    /** First-run setup is on screen: no offers or greeting land under it. Set by the activity. */
    @Volatile var onboarding = false

    /**
     * Setup screen 9: put exactly [pkgs] (package names) on home as the favourites, keeping the dock. One Undo for the day.
     * Returns true when the home changed. Nothing is written when the choice equals what home already shows.
     */
    suspend fun applyOnboardingHome(pkgs: List<String>): Boolean {
        val s = _state.value
        val byPkg = s.all.filter { it.work == null }.associateBy { it.component.packageName }
        val dockPk = s.dock.map { it.component.packageName }.toSet()
        val grid = pkgs.distinct().filter { it !in dockPk }.mapNotNull { byPkg[it] }
        if (s.favMode && grid == s.apps) return false
        val before = com.ajstudio.pomodecklauncher.data.Resolved(s.apps, s.dock, s.essentials, s.favMode)
        withContext(Dispatchers.IO) {
            layouts.commit(before, com.ajstudio.pomodecklauncher.data.Resolved(grid, s.dock, s.essentials, true))
            store.setMeta(UNDO_LABEL_KEY, com.ajstudio.pomodecklauncher.domain.OnboardingCopy.UNDO_LABEL)
            store.setMeta(FAV_SEEDED_KEY, "1")
        }
        _state.value = _state.value.copy(apps = grid, favMode = true, undoAvailable = true, undoLabel = com.ajstudio.pomodecklauncher.domain.OnboardingCopy.UNDO_LABEL)
        return true
    }

    /** Pomo's first line on the new home, with Undo when the favourites changed. [text] is null when no line was written. */
    fun onboardingHomeLine(text: String?, undo: Boolean, chip: String?) {
        val line = text ?: return
        say(line, Kind.REACTION, if (undo) listOf(SayButton("Undo", SayAction.UndoLayout)) else emptyList(), mood = Mood.HAPPY, chip = chip, ttlMs = UNDO_LINE_MS)
    }

    /** A short Pomo line from setup (the checklist is done, or a nudge). */
    fun onboardingSay(text: String) = say(text, Kind.REACTION, mood = Mood.HAPPY, ttlMs = 6_000)

    /** Setup finished or was skipped: the home reloads so a phone that skipped it gets the usual favourites seed. */
    fun onboardingEnded() { refreshApps() }

    /** The Pomo name from setup, or the default. */
    fun pomoName(): String = store.meta(com.ajstudio.pomodecklauncher.domain.Onboarding.NAME) ?: com.ajstudio.pomodecklauncher.domain.Onboarding.DEFAULT_NAME

    fun setPomoName(raw: String) {
        val n = com.ajstudio.pomodecklauncher.domain.Onboarding.cleanName(raw)
        viewModelScope.launch(Dispatchers.IO) { store.setMeta(com.ajstudio.pomodecklauncher.domain.Onboarding.NAME, n) }
    }

    /** The first time Sections is on: one plain line, with Undo that brings Grid back. Once. */
    private fun sectionsIntro() {
        val s = _state.value
        if (!com.ajstudio.pomodecklauncher.domain.Sections.shouldIntro(s.look.layout, store.meta(com.ajstudio.pomodecklauncher.domain.Sections.SEEN_KEY) == "1", s.favMode)) return
        store.setMeta(com.ajstudio.pomodecklauncher.domain.Sections.SEEN_KEY, "1")
        say(com.ajstudio.pomodecklauncher.domain.Sections.INTRO_LINE, Kind.NOTICE, listOf(SayButton("Undo", SayAction.SectionsUndo)), mood = Mood.CALM, ttlMs = 12_000)
    }

    fun onHomeShown() {
        homeVisits++
        refreshUsage()
        overlayCheck()
        val now = System.currentTimeMillis()
        viewModelScope.launch { checkHelpers() }
        runTasks()
        runAgents() // AgentRunner throttles itself
        if (onboarding) return
        sectionsIntro()
        offerCloudSummary()
        sayQueuedCheckin()
        if (now - lastLineAt < 30 * 60_000) return
        lastLineAt = now
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val goal = _state.value.goal
        val mood = if (hour >= 22 || hour < 5) Mood.SLEEPY else Mood.CALM
        // Nothing is said until the AI writes a line. No model and no cloud means a quiet bubble, never a canned sentence.
        viewModelScope.launch {
            val line = LiveAi.line(ctx, LineKind.GREETING) ?: return@launch
            say(line.text, Kind.IDLE, mood = mood, chip = line.lane.chip, ttlMs = 9_000)
        }
    }

    /**
     * A prompt with buttons. [base] is plain function text and shows at once; Pomo's live line replaces it if one
     * arrives while this prompt is still the one on screen. The buttons never wait for the model.
     */
    private fun livePrompt(
        kind: LineKind, base: String, buttons: List<SayButton>, mood: Mood, pkg: String, label: String,
        extra: Map<String, String> = emptyMap(), fills: Map<String, String> = emptyMap(),
    ) {
        say(base, Kind.PROMPT, buttons, mood = mood)
        viewModelScope.launch {
            val line = LiveAi.line(ctx, kind, mapOf("label" to label) + extra, target = pkg, asked = true, fills = fills, pkg = pkg) {
                speech.current(System.currentTimeMillis())?.let { it.kind == Kind.PROMPT && it.buttons == buttons } == true
            } ?: return@launch
            say(Say(line.text, Kind.PROMPT, System.currentTimeMillis(), buttons, mood, line.lane.chip, null, fromWait = true))
        }
    }

    /** A short reaction. Silent unless the AI writes a line within [maxWaitMs]; a late line is dropped. */
    private fun liveReaction(
        kind: LineKind, pkg: String, label: String, mood: Mood, ttlMs: Long, maxWaitMs: Long,
        extra: Map<String, String> = emptyMap(), tapWord: String = "", fallback: String? = null,
    ) {
        val started = System.currentTimeMillis()
        if (fallback != null) say(fallback, Kind.REACTION, mood = mood, ttlMs = ttlMs)
        viewModelScope.launch {
            val line = LiveAi.line(ctx, kind, mapOf("label" to label) + extra, target = pkg, tapWord = tapWord, fills = mapOf("{app}" to label), pkg = pkg) {
                System.currentTimeMillis() - started < maxWaitMs
            } ?: return@launch
            say(Say(line.text, Kind.REACTION, System.currentTimeMillis(), emptyList(), mood, line.lane.chip, ttlMs, fromWait = true))
        }
    }

    /** A typed question waiting for the person to choose Send or Keep it here. Cleared by any other answer. */
    private var pendingAsk: String? = null

    /** Tap on Pomo (or the Ask Pomo button): the bubble opens with its ask field. The only place to chat. */
    fun openAsk() {
        if (quickAsker != null) { _quick.value = QuickChat.open(_quick.value); return }
        val open = onOpenChat
        if (open != null) open() else _state.value = _state.value.copy(askOpen = true)
    }

    // --- Quick chat inside the bubble ---
    private val _quick = MutableStateFlow(QuickChatState())
    val quick: StateFlow<QuickChatState> = _quick
    private var quickJob: Job? = null

    /** Set by MainActivity: the chat's quick ask (local parser, on-device model, consent before cloud). Answers go to the day's quick thread. */
    var quickAsker: ((String, (Long, com.ajstudio.pomodecklauncher.chat.UiMessage?) -> Unit) -> Unit)? = null
    /** Set by MainActivity: open the full chat on this thread. */
    var onOpenThread: ((Long) -> Unit)? = null
    /** Set by MainActivity: start the widget draw flow with the person's words. */
    var onStartWidget: ((String) -> Unit)? = null

    /** A question typed in the bubble. Widget asks are read by rules here; everything else goes to the chat's lanes. */
    /** A picture, screenshot or document for the next message. */
    fun quickAttach(f: com.ajstudio.pomodecklauncher.domain.QuickFile) { _quick.value = QuickChat.attach(_quick.value, f) }
    fun quickDetach() { _quick.value = QuickChat.detach(_quick.value) }
    /** "New" in the bubble: a fresh talk. */
    fun quickNew() { quickJob?.cancel(); _quick.value = QuickChat.newChat(_quick.value) }

    /** Set by MainActivity: hands the file of the next quick ask to the chat, which sends it to the cloud with the words. */
    var quickFile: ((com.ajstudio.pomodecklauncher.domain.QuickFile?) -> Unit)? = null

    fun quickSend(text: String) {
        val t = text.trim()
        val s = _quick.value
        if ((t.isEmpty() && s.file == null) || s.busy || !s.open) return
        if (s.file == null && QuickChat.isWidgetAsk(t)) { _quick.value = QuickChat.local(s, t, QuickChat.widgetAnswer(t), t); return }
        val ask = quickAsker ?: return
        quickFile?.invoke(s.file)
        _quick.value = QuickChat.send(s, t)
        val question = _quick.value.turns.last().question
        val mark = _quick.value.nextId
        quickJob?.cancel()
        // Never a stuck "Thinking": if nothing comes back in time, say so and free the bubble.
        quickJob = viewModelScope.launch {
            delay(QuickChat.GIVE_UP_MS)
            if (_quick.value.busy && _quick.value.nextId == mark) _quick.value = QuickChat.fail(_quick.value)
        }
        ask(question) { tid, last ->
            if (_quick.value.nextId != mark) return@ask
            quickJob?.cancel()
            _quick.value = if (last == null) QuickChat.fail(_quick.value) else QuickChat.reply(_quick.value, tid, last.id, last.text)
        }
    }

    fun quickAct(a: QuickAct) {
        val words = _quick.value.widgetText
        when (a) {
            QuickAct.CLOSE -> dismiss()
            QuickAct.DRAW_WIDGET -> { dismiss(); setEditing(true); onStartWidget?.invoke(words.orEmpty()) }
        }
    }

    /** "Open full chat": the thread that holds this exchange. Only ever by this button. */
    fun quickOpenFull() {
        val tid = QuickChat.threadForFullChat(_quick.value)
        dismiss()
        val open = onOpenThread
        if (tid != null && open != null) open(tid) else onOpenChat?.invoke()
    }

    /** Typed into Pomo's bubble: first understood on the phone by rules (instant), else sent to the model. */
    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        _state.value = _state.value.copy(askOpen = false)
        if (digestText != null && com.ajstudio.pomodecklauncher.domain.NotifCopy.asksForDigest(t) && store.meta(com.ajstudio.pomodecklauncher.domain.NotifRules.KEY_ON) == "1") { sayDigest(); return }
        LocalParser.parse(t, _state.value.all)?.let { p ->
            plan = p
            val words = if (p.detail.isBlank()) p.title else "${p.title}. ${p.detail}"
            say(words, Kind.REPLY, listOf(SayButton(p.button, SayAction.ConfirmPlan, primary = true), SayButton("Cancel", SayAction.Dismiss)),
                chip = Source.LOCAL.label())
            return
        }
        plan = null
        _state.value = _state.value.copy(asking = true)
        say(THINKING, Kind.REPLY, mood = Mood.TALK)
        viewModelScope.launch {
            // First only the phone: the typed words stay here (notes and facts may be used, they never leave).
            val local = withContext(Dispatchers.IO) { Recall.pick(store.all(), t, Route.ON_DEVICE_ONLY) }
            val reply = HybridAi.askOnDevice(Pomo.askPrompt(t, local, pomoName()))
            _state.value = _state.value.copy(asking = false)
            when (AskConsent.decide(onDeviceAvailable = reply.error == null, choice = null)) {
                AskConsent.Decision.ANSWER_ON_DEVICE ->
                    say(reply.text, Kind.REPLY, listOf(SayButton("Thanks", SayAction.Dismiss)), mood = Mood.HAPPY, chip = reply.source.label())
                else -> if (reply.unavailable) {
                    // No model on this phone. Ask each time; "Send" sends just this question plus the goal.
                    pendingAsk = t
                    say(Warm.ASK_CLOUD, Kind.PROMPT,
                        listOf(SayButton("Send", SayAction.SendAsk, primary = true), SayButton("Keep it here", SayAction.KeepAsk)),
                        mood = Mood.CALM)
                } else say(reply.error ?: Warm.CANT_REACH, Kind.REPLY, listOf(SayButton("Thanks", SayAction.Dismiss)),
                    mood = if (reply.device == com.ajstudio.pomodecklauncher.ai.OnDevice.Downloading || reply.device == com.ajstudio.pomodecklauncher.ai.OnDevice.Busy) Mood.CALM else Mood.CONCERNED)
            }
        }
    }

    /** Set by the activity: the notification note as plain words, written on the phone. Null until it is wired. */
    var digestText: (suspend (List<AppEntry>) -> String)? = null

    /** Pomo tells the person what came in. The text comes from the on-phone digest and never touches the cloud. */
    fun sayDigest() {
        val make = digestText ?: return
        say(THINKING, Kind.REPLY, mood = Mood.TALK)
        viewModelScope.launch {
            val words = make(_state.value.all)
            say(words, Kind.REPLY, listOf(SayButton("Thanks", SayAction.Dismiss)), mood = Mood.CALM, ttlMs = 30_000)
        }
    }

    /** The clock was long-pressed. It is hidden, and the bubble offers Undo for a few seconds. */
    fun hideClock(clock: Boolean = true) {
        val look = _state.value.look
        if (clock) setLook(look.copy(showClock = false)) else setLook(look.copy(showDate = false))
        if (clock) say(com.ajstudio.pomodecklauncher.domain.ClockBlock.HIDE_LINE, Kind.REACTION,
            listOf(SayButton(com.ajstudio.pomodecklauncher.domain.ClockBlock.UNDO, SayAction.ShowClock, primary = true), SayButton("OK", SayAction.Dismiss)),
            mood = Mood.CALM, ttlMs = UNDO_LINE_MS)
    }

    /** The person tapped Send: this one question goes to the model with the goal text and nothing else. */
    private fun sendAsk(q: String) {
        _state.value = _state.value.copy(asking = true)
        say(THINKING, Kind.REPLY, mood = Mood.TALK)
        viewModelScope.launch {
            val reply = HybridAi.ask(Pomo.askPrompt(q, cloudMemory(q), usage = LiveAi.cloudUsage(ctx)))
            _state.value = _state.value.copy(asking = false)
            say(reply.error ?: reply.text, Kind.REPLY, listOf(SayButton("Thanks", SayAction.Dismiss)),
                mood = if (reply.error != null) Mood.CONCERNED else Mood.HAPPY, chip = reply.source.label())
        }
    }

    private fun confirmPlan() {
        val p = plan ?: return dismiss()
        plan = null
        speech.dismiss(Kind.REPLY)
        when (val a = p.action) {
            is Action.Note -> {
                Memory.addNote(ctx, a.text)
                say("Saved. That's ${Memory.noteCount(ctx)} notes so far.", Kind.REACTION, mood = Mood.HAPPY, ttlMs = 4_000)
            }
            is Action.Remember -> {
                store.add(MemKind.FACT, a.text, System.currentTimeMillis())
                say("I'll remember that.", Kind.REACTION, mood = Mood.HAPPY, ttlMs = 4_000)
            }
            is Action.Forget -> {
                val n = store.forget(a.query)
                _state.value = _state.value.copy(goal = store.goal())
                say(if (n == 0) "I don't have anything like that." else "Forgotten. That was $n ${if (n == 1) "thing" else "things"}.",
                    Kind.REACTION, mood = Mood.CALM, ttlMs = 4_000)
            }
            is Action.SetGoal -> {
                Memory.setGoal(ctx, a.goal)
                _state.value = _state.value.copy(goal = a.goal)
                say("Got it: ${a.goal}. I'll keep it in mind.", Kind.REACTION, mood = Mood.HAPPY, ttlMs = 5_000)
            }
            is Action.StartTask -> startTask(a.goal)
            is Action.MoveApp -> moveApp(a)
            else -> { publish(); ActionRunner.run(ctx, a) }
        }
    }

    // --- Long-press: Pomo asks what to do with an app ---
    fun longPress(app: AppEntry, fromSearch: Boolean = false) {
        val pkg = app.component.packageName
        hauntOffer = false
        val s = _state.value
        val home = if (!s.favMode) null
            else if (app in s.apps || app in s.dock) SayButton("Remove from home", SayAction.RemoveHome(pkg))
            else SayButton("Add to home", SayAction.AddHome(pkg))
        // Edit home is for the home screen; in search the home button replaces it.
        val edit = if (fromSearch) null else SayButton("Edit home", SayAction.EditHome)
        val more = SayButton("More", SayAction.More(pkg))
        val sec = if (!fromSearch && sectionIndexOf(pkg) >= 0) SayButton("Move to section", SayAction.MoveSection(pkg)) else null
        when {
            pkg in _state.value.ghosts -> livePrompt(
                LineKind.GHOST, HauntBase.ghost(app.label),
                listOf(SayButton("Bring back", SayAction.BringBack(pkg), primary = true),
                    SayButton("Lay to rest", SayAction.LayToRest(pkg)), SayButton("Leave it", SayAction.Dismiss)) + listOfNotNull(home, edit, sec, more),
                Mood.SPOOKY, pkg, app.label, Ghosts.facts(app.label, _state.value.ghosts[pkg] ?: 0L),
            )
            pkg in _state.value.haunted -> livePrompt(
                LineKind.HAUNT_HAUNTED, HauntBase.haunted(app.label),
                listOf(SayButton("Open now", SayAction.OpenApp(pkg), primary = true),
                    SayButton("Stop haunting", SayAction.Unhaunt(pkg)), SayButton("Cancel", SayAction.Dismiss)) + listOfNotNull(home, edit, sec, more),
                Mood.SPOOKY, pkg, app.label, fills = mapOf("{app}" to app.label),
            )
            else -> {
                hauntOffer = true
                livePrompt(
                    LineKind.HAUNT_OFFER, HauntBase.offer(app.label),
                    listOf(SayButton("Haunt it", SayAction.Haunt(pkg), primary = true), SayButton("Cancel", SayAction.Dismiss)) + listOfNotNull(home, edit, sec, more),
                    Mood.SPOOKY, pkg, app.label, fills = mapOf("{app}" to app.label),
                )
            }
        }
    }

    /** Long-press, "More": the app's own shortcuts, App info and Uninstall. Plain buttons, the person decides. */
    private fun showMore(app: AppEntry) {
        val pkg = app.component.packageName
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                com.ajstudio.pomodecklauncher.domain.AppMenu.items(
                    com.ajstudio.pomodecklauncher.data.AppShortcuts.isSystem(ctx, pkg),
                    com.ajstudio.pomodecklauncher.data.AppShortcuts.list(ctx, pkg))
            }
            val buttons = items.map {
                when (it) {
                    is com.ajstudio.pomodecklauncher.domain.AppMenu.Item.Shortcut -> SayButton(it.ref.label, SayAction.Shortcut(pkg, it.ref.id))
                    com.ajstudio.pomodecklauncher.domain.AppMenu.Item.Info -> SayButton("App info", SayAction.AppInfo(pkg))
                    com.ajstudio.pomodecklauncher.domain.AppMenu.Item.Uninstall -> SayButton("Uninstall", SayAction.Uninstall(pkg))
                }
            } + SayButton("Hide", SayAction.Hide(app.key)) + SayButton("Back", SayAction.Dismiss)
            say("${app.label}: what would you like?", Kind.PROMPT, buttons, mood = Mood.CALM)
        }
    }

    // --- Home app, hide, icons, backup (L2) ---
    /** Set by the activity: shows Android's own "make this your home app" screen. */
    var onRequestHome: (() -> Unit)? = null
    fun requestHome() { onRequestHome?.invoke() }

    /** Set by the activity: the system file picker for saving or restoring a layout file. */
    /** The last Save or Restore result, shown under the backup buttons in the Deck and cleared there after a while. */
    val backupNote = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    var onPickExport: (() -> Unit)? = null
    var onPickImport: (() -> Unit)? = null

    /** Dock first, then page one, so the icons that show first are ready first. */
    private fun warmIcons(dock: List<AppEntry>, grid: List<AppEntry>) {
        val order = com.ajstudio.pomodecklauncher.domain.StartupOrder.order(dock, grid, caps?.first ?: 16)
        val original = _state.value.look.icons == com.ajstudio.pomodecklauncher.domain.IconStyle.ORIGINAL
        viewModelScope.launch(Dispatchers.IO) { Apps.warm(ctx, order, 0xFFE8EAED.toInt(), original) }
    }

    /** Hide or show one app. It never leaves the Deck list, so there is always a way back. */
    private fun setHidden(key: String, on: Boolean) {
        val next = if (on) _state.value.hidden + key else _state.value.hidden - key
        val label = _state.value.all.firstOrNull { it.key == key }?.label ?: "The app"
        viewModelScope.launch {
            withContext(Dispatchers.IO) { layouts.setHidden(next) }
            _state.value = _state.value.copy(hidden = next)
            if (loadingApps) refreshAgain = true else refreshApps()
            say(
                if (on) "$label is hidden. It is listed in Deck, under Look, with Unhide." else "$label is back.",
                Kind.REACTION, if (on) listOf(SayButton("Undo", SayAction.Unhide(key), primary = true), SayButton("OK", SayAction.Dismiss)) else emptyList(),
                mood = Mood.CALM, ttlMs = if (on) UNDO_LINE_MS else 4_000,
            )
        }
    }

    fun unhide(key: String) = setHidden(key, false)

    /** Save the layout to the file the person picked. Layout names, look and drawn widgets only. */
    fun exportTo(uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val s = _state.value
                    val widgets = (store as com.ajstudio.pomodecklauncher.widget.WidgetStore).widgets()
                        .filter { it.state == com.ajstudio.pomodecklauncher.widget.WidgetRec.PLACED && com.ajstudio.pomodecklauncher.domain.LayoutBackup.widgetSafe(it.spec) }
                        .map { com.ajstudio.pomodecklauncher.domain.BackupWidget(it.id, it.name, it.spec, it.page, it.cells.x, it.cells.y, it.cells.w, it.cells.h, it.frame) }
                    val text = com.ajstudio.pomodecklauncher.domain.LayoutBackup(
                        s.favMode, s.apps.map { it.key }, s.dock.map { it.key }, s.essentials, s.hidden.sorted(), s.look.toMap(), widgets,
                    ).toJson()
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }.isSuccess
            }
            val line = if (ok) "Saved. The file holds your layout and look, no usage, chats or keys." else "I could not save that file."
            backupNote.value = line
            say(line, Kind.REACTION, mood = Mood.CALM, ttlMs = 6_000)
        }
    }

    /** Restore from a file. The file is read and checked whole first; if anything is wrong nothing changes. Undo takes back the arrangement. */
    fun importFrom(uri: android.net.Uri) {
        viewModelScope.launch {
            val line = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { r ->
                        val buf = CharArray(com.ajstudio.pomodecklauncher.domain.LayoutBackup.MAX_BYTES + 1)
                        val n = r.read(buf); if (n <= 0) "" else String(buf, 0, n)
                    }
                    when (val p = com.ajstudio.pomodecklauncher.domain.LayoutBackup.parse(text)) {
                        is com.ajstudio.pomodecklauncher.domain.LayoutBackup.Parsed.Bad -> p.why + " Nothing was changed."
                        is com.ajstudio.pomodecklauncher.domain.LayoutBackup.Parsed.Ok -> { applyBackup(p.backup); "Restored. Undo is in edit home for 24 hours." }
                    }
                }.getOrElse { "I could not read that file. Nothing was changed." }
            }
            onDataCleared?.invoke() // the widget pages reload
            refreshApps()
            backupNote.value = line
            say(line, Kind.REACTION, mood = Mood.CALM, ttlMs = 7_000)
        }
    }

    /** Everything is worked out first, then written. Apps that are not installed here are skipped. */
    private fun applyBackup(b: com.ajstudio.pomodecklauncher.domain.LayoutBackup) {
        val s = _state.value
        val byKey = s.all.associateBy { it.key }
        val hide = b.hidden.toSet()
        val dock = b.dock.mapNotNull { byKey[it] }.filter { it.key !in hide }.distinct().take(com.ajstudio.pomodecklauncher.data.Layout.MAX_DOCK)
        val placed = dock.toMutableSet()
        val grid = ArrayList<AppEntry>()
        b.grid.mapNotNull { byKey[it] }.filter { it.key !in hide }.forEach { if (placed.add(it)) grid.add(it) }
        if (!b.favs) s.all.filter { it.key !in hide && it !in placed }.forEach { grid.add(it) }
        val before = com.ajstudio.pomodecklauncher.data.Resolved(s.apps, s.dock, s.essentials, s.favMode)
        val next = com.ajstudio.pomodecklauncher.data.Resolved(grid, dock, b.essentials, b.favs)
        val existing = (store as com.ajstudio.pomodecklauncher.widget.WidgetStore).widgets(includeDeleted = true)
        val now = System.currentTimeMillis()
        val newWidgets = b.widgets.filter { w -> existing.none { it.id == w.id } && com.ajstudio.pomodecklauncher.widget.WidgetValidator.validate(w.spec).ok }.mapNotNull { w ->
            val c = com.ajstudio.pomodecklauncher.widget.WidgetGrid.clamp(com.ajstudio.pomodecklauncher.widget.Cells(w.x, w.y, w.w, w.h), 5)
            // Never on top of a widget that is already there.
            if (existing.any { it.state == com.ajstudio.pomodecklauncher.widget.WidgetRec.PLACED && it.deletedAt == 0L && it.page == w.page && com.ajstudio.pomodecklauncher.widget.WidgetGrid.overlaps(it.cells, c) }) null
            else com.ajstudio.pomodecklauncher.widget.WidgetRec(w.id, w.name, w.spec, 1, com.ajstudio.pomodecklauncher.widget.WidgetRec.PLACED, "backup", w.page, c, w.frame, created = now, updated = now)
        }
        layouts.commit(before, next)
        store.setMeta(UNDO_LABEL_KEY, "Undo restore")
        layouts.setHidden(hide)
        b.look.forEach { (k, v) -> store.setMeta(k, v) }
        newWidgets.forEach { (store as com.ajstudio.pomodecklauncher.widget.WidgetStore).saveWidget(it) }
        _state.value = _state.value.copy(hidden = hide, look = LookPrefs.from(store::meta))
    }
    // --- Edit home (see home/EditMode.kt) ---
    fun setEditing(on: Boolean) {
        if (on) pendingHop = null
        _state.value = _state.value.copy(editing = on, hop = if (on) null else _state.value.hop)
    }

    /** A drop or a button change in edit mode: show it now, save it, and keep the old arrangement for Undo. */
    fun commitLayout(grid: List<AppEntry>, dock: List<AppEntry>, essentials: List<com.ajstudio.pomodecklauncher.data.Essential>, sectionUndo: String = "") {
        val s = _state.value
        val before = com.ajstudio.pomodecklauncher.data.Resolved(s.apps, s.dock, s.essentials, s.favMode)
        val label = com.ajstudio.pomodecklauncher.home.UndoLabel.of(
            s.apps.map { it.label }, s.dock.map { it.label }, s.essentials, grid.map { it.label }, dock.map { it.label }, essentials)
        _state.value = s.copy(apps = grid, dock = dock, essentials = essentials, undoAvailable = true, undoLabel = label)
        // The person's edit wins: while apps are haunted, Stop haunting restores to this arrangement, not the older one.
        if (s.haunted.isNotEmpty()) saveBase(grid)
        viewModelScope.launch(Dispatchers.IO) {
            layouts.commit(before, com.ajstudio.pomodecklauncher.data.Resolved(grid, dock, essentials, s.favMode))
            store.setMeta(UNDO_LABEL_KEY, label)
            store.setMeta(SEC_UNDO_KEY, sectionUndo)
        }
    }

    /** A typed "move X to ..." that the person confirmed. Same store and Undo as a drag. */
    private fun moveApp(a: Action.MoveApp) {
        val s = _state.value
        val c = caps ?: com.ajstudio.pomodecklauncher.home.Reorder.Caps(s.look.columns * 3, s.look.columns * 5)
        val next = com.ajstudio.pomodecklauncher.home.Reorder.place(
            com.ajstudio.pomodecklauncher.home.Reorder.Arrangement(s.apps, s.dock), a.app, a.spot, c) { it.label }
        when {
            next == null -> say(
                if (a.spot is com.ajstudio.pomodecklauncher.home.Reorder.Spot.Dock) "The dock holds five apps. Move one out first?"
                else "I couldn't find a place for ${a.app.label} there.",
                Kind.REACTION, mood = Mood.CONCERNED, ttlMs = 5_000)
            next.grid == s.apps && next.dock == s.dock -> say("${a.app.label} is already there.", Kind.REACTION, mood = Mood.CALM, ttlMs = 4_000)
            else -> {
                commitLayout(next.grid, next.dock, s.essentials)
                say("Moved ${a.app.label}. To put it back, long-press empty space and press Undo.",
                    Kind.REACTION, mood = Mood.HAPPY, ttlMs = 6_000)
            }
        }
    }

    /** Search: put an app on home. It goes at the end of the favourites; Undo takes it back. */
    fun addToHome(app: AppEntry) {
        val s = _state.value
        if (!s.favMode || app in s.apps || app in s.dock) return
        commitLayout(s.apps + app, s.dock, s.essentials)
        say("${app.label} is on your home screen now.", Kind.REACTION,
            listOf(SayButton("Undo", SayAction.UndoLayout)), mood = Mood.HAPPY, ttlMs = UNDO_LINE_MS)
    }

    /** Take an app off home. It stays in search and in all apps. */
    fun removeFromHome(app: AppEntry) {
        val s = _state.value
        if (!s.favMode || (app !in s.apps && app !in s.dock)) return
        commitLayout(s.apps - app, s.dock - app, s.essentials)
        say("${app.label} is off home. It is still in search.", Kind.REACTION,
            listOf(SayButton("Undo", SayAction.UndoLayout)), mood = Mood.CALM, ttlMs = UNDO_LINE_MS)
    }

    // --- Sections layout (page one) ---
    /** The sections as shown: saved names and sizes fitted to the apps that page one holds right now. */
    private fun sectionsNow(): List<com.ajstudio.pomodecklauncher.domain.Sec> {
        val s = _state.value
        if (!com.ajstudio.pomodecklauncher.home.sectionsOn(s.look, s.favMode)) return emptyList()
        val first = caps?.first ?: com.ajstudio.pomodecklauncher.domain.Sections.clampCap(s.look.sectionCap)
        // Sections grow, so they hold at least what they already hold. No section is taller than a page (see secMax).
        return com.ajstudio.pomodecklauncher.domain.Sections.fit(s.sections, minOf(maxOf(first, s.sections.sumOf { it.size }), s.apps.size), secMax())
    }

    /** The most apps one section holds: what fits on a page without the clock. No limit before the first measure. */
    private fun secMax() = caps?.secMax?.takeIf { it > 0 } ?: Int.MAX_VALUE

    private fun fullLine(k: String) = "$k is full. A section holds ${secMax()} apps, as many as fit on a page."

    private fun sectionIndexOf(pkg: String): Int {
        val i = _state.value.apps.indexOfFirst { it.component.packageName == pkg }
        return if (i < 0) -1 else com.ajstudio.pomodecklauncher.domain.Sections.placeOf(sectionsNow(), i)?.first ?: -1
    }

    private fun saveSections(secs: List<com.ajstudio.pomodecklauncher.domain.Sec>) {
        _state.value = _state.value.copy(sections = secs)
        viewModelScope.launch(Dispatchers.IO) { store.setMeta(com.ajstudio.pomodecklauncher.domain.Sections.KEY, com.ajstudio.pomodecklauncher.domain.Sections.encode(secs)) }
    }

    /** Shows why a section change did not happen, from the screen's own buttons. */
    fun sectionTell(err: String?) {
        if (err != null) say(err, Kind.NOTICE, listOf(SayButton("OK", SayAction.Dismiss)), mood = Mood.CALM, ttlMs = 5_000)
    }

    /** Rows that fit under the clock right now. Before the first measure, two. */
    private fun sectionRoom() = caps?.rows ?: 2

    /**
     * Save a section change. [apps] is the new app order when it changed. The old sections are kept with the layout Undo,
     * so the Undo bar takes the whole change back. Nothing here runs unless the person (or a confirmed agent action) asked.
     */
    private fun applySections(apps: List<AppEntry>?, secs: List<com.ajstudio.pomodecklauncher.domain.Sec>, label: String, note: String = "Done.") {
        val s = _state.value
        val changed = apps != null && apps != s.apps
        val tag = (if (changed) "1" else "0") + ";" + com.ajstudio.pomodecklauncher.domain.Sections.encode(sectionsNow())
        if (changed) commitLayout(apps!!, s.dock, s.essentials, tag)
        else viewModelScope.launch(Dispatchers.IO) { store.setMeta(SEC_UNDO_KEY, tag) }
        saveSections(secs)
        _state.value = _state.value.copy(undoAvailable = true, undoLabel = label)
        say(note, Kind.REACTION, listOf(SayButton("Undo", SayAction.UndoLayout)), mood = Mood.CALM, ttlMs = 6_000)
    }

    fun renameSection(index: Int, name: String): String? {
        val secs = sectionsNow()
        if (index !in secs.indices) return "I can't find that section."
        val next = com.ajstudio.pomodecklauncher.domain.Sections.rename(secs, index, name)
        if (next == secs) return if (secs[index].name == name.trim()) null else "A section needs a name."
        applySections(null, next, "Undo rename")
        return null
    }

    /** A new section at the end, with [pkgs] moved into it when given. Null when it worked, else a short reason. */
    fun createSection(name: String, pkgs: List<String> = emptyList()): String? {
        val S = com.ajstudio.pomodecklauncher.domain.Sections
        val s = _state.value
        val secs = sectionsNow()
        if (secs.isEmpty()) return "Sections are not showing on home."
        if (name.isBlank()) return "A section needs a name."
        // More picks than fit on a page: the first ones in home order go in, the rest stay where they are.
        val r = S.createWith(s.apps, secs, name, s.apps.filter { it.component.packageName in pkgs }, secMax()) ?: return "There is no room for another section."
        applySections(r.apps.takeIf { it != s.apps }, r.secs, "Undo new section")
        return null
    }

    /** Delete section [index]. Its apps stay on home, in an Unsorted row. Nothing is uninstalled. */
    fun deleteSection(index: Int): String? {
        val s = _state.value
        val r = com.ajstudio.pomodecklauncher.domain.Sections.delete(s.apps, sectionsNow(), index, secMax()) ?: return "I can't find that section."
        applySections(r.apps, r.secs, "Undo delete section", "Section deleted. Its apps are in ${com.ajstudio.pomodecklauncher.domain.Sections.UNSORTED}.")
        return null
    }

    /** Move section [index] up (-1) or down (1). */
    fun moveSection(index: Int, dir: Int): String? = moveSectionTo(index, index + dir)

    fun moveSectionTo(from: Int, to: Int): String? {
        val s = _state.value
        val r = com.ajstudio.pomodecklauncher.domain.Sections.moveTo(s.apps, sectionsNow(), from, to) ?: return "That section can't go there."
        applySections(r.apps, r.secs, "Undo move section")
        return null
    }

    /** A drag in edit mode ended over section [to]. */
    fun dropOnSection(pkg: String, to: Int): String? = moveAppToSection(pkg, to)

    fun moveAppToSection(pkg: String, to: Int): String? {
        val s = _state.value
        val secs = sectionsNow()
        val i = s.apps.indexOfFirst { it.component.packageName == pkg }
        if (i < 0) return "That app is not on the first page."
        if (to !in secs.indices) return "I can't find that section."
        if (secs[to].size >= secMax() && com.ajstudio.pomodecklauncher.domain.Sections.placeOf(secs, i)?.first != to) return fullLine(secs[to].name)
        // An app in a section changes section; one from the grid pages after the sections joins the section.
        val r = com.ajstudio.pomodecklauncher.domain.Sections.moveToSection(s.apps, secs, i, to, secMax())
            ?: com.ajstudio.pomodecklauncher.domain.Sections.adopt(s.apps, secs, i, to, secMax())
            ?: return "That app is already there."
        applySections(r.apps, r.secs, "Undo move to ${secs[to].name}")
        return null
    }

    /** Names and app labels, for showing the person (and for the list tool). */
    fun sectionsInfo(): List<Pair<String, List<String>>> {
        val s = _state.value
        val secs = sectionsNow()
        return secs.mapIndexed { k, sec ->
            val st = com.ajstudio.pomodecklauncher.domain.Sections.startOf(secs, k)
            sec.name to s.apps.drop(st).take(sec.size).map { it.label }
        }
    }

    private fun showSectionChoices(pkg: String) {
        val secs = sectionsNow(); val from = sectionIndexOf(pkg)
        val label = _state.value.all.firstOrNull { it.component.packageName == pkg }?.label ?: return
        val buttons = secs.indices.filter { it != from }.map { SayButton(secs[it].name, SayAction.MoveTo(pkg, it)) } + SayButton("Back", SayAction.Dismiss)
        say("Move $label to which section?", Kind.PROMPT, buttons, mood = Mood.CALM)
    }

    private fun moveToSection(pkg: String, to: Int) {
        val s = _state.value
        val secs = sectionsNow()
        val i = s.apps.indexOfFirst { it.component.packageName == pkg }
        if (to in secs.indices && secs[to].size >= secMax()) { sectionTell(fullLine(secs[to].name)); return }
        val r = com.ajstudio.pomodecklauncher.domain.Sections.moveToSection(s.apps, secs, i, to, secMax())
            ?: com.ajstudio.pomodecklauncher.domain.Sections.adopt(s.apps, secs, i, to, secMax()) ?: return
        applySections(r.apps, r.secs, "Undo move to ${secs[to].name}")
        say("Moved. To put it back, press Undo.", Kind.REACTION, listOf(SayButton("Undo", SayAction.UndoLayout)), mood = Mood.HAPPY, ttlMs = UNDO_LINE_MS)
    }

    fun undoLayout() {
        viewModelScope.launch {
            // A section change keeps the old sections beside the layout Undo, so one press takes both back.
            val back = withContext(Dispatchers.IO) {
                val tag = store.meta(SEC_UNDO_KEY).orEmpty()
                if (tag.isEmpty()) { layouts.undo(); null } else {
                    if (tag.startsWith("1")) layouts.undo()
                    store.setMeta(SEC_UNDO_KEY, "")
                    val enc = tag.substringAfter(';', "")
                    store.setMeta(com.ajstudio.pomodecklauncher.domain.Sections.KEY, enc)
                    com.ajstudio.pomodecklauncher.domain.Sections.decode(enc)
                }
            }
            if (back != null) _state.value = _state.value.copy(sections = back)
            rebaseAfterRefresh = true
            refreshApps()
        }
    }

    // --- Pomo's layout suggestion (see home/LayoutSuggest.kt, agents/LayoutPomo.kt) ---
    private var caps: com.ajstudio.pomodecklauncher.home.Reorder.Caps? = null
    private var layoutIdea: com.ajstudio.pomodecklauncher.home.LayoutSuggest.Suggestion<AppEntry>? = null
    fun setCaps(c: com.ajstudio.pomodecklauncher.home.Reorder.Caps) {
        caps = c
        // Kept so the background roam of haunted apps cuts pages the same way the screen does.
        viewModelScope.launch(Dispatchers.IO) { store.setMeta(com.ajstudio.pomodecklauncher.data.HauntRoam.KEY_CAPS, com.ajstudio.pomodecklauncher.data.HauntRoam.encodeCaps(c)) }
        // The favourites seed needs the final page size. The screen reports it a few times while it settles,
        // so wait until it has been the same for a moment, then seed once.
        if (seedReady) return
        seedJob?.cancel()
        seedJob = viewModelScope.launch {
            delay(800)
            seedReady = true
            if (loadingApps) refreshAgain = true else refreshApps()
        }
    }

    /** At most once a day, with Usage access on, never while editing. Nothing changes until Apply. */
    private fun offerLayout() {
        val c = caps ?: return
        val s = _state.value
        // The page 1 versus page 2 idea means nothing when home shows only favourites.
        if (s.editing || s.favMode) return
        viewModelScope.launch {
            val idea = withContext(Dispatchers.IO) {
                runCatching { com.ajstudio.pomodecklauncher.agents.LayoutPomo.suggestion(ctx, s.apps, s.dock, c) }.getOrNull()
            } ?: return@launch
            if (_state.value.apps != s.apps || _state.value.editing) return@launch
            withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.agents.LayoutPomo.markShown(ctx) }
            layoutIdea = idea
            val buttons = listOf(SayButton("Apply", SayAction.ApplyLayout, primary = true), SayButton("Not now", SayAction.Dismiss))
            // The moves show at once so Apply is never blind; Pomo's live sentence goes in front of them when it arrives.
            say(idea.text, Kind.NOTICE, buttons, mood = Mood.CALM, chip = "facts")
            val line = LiveAi.line(ctx, LineKind.LAYOUT, mapOf("moves" to idea.text), target = "layout") { layoutIdea === idea }
            if (line != null && line.lane != com.ajstudio.pomodecklauncher.domain.Lane.FACTS && layoutIdea === idea)
                say(Say(line.text + " " + idea.text, Kind.NOTICE, System.currentTimeMillis(), buttons, Mood.CALM, line.lane.chip, null, fromWait = true))
        }
    }

    private fun applyLayout() {
        val idea = layoutIdea ?: return dismiss()
        layoutIdea = null
        dismiss()
        val s = _state.value
        // Only the order changes, through the same store and Undo as edit mode. Same apps, none hidden.
        if (idea.grid.toSet() != s.apps.toSet()) return
        commitLayout(idea.grid, s.dock, s.essentials)
        say("Done. To undo it, long-press empty space and press Undo.", Kind.REACTION, mood = Mood.HAPPY, ttlMs = 6_000)
    }

    // --- Ghost apps ---
    private fun bringBack(app: AppEntry) {
        Ghosts.keep(ctx, app.component.packageName)
        rawGhosts = rawGhosts - app.component.packageName
        _state.value = _state.value.copy(ghosts = _state.value.ghosts - app.component.packageName)
        say("${app.label} is back. I won't ghost it again.", Kind.REACTION, mood = Mood.HAPPY, ttlMs = 4_000)
    }

    // --- Haunted apps ---
    private var dodgeSeed = 0

    /** Today's totals from Android's own usage stats, read only, only with Usage access on. */
    private fun refreshUsage() {
        viewModelScope.launch {
            val (usage, heavy) = withContext(Dispatchers.IO) {
                runCatching {
                    if (!Ghosts.hasAccess(ctx)) return@runCatching emptyMap<String, Float>() to emptySet<String>()
                    val um = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java)
                    val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                    val ms = um.queryAndAggregateUsageStats(start, System.currentTimeMillis()).mapValues { it.value.totalTimeInForeground }
                    val shown = (_state.value.apps + _state.value.dock).map { it.component.packageName }.toSet()
                    val mine = ms.filterKeys { it in shown && it != ctx.packageName }
                    val roles = com.ajstudio.pomodecklauncher.domain.RoleModel(
                        com.ajstudio.pomodecklauncher.agents.AgentRunner.categories(ctx, mine.keys), essentials = _state.value.dock.map { it.component.packageName }.toSet())
                    mine.mapValues { UsageMeter.share(it.value) } to
                        mine.filter { UsageMeter.heavy(it.value, roles.role(it.key)) }.keys
                }.getOrDefault(emptyMap<String, Float>() to emptySet())
            }
            _state.value = _state.value.copy(usage = usage, heavy = heavy)
        }
    }

    /** A tap on a haunted app. The UI animates the result; Pomo says a line about it. */
    fun tapHaunted(app: AppEntry): HauntTracker.Result {
        val now = System.currentTimeMillis()
        val pkg = app.component.packageName
        recordGiveUps(now)
        val r = tracker.tap(pkg, now)
        when (r) {
            is HauntTracker.Result.Dodge -> {
                liveReaction(LineKind.HAUNT_DODGE, pkg, app.label, Mood.SPOOKY, 3_500, 3_000, mapOf("tap" to r.n.toString()), if (r.n <= 1) "first" else "second")
                hauntFlee(pkg, fresh = false)
                // Check back after the tap window: if no third tap came, the user walked away.
                viewModelScope.launch { delay(8_500); recordGiveUps(System.currentTimeMillis()) }
            }
            is HauntTracker.Result.Resting -> livePrompt(
                LineKind.HAUNT_RESTING, HauntBase.resting(app.label, r.msLeft),
                listOf(SayButton("Open anyway", SayAction.OpenApp(pkg), primary = true), SayButton("Leave it", SayAction.Dismiss)),
                Mood.SLEEPY, pkg, app.label, mapOf("min_left" to HauntBase.minLeft(r.msLeft).toString()),
                mapOf("{app}" to app.label, "{min}" to HauntBase.minLeft(r.msLeft).toString()),
            )
            HauntTracker.Result.Open -> {
                liveReaction(LineKind.HAUNT_OPENED, pkg, app.label, Mood.CALM, 2_500, 1_500)
                logDodge(pkg, now, true)
                Apps.launch(ctx, app)
            }
        }
        return r
    }

    /** "Open now", "Open anyway", or a plain app. Always allowed. */
    private fun openAnyway(app: AppEntry) {
        val pkg = app.component.packageName
        if (pkg in _state.value.haunted) {
            tracker.opened(pkg, System.currentTimeMillis())
            logDodge(pkg, System.currentTimeMillis(), true)
        }
        Apps.launch(ctx, app)
    }

    fun isHaunted(pkg: String) = pkg in _state.value.haunted

    /** The Haunt it and Stop haunting button on an app page of the usage screen. The same opt-in path as a long-press. */
    fun hauntFromUsage(pkg: String, on: Boolean) {
        _state.value.all.firstOrNull { it.component.packageName == pkg }?.let { setHaunted(it, on) }
    }

    private fun setHaunted(app: AppEntry, on: Boolean) {
        val pkg = app.component.packageName
        if (on) {
            val first = pkg !in store.haunted()
            store.setHaunted(pkg, true)
            // The cell it has now, kept so Stop haunting can put it back. Only the first time.
            if (store.meta(BASE_KEY).isNullOrEmpty()) saveBase(_state.value.apps)
            _state.value = _state.value.copy(haunted = store.haunted())
            if (first) hauntFlee(pkg, fresh = true)
        } else {
            val rest = store.haunted() - pkg
            if (pendingHop?.pkg == pkg) { pendingHop = null; _state.value = _state.value.copy(hop = null) }
            restoreHome(pkg, rest)
            com.ajstudio.pomodecklauncher.domain.HauntStop.one(pkg, store, spotStore); tracker.wake(pkg)
            if (rest.isEmpty()) clearBase()
        }
        insight = null
        speech.dismiss(Kind.NOTICE)
        _state.value = _state.value.copy(haunted = store.haunted())
        liveReaction(
            if (on) LineKind.HAUNT_ON else LineKind.HAUNT_OFF, pkg, app.label, if (on) Mood.SPOOKY else Mood.HAPPY, 5_000, 4_000,
            fallback = if (on) HauntBase.on(app.label) else HauntBase.off(app.label),
        )
    }

    private var hopId = 0

    /** Show the new order and save it as the current layout. The person's own Undo is not touched. */
    private fun nameOf(a: AppEntry) = a.key

    /** The order before any haunt move, kept once. The person's own edits replace it (their edit wins). */
    private fun saveBase(grid: List<AppEntry>) {
        val v = com.ajstudio.pomodecklauncher.domain.HauntMove.encodeBase(grid.map(::nameOf))
        viewModelScope.launch(Dispatchers.IO) { store.setMeta(BASE_KEY, v) }
        baseCache = v
    }
    private var baseCache: String? = null
    private fun base(): List<AppEntry> {
        val names = com.ajstudio.pomodecklauncher.domain.HauntMove.decodeBase(baseCache ?: store.meta(BASE_KEY)) ?: return emptyList()
        val by = (_state.value.apps + _state.value.all).associateBy(::nameOf)
        return names.mapNotNull { by[it] }
    }
    private fun clearBase() { baseCache = ""; viewModelScope.launch(Dispatchers.IO) { store.setMeta(BASE_KEY, "") } }

    private fun saveHaunted(grid: List<AppEntry>) {
        val s = _state.value
        _state.value = s.copy(apps = grid)
        val next = com.ajstudio.pomodecklauncher.data.Resolved(grid, s.dock, s.essentials, s.favMode)
        viewModelScope.launch(Dispatchers.IO) { layouts.replace(next) }
    }

    private var pendingHop: Hop? = null
    private var rebaseAfterRefresh = false

    /**
     * A haunted app goes looking for a place to hide: the ghost drifts over one or two spots, then slips into a
     * gap between two apps and the apps in between shift along. The grid changes in [hopFlip], when the screen
     * reaches the last leg (or when the fallback timer fires if the app is not on screen).
     */
    private fun hauntFlee(pkg: String, fresh: Boolean) {
        val s = _state.value
        if (s.editing || pendingHop != null) return
        val app = s.apps.firstOrNull { it.component.packageName == pkg } ?: return
        val c = caps ?: com.ajstudio.pomodecklauncher.home.Reorder.Caps(s.look.columns * 3, s.look.columns * 5)
        val idx = s.apps.indexOf(app)
        // Sections on page one: the run and the landing stay inside the app's own section.
        val secs = sectionsNow()
        val within = com.ajstudio.pomodecklauncher.domain.Sections.placeOf(secs, idx)?.first?.let { com.ajstudio.pomodecklauncher.domain.Sections.rangeOf(secs, it) }
        val p = com.ajstudio.pomodecklauncher.domain.HauntMove.plan(s.apps.size, idx, c, kotlin.random.Random.Default, within) ?: return
        if (store.meta(BASE_KEY).isNullOrEmpty()) saveBase(s.apps)
        val hop = Hop(++hopId, pkg, p.from, p.to, p.peeks, fresh)
        pendingHop = hop
        _state.value = s.copy(hop = hop)
        viewModelScope.launch { delay(com.ajstudio.pomodecklauncher.home.GhostTravel.MS + 400L); hopFlip(hop.id); hopDone(hop.id) }
    }

    /** The ghost reached the last leg: insert the app at its new place and save. The person's Undo is not touched. */
    fun hopFlip(id: Int) {
        val h = pendingHop?.takeIf { it.id == id } ?: return
        pendingHop = null
        val s = _state.value
        if (s.editing) return
        val i = s.apps.indexOfFirst { it.component.packageName == h.pkg }
        if (i < 0) return
        // Still on the page it was planned for. Otherwise (the list changed meanwhile) it stays where it is.
        val c = caps ?: com.ajstudio.pomodecklauncher.home.Reorder.Caps(s.look.columns * 3, s.look.columns * 5)
        if (com.ajstudio.pomodecklauncher.home.Reorder.pageOf(i, c) != com.ajstudio.pomodecklauncher.home.Reorder.pageOf(h.to, c)) return
        saveHaunted(com.ajstudio.pomodecklauncher.domain.HauntMove.insertMove(s.apps, i, h.to))
    }

    /** The trip animation finished (or was skipped). */
    fun hopDone(id: Int) { if (_state.value.hop?.id == id) _state.value = _state.value.copy(hop = null) }

    /** Haunting went on at home: roam once if due (max 3 a day, 2 h apart, same counter as the background roam). Taps do not count. */
    private fun maybeRoam() {
        viewModelScope.launch {
            delay(1_200)
            val s = _state.value
            if (s.editing || s.hop != null || caps == null || s.haunted.isEmpty()) return@launch
            val now = System.currentTimeMillis()
            val roams = com.ajstudio.pomodecklauncher.domain.HauntMove.decode(withContext(Dispatchers.IO) { store.meta(com.ajstudio.pomodecklauncher.data.HauntRoam.KEY_ROAMS) })
            if (!com.ajstudio.pomodecklauncher.domain.HauntMove.roamDue(roams, now)) return@launch
            val pkg = s.haunted.filter { p -> s.apps.any { it.component.packageName == p } }.randomOrNull() ?: return@launch
            withContext(Dispatchers.IO) { store.setMeta(com.ajstudio.pomodecklauncher.data.HauntRoam.KEY_ROAMS, com.ajstudio.pomodecklauncher.domain.HauntMove.encode(roams, now)) }
            hauntFlee(pkg, fresh = false)
        }
    }

    /** Stop haunting: back to the stored original order (exact when no other app is still haunted). */
    private fun restoreHome(pkg: String, stillHaunted: Set<String>) {
        val s = _state.value
        val app = s.apps.firstOrNull { it.component.packageName == pkg } ?: return
        val base = base().takeIf { it.isNotEmpty() } ?: return
        val others = s.apps.filter { it.component.packageName in stillHaunted }.toSet()
        val next = com.ajstudio.pomodecklauncher.domain.HauntMove.restoreOne(s.apps, base, app, others)
        if (next != s.apps) saveHaunted(next)
    }
    private fun logDodge(pkg: String, at: Long, opened: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { store.addDodge(Dodge(pkg, at, opened)) }
    }

    private fun recordGiveUps(now: Long) {
        val gone = tracker.expire(now)
        if (gone.isEmpty()) return
        gone.forEach { logDodge(it, now, false) }
        val label = _state.value.all.firstOrNull { it.component.packageName == gone.first() }?.label ?: return
        liveReaction(LineKind.HAUNT_GAVE_UP, gone.first(), label, Mood.HAPPY, 4_000, 3_500)
    }

    // --- Look ---
    private var rawGhosts: Map<String, Long> = emptyMap()
    private fun ghostsShown() = if (_state.value.look.ghosts == GhostMode.FADE) rawGhosts else emptyMap()

    // --- Haunted hour (visual only; nothing here touches the saved order) ---
    fun setHauntedHour(s: com.ajstudio.pomodecklauncher.domain.HauntedSettings) {
        val f = s.fixed()
        f.toMap().forEach { (k, v) -> store.setMeta(k, v) }
        _state.value = _state.value.copy(hh = f)
    }

    /** The pill's "Not tonight": the hour ends now and comes back the next night. */
    fun hauntedNotTonight() {
        val st = _state.value
        val next = com.ajstudio.pomodecklauncher.domain.HauntedHour.skipTonight(st.hh, java.time.Instant.now(), java.time.ZoneId.systemDefault())
        store.setMeta(com.ajstudio.pomodecklauncher.domain.HauntedHour.K_SKIP, next.skippedNight ?: "")
        _state.value = st.copy(hh = next, hhForce = false)
    }

    /** Haunted hour is running and not calm (read for the quick menu). */
    private fun hauntedNow(): Boolean {
        val st = _state.value
        val ms = System.currentTimeMillis()
        if (com.ajstudio.pomodecklauncher.domain.HauntedHour.calm(st.hhCoolUntil, ms)) return false
        return st.hhForce || com.ajstudio.pomodecklauncher.domain.HauntedHour.isActive(st.hh, java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault())
    }

    /** "Cool down 5 min": the haunting pauses, ghosts settle back into their cells, then it builds up again within about a minute. */
    fun hauntedCoolDown() {
        val until = com.ajstudio.pomodecklauncher.domain.HauntedHour.startCool(System.currentTimeMillis())
        _state.value = _state.value.copy(hhCoolUntil = until)
        refreshQuickMenu()
        say("Calm for 5 minutes. The apps settle down.", Kind.REPLY, mood = Mood.CALM, ttlMs = 5_000)
    }

    /** Debug builds only: force the hour for testing (am start --ez hauntNow true). Never saved. */
    fun debugHauntNow(on: Boolean) { _state.value = _state.value.copy(hhForce = on) }

    /** Pomo's one line when the hour is on, once a night. Returns true if it spoke. */
    private fun hauntedStartLine(): Boolean {
        val st = _state.value
        val now = java.time.Instant.now(); val zone = java.time.ZoneId.systemDefault()
        val on = st.hhForce || com.ajstudio.pomodecklauncher.domain.HauntedHour.isActive(st.hh, now, zone)
        if (!on) return false
        val night = if (st.hhForce) "forced" else com.ajstudio.pomodecklauncher.domain.HauntedHour.nightId(st.hh, now, zone) ?: return false
        if (store.meta(com.ajstudio.pomodecklauncher.domain.HauntedHour.K_SAID) == night) return false
        store.setMeta(com.ajstudio.pomodecklauncher.domain.HauntedHour.K_SAID, night)
        say(com.ajstudio.pomodecklauncher.domain.HauntedHour.START_LINE, Kind.NOTICE, mood = Mood.SLEEPY, ttlMs = 9_000)
        return true
    }

    fun setLook(look: LookPrefs) {
        look.toMap().forEach { (k, v) -> store.setMeta(k, v) }
        _state.value = _state.value.copy(look = look, ghosts = if (look.ghosts == GhostMode.FADE) rawGhosts else emptyMap())
    }

    /** One tap: nothing haunted, no ghosts, no spooky style. Always available. */
    fun turnOffHaunting() {
        val was = _state.value.haunted
        pendingHop = null
        _state.value = _state.value.copy(hop = null)
        base().takeIf { it.isNotEmpty() }?.let { b -> _state.value.apps.let { g -> com.ajstudio.pomodecklauncher.domain.HauntMove.restoreAll(g, b).takeIf { it != g }?.let(::saveHaunted) } }
        clearBase()
        viewModelScope.launch(Dispatchers.IO) { was.forEach { store.setHaunted(it, false); spotStore.clearSpot(it) } }
        was.forEach { tracker.wake(it) }
        _state.value = _state.value.copy(haunted = emptySet())
        setLook(_state.value.look.hauntingOff())
        say("Done. Nothing is haunted and no ghosts are showing.", Kind.REACTION, mood = Mood.CALM, ttlMs = 5_000)
    }

    // --- Deck ---
    private val _deck = MutableStateFlow(DeckState(learn = LearnSwitch.isOn(store::meta)))
    val deck: StateFlow<DeckState> = _deck

    fun refreshDeck() {
        viewModelScope.launch {
            _deck.value = withContext(Dispatchers.IO) {
                DeckState(
                    helpers = store.helpers(), memory = MemoryView.groups(store.all()), counts = DataCounts.of(store, store, store),
                    learn = LearnSwitch.isOn(store::meta), cloudSummary = CloudSummary.isOn(store::meta), usageAccess = Ghosts.hasAccess(ctx), tasks = taskViews(),
                    overlay = OverlayState.isOn(store::meta),
                    checkins = com.ajstudio.pomodecklauncher.domain.CheckIn.isOn(store::meta),
                    speak = VoiceSwitch.speakOn(store::meta), live = voice?.active == true, liveNote = liveNote,
                    isHome = com.ajstudio.pomodecklauncher.data.HomeRole.isHome(ctx),
                )
            }
        }
    }

    private fun deckWork(block: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { block() }
            _state.value = _state.value.copy(goal = store.goal())
            refreshDeck(); scheduleHelpers()
        }
    }

    fun addHelper(h: Helper) = deckWork { val now = System.currentTimeMillis(); store.save(h.copy(id = 0, created = now, lastFired = now)) }
    fun setHelperOn(id: Long, on: Boolean) = deckWork { store.setEnabled(id, on) }
    fun deleteHelper(id: Long) = deckWork { store.delete(id) }
    fun editMemory(id: Long, text: String) = deckWork { store.update(id, text, System.currentTimeMillis()) }
    fun forgetMemory(id: Long) = deckWork { store.remove(id) }
    fun setLearn(on: Boolean) = deckWork { store.setMeta(LearnSwitch.KEY, if (on) "1" else "0") }
    fun openUsageAccess() = ctx.startActivity(Ghosts.accessIntent(ctx))
    // --- Voice (opt-in) ---
    private val THINKING = "Let me think..."
    @Volatile private var speakOn = VoiceSwitch.speakOn(store::meta)
    private var speaker: PomoSpeaker? = null
    private var voice: VoiceSession? = null
    private var liveNote: String? = null
    /** Set by MainActivity: asks for the microphone, answered through [micAnswered]. */
    var onRequestMic: (() -> Unit)? = null
    var hasMic: () -> Boolean = { false }

    fun setSpeak(on: Boolean) {
        speakOn = on
        if (on && speaker == null) speaker = PomoSpeaker(ctx) else if (!on) { speaker?.shutdown(); speaker = null }
        deckWork { store.setMeta(VoiceSwitch.KEY_SPEAK, if (on) "1" else "0") }
    }

    /** The Live voice switch. The microphone is only asked for here. */
    fun setLive(on: Boolean) {
        liveNote = null
        if (!on) { stopLive(); return }
        if (hasMic()) startLive() else onRequestMic?.invoke()
    }

    fun micAnswered(granted: Boolean) {
        if (granted) startLive() else { liveNote = VoiceCopy.LIVE_NEEDS_MIC; refreshDeck() }
    }

    private fun startLive() {
        speaker?.stop()
        voice?.stop(com.ajstudio.pomodecklauncher.domain.StopReason.REPLACED)
        val s = VoiceSession(liveTools) { stopLive(com.ajstudio.pomodecklauncher.domain.StopReason.SERVER_END) }
        voice = s
        // The foreground microphone service keeps the session alive when the launcher is covered. Started first, from the visible launcher.
        keepAlive = com.ajstudio.pomodecklauncher.voice.LiveVoiceService.start(ctx)
        com.ajstudio.pomodecklauncher.voice.LiveControl.onStop = { viewModelScope.launch { stopLive(com.ajstudio.pomodecklauncher.domain.StopReason.NOTIFICATION) } }
        viewModelScope.launch {
            val err = s.start()
            com.ajstudio.pomodecklauncher.ai.AiDiag.d { "live start result: " + (err ?: "running") }
            // The quick menu has no note row, so the reason is also said on home.
            if (err != null) { voice = null; releaseKeepAlive(); liveNote = err; say(err, Kind.REPLY, listOf(SayButton("OK", SayAction.Dismiss)), mood = Mood.CONCERNED, ttlMs = 10_000) }
            refreshDeck()
        }
    }

    /** Set by MainActivity: the tools the Live voice may call (the chat's tools, same Confirm gate). Null means the voice only talks. */
    var liveTools: com.ajstudio.pomodecklauncher.voice.LiveTools? = null

    /** True while the foreground microphone service holds the session open. */
    private var keepAlive = false

    private fun releaseKeepAlive() {
        keepAlive = false
        com.ajstudio.pomodecklauncher.voice.LiveControl.onStop = null
        com.ajstudio.pomodecklauncher.voice.LiveVoiceService.stop(ctx)
    }

    /** The one way a session ends. [reason] is logged in diagnosis builds. */
    fun stopLive(reason: com.ajstudio.pomodecklauncher.domain.StopReason = com.ajstudio.pomodecklauncher.domain.StopReason.USER_TAP) {
        voice?.stop(reason); voice = null
        releaseKeepAlive()
        refreshDeck()
    }

    /** The launcher was covered. A live session goes on while the foreground service holds the microphone; otherwise it ends and says why. */
    fun onActivityPause() {
        if (voice == null) return
        val why = com.ajstudio.pomodecklauncher.domain.LiveStop.onActivityPause(keepAlive)
        com.ajstudio.pomodecklauncher.ai.AiDiag.d { "activity paused while live: keepAlive=$keepAlive => " + (why?.text ?: "session continues") }
        if (why != null) stopLive(why)
    }

    override fun onCleared() { voice?.stop(com.ajstudio.pomodecklauncher.domain.StopReason.DESTROYED); releaseKeepAlive(); speaker?.shutdown(); super.onCleared() }

    fun setCheckins(on: Boolean) = deckWork {
        store.setMeta(com.ajstudio.pomodecklauncher.domain.CheckIn.KEY_ON, if (on) "1" else "0")
        if (!on) com.ajstudio.pomodecklauncher.data.CheckIns.clear(store)
    }

    /** The usage summary switch (Deck, Privacy). Off by default; turning it off stops sending with the next request. */
    fun setCloudSummary(on: Boolean) = deckWork {
        store.setMeta(CloudSummary.KEY, if (on) "1" else "0")
        if (on) store.setMeta(CloudSummary.OFFERED, "1")
        LiveAi.switchChanged()
    }

    /** The exact text "See what is sent" shows. */
    suspend fun cloudSummaryPreview(): String = LiveAi.cloudPreview(ctx)

    /** Pomo offers the switch at most twice, after the second visit to home, with a Not now that ends it. Nothing else is on screen first. */
    private fun offerCloudSummary() {
        if (homeVisits < 2) return
        viewModelScope.launch {
            if (speech.current(System.currentTimeMillis()) != null) return@launch
            val ask = withContext(Dispatchers.IO) {
                CloudSummary.shouldOffer(store::meta, Ghosts.hasAccess(ctx)).also { if (it) store.setMeta(CloudSummary.SHOWN, ((store.meta(CloudSummary.SHOWN)?.toIntOrNull() ?: 0) + 1).toString()) }
            }
            if (!ask) return@launch
            say(CloudSummary.PRIMER, Kind.PROMPT,
                listOf(SayButton(CloudSummary.PRIMER_YES, SayAction.CloudSummaryOn, primary = true), SayButton(CloudSummary.PRIMER_NO, SayAction.CloudSummaryNotNow)),
                mood = Mood.CALM)
        }
    }

    /** A line queued by a background check-in, said once the next time home is shown. */
    private fun sayQueuedCheckin() = viewModelScope.launch {
        val q = withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.data.CheckIns.take(ctx) } ?: return@launch
        val line = LiveAi.line(ctx, LineKind.CHECKIN, q.facts + ("rule" to q.rule), target = q.rule) ?: return@launch
        say(line.text, Kind.REACTION, listOf(SayButton("Got it", SayAction.Dismiss, primary = true)),
            mood = Mood.CALM, chip = line.lane.chip, ttlMs = 20_000)
    }

    // ---- Pomo quick menu (hold Pomo) ----
    private val zone get() = java.time.ZoneId.systemDefault()
    private val _quickMenu = MutableStateFlow(com.ajstudio.pomodecklauncher.domain.QuickState(System.currentTimeMillis(), java.time.ZoneId.systemDefault()))
    val quickMenu: StateFlow<com.ajstudio.pomodecklauncher.domain.QuickState> = _quickMenu
    /** Quiet end time, cached so [say] never reads the database on the main thread. */
    @Volatile private var quietUntil = 0L

    fun refreshQuickMenu() {
        viewModelScope.launch {
            _quickMenu.value = withContext(Dispatchers.IO) {
                val q = com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY))
                quietUntil = q
                com.ajstudio.pomodecklauncher.domain.QuickState(
                    now = System.currentTimeMillis(), zone = zone, quietUntil = q,
                    focusUntil = com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(QUICK_FOCUS_UNTIL)),
                    onTop = OverlayState.isOn(store::meta),
                    voiceReady = com.ajstudio.pomodecklauncher.ai.HybridAi.configured,
                    live = voice?.active == true,
                    timers = runningTimers(),
                    focusStart = com.ajstudio.pomodecklauncher.focus.FocusStore.load(ctx)?.start ?: 0L,
                    focusBreakUntil = com.ajstudio.pomodecklauncher.focus.FocusStore.load(ctx)?.breakUntil ?: 0L,
                    hauntedOn = hauntedNow(),
                    alarmAt = runCatching { ctx.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime ?: 0L }.getOrDefault(0L),
                )
            }
        }
    }

    /** End times of started task waits, the focus round left out. Read on the IO thread. */
    private fun runningTimers(): List<Long> {
        val now = System.currentTimeMillis()
        val focusTask = store.meta(QUICK_FOCUS_TASK)?.toLongOrNull()
        return store.tasks().filter { it.state == TaskState.ACTIVE && it.id != focusTask }
            .flatMap { store.steps(it.id) }
            .filter { it.kind == StepKind.WAIT && it.state == com.ajstudio.pomodecklauncher.domain.StepState.PENDING && it.dueAt > now }
            .map { it.dueAt } + com.ajstudio.pomodecklauncher.focus.PomoTimers.load(ctx).filter { it.until > now }.map { it.until }
    }

    /** Settings is opened by the activity (it owns that screen); everything else is handled here. */
    fun quickPick(id: com.ajstudio.pomodecklauncher.domain.QuickId) {
        when (id) {
            com.ajstudio.pomodecklauncher.domain.QuickId.CHAT -> quickOpenFull()
            com.ajstudio.pomodecklauncher.domain.QuickId.TALK -> if (voice?.active == true) stopLive() else setLive(true)
            com.ajstudio.pomodecklauncher.domain.QuickId.FOCUS -> onOpenFocus?.invoke() ?: startFocus(com.ajstudio.pomodecklauncher.domain.Focus.DEFAULT_MIN, emptySet())
            com.ajstudio.pomodecklauncher.domain.QuickId.BREAK -> viewModelScope.launch {
                val b = withContext(Dispatchers.IO) { com.ajstudio.pomodecklauncher.focus.FocusStore.takeBreak(ctx) }
                refreshQuickMenu()
                if (b != null) say(com.ajstudio.pomodecklauncher.domain.FocusCopy.BREAK_SAY, Kind.REPLY, ttlMs = 5_000)
            }
            com.ajstudio.pomodecklauncher.domain.QuickId.COOL -> hauntedCoolDown()
            com.ajstudio.pomodecklauncher.domain.QuickId.QUIET -> toggleQuiet()
            com.ajstudio.pomodecklauncher.domain.QuickId.ON_TOP -> { setOverlay(!_quickMenu.value.onTop); viewModelScope.launch { delay(500); refreshQuickMenu() } }
            else -> Unit
        }
    }

    private fun toggleQuiet() = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val q = withContext(Dispatchers.IO) {
            val next = com.ajstudio.pomodecklauncher.domain.Quiet.toggle(com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY)), now, zone)
            store.setMeta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY, next.toString()); next
        }
        quietUntil = q
        refreshQuickMenu()
        // The reply goes through even though Quiet may now be on: the person just asked for it.
        say(if (q > now) "Quiet. " + com.ajstudio.pomodecklauncher.domain.Quiet.stateLine(q, now, zone) + "." else "I am back.", Kind.REPLY, ttlMs = 4_000)
    }

    private val QUICK_FOCUS_UNTIL = "pomo.focus_until"
    private val QUICK_FOCUS_TASK = "pomo.focus_task"

    // Floating Pomo (overlay/). Off until the person turns it on.
    fun setOverlay(on: Boolean) = deckWork {
        if (on) OverlayControl.turnOn(ctx, store) else OverlayControl.turnOff(ctx, store)
    }
    private fun overlayCheck() = viewModelScope.launch {
        val line = withContext(Dispatchers.IO) { OverlayControl.onHomeShown(ctx, store) }
        if (line != null) say(line, Kind.REACTION, mood = Mood.CALM, ttlMs = 12_000)
        refreshDeck()
    }

    /** "Delete everything on this phone": memories, usage, insights, dodges, haunted apps and helpers. */
    /** Set by the activity: widgets were wiped with everything else, so the home screen reloads them. */
    var onDataCleared: (() -> Unit)? = null

    fun deleteAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { DeleteAll.run(store, store, store, store, store); LiveAi.forget(ctx); _state.value = _state.value.copy(hidden = emptySet(), launches = emptyMap()); Ghosts.forgetKept(ctx)
            // Widget builds: stop the jobs and clear the day's build count (the widget tables are wiped with the rest).
            com.ajstudio.pomodecklauncher.data.WidgetBuilds.cancelAll(ctx)
            // Connections: stop the refresh jobs and forget every saved key (the connector rows went with the widget tables).
            com.ajstudio.pomodecklauncher.widget.connector.WidgetRefresh.purge(ctx) }
            onDataCleared?.invoke()
            plan = null; insight = null
            _state.value.haunted.forEach { tracker.wake(it) }
            _state.value = _state.value.copy(goal = "", haunted = emptySet(), picks = emptyList())
            say("Done. Everything I knew is gone from this phone.", Kind.REACTION, mood = Mood.CALM, ttlMs = 6_000)
            refreshDeck(); scheduleHelpers()
        }
    }

    // --- Working on: long tasks ---
    private var taskJob: Job? = null

    /** Set by the activity: shows the system notification permission prompt. */
    var onRequestNotifications: (() -> Unit)? = null

    private fun taskViews(): List<TaskView> {
        val now = System.currentTimeMillis()
        return store.tasks().filter { it.state != TaskState.CANCELLED }.take(10).map { t ->
            val s = store.steps(t.id)
            val retrying = store.meta(TaskRunner.retryKey(t.id)) == "1"
            TaskView(
                t, TaskText.status(t, s, now, retrying),
                TaskEngine.current(s)?.takeIf { it.kind == StepKind.APP && t.state == TaskState.ACTIVE },
                s.firstOrNull { it.kind == StepKind.THINK_BIG && it.state == StepState.DONE }?.result,
                s.lastOrNull { it.kind == StepKind.THINK_SMALL && it.state == StepState.DONE }?.result,
                retrying && t.state == TaskState.ACTIVE,
            )
        }
    }

    private fun startTask(goal: String) {
        viewModelScope.launch {
            val steps = TaskTemplates.prepare(goal, java.time.LocalDate.now())
            val ask = withContext(Dispatchers.IO) {
                store.create(goal, steps, System.currentTimeMillis())
                TaskNotifier.shouldAsk(ctx, store, TaskTemplates.hasWait(steps))
            }
            say("On it. I'm making a plan for $goal.", Kind.REACTION, mood = Mood.TALK, ttlMs = 5_000)
            // Ask once, and only because this task has a wait step. "Not now" means never again.
            if (ask) say(
                "I can tap you on the shoulder when a step is ready, even when the app is closed. That needs permission to show notifications. Okay?",
                Kind.PROMPT,
                listOf(SayButton("Allow", SayAction.AskNotifications, primary = true), SayButton("Not now", SayAction.SkipNotifications)),
                mood = Mood.CALM,
            )
            runTasks()
        }
    }

    private fun askNotifications() {
        val need = android.os.Build.VERSION.SDK_INT >= com.ajstudio.pomodecklauncher.domain.NotifyPolicy.ANDROID_13 && !TaskNotifier.granted(ctx)
        if (need && onRequestNotifications != null) onRequestNotifications?.invoke() else store.setMeta(TaskNotifier.OPT_IN, "1")
    }

    /** The system permission prompt came back. Denied counts as "Not now": never ask again. */
    fun notificationsAnswered(granted: Boolean) {
        store.setMeta(if (granted) TaskNotifier.OPT_IN else TaskNotifier.DECLINED, "1")
        refreshDeck()
    }

    /** Runs what can run while home is showing, then shows what needs the user. */
    fun runTasks() {
        taskJob?.cancel()
        taskJob = viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { TaskRunner.advance(ctx, homeShowing = true) }.getOrNull() } ?: return@launch
            // Results first; a question for the user last, so it is the one that stays in the bubble.
            o.surfaces.filter { it.kind != TaskRunner.SurfaceKind.ASK }.forEach { s ->
                when (s.kind) {
                    TaskRunner.SurfaceKind.RESULT -> say(
                        if (s.step?.kind == StepKind.THINK_BIG) TaskPrompts.planReady(store.steps(s.task.id).count { it.kind == StepKind.THINK_SMALL }) else TaskPrompts.bubble(s.text),
                        Kind.REACTION, listOf(SayButton("Got it", SayAction.Dismiss, primary = true)),
                        mood = Mood.HAPPY, chip = s.source?.label())
                    else -> say(s.text, Kind.REACTION, mood = Mood.CALM, ttlMs = if (s.kind == TaskRunner.SurfaceKind.FAILED) 12_000 else 7_000)
                }
            }
            o.surfaces.firstOrNull { it.kind == TaskRunner.SurfaceKind.ASK }?.let { s ->
                val step = s.step ?: return@let
                say("Ready for ${s.task.goal}: ${step.text}. Want to?", Kind.PROMPT,
                    listOf(SayButton("Do it", SayAction.TaskDo(step.id), primary = true), SayButton("Skip", SayAction.TaskSkip(step.id)), SayButton("Later", SayAction.Dismiss)),
                    mood = Mood.CALM)
            }
            refreshDeck()
            refreshQuickMenu() // a timer that just started or ended shows on the clock tower
            o.wakeAt?.let { at -> delay((at - System.currentTimeMillis()).coerceAtLeast(0) + 500); runTasks() }
        }
    }

    /** Pomo asked; the user said do it or skip it. Nothing runs without this tap. */
    fun doStep(stepId: Long, skip: Boolean) {
        viewModelScope.launch {
            val step = withContext(Dispatchers.IO) { store.tasks().flatMap { store.steps(it.id) }.firstOrNull { it.id == stepId } }
            if (step != null) {
                if (!skip) when (val a = StepAction.parse(step.arg)) {
                    is StepAction.Timer -> ActionRunner.run(ctx, Action.Timer(a.minutes, a.label))
                    is StepAction.Alarm -> ActionRunner.run(ctx, Action.Alarm(a.hour, a.minute, a.label))
                    null -> Unit
                }
                withContext(Dispatchers.IO) { TaskRunner.finishStep(ctx, stepId, skip) }
            }
            runTasks()
        }
    }

    fun stopTask(id: Long) = deckWork { store.setTaskState(id, TaskState.CANCELLED, System.currentTimeMillis()) }
    fun pauseTask(id: Long, paused: Boolean) = deckWork {
        store.setTaskState(id, if (paused) TaskState.PAUSED else TaskState.ACTIVE, System.currentTimeMillis())
    }.also { if (!paused) runTasks() }

    // --- Helpers: rules that make Pomo speak. They only say, show a card or ask. ---
    private var helperJob: Job? = null

    /** Wakes at the next rule's time while the app is alive; also checked each time home is shown. */
    private fun scheduleHelpers() {
        helperJob?.cancel()
        helperJob = viewModelScope.launch {
            val all = withContext(Dispatchers.IO) { store.helpers() }
            val at = Helpers.nextWake(all, System.currentTimeMillis(), ZoneId.systemDefault()) ?: return@launch
            delay((at - System.currentTimeMillis()).coerceAtLeast(0) + 500)
            checkHelpers()
        }
    }

    private suspend fun checkHelpers() {
        val now = System.currentTimeMillis()
        val due = withContext(Dispatchers.IO) {
            Helpers.check(store.helpers(), now, ZoneId.systemDefault()).also { d ->
                d.skip.forEach { store.markFired(it.id, now) }
                // One line at a time: the others stay due and speak the next time home is shown.
                d.fire.firstOrNull()?.let { store.markFired(it.id, now) }
            }
        }
        due.fire.firstOrNull()?.let { h ->
            when (h.action) {
                HelperAction.SAY -> say(Helpers.line(h), Kind.REACTION, mood = Mood.CALM, ttlMs = 12_000)
                HelperAction.CARD -> say(Helpers.line(h), Kind.REACTION, listOf(SayButton("Got it", SayAction.Dismiss, primary = true)), mood = Mood.CALM)
                HelperAction.ASK_REST -> livePrompt(LineKind.HELPER_REST, Helpers.line(h),
                    listOf(SayButton("Give it a rest", SayAction.Haunt(h.pkg.orEmpty()), primary = true), SayButton("Not now", SayAction.Dismiss)),
                    Mood.SLEEPY, h.pkg.orEmpty(), h.text, fills = mapOf("{app}" to h.text))
            }
        }
        scheduleHelpers()
    }

    init { scheduleHelpers(); if (speakOn) speaker = PomoSpeaker(ctx) }

    // --- Local agents ---
    private fun runAgents() {
        recordGiveUps(System.currentTimeMillis())
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                runCatching { AgentRunner.run(ctx, foreground = true) }.getOrNull()
            }
            val i = report?.insights?.firstOrNull() ?: return@launch offerLayout()
            insight = i
            val buttons = when (i.action) {
                is SuggestedAction.Haunt -> listOf(SayButton("Haunt it", SayAction.ApplyInsight, primary = true), SayButton("Not now", SayAction.Dismiss))
                else -> listOf(SayButton("Got it", SayAction.ApplyInsight))
            }
            // The insight's own text is the plain fact line; the live line replaces it when the AI writes one.
            val line = LiveAi.line(ctx, LineKind.INSIGHT, i.facts + ("text" to i.text), target = i.key) { insight === i }
            if (insight !== i) return@launch
            say(line?.text ?: i.text, Kind.NOTICE, buttons, mood = Mood.CALM, chip = line?.lane?.chip ?: "facts")
        }
    }

    private fun applyInsight() {
        val i = insight ?: return dismiss()
        learn(Learning.insightKey(i.kind), true)
        insight = null
        speech.dismiss(Kind.NOTICE)
        when (val a = i.action) {
            is SuggestedAction.Haunt -> _state.value.all.firstOrNull { it.component.packageName == a.pkg }?.let { setHaunted(it, true) } ?: publish()
            else -> publish()
        }
    }
}

fun Source.label(): String = when (this) {
    Source.ON_DEVICE -> "on phone"
    Source.CLOUD -> "cloud"
    Source.LOCAL -> "on phone"
    Source.NONE -> ""
}
