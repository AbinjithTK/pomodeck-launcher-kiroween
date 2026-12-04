package com.ajstudio.pomodecklauncher.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ajstudio.pomodecklauncher.HomeViewModel
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.data.HomeRole
import com.ajstudio.pomodecklauncher.data.ObGate
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.data.TaskNotifier
import com.ajstudio.pomodecklauncher.domain.GhostTour
import com.ajstudio.pomodecklauncher.domain.Onboarding
import com.ajstudio.pomodecklauncher.domain.TourPerms
import com.ajstudio.pomodecklauncher.domain.TourStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TourUi(
    val decided: Boolean = false,
    val visible: Boolean = false,
    val step: TourStep = TourStep.WELCOME,
    val steps: List<TourStep> = TourStep.values().toList(),
    /** Gone to an Android screen and waiting for the person to come back. */
    val awaiting: Boolean = false,
    /** Came back without the permission: offers Try again or Not now. */
    val missed: Boolean = false,
    /** The hold step was tried. */
    val holdDone: Boolean = false,
    /** Uptime when this step began; Next waits [GhostTour.LOCK_MS] after it. */
    val stepAt: Long = 0L,
)

/** The first-run ghost guide: when it shows, where it is, what the person has granted. Rules live in [GhostTour]. */
class GhostTourViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val store = SqliteUsageStore.get(app)
    private val _ui = MutableStateFlow(TourUi())
    val ui: StateFlow<TourUi> = _ui
    private var home: HomeViewModel? = null

    fun bind(h: HomeViewModel) {
        if (home != null) return
        home = h
        viewModelScope.launch {
            val pending = withContext(Dispatchers.IO) { ObGate.pending(store) }
            h.onboarding = pending
            if (pending) withContext(Dispatchers.IO) { if (store.meta(Onboarding.STARTED) == null) store.setMeta(Onboarding.STARTED, System.currentTimeMillis().toString()) }
            _ui.value = if (pending) fresh() else TourUi(decided = true)
        }
    }

    private fun perms() = TourPerms(
        home = HomeRole.isHome(ctx), usage = Ghosts.hasAccess(ctx), notifs = TaskNotifier.granted(ctx),
        notifsAsk = android.os.Build.VERSION.SDK_INT >= 33,
    )

    private fun fresh() = TourUi(decided = true, visible = true, steps = GhostTour.steps(perms()), step = TourStep.WELCOME, stepAt = now())

    private fun now() = android.os.SystemClock.uptimeMillis()

    /** Settings: Replay the tour. Clears only the done mark; nothing else about the person's home changes. */
    fun replay() {
        val h = home ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.clearMeta(Onboarding.DONE) }
            h.onboarding = true
            _ui.value = fresh()
        }
    }

    /** Debug builds only: open the tour at step [n] (adb am start --ei tourStep N), for checking screens on a phone that blocks taps. */
    fun debugStep(n: Int) {
        val all = TourStep.values().getOrNull(n) ?: return
        val steps = GhostTour.steps(perms())
        _ui.value = TourUi(decided = true, visible = true, steps = steps, step = GhostTour.settle(all, steps), stepAt = now())
    }

    private fun go(to: TourStep) {
        val s = _ui.value
        if (to == s.step) return
        _ui.value = s.copy(step = to, awaiting = false, missed = false, stepAt = now())
    }

    fun next() {
        val s = _ui.value
        val steps = GhostTour.steps(perms())
        _ui.value = s.copy(steps = steps)
        if (s.step == TourStep.FINISH) { finish(); return }
        GhostTour.next(s.step, steps)?.let(::go) ?: finish()
    }

    fun back() {
        val s = _ui.value
        val steps = GhostTour.steps(perms())
        GhostTour.prev(s.step, steps)?.let(::go)
    }

    fun jump(to: TourStep) {
        val steps = GhostTour.steps(perms())
        GhostTour.jump(to, steps)?.let { _ui.value = _ui.value.copy(steps = steps); go(it) }
    }

    fun holdDone() { _ui.value = _ui.value.copy(holdDone = true) }

    // --- permissions ---

    fun allow() {
        val h = home ?: return
        val s = _ui.value
        _ui.value = s.copy(awaiting = true, missed = false)
        when (s.step) {
            TourStep.HOME_ROLE -> { viewModelScope.launch(Dispatchers.IO) { store.setMeta("home.asked", "1") }; h.requestHome() }
            TourStep.USAGE -> h.openUsageAccess()
            TourStep.NOTIFS -> h.onRequestNotifications?.invoke() ?: run { _ui.value = _ui.value.copy(awaiting = false, missed = true) }
            else -> _ui.value = _ui.value.copy(awaiting = false)
        }
    }

    fun notNow() {
        val s = _ui.value
        if (s.step == TourStep.NOTIFS) viewModelScope.launch(Dispatchers.IO) { store.setMeta(TaskNotifier.DECLINED, "1") }
        if (s.step == TourStep.HOME_ROLE) viewModelScope.launch(Dispatchers.IO) { store.setMeta("home.asked", "1") }
        _ui.value = s.copy(awaiting = false, missed = false)
        val steps = GhostTour.steps(perms())
        GhostTour.next(s.step, steps)?.let(::go) ?: finish()
    }

    /** Back from an Android screen or dialog. The real phone state decides: granted moves on, otherwise a kind offer to retry. */
    fun onResumed() {
        val s = _ui.value
        if (!s.visible || !s.awaiting) return
        _ui.value = s.copy(awaiting = false)
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { perms() }
            val ok = when (s.step) { TourStep.HOME_ROLE -> p.home; TourStep.USAGE -> p.usage; TourStep.NOTIFS -> p.notifs; else -> true }
            when (GhostTour.afterSettings(ok)) {
                GhostTour.Back.MOVE_ON -> { val steps = GhostTour.steps(p); _ui.value = _ui.value.copy(steps = steps); GhostTour.next(s.step, steps)?.let(::go) ?: finish() }
                GhostTour.Back.ASK_AGAIN -> _ui.value = _ui.value.copy(missed = true)
            }
        }
    }

    // --- ending ---

    /** Skip, the X and Start all end here: done is marked, the home is handed back, and the replay line shows once. */
    fun close(skipped: Boolean = true) {
        val h = home ?: return
        _ui.value = _ui.value.copy(visible = false)
        h.onboarding = false
        viewModelScope.launch {
            val shown = withContext(Dispatchers.IO) {
                store.setMeta(Onboarding.DONE, System.currentTimeMillis().toString()); store.setMeta(Onboarding.VERSION_KEY, Onboarding.VERSION.toString())
                store.setMeta(Onboarding.CHECKLIST_HIDDEN, "1")
                store.meta(GhostTour.TOAST_KEY) != null
            }
            val end = GhostTour.end(shown)
            if (skipped && end.toast != null) {
                withContext(Dispatchers.IO) { store.setMeta(GhostTour.TOAST_KEY, "1") }
                Toast.makeText(ctx, end.toast, Toast.LENGTH_LONG).show()
            }
            h.onboardingEnded()
        }
    }

    private fun finish() = close(skipped = false)
}
