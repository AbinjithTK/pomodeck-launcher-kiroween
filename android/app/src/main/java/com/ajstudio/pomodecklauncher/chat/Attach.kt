package com.ajstudio.pomodecklauncher.chat

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import com.ajstudio.pomodecklauncher.MainActivity
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.domain.QuickFile
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Files for the chat. Everything picked or captured is copied into the app's own cache, so the chat never holds
 * a link to someone else's storage. Pictures are made smaller (longest side 1600 px) so they send quickly.
 * Files stay on the phone until a message with them is sent to the cloud model.
 */
object Attach {
    const val MAX_BYTES = 15L * 1024 * 1024
    private const val MAX_SIDE = 1600

    private fun dir(c: Context) = File(c.cacheDir, "chat-files").apply { mkdirs() }

    /** A picked picture or document. Null when it cannot be read or is too big. */
    fun fromUri(c: Context, uri: Uri): QuickFile? = runCatching {
        val cr = c.contentResolver
        val mime = cr.getType(uri).orEmpty()
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
        if (mime.startsWith("image/")) {
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
            saveImage(c, bmp, name.substringBeforeLast('.'))
        } else {
            val out = File(dir(c), "${System.currentTimeMillis()}-${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            cr.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } ?: return null
            if (out.length() > MAX_BYTES) { out.delete(); return null }
            QuickFile(out.absolutePath, name, isImage = false)
        }
    }.getOrNull()

    /** Saves a picture (a capture, or a drawing over one) as a JPEG in the cache. */
    fun saveImage(c: Context, src: Bitmap, label: String = "Screenshot"): QuickFile {
        val k = minOf(1f, MAX_SIDE.toFloat() / maxOf(src.width, src.height))
        val bmp = if (k < 1f) Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
        val out = File(dir(c), "${System.currentTimeMillis()}.jpg")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return QuickFile(out.absolutePath, label, isImage = true)
    }

    /** Old files are cleared out after a day. */
    fun tidy(c: Context) = runCatching {
        val cut = System.currentTimeMillis() - 24 * 60 * 60_000L
        dir(c).listFiles()?.filter { it.lastModified() < cut }?.forEach { it.delete() }
    }
}

/**
 * One screenshot, with the person's yes each time (Android asks). Captures a single frame of the screen, or of the one
 * app the person picks on newer phones, then stops at once. The picture goes to the drawing screen, never anywhere else.
 */
object Capture {
    /** The path of a fresh screenshot waiting to be drawn on, or null. */
    val shot = MutableStateFlow<String?>(null)
    /** The last capture failed; the bubble says so once. */
    val failed = MutableStateFlow(false)

    fun consentIntent(c: Context): Intent = c.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent()

    fun start(c: Context, resultCode: Int, data: Intent) {
        if (resultCode != Activity.RESULT_OK) return
        runCatching {
            androidx.core.content.ContextCompat.startForegroundService(c,
                Intent(c, CaptureService::class.java).putExtra(CaptureService.EXTRA_CODE, resultCode).putExtra(CaptureService.EXTRA_DATA, data))
        }.onFailure { failed.value = true }
    }
}

/** Runs only for the moment of one capture; Android requires a foreground service to hold the screen grant. */
class CaptureService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Screenshot", NotificationManager.IMPORTANCE_LOW))
        val note = NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_launcher_fg).setContentTitle("Taking a screenshot").setSilent(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(ID, note)
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION") val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { fail(); return START_NOT_STICKY }
        runCatching {
            val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data) ?: error("no projection")
            projection = p
            p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { cleanup() } }, main)
            val m = resources.displayMetrics
            val r = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2)
            reader = r
            display = p.createVirtualDisplay("pomo-shot", m.widthPixels, m.heightPixels, m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, main)
            // Wait a beat so Android's own prompt has gone from the screen, then take the newest frame.
            main.postDelayed({ grab() }, 650)
        }.onFailure { fail() }
        return START_NOT_STICKY
    }

    private fun grab() {
        val img = runCatching { reader?.acquireLatestImage() }.getOrNull()
        if (img == null) { main.postDelayed({ grabOnceMore() }, 300); return }
        save(img)
    }

    private var retried = false
    private fun grabOnceMore() {
        if (retried) { fail(); return }
        retried = true
        grab()
    }

    private fun save(img: android.media.Image) {
        runCatching {
            val plane = img.planes[0]
            val w = img.width; val h = img.height
            val rowPad = plane.rowStride - plane.pixelStride * w
            val bmp = Bitmap.createBitmap(w + rowPad / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(plane.buffer)
            img.close()
            val crop = Bitmap.createBitmap(bmp, 0, 0, w, h)
            val f = File(File(cacheDir, "chat-files").apply { mkdirs() }, "shot-${System.currentTimeMillis()}.png")
            f.outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Capture.shot.value = f.absolutePath
            // Back to PomoDeck to draw on it. If Android will not bring it forward, a tap on the notice does.
            val open = Intent(this, MainActivity::class.java).setAction(ACTION_MARKUP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            runCatching { startActivity(open) }
            getSystemService(NotificationManager::class.java).notify(ID + 1, NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_launcher_fg)
                .setContentTitle("Screenshot ready").setContentText("Tap to draw on it and add it to the chat.")
                .setContentIntent(PendingIntent.getActivity(this, 21, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).setTimeoutAfter(120_000L).build())
        }.onFailure { Capture.failed.value = true }
        cleanup()
    }

    private fun fail() { Capture.failed.value = true; cleanup() }

    private fun cleanup() {
        runCatching { display?.release() }; display = null
        runCatching { reader?.close() }; reader = null
        runCatching { projection?.stop() }; projection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val CH = "pomo-shot"
        private const val ID = 7501
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_MARKUP = "chat.markup"
    }
}
