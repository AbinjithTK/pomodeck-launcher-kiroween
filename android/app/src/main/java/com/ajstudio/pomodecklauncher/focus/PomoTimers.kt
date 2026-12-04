package com.ajstudio.pomodecklauncher.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.ajstudio.pomodecklauncher.MainActivity
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.PomoTimer
import com.ajstudio.pomodecklauncher.domain.TimerList
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * PomoDeck's own timers. "Set a 10 minute timer" in chat, a widget or a task starts one here, not in the clock app.
 * They show on the clock tower, count down in one ongoing notification, and end with the chime and a notification.
 */
object PomoTimers {
    private const val KEY = "timers.list"
    val all = MutableStateFlow<List<PomoTimer>>(emptyList())

    fun load(c: Context): List<PomoTimer> {
        val l = TimerList.decode(SqliteUsageStore.get(c).meta(KEY))
        all.value = TimerList.running(l, System.currentTimeMillis())
        return l
    }

    private fun save(c: Context, l: List<PomoTimer>) {
        SqliteUsageStore.get(c).setMeta(KEY, TimerList.encode(l))
        all.value = TimerList.running(l, System.currentTimeMillis())
    }

    /** Starts a timer and returns it. Never throws; the service is best effort and the tower shows it either way. */
    fun start(c: Context, minutes: Int, label: String): PomoTimer {
        val now = System.currentTimeMillis()
        val t = PomoTimer(now, now + minutes.coerceIn(1, 600) * 60_000L, label.ifBlank { "Timer" }.take(40))
        save(c, load(c) + t) // ended ones stay until the service has rung them
        TimerService.start(c)
        return t
    }

    fun cancel(c: Context, id: Long) = save(c, load(c).filter { it.id != id })

    fun addMinute(c: Context, id: Long) = save(c, load(c).map { if (it.id == id) it.copy(until = it.until + 60_000L) else it })

    /** Timers that have ended and not been announced; they are removed as they are returned. */
    fun takeDone(c: Context): List<PomoTimer> {
        val now = System.currentTimeMillis()
        val l = load(c)
        val done = l.filter { it.until <= now }
        if (done.isNotEmpty()) save(c, l - done.toSet())
        return done
    }
}

/** One ongoing notification for all running timers; the chime and a notification when each ends. */
class TimerService : Service() {
    private val main = Handler(Looper.getMainLooper())
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(EXTRA_ID, 0L) ?: 0L
        when (intent?.action) {
            ACTION_CANCEL -> PomoTimers.cancel(this, id)
            ACTION_PLUS -> PomoTimers.addMinute(this, id)
        }
        channels()
        PomoTimers.takeDone(this).forEach(::ring) // ended while the service was not running
        val running = PomoTimers.load(this).filter { it.until > System.currentTimeMillis() }
        if (running.isEmpty()) { stopSelf(); return START_NOT_STICKY }
        val n = ongoing(running)
        if (Build.VERSION.SDK_INT >= 34) startForeground(ONGOING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(ONGOING_ID, n)
        main.removeCallbacks(tick); main.post(tick)
        return START_STICKY
    }

    override fun onDestroy() { main.removeCallbacks(tick); super.onDestroy() }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            PomoTimers.takeDone(this@TimerService).forEach(::ring)
            val running = PomoTimers.load(this@TimerService).filter { it.until > now }
            if (running.isEmpty()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
            nm().notify(ONGOING_ID, ongoing(running))
            main.postDelayed(this, (running.minOf { it.until } - now + 150).coerceIn(500, 30_000))
        }
    }

    private fun ring(t: PomoTimer) {
        com.ajstudio.pomodecklauncher.ui.Haptics.chime(this)
        if (!nm().areNotificationsEnabled()) return
        nm().notify(t.id.toInt(), NotificationCompat.Builder(this, CH_DONE).setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("${t.label} done").setContentText("${((t.until - t.id) / 60_000L).coerceAtLeast(1)} min are up.")
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(home()).setAutoCancel(true).build())
    }

    private fun ongoing(running: List<PomoTimer>): Notification {
        val first = running.minBy { it.until }
        val cancel = PendingIntent.getService(this, 11, Intent(this, TimerService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, first.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val plus = PendingIntent.getService(this, 12, Intent(this, TimerService::class.java).setAction(ACTION_PLUS).putExtra(EXTRA_ID, first.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val more = if (running.size > 1) " and ${running.size - 1} more" else ""
        return NotificationCompat.Builder(this, CH_ONGOING).setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(first.label + more).setWhen(first.until).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(home())
            .addAction(0, "+1 min", plus).addAction(0, "Cancel", cancel).build()
    }

    private fun home() = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun nm() = getSystemService(NotificationManager::class.java)
    private fun channels() {
        nm().createNotificationChannel(NotificationChannel(CH_ONGOING, "Timers", NotificationManager.IMPORTANCE_LOW))
        nm().createNotificationChannel(NotificationChannel(CH_DONE, "Timer done", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(false) })
    }

    companion object {
        private const val CH_ONGOING = "pomo-timers"
        private const val CH_DONE = "pomo-timer-done"
        private const val ONGOING_ID = 7401
        const val ACTION_CANCEL = "timer.cancel"
        const val ACTION_PLUS = "timer.plus"
        const val EXTRA_ID = "id"
        fun start(c: Context) { runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, TimerService::class.java)) } }
    }
}
