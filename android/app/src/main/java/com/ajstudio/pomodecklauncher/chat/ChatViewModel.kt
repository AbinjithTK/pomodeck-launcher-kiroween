package com.ajstudio.pomodecklauncher.chat

import android.app.Application
import android.app.usage.UsageStatsManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ajstudio.pomodecklauncher.actions.Action
import com.ajstudio.pomodecklauncher.actions.ActionRunner
import com.ajstudio.pomodecklauncher.actions.LocalParser
import com.ajstudio.pomodecklauncher.agents.AgentRunner
import com.ajstudio.pomodecklauncher.ai.AiDiag
import com.ajstudio.pomodecklauncher.widget.connector.WidgetRefresh
import com.ajstudio.pomodecklauncher.widget.smart.CatalogueSelect
import com.ajstudio.pomodecklauncher.widget.smart.PlaceText
import com.ajstudio.pomodecklauncher.widget.smart.SmartBuild
import com.ajstudio.pomodecklauncher.widget.smart.SmartResult
import com.ajstudio.pomodecklauncher.widget.smart.SmartRuntime
import com.ajstudio.pomodecklauncher.ai.CloudFail
import com.ajstudio.pomodecklauncher.ai.HybridAi
import com.ajstudio.pomodecklauncher.ai.Job
import com.ajstudio.pomodecklauncher.ai.Source
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.data.LayoutStore
import com.ajstudio.pomodecklauncher.data.Memory
import com.ajstudio.pomodecklauncher.data.Resolved
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.LookPrefs
import com.ajstudio.pomodecklauncher.domain.MemKind
import com.ajstudio.pomodecklauncher.domain.Recall
import com.ajstudio.pomodecklauncher.domain.RoleModel
import com.ajstudio.pomodecklauncher.domain.Route
import com.ajstudio.pomodecklauncher.domain.Sessionizer
import com.ajstudio.pomodecklauncher.domain.TaskTemplates
import com.ajstudio.pomodecklauncher.domain.TimeWaste
import com.ajstudio.pomodecklauncher.domain.Warm
import com.ajstudio.pomodecklauncher.domain.goal
import com.ajstudio.pomodecklauncher.home.Reorder
import com.ajstudio.pomodecklauncher.home.UndoLabel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ajstudio.pomodecklauncher.ai.AiConfig
import com.ajstudio.pomodecklauncher.ai.CloudGuard
import com.ajstudio.pomodecklauncher.domain.QuickChat
import com.ajstudio.pomodecklauncher.ui.ChatWidgetHost
import com.ajstudio.pomodecklauncher.ui.WidgetCardState
import com.ajstudio.pomodecklauncher.widget.BuildCopy
import com.ajstudio.pomodecklauncher.widget.BuildFail
import com.ajstudio.pomodecklauncher.widget.Cells
import com.ajstudio.pomodecklauncher.widget.ChangeCheck
import com.ajstudio.pomodecklauncher.widget.DailyCap
import com.ajstudio.pomodecklauncher.widget.Effect
import com.ajstudio.pomodecklauncher.widget.ModelReply
import com.ajstudio.pomodecklauncher.widget.RepairLoop
import com.ajstudio.pomodecklauncher.widget.RunResult
import com.ajstudio.pomodecklauncher.widget.TemplateId
import com.ajstudio.pomodecklauncher.widget.TemplateMatch
import com.ajstudio.pomodecklauncher.widget.TemplateParams
import com.ajstudio.pomodecklauncher.widget.Templates
import com.ajstudio.pomodecklauncher.widget.WState
import com.ajstudio.pomodecklauncher.widget.WidgetChange
import com.ajstudio.pomodecklauncher.widget.WidgetEngine
import com.ajstudio.pomodecklauncher.widget.WidgetLimits
import com.ajstudio.pomodecklauncher.widget.WidgetPatch
import com.ajstudio.pomodecklauncher.widget.WidgetPrompts
import com.ajstudio.pomodecklauncher.widget.WidgetRec
import com.ajstudio.pomodecklauncher.widget.WidgetSchedule
import com.ajstudio.pomodecklauncher.widget.WidgetValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.ZoneId
import java.util.Calendar

/** Cloud widget builds run here, so leaving the chat does not stop one while the app is open. */
object ChatBuilds { val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO) }

class UiMessage(val id: Long, val role: String, val text: String, val surface: Surface?)

/** [threadId] null shows the thread list. */
data class ChatUi(
    val threads: List<ChatThread> = emptyList(),
    val threadId: Long? = null,
    val messages: List<UiMessage> = emptyList(),
    val busy: Boolean = false,
    /** "Use cloud for this chat" for the open thread. Off until the person turns it on. */
    val cloudOn: Boolean = false,
)

/**
 * The chat: three lanes, one tool registry. Lane 1 is the offline parser, lane 2 asks the on-device model for one
 * JSON tool call, lane 3 asks the cloud (only when this thread allows it, or for one question the person sends).
 * A thread is only for reading back. Every model call is built from the new message, at most two earlier typed lines
 * and goal text (ChatPrompts). Message text is never logged.
 */
class ChatViewModel(app: Application) : AndroidViewModel(app), ChatWidgetHost {
    private val ctx get() = getApplication<Application>()
    private val store = SqliteUsageStore.get(app)
    private val registry = ToolRegistry()
    private val layouts = LayoutStore<AppEntry>(store, key = { it.key })
    @Volatile private var entries: List<AppEntry> = emptyList()
    private val core = ChatCore(registry, AndroidEnv())
    private val _ui = MutableStateFlow(ChatUi())
    val ui: StateFlow<ChatUi> = _ui

    /** Set by MainActivity: the "More detail" button on the screen time card. */
    var onOpenInsight: (() -> Unit)? = null

    private fun cloudKey(tid: Long) = "chat.cloud.$tid"

    /** Drafts made in a deleted chat go with it. Saved widgets stay. */
    private fun dropDrafts(tid: Long?) {
        store.widgets().filter { it.state == WidgetRec.DRAFT && (tid == null || it.thread == tid) }.forEach { store.softDelete(it.id, 1) }
        store.purgeDeleted(2)
    }

    /** A draft that was never saved is cleared after 7 days. */
    private fun expireDrafts() {
        val now = System.currentTimeMillis()
        store.widgets().filter { it.state == WidgetRec.DRAFT && now - it.updated > WidgetLimits.DRAFT_MS }.forEach { store.softDelete(it.id, 1) }
        store.purgeDeleted(2)
    }
    private fun chipLocal() = LOCAL_CHIP

    /** Set by the side panel's activity: a cloud "search" is answered in place, never opened in a browser. */
    @Volatile var panelMode = false

    /** A thread to show on the next [open] (set by the floating Pomo's "Open chat"). Used once. */
    @Volatile var startThread: Long? = null

    /** Called each time the chat opens. */
    fun open() {
        viewModelScope.launch {
            val (apps, threads) = withContext(Dispatchers.IO) { expireDrafts(); store.dropEmptyThreads(); Apps.load(ctx) to store.threads() }
            entries = apps
            _ui.value = ChatUi(threads = threads)
            val want = startThread?.also { startThread = null }
            if (want != null && threads.any { it.id == want }) showThread(want)
            else if (threads.isEmpty()) newThread()
        }
    }

    /**
     * The floating Pomo's quick ask: a new thread, the same lanes as the chat, then [done] with the thread id and Pomo's
     * reply line. Changes still wait behind their Confirm card in the thread, so nothing is changed from the overlay.
     */
    fun quickAsk(text: String, done: (threadId: Long, answer: String) -> Unit) {
        val t = text.trim()
        if (t.isEmpty()) return
        viewModelScope.launch {
            val (apps, id) = withContext(Dispatchers.IO) { Apps.load(ctx) to store.createThread(t.take(28), System.currentTimeMillis()) }
            entries = apps
            showThread(id)
            sendIn(id, t)
            val answer = _ui.value.messages.lastOrNull { it.role == "pomo" }?.text ?: HINT
            done(id, answer)
        }
    }

    fun newThread() {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { store.dropEmptyThreads(); store.createThread(ChatStore.NEW_CHAT, System.currentTimeMillis()) }
            showThread(id)
        }
    }

    fun openThread(id: Long) { viewModelScope.launch { withContext(Dispatchers.IO) { store.dropEmptyThreads(keep = id) }; showThread(id) } }

    fun backToList() {
        viewModelScope.launch { _ui.value = ChatUi(threads = withContext(Dispatchers.IO) { store.dropEmptyThreads(); store.threads() }) }
    }

    fun deleteThread(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dropDrafts(id); store.deleteThread(id); store.setMeta(cloudKey(id), "0") }
            _ui.value = ChatUi(threads = withContext(Dispatchers.IO) { store.threads() })
        }
    }

    fun deleteAllThreads() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dropDrafts(null); store.deleteAllThreads() }
            _ui.value = ChatUi()
        }
    }

    fun setCloud(on: Boolean) {
        val tid = _ui.value.threadId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.setMeta(cloudKey(tid), if (on) "1" else "0") }
            _ui.value = _ui.value.copy(cloudOn = on)
        }
    }

    private suspend fun showThread(id: Long) {
        // The cloud is the fallback by default when the phone has no model; a chat where it was switched off stays off.
        val (msgs, cloud, threads) = withContext(Dispatchers.IO) { Triple(store.messages(id), store.meta(cloudKey(id)) != "0", store.threads()) }
        _ui.value = ChatUi(threads = threads, threadId = id, messages = msgs.map(::toUi), cloudOn = cloud)
    }

    private suspend fun reload() {
        val tid = _ui.value.threadId ?: return
        val msgs = withContext(Dispatchers.IO) { store.messages(tid) }
        _ui.value = _ui.value.copy(messages = msgs.map(::toUi))
    }

    private fun toUi(m: ChatMessage) = UiMessage(m.id, m.role, m.text, CardJson.parse(m.cardJson))

    private suspend fun post(tid: Long, role: String, text: String, card: String?) {
        withContext(Dispatchers.IO) { store.addMessage(tid, role, text, card, System.currentTimeMillis()) }
        reload()
    }

    // --- Widgets in chat (v1.6 C1a) ---

    override val cards = mutableStateMapOf<String, WidgetCardState>()
    override var activeWid: String? by mutableStateOf(null)
    private val viewing = HashMap<String, Int>()
    private val wlock = Mutex()

    override fun load(wid: String) { viewModelScope.launch { refresh(wid) } }

    private suspend fun refresh(wid: String) {
        val now = System.currentTimeMillis()
        val keepInputs = cards[wid]?.inputs.orEmpty()
        val c = withContext(Dispatchers.IO) {
            val rec = store.widgets(includeDeleted = true).firstOrNull { it.id == wid }
            if (rec == null) WidgetCardState(null, null, WState(), emptyList(), now = now) else {
                val spec = if (rec.spec == "{}") null else WidgetValidator.validate(rec.spec).spec
                val st = spec?.let { store.loadState(it, wid) } ?: WState()
                val v = viewing[wid]
                val vspec = v?.let { store.oldSpec(wid, it) }?.let { WidgetValidator.validate(it).spec }
                WidgetCardState(rec, spec, st, store.versions(wid), if (vspec != null) v else null, vspec, keepInputs, now)
            }
        }
        cards[wid] = c
    }

    override fun input(wid: String, id: String, v: String) {
        activeWid = wid
        cards[wid]?.let { cards[wid] = it.copy(inputs = it.inputs + (id to v)) }
    }

    override fun act(wid: String, action: String, rowId: Long?) {
        activeWid = wid
        viewModelScope.launch {
            wlock.withLock {
                val c = cards[wid] ?: return@withLock
                val spec = c.spec ?: return@withLock
                // shortcut: widgets that fetch from a connection run from the home page, not in chat.
                if (WidgetSchedule.hasCall(spec, action)) return@withLock
                val now = System.currentTimeMillis()
                when (val r = WidgetEngine.run(spec, c.state, action, rowId, c.inputs, now)) {
                    is RunResult.Ok -> {
                        withContext(Dispatchers.IO) { if (r.changed && r.state != c.state) store.saveState(wid, r.state); store.logRun(wid, now, action, true, "") }
                        if (r.clearInputs.isNotEmpty()) cards[wid] = c.copy(inputs = c.inputs - r.clearInputs.toSet())
                        for (e in r.effects) if (e is Effect.OpenApp) openApp(e.label)
                    }
                    is RunResult.Failed -> withContext(Dispatchers.IO) { store.logRun(wid, now, action, false, r.code) }
                }
                refresh(wid)
            }
        }
    }

    override fun setVar(wid: String, varId: String, value: String, action: String?) {
        activeWid = wid
        viewModelScope.launch {
            wlock.withLock {
                val c = cards[wid] ?: return@withLock
                val def = c.spec?.vars?.firstOrNull { it.id == varId } ?: return@withLock
                withContext(Dispatchers.IO) { store.saveState(wid, c.state.copy(vars = c.state.vars + (varId to WidgetEngine.coerce(def.type, value)))) }
                refresh(wid)
            }
            if (action != null) act(wid, action, null)
        }
    }

    override fun timer(minutes: Int, label: String) { ActionRunner.run(ctx, Action.Timer(minutes.coerceIn(1, 180), label)) }

    override fun openApp(label: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Apps.load(ctx).firstOrNull { it.label.equals(label, ignoreCase = true) } }?.let { Apps.launch(ctx, it) }
        }
    }

    override fun view(wid: String, rev: Int?) {
        activeWid = wid
        if (rev == null) viewing.remove(wid) else viewing[wid] = rev
        viewModelScope.launch { refresh(wid) }
    }

    override fun save(wid: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.widgets().firstOrNull { it.id == wid }?.let { store.saveWidget(it.copy(state = WidgetRec.SAVED, updated = System.currentTimeMillis())) } }
            refresh(wid)
        }
    }

    override fun clearTest(wid: String) {
        viewModelScope.launch {
            wlock.withLock { cards[wid]?.spec?.let { s -> withContext(Dispatchers.IO) { store.saveState(wid, WidgetEngine.initial(s)) } } }
            refresh(wid)
        }
    }

    override fun remove(wid: String) {
        viewModelScope.launch { withContext(Dispatchers.IO) { store.softDelete(wid, System.currentTimeMillis()) }; refresh(wid) }
    }

    override fun bringBack(wid: String) { viewModelScope.launch { withContext(Dispatchers.IO) { store.restore(wid) }; refresh(wid) } }

    override fun suggest(wid: String, text: String) { activeWid = wid; send(text) }

    override fun useVersion(wid: String, rev: Int) {
        val tid = _ui.value.threadId ?: return
        viewModelScope.launch { goTo(tid, wid, rev, ack = false) }
    }

    /** Back to an older version as a NEW version (history is never rewritten). Asks first when entries would be hidden. */
    private suspend fun goTo(tid: Long, wid: String, rev: Int, ack: Boolean) {
        val json = withContext(Dispatchers.IO) { store.oldSpec(wid, rev) } ?: return post(tid, "pomo", "I cannot find that version any more.", Cards.chipOnly(LOCAL_CHIP))
        when (val r = commit(wid, json, "Went back to version $rev", "user", ack)) {
            Commit.Done -> { viewing.remove(wid); refresh(wid); post(tid, "pomo", "Went back to version $rev. It is now the latest.", Cards.chipOnly(LOCAL_CHIP)) }
            is Commit.NeedAck -> post(tid, "pomo", "Going back hides some entries.", Cards.widgetHides(wid, rev, r.what))
            is Commit.Refused -> post(tid, "pomo", "I cannot go back to that one. Nothing was changed.", Cards.chipOnly(LOCAL_CHIP))
            Commit.Stale -> post(tid, "pomo", STALE_LINE, Cards.chipOnly(LOCAL_CHIP))
        }
    }

    private sealed class Commit {
        data object Done : Commit()
        class NeedAck(val what: String) : Commit()
        class Refused(val errors: String) : Commit()
        data object Stale : Commit()
    }

    /** One checked change in one transaction. A stale rev is retried once on the fresh row; a second miss is reported. */
    private suspend fun commit(wid: String, newJson: String, note: String, src: String, ack: Boolean): Commit = withContext(Dispatchers.IO) {
        wlock.withLock {
            for (attempt in 0..1) {
                val now = System.currentTimeMillis()
                val rec = store.widgets().firstOrNull { it.id == wid && it.deletedAt == 0L } ?: return@withLock Commit.Refused("gone")
                val old = WidgetValidator.validate(rec.spec).spec ?: return@withLock Commit.Refused("old")
                val new = WidgetValidator.validate(newJson).spec ?: return@withLock Commit.Refused("new")
                val check = ChangeCheck.check(old, new, store.loadState(old, wid), now)
                if (!check.ok) return@withLock Commit.Refused(check.errors.joinToString { it.code })
                if (check.drops.isNotEmpty() && !ack) return@withLock Commit.NeedAck(check.drops.joinToString { "${it.label} (${it.count})" })
                if (store.applyChange(wid, rec.rev, newJson, new.name.take(30), note, src, now)) return@withLock Commit.Done
            }
            Commit.Stale
        }
    }

    private suspend fun applyPatch(tid: Long, wid: String, patch: String, src: String, chip: String) {
        val rec = withContext(Dispatchers.IO) { store.widgets().firstOrNull { it.id == wid && it.deletedAt == 0L } } ?: return
        when (val r = WidgetPatch.apply(rec.spec, patch)) {
            is WidgetPatch.Result.Refused -> post(tid, "pomo", "I could not make that change. Nothing was changed.", Cards.chipOnly(chip))
            is WidgetPatch.Result.Ok -> when (val c = commit(wid, r.applied.json, r.applied.note, src, ack = false)) {
                Commit.Done -> { viewing.remove(wid); refresh(wid); post(tid, "pomo", r.applied.note.ifBlank { "Done" } + ". It is version ${rec.rev + 1} now.", Cards.chipOnly(chip)) }
                is Commit.NeedAck -> post(tid, "pomo", "That would hide some entries (${c.what}). I left it as it was.", Cards.chipOnly(chip))
                is Commit.Refused -> post(tid, "pomo", "I could not make that change. Nothing was changed.", Cards.chipOnly(chip))
                Commit.Stale -> post(tid, "pomo", STALE_LINE, Cards.chipOnly(chip))
            }
        }
    }

    private suspend fun activeRec(tid: Long): WidgetRec? = withContext(Dispatchers.IO) {
        val mine = store.widgets().filter { it.thread == tid && (it.state == WidgetRec.DRAFT || it.state == WidgetRec.SAVED) && it.spec != "{}" && it.err.isBlank() }
        mine.firstOrNull { it.id == activeWid } ?: mine.maxByOrNull { it.created }
    }

    /** Widget asks and changes, before the general lanes. True when the message was handled here. */
    private suspend fun widgetLane(tid: Long, text: String): Boolean {
        val active = activeRec(tid)
        val spec = active?.let { WidgetValidator.validate(it.spec).spec }
        if (active != null && spec != null) {
            when (val plan = WidgetChange.parse(text, spec)) {
                is WidgetChange.Plan.Patch -> { activeWid = active.id; applyPatch(tid, active.id, plan.json, "local", LOCAL_CHIP); return true }
                WidgetChange.Plan.Back -> {
                    val prev = withContext(Dispatchers.IO) { store.versions(active.id).lastOrNull() }
                    if (prev == null) post(tid, "pomo", "There is nothing to go back to yet.", Cards.chipOnly(LOCAL_CHIP)) else goTo(tid, active.id, prev.rev, ack = false)
                    return true
                }
                is WidgetChange.Plan.Say -> { post(tid, "pomo", plan.text, Cards.chipOnly(LOCAL_CHIP)); return true }
                null -> {}
            }
        }
        if (QuickChat.isWidgetAsk(text)) { newWidget(tid, text); return true }
        if (active != null && spec != null && WidgetChange.looksLikeChange(text)) {
            val local = withContext(Dispatchers.IO) { ToolMap.fromText(text) != null || LocalParser.parse(text, entries) != null }
            if (!local) { askSendChange(tid, active, text); return true }
        }
        return false
    }

    private fun changeKey(now: Long) = DailyCap.key(now).replace("w.builds.", "w.changes.")

    private suspend fun askSendChange(tid: Long, active: WidgetRec, text: String) {
        val now = System.currentTimeMillis()
        if ((store.meta(changeKey(now))?.toIntOrNull() ?: 0) >= CHANGE_CAP) return post(tid, "pomo", CHANGE_CAP_LINE, Cards.chipOnly(LOCAL_CHIP))
        activeWid = active.id
        val ask = WidgetPrompts.cleanAsk(text)
        post(tid, "pomo", SEND_CHANGE, Cards.widgetSend("change", active.id, ask, SEND_CHANGE, "\"$ask\"\nYour widget's layout is included. Your entries are not."))
    }

    private suspend fun newWidget(tid: Long, text: String) {
        val all = withContext(Dispatchers.IO) { store.widgets() }
        if (!WidgetLimits.canKeep(all)) return post(tid, "pomo", "That is the most widgets for now. Remove one to make room.", Cards.chipOnly(LOCAL_CHIP))
        if (!WidgetLimits.canDraft(all)) return post(tid, "pomo", "You have ${WidgetLimits.DRAFTS} widgets waiting in chats. Save one or remove one first.", Cards.chipOnly(LOCAL_CHIP))
        val m = TemplateMatch.match(text)?.takeIf { it.id != TemplateId.API }
        if (m != null) {
            val wid = withContext(Dispatchers.IO) { createDraft(tid, text, Templates.build(m.id, m.params), "template", "Started from a template") }
            if (wid == null) return post(tid, "pomo", HINT, Cards.chipOnly(LOCAL_CHIP))
            activeWid = wid
            return post(tid, "pomo", "Here is your ${m.id.title.lowercase()}.", Cards.widget(wid, LOCAL_CHIP))
        }
        if (smartStart(tid, text)) return
        val now = System.currentTimeMillis()
        if (!DailyCap.allowed(DailyCap.used(store::meta, now), AiConfig.build.dailyCap)) return post(tid, "pomo", BuildCopy.line(BuildFail.DAILY), templatesCard(text, ""))
        val ask = WidgetPrompts.cleanAsk(text)
        post(tid, "pomo", SEND_BUILD, Cards.widgetSend("build", "", ask, SEND_BUILD, "\"$ask\"\nSends these words and the widget size. Nothing else."))
    }

    // --- Widgets built from live data (store entries + a real test call + a live check) ---

    /** A widget ask that needs a city and has none: the words wait here for the person's one-line answer. */
    private class PendingCity(val tid: Long, val ask: String)
    @Volatile private var pendingCity: PendingCity? = null

    private fun smartCatalogue() = com.ajstudio.pomodecklauncher.widget.smart.SmartRuntime.catalogue(ctx)

    /**
     * True when the ask names data the store has (weather, exchange rates and so on): it is handled here, with one yes from the person.
     * The yes covers what is sent (their words and the shape of each answer) and the connections that get added (none needs a key).
     */
    private suspend fun smartStart(tid: Long, ask: String, cityNow: String? = null): Boolean {
        val entries = CatalogueSelect.pick(ask, smartCatalogue())
        if (entries.isEmpty()) return false
        entries.firstOrNull { it.keyNeeded }?.let {
            post(tid, "pomo", "${it.name} needs a key. Add it from the Store, then ask again. The key stays on this phone.", Cards.chipOnly(LOCAL_CHIP))
            return true
        }
        var city = ""
        if (entries.any { CatalogueSelect.needsPlace(it) }) {
            city = cityNow ?: PlaceText.fromAsk(ask) ?: withContext(Dispatchers.IO) { PlaceText.fromFacts(store.all().map { it.text }) }.orEmpty()
            if (city.isBlank()) {
                pendingCity = PendingCity(tid, ask)
                post(tid, "pomo", "Which city should this use? I will remember it on this phone. I never read your location.", Cards.chipOnly(LOCAL_CHIP))
                return true
            }
        }
        val add = withContext(Dispatchers.IO) { SmartRuntime.missing(store, entries) }
        val names = entries.joinToString(", ") { it.name }
        val detail = "Sends your words and the shape of the answers from $names (field names and one sample value each). " +
            (if (add.isEmpty()) "" else "Adds ${add.joinToString(", ") { it.name }} as a connection, no key needed. ") +
            (if (city.isBlank()) "" else "Your city stays on this phone. ") + "Nothing else."
        post(tid, "pomo", "Build it from live data?", Cards.smartSend(ask, entries.map { it.id }, city, "Build a widget from $names", detail))
        return true
    }

    /** The one progress line: the same message is rewritten as the build moves, then becomes the widget or the plain reason. */
    private fun runSmart(msgId: Long, tid: Long, ask: String, ids: List<String>, city: String) {
        ChatBuilds.scope.launch {
            val now = System.currentTimeMillis()
            fun line(s: String) { store.updateMessage(msgId, s, Cards.note(s, "cloud")); viewModelScope.launch { reload() } }
            if (!DailyCap.allowed(DailyCap.used(store::meta, now), AiConfig.build.dailyCap)) { line(BuildCopy.line(BuildFail.DAILY)); return@launch }
            store.setMeta(DailyCap.key(now), (DailyCap.used(store::meta, now) + 1).toString())
            line("Checking data")
            val deps = SmartRuntime.deps(ctx, store) { line(it) }
            val entries = ids.mapNotNull { id -> deps.catalogue.firstOrNull { it.id == id } }
            val out = SmartBuild(deps, AiConfig.build).run(ask, entries, city.ifBlank { null })
            AiDiag.d { "smart build: chosen=${out.trace.chosen} probes=${out.trace.probes} tries=${out.trace.tries} ready=${out is SmartResult.Ready}" }
            when (out) {
                is SmartResult.Failed -> line(out.line)
                is SmartResult.Ready -> {
                    val wid = createDraft(tid, ask, out.json, "cloud", "Built from live data")
                    if (wid == null) { line("The widget did not pass its checks. Nothing was made."); return@launch }
                    store.saveState(wid, out.state)
                    store.setMeta(WidgetRefresh.okKey(wid), System.currentTimeMillis().toString())
                    if (city.isNotBlank()) withContext(Dispatchers.IO) { rememberCity(city) }
                    activeWid = wid
                    store.updateMessage(msgId, "Here is your widget, with live values.", Cards.widgetWithSources(wid, out.sources, "cloud"))
                    withContext(Dispatchers.Main) { reload(); refresh(wid) }
                }
            }
        }
    }

    private fun rememberCity(city: String) {
        if (store.all().any { PlaceText.fromFacts(listOf(it.text)) != null }) return
        store.add(MemKind.FACT, PlaceText.fact(city), System.currentTimeMillis())
    }

    private fun templatesCard(ask: String, line: String) = Cards.widgetTemplates(line.ifBlank { "Pick one to start from." }, ask,
        listOf(TemplateId.TRACKER, TemplateId.COUNTER, TemplateId.CHECKLIST, TemplateId.NOTES, TemplateId.TIMER).map { it.name to it.title })

    /** Writes a draft widget row and its first state. Null when the spec does not pass the validator. */
    private fun createDraft(tid: Long, ask: String, specJson: String, source: String, note: String): String? {
        val spec = WidgetValidator.validate(specJson).spec ?: return null
        val now = System.currentTimeMillis()
        val id = "c" + UUID.randomUUID().toString().replace("-", "").take(10)
        store.saveWidget(WidgetRec(id, spec.name.take(30), specJson, 1, WidgetRec.DRAFT, source, -1, Cells(0, 0, spec.w, spec.h), "card", ask.take(200), note, "", 0, now, now, tid))
        store.saveState(id, WidgetEngine.initial(spec))
        return id
    }

    private suspend fun msgOf(wid: String): ChatMessage? = withContext(Dispatchers.IO) {
        val tid = store.widgets(includeDeleted = true).firstOrNull { it.id == wid }?.thread ?: return@withContext null
        store.messages(tid).lastOrNull { it.cardJson?.contains("\"wid\":\"$wid\"") == true }
    }

    private suspend fun startBuild(msgId: Long, tid: Long, ask: String) {
        val now = System.currentTimeMillis()
        val wid = withContext(Dispatchers.IO) {
            val id = "c" + UUID.randomUUID().toString().replace("-", "").take(10)
            store.saveWidget(WidgetRec(id, "New widget", "{}", 1, WidgetRec.DRAFT, "cloud", -1, Cells(0, 0, 2, 2), "card", ask, BuildCopy.READING, "", 0, now, now, tid))
            store.setMeta(DailyCap.key(now), (DailyCap.used(store::meta, now) + 1).toString())
            id
        }
        activeWid = wid
        replace(msgId, "Building your widget.", Cards.widget(wid, "cloud"))
        runBuild(wid)
    }

    /** The cloud build runs in the app scope, so leaving this chat does not stop it while the app is open. A restart leaves the card to time out and offer Try again. */
    private fun runBuild(wid: String) {
        ChatBuilds.scope.launch {
            val rec0 = store.widgets().firstOrNull { it.id == wid } ?: return@launch
            fun live() = store.widgets().firstOrNull { it.id == wid }?.takeIf { it.deletedAt == 0L && it.spec == "{}" && it.err.isBlank() }
            val step = { s: String -> live()?.let { store.saveWidget(it.copy(step = s, updated = System.currentTimeMillis())) }; Unit }
            // Only the typed words and the size go. No connection shapes, no entries, nothing else.
            val outcome = RepairLoop.run(rec0.ask, 2, 2, AiConfig.build, { HybridAi.buildWidget(it) }, step)
            val now = System.currentTimeMillis()
            val cur = live() ?: return@launch   // cancelled or removed while the model was answering
            var chip = "cloud"
            when (outcome) {
                is RepairLoop.Outcome.Ready -> {
                    chip = if (outcome.source == Source.CLOUD) "cloud" else "on phone"
                    store.saveWidget(cur.copy(name = outcome.spec.name.take(30), spec = outcome.json, source = "cloud", step = "Built from your words", err = "", updated = now, cells = Cells(0, 0, outcome.spec.w, outcome.spec.h)))
                    store.saveState(wid, WidgetEngine.initial(outcome.spec))
                }
                is RepairLoop.Outcome.Invalid -> store.saveWidget(cur.copy(step = "", err = BuildFail.INVALID.name, updated = now))
                is RepairLoop.Outcome.Failed -> store.saveWidget(cur.copy(step = "", err = outcome.why.name, updated = now))
            }
            if (outcome is RepairLoop.Outcome.Ready) msgOf(wid)?.let { store.updateMessage(it.id, "Here is your widget.", Cards.widget(wid, chip)) }
            withContext(Dispatchers.Main) { refresh(wid) }
        }
    }

    override fun retry(wid: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.widgets().firstOrNull { it.id == wid }?.let { store.saveWidget(it.copy(spec = "{}", err = "", step = BuildCopy.READING, updated = System.currentTimeMillis())) } }
            refresh(wid)
            runBuild(wid)
        }
    }

    override fun cancelBuild(wid: String) {
        viewModelScope.launch {
            val m = msgOf(wid)
            withContext(Dispatchers.IO) { store.softDelete(wid, 1) }
            if (m != null) replace(m.id, BuildCopy.line(BuildFail.CANCELLED), Cards.note(BuildCopy.line(BuildFail.CANCELLED)))
        }
    }

    override fun useTemplate(wid: String) {
        viewModelScope.launch {
            val m = msgOf(wid)
            val ask = withContext(Dispatchers.IO) { store.widgets().firstOrNull { it.id == wid }?.ask.orEmpty().also { store.softDelete(wid, 1) } }
            if (m != null) replace(m.id, BuildCopy.KEPT, templatesCard(ask, BuildCopy.KEPT))
        }
    }

    private suspend fun startChange(msgId: Long, tid: Long, wid: String, text: String) {
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) { store.setMeta(changeKey(now), ((store.meta(changeKey(now))?.toIntOrNull() ?: 0) + 1).toString()) }
        replace(msgId, "Working on it.", Cards.note("Working on it.", "cloud"))
        val rec = withContext(Dispatchers.IO) { store.widgets().firstOrNull { it.id == wid && it.deletedAt == 0L } }
            ?: return replace(msgId, "That widget is gone.", Cards.note("That widget is gone."))
        val cfg = AiConfig.build.copy(maxOutputTokens = 1024, repairMax = 1)
        val out = WidgetChange.run(text, rec.spec, { p -> CloudGuard.run(30_000L, { ModelReply("", BuildFail.TIMEOUT) }) { HybridAi.buildWidget(p, cfg) } }, repairs = 1)
        val ask = WidgetPrompts.cleanAsk(text)
        val rebuild = Cards.widgetSend("build", "", ask, SEND_BUILD, "\"$ask\"\nSends these words and the widget size. Nothing else.")
        when (out) {
            is WidgetChange.Out.Ok -> when (val c = commit(wid, out.applied.json, out.applied.note, "cloud", ack = false)) {
                Commit.Done -> { viewing.remove(wid); refresh(wid); replace(msgId, "Done.", Cards.note(out.applied.note.ifBlank { "Done" } + ". It is version ${rec.rev + 1} now.", "cloud")) }
                is Commit.NeedAck -> replace(msgId, "Left it as it was.", Cards.note("That would hide some entries (${c.what}). I left it as it was.", "cloud"))
                is Commit.Refused -> replace(msgId, "Left it as it was.", Cards.note("I could not make that change. Nothing was changed.", "cloud"))
                Commit.Stale -> replace(msgId, STALE_LINE, Cards.note(STALE_LINE, "cloud"))
            }
            WidgetChange.Out.Cannot, WidgetChange.Out.Invalid -> {
                replace(msgId, "Not this way.", Cards.note("I could not do that as a change. Try other words, or build a new widget from your words.", "cloud"))
                post(tid, "pomo", SEND_BUILD, rebuild)
            }
            is WidgetChange.Out.Failed -> replace(msgId, "Not now.", Cards.note(BuildCopy.line(out.why), LOCAL_CHIP))
        }
    }

    // --- Sending ---

    fun send(text: String) {
        val t = text.trim()
        val tid = _ui.value.threadId ?: return
        if (t.isEmpty() || _ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true)
        viewModelScope.launch {
            sendIn(tid, t)
        }
    }

    private suspend fun sendIn(tid: Long, t: String) {
        _ui.value = _ui.value.copy(busy = true)
        try {
            val prev = withContext(Dispatchers.IO) { store.messages(tid).filter { it.role == "user" }.map { it.text } }
            if (prev.isEmpty()) withContext(Dispatchers.IO) { store.renameThread(tid, t.take(28)) }
            post(tid, "user", t, null)
            respond(tid, t, prev)
        } finally {
            _ui.value = _ui.value.copy(busy = false, threads = withContext(Dispatchers.IO) { store.threads() })
        }
    }

    /** A picture, screenshot or document for the next message, set by the bubble just before it asks. Used once. */
    @Volatile var nextFile: com.ajstudio.pomodecklauncher.domain.QuickFile? = null

    private suspend fun respond(tid: Long, text: String, prev: List<String>) {
        // A message with a file needs a model that can see it: that is the cloud. The phone's small model and the rules cannot.
        nextFile?.let { f ->
            nextFile = null
            if (!HybridAi.configured) return post(tid, "pomo", Warm.NOT_SET_UP, Cards.note(Warm.NOT_SET_UP))
            val bytes = withContext(Dispatchers.IO) { runCatching { java.io.File(f.path).readBytes() }.getOrNull() }
                ?: return post(tid, "pomo", FILE_GONE, Cards.note(FILE_GONE))
            return cloud(tid, text, prev, bytes to (if (f.isImage) "image/jpeg" else mimeOf(f.name)))
        }
        // The one-line answer to "Which city?" for a widget that was waiting.
        pendingCity?.let { p ->
            if (p.tid == tid) {
                pendingCity = null
                val city = text.trim().split(Regex("\\s+")).joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }
                if (text.trim().length in 2..40 && !text.contains('?')) { if (smartStart(tid, p.ask, city)) return }
            }
        }
        // Widgets first: a change to the widget in this chat, or a new widget ask.
        if (!(HybridAi.configured && ToolMap.isCompound(text)) && widgetLane(tid, text)) return
        // Lane 1: the offline parser. Instant, no model.
        // A request with several parts ("hide Clock and set a 20 minute limit on it") goes to the agent when there is one:
        // the offline parser reads only one simple command and would do the wrong half (it reads "20 minute" as a timer).
        val compound = HybridAi.configured && ToolMap.isCompound(text)
        val plan = withContext(Dispatchers.IO) { if (compound || ToolMap.fromText(text) != null) null else LocalParser.parse(text, entries) }
        val local = if (compound) null else ToolMap.fromText(text) ?: plan?.let { ToolMap.fromAction(it.action) }
        if (local != null) { AiDiag.d { "lane=LocalParser tool=${local.tool}" }; return step(tid, local, chipLocal()) }

        // Lane 2: the on-device model, for one JSON tool call.
        val goalLocal = withContext(Dispatchers.IO) { Recall.pick(store.all(), text, Route.ON_DEVICE_ONLY) }
        val reply = HybridAi.askOnDevice(ChatPrompts.onDevice(text, prev, goalLocal, registry))
        AiDiag.d { "lane=on-device error=${reply.error != null} unavailable=${reply.unavailable} device=${reply.device} source=${reply.source}" }
        if (reply.error == null) {
            val chip = Source.ON_DEVICE.chip()
            return when (val p = ToolJson.parse(reply.text, registry)) {
                is ToolJson.Parsed.Ok -> step(tid, p.call, chip)
                is ToolJson.Parsed.Say -> post(tid, "pomo", p.text, Cards.chipOnly(chip))
                // The small model could not shape an answer: the cloud agent tries, rather than a canned hint.
                is ToolJson.Parsed.Bad -> if (_ui.value.cloudOn && HybridAi.configured) cloud(tid, text, prev) else post(tid, "pomo", HINT, Cards.chipOnly(chip))
            }
        }
        // The phone's model is busy or failed: the cloud answers when allowed, instead of an error line.
        if (!reply.unavailable) return if (_ui.value.cloudOn && HybridAi.configured) cloud(tid, text, prev) else post(tid, "pomo", reply.error, Cards.chipOnly(LOCAL_CHIP))
        // No on-device model. Lane 3 only when this chat allows it; otherwise ask about this one question.
        if (_ui.value.cloudOn) return cloud(tid, text, prev)
        post(tid, "pomo", Warm.ASK_CLOUD, Cards.consent(text, "Sends your message and your goal text to the cloud." +
            (if (com.ajstudio.pomodecklauncher.domain.CloudSummary.isOn(store::meta)) com.ajstudio.pomodecklauncher.domain.CloudSummary.CONSENT_EXTRA else " Nothing else.")))
    }

    /** Lane 3: one cloud call. Message, up to two earlier typed lines and goal text only. */
    private fun mimeOf(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"; "txt", "md" -> "text/plain"; "csv" -> "text/csv"; "png" -> "image/png"; "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    private suspend fun cloud(tid: Long, text: String, prev: List<String>, file: Pair<ByteArray, String>? = null) {
        val goal = withContext(Dispatchers.IO) { Recall.pick(store.all(), text, Route.CLOUD_POSSIBLE) }
        // The usage summary goes only when the person turned that switch on in Deck, Privacy.
        val usage = com.ajstudio.pomodecklauncher.ai.LiveAi.cloudUsage(ctx)
        val agent = HybridAi.cloudAgent(ChatPrompts.agentUser(text, prev, goal, usage), registry, panelMode, file)
        if (agent == null) {
            val line = if (!HybridAi.configured) Warm.NOT_SET_UP else Warm.CLOUD_PAUSED
            AiDiag.d { "lane=cloud unavailable configured=${HybridAi.configured}" }
            return post(tid, "pomo", line, Cards.note(line))
        }
        val chip = Source.CLOUD.chip()
        // The loop runs the tools on the IO pool; every model call inside it has its own time limit.
        val out = withContext(Dispatchers.IO) { AgentLoop(core).run(agent, chip) }
        AiDiag.d { "lane=cloud model=${AiConfig.routing.cloudModel} steps=${out.steps} modelCalls=${out.modelCalls} posted=${out.posted.size} end=${out.end.javaClass.simpleName}" }
        out.posted.forEach { post(tid, "pomo", it.text, it.cardJson) }
        when (val e = out.end) {
            is AgentLoop.End.Text ->
                if (e.text.isNotBlank()) post(tid, "pomo", e.text.take(AGENT_REPLY_CHARS), Cards.chipOnly(chip))
                else if (out.posted.isEmpty()) post(tid, "pomo", EMPTY_REPLY, Cards.note(EMPTY_REPLY))
            // A failure is shown as a failure, with its reason. It is never dressed up as Pomo's answer.
            is AgentLoop.End.Failed -> post(tid, "pomo", CloudFail.line(e.why), Cards.note(CloudFail.line(e.why)))
            AgentLoop.End.Capped -> post(tid, "pomo", CAPPED, Cards.note(CAPPED))
        }
        afterChange()
    }

    private suspend fun step(tid: Long, call: ToolCall, chip: String) {
        val s = withContext(Dispatchers.IO) {
            runCatching { core.handle(call, chip) }.getOrElse { ChatCore.Step.Reply(Warm.CANT_REACH, Cards.chipOnly(chip)) }
        }
        when (s) {
            is ChatCore.Step.Reply -> post(tid, "pomo", liveUsage(call, s.text), s.cardJson)
            is ChatCore.Step.Ask -> post(tid, "pomo", s.text, s.cardJson)
        }
        afterChange()
    }

    /**
     * The usage reply: the numbers are on the card, and Pomo's sentence over it is written live on this phone from the digest
     * (or stated as plain facts). No line means the plain heading stays. Never the cloud: usage lines never leave the phone.
     */
    private suspend fun liveUsage(call: ToolCall, text: String): String {
        if (call.tool != "usage_summary" || text != USAGE_HEAD) return text
        return com.ajstudio.pomodecklauncher.ai.LiveAi.line(ctx, com.ajstudio.pomodecklauncher.domain.LineKind.USAGE_REPLY, asked = true)?.text ?: text
    }

    /**
     * The peek panel's ask: same lanes as [quickAsk], but every panel ask lands in ONE rolling "Quick asks" thread per day.
     * [done] gets the thread id and Pomo's last message (id, text, card), so the panel can show it and run its card buttons.
     */
    fun panelAsk(text: String, done: (threadId: Long, last: UiMessage?) -> Unit) {
        val t = text.trim()
        if (t.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val (apps, id) = withContext(Dispatchers.IO) {
                val today = PeekThreads.dayKey(now, ZoneId.systemDefault())
                val keep = PeekThreads.reuse(store.meta(PeekSettings.THREAD), today, store.threads().map { it.id }.toSet())
                Apps.load(ctx) to (keep ?: store.createThread(PeekThreads.TITLE, now).also { store.setMeta(PeekSettings.THREAD, PeekThreads.stored(today, it)) })
            }
            entries = apps
            showThread(id)
            sendIn(id, t)
            withContext(Dispatchers.IO) { store.renameThread(id, PeekThreads.TITLE) }   // sendIn names an empty thread after the question
            done(id, _ui.value.messages.lastOrNull { it.role == "pomo" })
        }
    }

    /** The panel's own path for a card button: no open thread needed. Returns Pomo's text and a card (a Confirm for tools that change something). */
    fun panelStep(call: ToolCall, chip: String, done: (text: String, cardJson: String?) -> Unit) {
        viewModelScope.launch {
            val s = withContext(Dispatchers.IO) { runCatching { core.handle(call, chip) }.getOrElse { ChatCore.Step.Reply(Warm.CANT_REACH, Cards.chipOnly(chip)) } }
            when (s) { is ChatCore.Step.Reply -> done(s.text, s.cardJson); is ChatCore.Step.Ask -> done(s.text, s.cardJson) }
        }
    }

    /** The panel's Confirm button for a [panelStep] card. Same re-validation as the chat's. */
    fun panelConfirm(a: CardAction, chip: String?, done: (text: String, cardJson: String?) -> Unit) {
        viewModelScope.launch {
            val call = ToolCall(a.context["tool"].orEmpty(), argsOf(a.context["args"]))
            val s = withContext(Dispatchers.IO) { runCatching { core.confirmed(call, chip) }.getOrElse { ChatCore.Step.Reply(Warm.CANT_REACH, Cards.chipOnly(chip.orEmpty())) } }
            when (s) { is ChatCore.Step.Reply -> done(s.text, s.cardJson); is ChatCore.Step.Ask -> done(s.text, s.cardJson) }
        }
    }
    // --- Card buttons ---

    fun onCardAction(msgId: Long, a: CardAction) {
        val tid = _ui.value.threadId ?: return
        viewModelScope.launch {
            val chip = _ui.value.messages.firstOrNull { it.id == msgId }?.surface?.chip
            when (a.name) {
                Cards.CONFIRM_ACT -> {
                    val call = ToolCall(a.context["tool"].orEmpty(), argsOf(a.context["args"]))
                    val s = withContext(Dispatchers.IO) {
                        runCatching { core.confirmed(call, chip) }.getOrElse { ChatCore.Step.Reply(Warm.CANT_REACH, Cards.chipOnly(chip.orEmpty())) }
                    }
                    when (s) {
                        is ChatCore.Step.Reply -> replace(msgId, s.text, s.cardJson)
                        is ChatCore.Step.Ask -> replace(msgId, s.text, s.cardJson)
                    }
                    afterChange()
                }
                Cards.CANCEL -> replace(msgId, "Okay, I left it as it was.", Cards.note("Okay, I left it as it was.", chip))
                Cards.KEEP_HERE -> when (a.context["kind"]) {
                    "build" -> replace(msgId, BuildCopy.KEPT, templatesCard(a.context["text"].orEmpty(), BuildCopy.KEPT))
                    "change", "smart" -> replace(msgId, "Okay. Nothing was sent.", Cards.note("Okay. Nothing was sent. That stayed on your phone.", chip))
                    else -> replace(msgId, Warm.KEPT_LOCAL, Cards.note(Warm.KEPT_LOCAL, chip))
                }
                Cards.SMART_SEND -> {
                    val ids = a.context["ids"].orEmpty().split(',').filter { it.isNotBlank() }
                    replace(msgId, "Checking data", Cards.note("Checking data", "cloud"))
                    runSmart(msgId, tid, a.context["text"].orEmpty(), ids, a.context["city"].orEmpty())
                }
                Cards.WIDGET_SEND -> when (a.context["kind"]) {
                    "build" -> startBuild(msgId, tid, a.context["text"].orEmpty())
                    "change" -> startChange(msgId, tid, a.context["wid"].orEmpty(), a.context["text"].orEmpty())
                }
                Cards.WIDGET_TEMPLATE -> {
                    val id = runCatching { TemplateId.valueOf(a.context["id"].orEmpty()) }.getOrNull()
                    val ask = a.context["ask"].orEmpty()
                    val params = TemplateMatch.match(ask)?.takeIf { it.id == id }?.params ?: TemplateParams()
                    val wid = if (id == null) null else withContext(Dispatchers.IO) { createDraft(tid, ask, Templates.build(id, params), "template", "Started from a template") }
                    if (wid == null || id == null) replace(msgId, HINT, Cards.note(HINT, chip)) else { activeWid = wid; replace(msgId, "Here is your ${id.title.lowercase()}.", Cards.widget(wid, LOCAL_CHIP)) }
                }
                Cards.WIDGET_USE -> {
                    replace(msgId, "Going back.", Cards.note("Going back.", LOCAL_CHIP))
                    goTo(tid, a.context["wid"].orEmpty(), a.context["rev"]?.toIntOrNull() ?: return@launch, ack = a.context["ack"] == "1")
                }
                Cards.OPEN_APP -> entries.firstOrNull { it.component.packageName == a.context["pkg"] }?.let { Apps.launch(ctx, it) }
                Cards.OPEN_ACCESS -> ctx.startActivity(Ghosts.accessIntent(ctx))
                Cards.OPEN_INSIGHT -> onOpenInsight?.invoke()
                Cards.UNDO_LAYOUT -> {
                    val ok = withContext(Dispatchers.IO) { layouts.undo() }
                    val line = if (ok) "Put it back." else "I can't undo that any more."
                    replace(msgId, line, Cards.note(line, chip))
                }
                Cards.LIMIT_ON -> {
                    val pkg = a.context["pkg"].orEmpty(); val mins = a.context["minutes"]?.toIntOrNull() ?: return@launch
                    val on = a.context["on"] == "true"
                    withContext(Dispatchers.IO) { store.setLimit(pkg, mins, on) }
                    val label = entries.firstOrNull { it.component.packageName == pkg }?.label ?: "App"
                    replace(msgId, "Limit ${if (on) "on" else "off"} for $label.", Cards.limitSet(label, pkg, mins, on, chip, needsAccess = on && !Ghosts.hasAccess(ctx)))
                }
                Cards.SEND_ONCE -> {
                    val q = a.context["text"].orEmpty()
                    replace(msgId, "Sending just that question.", Cards.note("Sending just that question.", chip))
                    _ui.value = _ui.value.copy(busy = true)
                    try {
                        val prev = withContext(Dispatchers.IO) { store.messages(tid).filter { it.role == "user" }.map { it.text } }.dropLast(1)
                        cloud(tid, q, prev)
                    } finally { _ui.value = _ui.value.copy(busy = false) }
                }
            }
        }
    }

    private suspend fun replace(msgId: Long, text: String, card: String?) {
        withContext(Dispatchers.IO) { store.updateMessage(msgId, text, card) }
        reload()
    }

    private fun argsOf(json: String?): Map<String, String> = runCatching {
        val o = JSONObject(json.orEmpty()); o.keys().asSequence().associateWith { o.optString(it) }
    }.getOrDefault(emptyMap())

    // --- The phone side of the tools ---

    private inner class AndroidEnv : ToolEnv {
        private fun entry(a: AppRef) = entries.firstOrNull { it.label == a.label && it.component.packageName == a.pkg }
        override fun apps() = entries.map { AppRef(it.label, it.component.packageName) }
        override fun open(app: AppRef) { entry(app)?.let { Apps.launch(ctx, it) } }

        private fun move(app: AppRef, where: String, apply: Boolean): MoveCheck {
            val e = entry(app) ?: return MoveCheck(false, "I can't find that app.")
            val spot = Where.parse(where) ?: return MoveCheck(false, "I couldn't work out where.")
            val r: Resolved<AppEntry> = layouts.resolve(entries, Apps.dock(ctx, entries))
            val cols = LookPrefs.from(store::meta).columns
            // shortcut: page size is estimated from the column count; the home screen knows the real one. Fine for dock, first and beside; "page N" can differ by a few places.
            val caps = Reorder.Caps(cols * 3, cols * 5)
            val next = Reorder.place(Reorder.Arrangement(r.grid, r.dock), e, spot, caps) { it.label }
                ?: return MoveCheck(false, if (spot is Reorder.Spot.Dock) "The dock holds five apps. Move one out first?" else "I couldn't find a place for ${e.label} there.")
            if (next.grid == r.grid && next.dock == r.dock) return MoveCheck(false, "${e.label} is already there.")
            if (apply) {
                val label = UndoLabel.of(r.grid.map { it.label }, r.dock.map { it.label }, r.essentials, next.grid.map { it.label }, next.dock.map { it.label }, r.essentials)
                layouts.commit(r, Resolved(next.grid, next.dock, r.essentials, r.favs))
                store.setMeta("layout.undo_label", label)
            }
            return MoveCheck(true, "")
        }
        override fun planMove(app: AppRef, where: String) = move(app, where, false)
        override fun move(app: AppRef, where: String) = move(app, where, true)

        override fun setLimit(app: AppRef, minutes: Int) { store.setLimit(app.pkg, minutes, true) }

        override fun hasUsageAccess() = Ghosts.hasAccess(ctx)

        override fun usage(): UsageSummary {
            if (!Ghosts.hasAccess(ctx)) return UsageSummary(false, emptyList(), emptyList())
            val now = System.currentTimeMillis()
            val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            val um = ctx.getSystemService(UsageStatsManager::class.java)
            val ms = um.queryAndAggregateUsageStats(start, now).mapValues { it.value.totalTimeInForeground }
            val labels = entries.associate { it.component.packageName to it.label }
            val top = ms.filter { it.key in labels && it.key != ctx.packageName && it.value >= 60_000L }.entries
                .sortedByDescending { it.value }.take(5).map { Triple(labels.getValue(it.key), it.key, ((it.value + 30_000) / 60_000).toInt()) }
            val dock = Apps.dock(ctx, entries).map { it.component.packageName }.toSet()
            val roles = RoleModel(AgentRunner.categories(ctx, labels.keys), essentials = dock)
            val sessions = Sessionizer.build(store.events(now - 14 * 86_400_000L, now), now)
            val notes = TimeWaste.evaluate(sessions, now, ZoneId.systemDefault(), { roles.role(it) }, { labels[it] ?: it }).take(2).map { it.line }
            return UsageSummary(true, top, notes)
        }

        override fun startTask(goal: String) {
            store.create(goal, TaskTemplates.prepare(goal, java.time.LocalDate.now()), System.currentTimeMillis())
        }
        override fun search(query: String) = ActionRunner.run(ctx, Action.WebSearch(query))
        override fun remember(text: String) { store.add(MemKind.FACT, text, System.currentTimeMillis()) }
        override fun forget(query: String) = store.forget(query)
        override fun note(text: String) = Memory.addNote(ctx, text)
        override fun setGoal(goal: String) = Memory.setGoal(ctx, goal)
        override fun alarm(hour: Int, minute: Int, label: String) = ActionRunner.run(ctx, Action.Alarm(hour, minute, label))
        override fun timer(minutes: Int, label: String) = ActionRunner.run(ctx, Action.Timer(minutes, label))
        override fun dial(who: String) = ActionRunner.run(ctx, Action.Dial(who))
        override val phone: PhoneOps by lazy { AndroidPhone() }
    }

    // --- Live voice tools: the same registry and Confirm gate as the chat ---

    @Volatile private var liveTid: Long? = null
    @Volatile private var liveActive = false
    /** Set by MainActivity: shows the thread that holds the Live voice's cards (a Confirm card must be seen to be pressed). */
    @Volatile var onLiveCard: ((Long) -> Unit)? = null

    private val liveAgent by lazy {
        LiveAgent(core, { text, card, _ -> livePost(text, card) }, { com.ajstudio.pomodecklauncher.domain.FaceSignal.doing.value = it })
    }

    fun liveTools() = com.ajstudio.pomodecklauncher.voice.LiveTools(HybridAi.declarations(registry)) { call -> liveTool(call) }

    private fun liveThreadId(): Long = liveTid ?: store.createThread("Talk", System.currentTimeMillis()).also { liveTid = it }

    private fun livePost(text: String, card: String?) {
        val tid = liveThreadId()
        store.addMessage(tid, "pomo", text, card, System.currentTimeMillis())
        onLiveCard?.invoke(tid)
        if (_ui.value.threadId == tid) viewModelScope.launch { reload() }
    }

    private fun liveTool(call: ToolCall): FnResult {
        if (entries.isEmpty()) entries = Apps.load(ctx)
        liveActive = true
        try { return liveAgent.handle(call) } finally { liveActive = false; afterChange() }
    }

    /** Set by MainActivity while home is running. Null in the floating Pomo's own chat: screen changes then answer "open Pomo first". */
    @Volatile var hooks: HomeHooks? = null

    private fun afterChange() { hooks?.reload() }

    /** The phone side of the agent tools. Data goes through the same stores as the screens; anything a screen must perform goes through [hooks]. */
    private inner class AndroidPhone : PhoneOps {
        private fun entry(a: AppRef) = entries.firstOrNull { it.label == a.label && it.component.packageName == a.pkg }
        private fun h(block: HomeHooks.() -> Unit): String? { val x = hooks ?: return PhoneOps.NOT_READY; x.block(); return null }

        override fun isHidden(app: AppRef) = entry(app)?.key?.let { it in layouts.hidden() } ?: false
        override fun hide(app: AppRef, on: Boolean): String? {
            val e = entry(app) ?: return "I can't find that app."
            layouts.setHidden(if (on) layouts.hidden() + e.key else layouts.hidden() - e.key)
            afterChange(); return null
        }
        override fun haunt(app: AppRef, on: Boolean) = h { haunt(app.pkg, on) }
        override fun stopAllHaunting() = h { stopHaunting() }
        override fun limits(): List<Pair<String, Int>> = store.limits().filter { it.enabled }.map { l -> (entries.firstOrNull { it.component.packageName == l.pkg }?.label ?: l.pkg) to l.minutesPerDay }
        override fun removeLimit(app: AppRef): String? { store.removeLimit(app.pkg); return null }
        override fun look() = LookPrefs.from(store::meta)
        override fun setLook(look: LookPrefs): String? { look.toMap().forEach { (k, v) -> store.setMeta(k, v) }; afterChange(); return null }
        override fun renameSection(number: Int, name: String) = hooks?.renameSection(number - 1, name) ?: PhoneOps.NOT_READY
        override fun sections(): List<Pair<String, List<String>>>? = hooks?.sectionsInfo()
        override fun createSection(name: String, apps: List<AppRef>): String? = hooks?.createSection(name, apps.map { it.pkg }) ?: PhoneOps.NOT_READY
        override fun deleteSection(number: Int): String? = hooks?.deleteSection(number - 1) ?: PhoneOps.NOT_READY
        override fun moveAppToSection(app: AppRef, number: Int): String? = hooks?.moveAppToSection(app.pkg, number - 1) ?: PhoneOps.NOT_READY
        override fun reorderSection(number: Int, position: Int): String? = hooks?.moveSectionTo(number - 1, position - 1) ?: PhoneOps.NOT_READY
        override fun setSwitch(id: String, on: Boolean) = h { setSwitch(id, on) }
        override fun quietOn() = com.ajstudio.pomodecklauncher.domain.Quiet.active(com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta(com.ajstudio.pomodecklauncher.domain.Quiet.META_KEY)), System.currentTimeMillis())
        override fun setQuiet(on: Boolean): String? = if (quietOn() == on) null else h { quick(com.ajstudio.pomodecklauncher.domain.QuickId.QUIET) }
        override fun focusOn() = com.ajstudio.pomodecklauncher.domain.Quiet.parse(store.meta("pomo.focus_until")) > System.currentTimeMillis()
        override fun setFocus(on: Boolean): String? = if (focusOn() == on) null else h { quick(com.ajstudio.pomodecklauncher.domain.QuickId.FOCUS) }
        override fun talk() = h { quick(com.ajstudio.pomodecklauncher.domain.QuickId.TALK) }
        override fun openSettings(page: String): String? {
            val (section, sub) = AgentChoices.PAGES[page] ?: return "I can't open that page."
            return h { openSettings(section, sub) }
        }
        override fun showDigest() = if (store.meta(com.ajstudio.pomodecklauncher.domain.NotifRules.KEY_ON) != "1") "Summarise notifications is off. Turn it on first." else h { sayDigest() }
        private fun liveWidgets() = store.widgets().filter { it.deletedAt == 0L && (it.state == WidgetRec.DRAFT || it.state == WidgetRec.SAVED) && it.spec != "{}" }
        private fun widgetByName(name: String): WidgetRec? {
            val q = name.trim().lowercase()
            val all = liveWidgets()
            if (q.isEmpty() || q in setOf("it", "this", "that", "new", "latest", "the widget", "the new widget")) return all.maxByOrNull { it.created }
            return all.firstOrNull { it.name.lowercase() == q } ?: all.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) }
        }
        override fun weekUsage(): List<Pair<String, Int>>? {
            if (!Ghosts.hasAccess(ctx)) return null
            val now = System.currentTimeMillis()
            val um = ctx.getSystemService(UsageStatsManager::class.java)
            val ms = um.queryAndAggregateUsageStats(now - 7 * 86_400_000L, now).mapValues { it.value.totalTimeInForeground }
            val labels = entries.associate { it.component.packageName to it.label }
            return ms.filter { it.key in labels && it.key != ctx.packageName && it.value >= 60_000L }.entries
                .sortedByDescending { it.value }.take(6).map { labels.getValue(it.key) to ((it.value + 30_000) / 60_000).toInt() }
        }
        override fun widgetNames() = liveWidgets().map { it.name }
        override fun makeWidget(ask: String): String? {
            val tid = (if (liveActive) liveThreadId() else _ui.value.threadId) ?: return "Open a chat first."
            if (liveActive) onLiveCard?.invoke(tid)
            kotlinx.coroutines.runBlocking { newWidget(tid, ask) }
            return null
        }
        override fun putWidgetOnHome(name: String): String? {
            val w = widgetByName(name) ?: return "I can't find that widget yet. If it is still being built, say put it on home when it is ready."
            val vm = com.ajstudio.pomodecklauncher.ui.WidgetsViewModel.current ?: return PhoneOps.NOT_READY
            android.os.Handler(android.os.Looper.getMainLooper()).post { vm.putOnHome(w.id) }
            return null
        }
        override fun removeWidget(name: String): String? {
            val w = widgetByName(name) ?: return "I can't find that widget."
            val vm = com.ajstudio.pomodecklauncher.ui.WidgetsViewModel.current
            if (vm != null) android.os.Handler(android.os.Looper.getMainLooper()).post { vm.remove(w.id) } else store.softDelete(w.id, System.currentTimeMillis())
            return null
        }
        override fun connectionNames() = store.connections().map { it.label }
        override fun storeEntries(): List<Pair<String, Boolean>> = runCatching {
            val conns = store.connections()
            com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue.bundled { ctx.assets.open(com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue.ASSET) }
                .entries.map { it.name to com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue.installed(it, conns) }
        }.getOrDefault(emptyList())
        override fun openConnections() = h { openConnections() }
        override fun openStore(name: String?) = h { openStore(name) }
    }

    companion object {
        const val LOCAL_CHIP = "on phone"
        const val SEND_BUILD = "Send this idea to Pomo?"
        const val SEND_CHANGE = "Send this change to Pomo?"
        const val STALE_LINE = "This widget changed while I was working. Say it again."
        const val CHANGE_CAP = 20
        const val CHANGE_CAP_LINE = "That is today's limit for changes Pomo works out. Quick ones like bigger or call it still work."
        const val AGENT_REPLY_CHARS = 2000
        const val EMPTY_REPLY = "The cloud answered with nothing. Try asking again."
        const val CAPPED = "That took more steps than I allow in one go, so I stopped. Nothing is half done: anything that changes something waits for your yes."
        const val FILE_GONE = "I couldn't open that file. Try attaching it again."
        const val HINT = "I didn't quite get that. Try: open Clock, limit an app to 30 min, or how much did I use my phone today."
        private fun Source.chip() = when (this) { Source.ON_DEVICE, Source.LOCAL -> "on phone"; Source.CLOUD -> "cloud"; Source.NONE -> "" }
    }
}
