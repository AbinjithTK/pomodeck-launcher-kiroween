package com.ajstudio.pomodecklauncher.overlay

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.Loop
import com.ajstudio.pomodecklauncher.MainActivity
import com.ajstudio.pomodecklauncher.R
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.FaceMood
import com.ajstudio.pomodecklauncher.ui.FaceBackend
import kotlin.math.roundToInt

/**
 * The floating Pomo. Runs only after the person turns it on in the Deck. One small window for the face,
 * a thin red line window when tucked, and a small ask window while typing. No app names are read here.
 * Plain views are used so no Compose lifecycle owners are needed in a service.
 */
class PomoOverlayService : Service() {
    private lateinit var wm: WindowManager
    private val store by lazy { SqliteUsageStore.get(this) }
    private val dp get() = resources.displayMetrics.density
    private val sizePx get() = (56 * dp).roundToInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels

    private var bubble: FrameLayout? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var rive: RiveAnimationView? = null
    private var newFace = false
    private var pumpkin: com.ajstudio.pomodecklauncher.ui.PumpkinView? = null
    private var line: FrameLayout? = null
    private var ask: LinearLayout? = null
    private var anim: ValueAnimator? = null
    private var side = EdgeSide.RIGHT
    private var topPx = 0
    private var tucked = false
    private var screenOn = true

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
            if (screenOn) com.ajstudio.pomodecklauncher.data.LimitNotifier.runAsync(c)
            if (!screenOn) { removeAsk(); pauseRive() } else if (!tucked) playRive("sleep")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        running = true
        instance = this
        side = if (store.meta(OverlayState.KEY_SIDE) == "L") EdgeSide.LEFT else EdgeSide.RIGHT
        topPx = store.meta(OverlayState.KEY_Y)?.toIntOrNull() ?: (screenH * 0.55f).toInt()
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> { store.setMeta(OverlayState.KEY_ON, "0"); stopNow(); return START_NOT_STICKY }
            ACTION_HIDE_TODAY -> { store.setMeta(OverlayState.KEY_HIDE_UNTIL, OverlayControl.midnight(System.currentTimeMillis()).toString()); stopNow(); return START_NOT_STICKY }
            ACTION_SHOW -> { if (tucked) pullOut(); return START_NOT_STICKY }
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!OverlayControl.canDraw(this)) { store.setMeta(OverlayState.KEY_ON, "0"); stopNow(); return START_NOT_STICKY }
        store.setMeta(OverlayState.KEY_ALIVE, "1")
        if (bubble == null && line == null) showBubble(startOffEdge = false)
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (tucked) { removeLine(); showLine() } else bubbleLp?.let {
            it.x = OverlayMath.restLeft(side, sizePx.toFloat(), screenW.toFloat()).roundToInt()
            it.y = clampTop(topPx); bubble?.let { v -> runCatching { wm.updateViewLayout(v, it) } }
        }
    }

    override fun onDestroy() {
        running = false
        if (instance === this) instance = null
        runCatching { unregisterReceiver(screenReceiver) }
        anim?.cancel()
        removeAsk(); removeBubble(); removeLine()
        super.onDestroy()
    }

    /** A clean stop: the alive mark goes to 0 so the launcher knows the phone did not kill us. */
    private fun stopNow() {
        store.setMeta(OverlayState.KEY_ALIVE, "0")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // --- Bubble ---

    private fun params(w: Int, h: Int, focusable: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun clampTop(t: Int) = OverlayMath.clampTop(
        t.toFloat(), sizePx.toFloat(), screenH.toFloat(), 24 * dp, 48 * dp,
    ).roundToInt()

    private fun showBubble(startOffEdge: Boolean) {
        tucked = false
        val size = sizePx
        val newRes = FaceBackend.newFaceRes(this)
        val root = FrameLayout(this).apply {
            if (newRes == 0) {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(FACE_BACK); setStroke((2 * dp).roundToInt(), Color.parseColor("#2A3140")) }
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
                }
            }
            contentDescription = "Pomo. Tap to open the panel, hold to ask, drag to move."
        }
        // Graveyard theme: the carved tomato, drawn by a plain view. Otherwise the Rive face.
        val graveyard = store.meta("look.graveyard") != "0"
        pumpkin = if (graveyard) com.ajstudio.pomodecklauncher.ui.PumpkinView(this) else null
        // The Rive view swallows touches, so a plain view on top takes the taps and drags.
        val face = if (graveyard) null else runCatching {
            RiveAnimationView(android.view.ContextThemeWrapper(this, R.style.Theme_PomoLauncher)).apply {
                if (newRes != 0) setRiveResource(newRes, artboardName = "PomoLauncher", stateMachineName = "State Machine 1",
                    autoplay = true, autoBind = true, fit = Fit.CONTAIN)
                else setRiveResource(R.raw.pomo, artboardName = "Pomo", autoplay = false, fit = Fit.COVER)
            }
        }.getOrNull()
        rive = face
        newFace = newRes != 0
        val pk = pumpkin
        if (pk != null) {
            root.background = null; root.clipToOutline = false
            root.addView(pk, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        } else if (face != null) root.addView(face, FrameLayout.LayoutParams(if (newFace) size else (size * 1.3f).roundToInt(), if (newFace) size else (size * 1.3f).roundToInt(), Gravity.CENTER))
        else root.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RED) } },
            FrameLayout.LayoutParams((size * 0.7f).roundToInt(), (size * 0.7f).roundToInt(), Gravity.CENTER))
        val touch = View(this)
        root.addView(touch, FrameLayout.LayoutParams(size, size))

        val lp = params(size, size).apply {
            x = if (startOffEdge) OverlayMath.tuckedLeft(side, size.toFloat(), screenW.toFloat()).roundToInt()
            else OverlayMath.restLeft(side, size.toFloat(), screenW.toFloat()).roundToInt()
            y = clampTop(topPx)
        }
        bubble = root; bubbleLp = lp
        DragTouch(
            touch,
            onDrag = { dx, dy ->
                anim?.cancel()
                lp.x += dx.roundToInt(); lp.y = clampTop(lp.y + dy.roundToInt()); topPx = lp.y
                runCatching { wm.updateViewLayout(root, lp) }
            },
            onTap = { removeAsk(); openPanel(false) },
            onLongPress = { removeAsk(); openPanel(true) },
            onRelease = { vx, _ -> release(vx) },
            onStart = { removeAsk() },
        )
        runCatching { wm.addView(root, lp) }
        if (screenOn) playRive("sleep")
        if (startOffEdge) springIn()
        applyFront()
    }

    private fun release(vx: Float) {
        val lp = bubbleLp ?: return
        val size = sizePx.toFloat()
        side = OverlayMath.nearestSide(lp.x.toFloat(), size, screenW.toFloat())
        if (OverlayMath.shouldTuck(lp.x.toFloat(), size, screenW.toFloat(), vx, FLING * dp)) { tuck(); return }
        val to = OverlayMath.restLeft(side, size, screenW.toFloat())
        anim = animateEase(lp.x.toFloat(), to, 280, onUpdate = { setBubbleX(it) }, onEnd = { saveSpot() })
    }

    private fun setBubbleX(x: Float) {
        val lp = bubbleLp ?: return; val v = bubble ?: return
        lp.x = x.roundToInt(); runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun saveSpot() {
        store.setMeta(OverlayState.KEY_SIDE, if (side == EdgeSide.LEFT) "L" else "R")
        store.setMeta(OverlayState.KEY_Y, topPx.toString())
    }

    // --- Red line ---

    private fun tuck() {
        removeAsk()
        val lp = bubbleLp ?: return
        val to = OverlayMath.tuckedLeft(side, sizePx.toFloat(), screenW.toFloat())
        anim?.cancel()
        anim = animateEase(lp.x.toFloat(), to, 260, interpolator = android.view.animation.AccelerateInterpolator(1.4f), onUpdate = { setBubbleX(it) }, onEnd = {
            saveSpot()
            removeBubble()   // stops the Rive view too
            tucked = true
            showLine()
            refreshNotification()
        })
    }

    private fun showLine() {
        val w = (OverlayMath.LINE_TOUCH_DP * dp).roundToInt()
        val h = sizePx
        val bar = View(this).apply {
            background = GradientDrawable().apply { setColor(RED); cornerRadius = 2 * dp }
        }
        val drawn = (OverlayMath.LINE_DRAWN_DP * dp).roundToInt()
        val root = FrameLayout(this).apply {
            contentDescription = "Bring Pomo back"
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(bar, FrameLayout.LayoutParams(drawn, h, if (side == EdgeSide.LEFT) Gravity.START else Gravity.END))
            setOnClickListener { pullOut() }
        }
        val lp = params(w, h).apply {
            x = if (side == EdgeSide.LEFT) 0 else screenW - w
            y = clampTop(topPx)
        }
        line = root
        runCatching { wm.addView(root, lp) }
        applyFront()
    }

    private fun pullOut() {
        if (!tucked) return
        removeLine()
        showBubble(startOffEdge = true)
        refreshNotification()
    }

    private fun springIn() {
        val lp = bubbleLp ?: return
        val from = lp.x.toFloat()
        val to = OverlayMath.restLeft(side, sizePx.toFloat(), screenW.toFloat())
        anim?.cancel()
        anim = animateEase(from, to, 420, interpolator = android.view.animation.Interpolator { OverlayMath.pullOut(it) },
            onUpdate = { setBubbleX(it) }, onEnd = { saveSpot() })
    }

    // --- Ask bubble ---

    private fun toggleAsk() { if (ask != null) removeAsk() else showAsk() }

    private fun showAsk() {
        val lpB = bubbleLp ?: return
        val pad = (12 * dp).roundToInt()
        val field = EditText(this).apply {
            hint = "Open an app, set a timer, ask..."
            setTextColor(Color.parseColor("#040507")); setHintTextColor(Color.parseColor("#5B6472"))
            textSize = 14f; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEND
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 14 * dp; setStroke((1 * dp).roundToInt(), Color.parseColor("#D3D7DD")) }
            setPadding(pad, pad, pad, pad)
        }
        fun send() {
            val t = field.text.toString().trim()
            if (t.isEmpty()) return
            removeAsk()
            handOff(t)
        }
        val sendBtn = TextView(this).apply {
            text = "Send"; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#02140B")); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(GREEN); cornerRadius = 99 * dp }
            setPadding((18 * dp).roundToInt(), pad, (18 * dp).roundToInt(), pad)
            isClickable = true; setOnClickListener { send() }
        }
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { send(); true } else false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(field, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(sendBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = (8 * dp).roundToInt() })
        }
        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_UP) { removeAsk(); return true }
                return super.dispatchKeyEvent(e)
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (e.action == MotionEvent.ACTION_OUTSIDE) removeAsk()
                return super.onTouchEvent(e)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.parseColor("#E8EAED")); cornerRadius = 22 * dp }
            setPadding(pad, pad, pad, pad)
            contentDescription = "Ask Pomo"
            addView(TextView(context).apply {
                text = "What do you need?"; textSize = 15f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#040507")); setPadding(0, 0, 0, (8 * dp).roundToInt())
            })
            addView(row)
        }
        val w = minOf(screenW - (24 * dp).roundToInt(), (300 * dp).roundToInt())
        val lp = params(w, WindowManager.LayoutParams.WRAP_CONTENT, focusable = true).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            x = ((screenW - w) / 2f).roundToInt()
            val below = lpB.y + sizePx + (8 * dp).roundToInt()
            y = if (below + 130 * dp < screenH / 2) below else (24 * dp).roundToInt().coerceAtLeast(lpB.y - (130 * dp).roundToInt())
        }
        ask = root
        runCatching { wm.addView(root, lp) }
        playRive("work")
        field.requestFocus()
    }

    private fun removeAsk() {
        ask?.let { v -> runCatching { wm.removeViewImmediate(v) } }
        ask = null
        if (!tucked && screenOn) playRive("sleep")
    }

    /**
     * User-initiated (a tap on our own window), so Android lets this service start the activity. On Xiaomi/MIUI the
     * phone can still block it: Settings > Apps > Manage apps > PomoDeck > Other permissions > "Display pop-up windows
     * while running in the background" must be allowed (the Deck's floating Pomo steps already ask for it).
     */
    private fun openChat(threadId: Long?) {
        val i = Intent(this, MainActivity::class.java)
            .putExtra(ChatRoute.EXTRA_OPEN_CHAT, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (threadId != null) i.putExtra(ChatRoute.EXTRA_THREAD, threadId)
        runCatching { startActivity(i) }
    }

    /**
     * Opens the side panel over the app in front. A blocked start (MIUI pop-up permission, Android 15) often does not throw,
     * so after 700 ms the panel's own mark is checked and the old one-line ask box shows if the panel never came up.
     */
    private fun openPanel(focusAsk: Boolean) {
        val tapped = android.os.SystemClock.elapsedRealtime()
        val i = Intent(this, PeekActivity::class.java)
            .putExtra(PeekActivity.EXTRA_SIDE, if (side == EdgeSide.LEFT) "L" else "R")
            .putExtra(PeekActivity.EXTRA_FOCUS_ASK, focusAsk)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(i) }.isFailure) { if (ask == null) showAsk(); return }
        bubble?.postDelayed({ if (PeekActivity.opened < tapped && ask == null && !tucked) showAsk() }, 700)
    }

    private val chat by lazy { com.ajstudio.pomodecklauncher.chat.ChatViewModel(application) }

    /** The one-line ask runs through the chat core (offline, on-device, cloud only with consent) and saves a thread. */
    private fun handOff(text: String) {
        showAnswer("Thinking...", null)
        chat.quickAsk(text) { id, answer -> showAnswer(answer, id) }
    }

    /** A small card with Pomo's reply line. "Open chat" opens the thread that holds the question and the answer. */
    private fun showAnswer(text: String, threadId: Long?) {
        val lpB = bubbleLp ?: return
        removeAsk()
        val pad = (12 * dp).roundToInt()
        fun btn(label: String, fill: Int, fg: Int, onClick: () -> Unit) = TextView(this).apply {
            this.text = label; textSize = 14f; setTypeface(typeface, Typeface.BOLD); setTextColor(fg); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(fill); cornerRadius = 99 * dp }
            setPadding((18 * dp).roundToInt(), pad, (18 * dp).roundToInt(), pad)
            isClickable = true; setOnClickListener { onClick() }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.parseColor("#E8EAED")); cornerRadius = 22 * dp }
            setPadding(pad, pad, pad, pad)
            contentDescription = "Pomo's answer"
            addView(TextView(context).apply {
                this.text = text.take(300); textSize = 14f; setTextColor(Color.parseColor("#040507")); maxLines = 6
                setPadding(0, 0, 0, pad)
            })
            if (threadId != null) addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
                addView(btn("Close", Color.parseColor("#D3D7DD"), Color.parseColor("#040507")) { removeAsk() })
                addView(btn("Open chat", GREEN, Color.parseColor("#02140B")) { removeAsk(); openChat(threadId) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = (8 * dp).roundToInt() })
            })
        }
        val w = minOf(screenW - (24 * dp).roundToInt(), (300 * dp).roundToInt())
        val lp = params(w, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x = ((screenW - w) / 2f).roundToInt()
            val below = lpB.y + sizePx + (8 * dp).roundToInt()
            y = if (below + 160 * dp < screenH / 2) below else (24 * dp).roundToInt().coerceAtLeast(lpB.y - (160 * dp).roundToInt())
        }
        ask = root
        runCatching { wm.addView(root, lp) }
    }

    // --- Hidden while our own home screen is in front, so there are never two Pomos ---

    /** Hide or show the face and line windows. Hidden windows also stop taking touches. */
    private fun applyFront() {
        val hide = launcherInFront || panelOpen
        if (hide) removeAsk()
        listOfNotNull(bubble, line).forEach { v ->
            v.visibility = if (hide) View.GONE else View.VISIBLE
            (v.layoutParams as? WindowManager.LayoutParams)?.let { lp ->
                lp.flags = if (hide) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                runCatching { wm.updateViewLayout(v, lp) }
            }
        }
        if (hide) pauseRive() else if (bubble != null && !tucked && screenOn) playRive("sleep")
    }

    // --- Rive ---

    private fun playRive(clip: String) {
        pumpkin?.let { it.play(if (clip == "work") FaceMood.THINKING else if (clip == "sleep") FaceMood.SLEEPY else FaceMood.NEUTRAL); return }
        runCatching {
            val v = rive ?: return
            if (newFace) {
                // New face: "work" is the thinking look, anything else is neutral. Set after the first frame, as the contract says.
                val id = if (clip == "work") FaceMood.THINKING.id else FaceMood.NEUTRAL.id
                v.postDelayed({ runCatching { v.controller.activeArtboard?.viewModelInstance?.getNumberProperty("mood")?.value = id.toFloat() } }, 80)
                v.play()
            } else { v.stop(); v.play(clip, Loop.LOOP) }
        }
    }
    private fun pauseRive() { pumpkin?.pause(); runCatching { rive?.stop() } }

    private fun removeBubble() {
        pauseRive()
        bubble?.let { v -> runCatching { wm.removeViewImmediate(v) } }
        bubble = null; bubbleLp = null; rive = null; pumpkin = null
    }

    private fun removeLine() {
        line?.let { v -> runCatching { wm.removeViewImmediate(v) } }
        line = null
    }

    // --- Notification ---

    private fun action(name: String, label: String, code: Int): NotificationCompat.Action {
        val pi = PendingIntent.getService(
            this, code, Intent(this, PomoOverlayService::class.java).setAction(name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(0, label, pi).build()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pomo on top", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(OverlayCopy.NOTIF_TITLE).setContentText(OverlayCopy.NOTIF_TEXT)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
        if (tucked) b.addAction(action(ACTION_SHOW, "Show Pomo", 3))
        b.addAction(action(ACTION_HIDE, "Hide Pomo", 1)).addAction(action(ACTION_HIDE_TODAY, "Hide for today", 2))
        return b.build()
    }

    private fun refreshNotification() {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification()) }
    }

    companion object {
        const val ACTION_HIDE = "com.ajstudio.pomodecklauncher.overlay.HIDE"
        const val ACTION_HIDE_TODAY = "com.ajstudio.pomodecklauncher.overlay.HIDE_TODAY"
        const val ACTION_SHOW = "com.ajstudio.pomodecklauncher.overlay.SHOW"
        private const val CHANNEL = "pomo-overlay"
        private const val NOTIF_ID = 4102
        private const val FLING = 900f  // dp per second toward an edge
        private val FACE_BACK = Color.parseColor("#101119")
        private val RED = Color.parseColor("#D03535")
        private val GREEN = Color.parseColor("#05EC8C")

        /** Process-local: false again after the phone kills the process, which is how a kill is noticed. */
        @Volatile var running = false

        private var instance: PomoOverlayService? = null
        /** True while the launcher activity is resumed. Set on the main thread through OverlayControl.setLauncherInFront. */
        @Volatile var launcherInFront = false
        fun onLauncherFront(front: Boolean) { launcherInFront = front; instance?.applyFront() }

        /** True while PeekActivity is on screen. */
        @Volatile var panelOpen = false
        fun onPanelOpen(open: Boolean) { panelOpen = open; instance?.applyFront() }
    }
}
