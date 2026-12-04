package com.ajstudio.pomodecklauncher.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.ajstudio.pomodecklauncher.MainActivity
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.Focus
import com.ajstudio.pomodecklauncher.domain.FocusApp
import com.ajstudio.pomodecklauncher.domain.FocusCopy
import com.ajstudio.pomodecklauncher.domain.FocusRound
import com.ajstudio.pomodecklauncher.domain.Quiet
import kotlinx.coroutines.flow.MutableStateFlow

/** Where a round lives. One meta row holds the running round; another the person's chosen list. */
object FocusStore {
    private const val ROUND = "focus.round"
    private const val LIST = "focus.list"
    private const val LENGTH = "focus.length"
    /** The older key the clock tower and quick menu read for "focus until". Kept in step. */
    const val UNTIL = "pomo.focus_until"
    /** Set when a round ends on its own, so home can say so once even if the phone killed the service. */
    private const val DONE = "focus.done"

    /** The running round, read by the launcher and the tower. Updated on every change. */
    val round = MutableStateFlow<FocusRound?>(null)

    fun load(c: Context): FocusRound? {
        val r = Focus.decode(SqliteUsageStore.get(c).meta(ROUND))
        round.value = r?.takeIf { it.running(System.currentTimeMillis()) }
        return r
    }

    private fun save(c: Context, r: FocusRound?) {
        val s = SqliteUsageStore.get(c)
        s.setMeta(ROUND, r?.let { Focus.encode(it) } ?: "")
        s.setMeta(UNTIL, (r?.until ?: 0L).toString())
        round.value = r?.takeIf { it.running(System.currentTimeMillis()) }
    }

    fun savedList(c: Context): Set<String>? = Focus.decodeList(SqliteUsageStore.get(c).meta(LIST))
    fun saveList(c: Context, pkgs: Set<String>) = SqliteUsageStore.get(c).setMeta(LIST, Focus.encodeList(pkgs))
    fun lastLength(c: Context): Int = SqliteUsageStore.get(c).meta(LENGTH)?.toIntOrNull()?.takeIf { it in 1..180 } ?: Focus.DEFAULT_MIN

    fun start(c: Context, minutes: Int, waiting: Set<String>) {
        val now = System.currentTimeMillis()
        val r = Focus.start(minutes, waiting, now)
        SqliteUsageStore.get(c).setMeta(LENGTH, minutes.toString())
        SqliteUsageStore.get(c).setMeta(DONE, "")
        save(c, r)
        // Pomo stays quiet for the round too.
        val s = SqliteUsageStore.get(c)
        s.setMeta(Quiet.META_KEY, Quiet.withFocus(Quiet.parse(s.meta(Quiet.META_KEY)), r.until, now).toString())
        FocusService.start(c)
    }

    fun end(c: Context, early: Boolean) {
        val r = Focus.decode(SqliteUsageStore.get(c).meta(ROUND))
        save(c, null)
        if (!early && r != null) SqliteUsageStore.get(c).setMeta(DONE, ((r.until - r.start) / 60_000L).toString())
        // Quiet that only lasted for the round ends with it.
        val s = SqliteUsageStore.get(c)
        if (r != null && Quiet.parse(s.meta(Quiet.META_KEY)) == r.until) s.setMeta(Quiet.META_KEY, "0")
        c.stopService(Intent(c, FocusService::class.java))
    }

    fun extend(c: Context) {
        val now = System.currentTimeMillis()
        val r = load(c)?.takeIf { it.running(now) } ?: return
        save(c, Focus.extend(r, now))
        FocusService.start(c)
    }

    /** A 5 minute break: nothing waits, the round ends 5 minutes later, the tower ring shows paused. */
    fun takeBreak(c: Context): FocusRound? {
        val now = System.currentTimeMillis()
        val r = load(c)?.takeIf { it.running(now) } ?: return null
        val b = Focus.takeBreak(r, now)
        if (b == r) return r
        save(c, b)
        val s = SqliteUsageStore.get(c)
        s.setMeta(Quiet.META_KEY, Quiet.withFocus(Quiet.parse(s.meta(Quiet.META_KEY)), b.until, now).toString())
        FocusService.start(c)
        return b
    }

    /** The break ran out: focus is back. */
    fun endBreak(c: Context) {
        val r = load(c) ?: return
        if (r.breakUntil != 0L) save(c, Focus.endBreak(r))
    }

    fun pass(c: Context, pkg: String) {
        val now = System.currentTimeMillis()
        val r = load(c)?.takeIf { it.running(now) } ?: return
        save(c, Focus.pass(r, pkg, now))
    }

    /** A round that ran out while nobody watched: close it and report its length once. */
    fun settle(c: Context): Int? {
        val now = System.currentTimeMillis()
        val r = load(c)
        if (r != null && r.until in 1..now && r.start > 0) end(c, early = false)
        val s = SqliteUsageStore.get(c)
        val done = s.meta(DONE)?.toIntOrNull()
        if (done != null) s.setMeta(DONE, "")
        if (r != null && r.running(now)) FocusService.start(c) // the phone may have stopped it
        return done
    }

    /** Everything on the phone a person could pick, with what the picker needs. */
    fun apps(c: Context, all: List<AppEntry>): List<FocusApp> {
        val pm = c.packageManager
        val essentials = essentials(c)
        val week = if (Ghosts.hasAccess(c)) runCatching {
            val now = System.currentTimeMillis()
            c.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 7 * 86_400_000L, now).mapValues { it.value.totalTimeInForeground }
        }.getOrDefault(emptyMap()) else emptyMap()
        return all.distinctBy { it.component.packageName }.map { a ->
            val pkg = a.component.packageName
            val cat = runCatching { pm.getApplicationInfo(pkg, 0).category }.getOrDefault(ApplicationInfo.CATEGORY_UNDEFINED)
            FocusApp(pkg, a.label, cat, week[pkg] ?: 0L, pkg in essentials || cat == ApplicationInfo.CATEGORY_MAPS)
        }
    }

    /** Phone, messages, camera, clock, settings and this launcher never wait. */
    private fun essentials(c: Context): Set<String> {
        val pm = c.packageManager
        val out = mutableSetOf(c.packageName, "com.android.settings")
        fun handler(i: Intent) = runCatching { pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        handler(Intent(Intent.ACTION_DIAL))?.let(out::add)
        handler(Intent(MediaStore.ACTION_IMAGE_CAPTURE))?.let(out::add)
        handler(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))?.let(out::add)
        handler(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")))?.let(out::add)
        // A resolver that returns the chooser ("android") is not an app; drop it.
        out.remove("android")
        return out
    }
}

/**
 * Keeps a focus round honest while the phone is used outside the launcher. An ongoing notification counts down and
 * has End and 5 more min. Every 15 seconds, only during a round and only with Usage access, it looks at which app is
 * in front; a waiting app opened some other way gets one quiet nudge (at most every 4 minutes per app) with
 * Back to focus and 5 more min. When the round ends it says so and stops itself. Nothing is closed or blocked.
 */
class FocusService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val nudged = HashMap<String, Long>()
    private var lastEvent = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_END -> { FocusStore.end(this, early = true); return START_NOT_STICKY }
            ACTION_EXTEND -> FocusStore.extend(this)
            ACTION_PASS -> intent.getStringExtra(EXTRA_PKG)?.let { FocusStore.pass(this, it); nm().cancel(NUDGE_ID) }
        }
        val r = FocusStore.load(this)
        if (r == null || !r.running(System.currentTimeMillis())) { stopSelf(); return START_NOT_STICKY }
        channels()
        val note = ongoing(r)
        if (Build.VERSION.SDK_INT >= 34) startForeground(ONGOING_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ONGOING_ID, note)
        main.removeCallbacks(tick)
        main.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        super.onDestroy()
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val r = FocusStore.load(this@FocusService)
            if (r == null || r.until <= now) { finish(r); return }
            if (Focus.breakOver(r, now)) {
                // The break is over: focus is back, with one light buzz.
                FocusStore.endBreak(this@FocusService)
                com.ajstudio.pomodecklauncher.ui.Haptics.light(this@FocusService)
            } else watch(r, now)
            val cur = FocusStore.load(this@FocusService) ?: r
            nm().notify(ONGOING_ID, ongoing(cur))
            val wake = if (cur.onBreak(now)) minOf(cur.breakUntil - now + 100, Focus.WATCH_MS) else Focus.WATCH_MS
            main.postDelayed(this, minOf(wake, cur.until - now + 200))
        }
    }

    private fun finish(r: FocusRound?) {
        if (r != null && r.until > 0) {
            FocusStore.end(this, early = false)
            // Felt even face down: three rising pulses, then the notification (its channel also vibrates when the phone allows).
            com.ajstudio.pomodecklauncher.ui.Haptics.chime(this)
            val again = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java).setAction(ACTION_AGAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (canNotify()) nm().notify(DONE_ID, NotificationCompat.Builder(this, CH_DONE).setSmallIcon(R.drawable.ic_launcher_fg)
                .setContentTitle(FocusCopy.DONE).setContentText(FocusCopy.doneLine(((r.until - r.start) / 60_000L).toInt()))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(home()).setAutoCancel(true)
                .addAction(0, FocusCopy.ANOTHER, again).build())
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** The app in front now, from the last move-to-foreground event. Null without Usage access. */
    private fun front(now: Long): String? {
        if (!Ghosts.hasAccess(this)) return null
        return runCatching {
            val ev = getSystemService(UsageStatsManager::class.java).queryEvents(maxOf(lastEvent, now - 60_000L), now)
            var pkg: String? = null
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) { pkg = e.packageName; lastEvent = e.timeStamp }
            }
            pkg
        }.getOrNull()
    }

    private var inFront: String? = null

    private fun watch(r: FocusRound, now: Long) {
        front(now)?.let { inFront = it }
        val pkg = inFront ?: return
        if (pkg == packageName) { nm().cancel(NUDGE_ID); return }
        if (!Focus.shouldNudge(r, pkg, now, nudged) || !canNotify()) return
        nudged[pkg] = now
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("This app")
        val pass = PendingIntent.getService(this, 3, Intent(this, FocusService::class.java).setAction(ACTION_PASS).putExtra(EXTRA_PKG, pkg),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm().notify(NUDGE_ID, NotificationCompat.Builder(this, CH_NUDGE).setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(FocusCopy.TITLE).setContentText(FocusCopy.nudge(label, r.leftMs(now)))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(home()).setAutoCancel(true).setTimeoutAfter(60_000L)
            .addAction(0, FocusCopy.NUDGE_BACK, home())
            .addAction(0, FocusCopy.NUDGE_PASS, pass).build())
    }

    private fun ongoing(r: FocusRound): Notification {
        val now = System.currentTimeMillis()
        val end = PendingIntent.getService(this, 1, Intent(this, FocusService::class.java).setAction(ACTION_END), PendingIntent.FLAG_IMMUTABLE)
        val more = PendingIntent.getService(this, 2, Intent(this, FocusService::class.java).setAction(ACTION_EXTEND), PendingIntent.FLAG_IMMUTABLE)
        if (r.onBreak(now)) {
            val hhmm = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(r.breakUntil).atZone(java.time.ZoneId.systemDefault()))
            return NotificationCompat.Builder(this, CH_ONGOING).setSmallIcon(R.drawable.ic_launcher_fg)
                .setContentTitle(FocusCopy.breakLine(hhmm)).setContentText(FocusCopy.running(r.leftMs(now)))
                .setWhen(r.breakUntil).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(home())
                .addAction(0, FocusCopy.END, end).build()
        }
        val waits = r.waiting.size
        val text = if (waits == 0) FocusCopy.NONE_WAIT else "$waits ${if (waits == 1) "app waits" else "apps wait"} until it ends."
        return NotificationCompat.Builder(this, CH_ONGOING).setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(FocusCopy.running(r.leftMs(now))).setContentText(text)
            .setWhen(r.until).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(home())
            .addAction(0, FocusCopy.EXTEND, more).addAction(0, FocusCopy.END, end).build()
    }

    private fun home() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun nm() = getSystemService(NotificationManager::class.java)
    private fun canNotify() = nm().areNotificationsEnabled()

    private fun channels() {
        val m = nm()
        m.createNotificationChannel(NotificationChannel(CH_ONGOING, "Focus round", NotificationManager.IMPORTANCE_LOW))
        m.createNotificationChannel(NotificationChannel(CH_NUDGE, "Focus nudges", NotificationManager.IMPORTANCE_HIGH))
        m.createNotificationChannel(NotificationChannel(CH_DONE, "Focus done", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(false) // the chime is played by the service, so it is felt once, not twice
        })
    }

    companion object {
        private const val CH_ONGOING = "pomo-focus"
        private const val CH_NUDGE = "pomo-focus-nudge"
        private const val CH_DONE = "pomo-focus-end" // high importance with the chime; a channel's settings are fixed once made
        const val ACTION_AGAIN = "focus.again"
        private const val ONGOING_ID = 7301
        private const val NUDGE_ID = 7302
        private const val DONE_ID = 7303
        const val ACTION_END = "focus.end"
        const val ACTION_EXTEND = "focus.extend"
        const val ACTION_PASS = "focus.pass"
        const val EXTRA_PKG = "pkg"

        fun start(c: Context) {
            // A foreground start can be refused (background limits); the round still works from home and the tower.
            runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, FocusService::class.java)) }
        }
    }
}
