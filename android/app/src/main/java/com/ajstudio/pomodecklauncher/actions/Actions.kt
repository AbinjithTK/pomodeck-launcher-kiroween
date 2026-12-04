package com.ajstudio.pomodecklauncher.actions

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.widget.Toast
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.domain.TaskTemplates
import com.ajstudio.pomodecklauncher.home.Reorder

sealed class Action {
    data class Alarm(val hour: Int, val minute: Int, val label: String) : Action()
    data class Timer(val minutes: Int, val label: String) : Action()
    data class OpenApp(val app: AppEntry) : Action()
    data class Dial(val who: String) : Action()
    data class WebSearch(val query: String) : Action()
    data class Note(val text: String) : Action()
    data class SetGoal(val goal: String) : Action()
    data class Remember(val text: String) : Action()
    data class Forget(val query: String) : Action()
    /** Start a "Working on" task for this goal. */
    data class StartTask(val goal: String) : Action()
    /** Move an app on the home screen, the same as dragging it. Only after the person presses Move, and Undo takes it back. */
    data class MoveApp(val app: AppEntry, val spot: Reorder.Spot) : Action()
}

data class Plan(val title: String, val detail: String, val action: Action, val button: String)

/**
 * Instant, rule-based understanding of everyday asks. Runs before any model, so common
 * commands work on every phone, offline, with no wait.
 */
object LocalParser {
    private val ic = RegexOption.IGNORE_CASE
    private val timeRe = Regex("""\bat\s+(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?""", ic)
    private val minutesRe = Regex("""(\d+)\s*(?:min|mins|minute|minutes|m)\b""", ic)
    private val remindRe = Regex("""remind me (?:to )?(.+?)(?:\s+at\s+\d.*)?$""", ic)

    fun parse(raw: String, apps: List<AppEntry>): Plan? {
        val t = raw.trim()
        val lower = t.lowercase()
        if (t.isEmpty()) return null

        TaskTemplates.match(t)?.let {
            return Plan("Work on: $it", "Pomo plans this with its cloud helper. Only the goal is sent.", Action.StartTask(it), "Start")
        }
        prefixed(t, "note")?.let { return Plan("Save note", it, Action.Note(it), "Save") }
        prefixed(t, "goal")?.let { return Plan("Set goal", it, Action.SetGoal(it), "Set") }
        prefixed(t, "remember")?.removeLeading("that ")?.let { return Plan("Remember this", it, Action.Remember(it), "Remember") }
        prefixed(t, "forget")?.let { return Plan("Forget this", it, Action.Forget(it), "Forget") }

        moveAsk(t)?.let { (name, spot) ->
            val app = matchApp(name.lowercase(), apps, exactOnly = false) ?: return@let
            val s = if (spot is Reorder.Spot.Beside) {
                val other = matchApp(spot.name.lowercase(), apps, exactOnly = false)?.takeIf { it != app } ?: return@let
                Reorder.Spot.Beside(other.label)
            } else spot
            return Plan("Move ${app.label}", where(s), Action.MoveApp(app, s), "Move")
        }

        if (lower.contains("timer") || lower.startsWith("set ") || lower.contains("break")) {
            minutesRe.find(lower)?.let {
                val m = it.groupValues[1].toInt().coerceIn(1, 600)
                val label = if (lower.contains("break")) "Break" else "Timer"
                return Plan("$label for $m min", "Shows on the clock tower", Action.Timer(m, label), "Start")
            }
        }

        if (lower.contains("remind") || lower.contains("alarm") || lower.contains("wake me")) {
            val time = parseTime(lower)
            if (time != null) {
                val label = remindRe.find(t)?.groupValues?.get(1)?.trim()?.ifBlank { null }
                    ?: if (lower.contains("wake")) "Wake up" else "Reminder"
                return Plan(
                    "${capital(label)} at ${fmt(time.first, time.second)}",
                    "Sets an alarm in your clock app",
                    Action.Alarm(time.first, time.second, capital(label)),
                    "Set",
                )
            }
        }

        if (lower.startsWith("call ")) {
            val who = t.substring(5).trim()
            return Plan("Call ${capital(who)}", "Opens your phone app", Action.Dial(who), "Open phone")
        }

        val appName = if (lower.startsWith("open ")) lower.substring(5).trim() else lower
        matchApp(appName, apps, exactOnly = !lower.startsWith("open "))?.let {
            return Plan("Open ${it.label}", "", Action.OpenApp(it), "Open")
        }

        for (p in listOf("search ", "google ", "look up ")) {
            if (lower.startsWith(p)) {
                val q = t.substring(p.length).trim()
                return Plan("Search the web", q, Action.WebSearch(q), "Search")
            }
        }
        return null
    }

    private val moveRe = Regex("""^(?:move|put|place)\s+(.+?)\s+(?:(next to|beside|after)\s+(.+)|(?:to|in|into|on|onto)\s+(?:the\s+)?(.+))$""", ic)
    private val pageRe = Regex("""^(?:page\s+(\d+)|(\w+)\s+page)$""", ic)

    /** "move Maps to the dock", "put Notes on page 2", "move Clock next to Calendar". The app name and where, or null. */
    fun moveAsk(t: String): Pair<String, Reorder.Spot>? {
        val m = moveRe.find(t.trim().trimEnd('.', '!')) ?: return null
        val name = m.groupValues[1].trim().removePrefix("the ").ifBlank { return null }
        if (m.groupValues[2].isNotEmpty()) return name to Reorder.Spot.Beside(m.groupValues[3].trim().removePrefix("the "))
        val dest = m.groupValues[4].trim().lowercase()
        val spot = when {
            dest == "dock" || dest == "bottom bar" -> Reorder.Spot.Dock
            dest in setOf("front", "top", "start", "first place", "beginning") -> Reorder.Spot.First
            else -> pageRe.find(dest)?.let { p ->
                val n = p.groupValues[1].toIntOrNull() ?: ordinals[p.groupValues[2]] ?: return null
                Reorder.Spot.Page(n.coerceIn(1, 20))
            } ?: return null
        }
        return name to spot
    }

    private val ordinals = mapOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "last" to 20)

    private fun where(s: Reorder.Spot) = when (s) {
        Reorder.Spot.Dock -> "To the dock"
        Reorder.Spot.First -> "To the first place on page 1"
        is Reorder.Spot.Page -> if (s.n >= 20) "To the last page" else "To the start of page ${s.n}"
        is Reorder.Spot.Beside -> "Next to ${s.name}"
    }

    private fun String.removeLeading(p: String): String? =
        (if (startsWith(p, ignoreCase = true)) substring(p.length).trim() else this).ifBlank { null }

    private fun prefixed(t: String, word: String): String? {
        val l = t.lowercase()
        if (!l.startsWith("$word:") && !l.startsWith("$word ")) return null
        return t.substring(word.length + 1).trim().ifBlank { null }
    }

    private fun matchApp(name: String, apps: List<AppEntry>, exactOnly: Boolean): AppEntry? {
        if (name.isBlank()) return null
        apps.firstOrNull { it.label.lowercase() == name }?.let { return it }
        if (exactOnly) return null
        return apps.firstOrNull { it.label.lowercase().startsWith(name) }
            ?: apps.firstOrNull { it.label.lowercase().contains(name) }
    }

    private fun parseTime(lower: String): Pair<Int, Int>? {
        val m = timeRe.find(lower) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val ap = m.groupValues[3]
        if (h > 23 || min > 59) return null
        if (ap == "pm" && h < 12) h += 12
        if (ap == "am" && h == 12) h = 0
        if (ap.isEmpty() && h in 1..7) h += 12 // "call mum at 6" means the evening
        return h to min
    }

    fun fmt(h: Int, m: Int): String {
        val hh = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(hh, m, if (h < 12) "AM" else "PM")
    }

    private fun capital(s: String) = s.replaceFirstChar { it.uppercase() }
}

object ActionRunner {
    /** Runs an action through the phone's own apps. Never sends or deletes anything itself. */
    fun run(context: Context, action: Action) {
        try {
            when (action) {
                is Action.Alarm -> context.startActivity(
                    Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                // PomoDeck's own timer: on the clock tower and in one notification, no clock app opened.
                is Action.Timer -> com.ajstudio.pomodecklauncher.focus.PomoTimers.start(context, action.minutes, action.label)
                is Action.OpenApp -> Apps.launch(context, action.app)
                is Action.Dial -> context.startActivity(
                    Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                is Action.WebSearch -> try {
                    context.startActivity(
                        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, action.query)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (e: ActivityNotFoundException) {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(action.query)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                is Action.Note, is Action.SetGoal, is Action.Remember, is Action.Forget, is Action.StartTask, is Action.MoveApp -> Unit // handled in the view model
            }
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No app on this phone can do that", Toast.LENGTH_SHORT).show()
        }
    }
}
