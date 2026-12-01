package com.ajstudio.pomodecklauncher.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ajstudio.pomodecklauncher.MainActivity
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.ai.AiDiag

/** Where the notification's Stop button reaches the running session. Set by the view model while a session runs. */
object LiveControl {
    @Volatile var onStop: (() -> Unit)? = null
    @Volatile var serviceRunning = false
}

/**
 * Keeps the microphone allowed while live voice runs and the launcher is covered or another app is in front.
 * Android silences the microphone of a hidden app unless a foreground service of type microphone is running.
 * It shows one ongoing notification, "Pomo is listening", with a Stop button. It starts only from a visible launcher.
 */
class LiveVoiceService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AiDiag.d { "voice service: Stop pressed on the notification" }
            LiveControl.onStop?.invoke()
            stopNow()
            return START_NOT_STICKY
        }
        return try {
            ServiceCompat.startForeground(this, NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            LiveControl.serviceRunning = true
            AiDiag.d { "voice service: foreground microphone service running" }
            START_NOT_STICKY
        } catch (e: Exception) {
            AiDiag.d { "voice service: could not start " + AiDiag.why(e) }
            LiveControl.serviceRunning = false
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onDestroy() { LiveControl.serviceRunning = false; super.onDestroy() }

    private fun stopNow() {
        LiveControl.serviceRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pomo listening", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, LiveVoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("Pomo is listening").setContentText("Your voice goes to the cloud until you stop.")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "pomo_listening"
        private const val NOTIF_ID = 4107
        const val ACTION_STOP = "com.ajstudio.pomodecklauncher.LIVE_STOP"

        /** Starts the keep-alive. False when Android refused (the launcher is not visible, or the microphone is not allowed). */
        fun start(c: Context): Boolean = try {
            ContextCompat.startForegroundService(c, Intent(c, LiveVoiceService::class.java)); true
        } catch (e: Exception) { AiDiag.d { "voice service: start refused " + AiDiag.why(e) }; false }

        fun stop(c: Context) { runCatching { c.stopService(Intent(c, LiveVoiceService::class.java)) }; LiveControl.serviceRunning = false }
    }
}
