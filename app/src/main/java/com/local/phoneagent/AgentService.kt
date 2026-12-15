package com.local.phoneagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/** Set-of-Mark box colours, cycled by element index. */
private val MARK_COLORS = intArrayOf(
    0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(), 0xFF8E24AA.toInt(),
    0xFFF4511E.toInt(), 0xFF00897B.toInt(), 0xFF3949AB.toInt(), 0xFFC0CA33.toInt(),
)

/** The accessibility service: owns the overlay, runs the agent, and provides device primitives. */
class AgentService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null
    @Volatile private var lastEventAt = 0L
    @Volatile private var lastBgEventAt = 0L
    @Volatile private var lastWindowEventAt = 0L
    @Volatile private var lastBgWindowEventAt = 0L
    /** Display the current task drives: -1 = the user's screen, otherwise the background screen. */
    @Volatile var bgDisplay = -1
        private set
    val background get() = bgDisplay > 0 && VirtualScreen.displayId == bgDisplay
    lateinit var overlay: Overlay
        private set
    val reader by lazy { ScreenReader(this) }
    var agent: Agent? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        android.util.Log.i("TapNeko", "service connected")
        instance = this
        overlay = Overlay(this) { stopTask(getString(R.string.ag_stop_user_tapped)) }
        AgentBus.notifyChanged()
        FreezeGuard.sync("accessibility connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName?.toString() == packageName) return
        val d = if (android.os.Build.VERSION.SDK_INT >= 33) event.displayId else Display.DEFAULT_DISPLAY
        val now = SystemClock.uptimeMillis()
        val window = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (d > 0 && d == VirtualScreen.displayId) {
            lastBgEventAt = now
            if (window) lastBgWindowEventAt = now
        } else {
            lastEventAt = now
            if (window) lastWindowEventAt = now
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        android.util.Log.i("TapNeko", "service unbind")
        if (instance === this) instance = null
        AgentBus.notifyChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        android.util.Log.i("TapNeko", "service destroy")
        runCatching { overlay.hideResult(); overlay.hidePreview() }
        stopTask(getString(R.string.ag_stop_a11y_off), stopped = false)
        val ctx = applicationContext
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
        kotlinx.coroutines.GlobalScope.launch { runCatching { VirtualScreen.release(ctx) } }
        scope.cancel()
        if (instance === this) instance = null
        AgentBus.notifyChanged()
        super.onDestroy()
    }

    // ---- task control ----

    val isRunning get() = job?.isActive == true

    fun startTask(conversation: Conversation, turn: ChatTurn, config: AgentConfig, eval: Eval.Run? = null) {
        if (isRunning) return
        val a = Agent(this, config, conversation, turn, eval)
        agent = a
        bgDisplay = -1
        onMain {
            overlay.show(); overlay.setStatus(getString(R.string.ag_status_start, a.task))
            if (config.background && VirtualScreen.supported()) overlay.setBackground(true)
        }
        job = scope.launch {
            try {
                a.run()
            } finally {
                if (!a.isFinished) a.finish(false, getString(R.string.ag_finish_unexpected))
                if (background) VirtualScreen.idleSince = SystemClock.elapsedRealtime()
                bgDisplay = -1
                onMain {
                    overlay.hide()
                    // A user-pressed Stop needs no summary; everything else gets a result card.
                    // No card over our own chat: the result is right there.
                    if (!a.stoppedByUser && a.eval == null && !MainActivity.inFront()) {
                        overlay.showResult(a.status, a.task, a.resultMessage ?: "") { openReplyScreen() }
                    }
                }
                AgentBus.notifyChanged()
            }
        }
        AgentBus.notifyChanged()
    }

    /** [stopped] = false records the task as failed rather than stopped (e.g. the service went away). */
    fun stopTask(reason: String, stopped: Boolean = true) {
        val a = agent ?: return
        if (!isRunning) return
        a.log(getString(R.string.ag_log_stopped, reason))
        a.stoppedByUser = true
        a.finish(false, reason, stopped)
        job?.cancel()
        onMain { overlay.hide() }
        AgentBus.notifyChanged()
    }

    fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    suspend fun <T> onMainSuspend(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    // ---- observation ----

    val screenWidth get() = if (background) VirtualScreen.width else resources.displayMetrics.widthPixels
    val screenHeight get() = if (background) VirtualScreen.height else resources.displayMetrics.heightPixels

    /**
     * Moves the current task onto the background screen, creating it if needed. Returns null on success,
     * otherwise why the task has to run on the user's screen.
     */
    suspend fun enterBackground(): String? {
        if (!VirtualScreen.supported()) return getString(R.string.ag_bg_need_android14)
        if (ShizukuShell.state() != ShizukuShell.State.READY) return getString(R.string.ag_bg_need_shizuku)
        val m = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
        val w = minOf(m.width(), m.height()) // always portrait: phone apps are laid out for it
        val h = maxOf(m.width(), m.height())
        VirtualScreen.ensure(this, w, h, resources.configuration.densityDpi)?.let { return getString(R.string.ag_bg_create_failed, it) }
        VirtualScreen.idleSince = 0L
        bgDisplay = VirtualScreen.displayId
        onMain { overlay.setBackground(true); showPreview() }
        return null
    }

    /** The floating preview of the background screen; stays while the screen exists, also between tasks. */
    fun showPreview() {
        overlay.showPreview(
            onStop = { stopTask(getString(R.string.ag_stop_user_tapped)) },
            onFront = { scope.launch { moveToFront() } },
            onClose = { scope.launch { closeBackground() } },
            isRunning = { isRunning && background },
        )
    }

    /**
     * Puts what the background screen shows on the user's screen and closes the background screen. A task that
     * waits for the user's reply goes on, on the user's screen: they were asked to do something there (log in,
     * pass a check) and reply afterwards. A task that is working is stopped: the user takes over.
     */
    suspend fun moveToFront() {
        val a = agent
        val handOver = isRunning && background && a?.status == Agent.Status.WAITING_USER
        if (isRunning && background && !handOver) stopTask(getString(R.string.ag_stop_moved_front))
        val moved = VirtualScreen.bringToFront(this)
        if (moved == VirtualScreen.Moved.FAILED) {
            // Closing the display now would close the apps (and e.g. a half-done verification) for good.
            onMain { android.widget.Toast.makeText(this, getString(R.string.ag_toast_bg_move_failed), android.widget.Toast.LENGTH_LONG).show() }
            return
        }
        if (handOver && a != null && isRunning) {
            bgDisplay = -1
            a.movedToFront = true
            a.log(getString(R.string.ag_log_moved_front_waiting))
            onMain { overlay.setBackground(false) }
        }
        closeBackground()
        if (moved == VirtualScreen.Moved.EMPTY) onMain { android.widget.Toast.makeText(this, getString(R.string.ag_toast_bg_empty), android.widget.Toast.LENGTH_SHORT).show() }
    }

    suspend fun closeBackground() {
        if (isRunning && background) stopTask(getString(R.string.ag_stop_bg_closed))
        VirtualScreen.release(this)
        onMain { overlay.hidePreview() }
    }

    /** Back key on the background screen. */
    suspend fun backgroundBack() = VirtualScreen.back(this)

    /** Whether a text editor has the keyboard (TapNeko's accessibility input method sees it; Android 13+). */
    fun keyboardReady(): Boolean = android.os.Build.VERSION.SDK_INT >= 33 &&
        runCatching { inputMethod?.let { it.currentInputStarted && it.currentInputConnection != null } }.getOrNull() == true

    /**
     * Types [text] (and Enter) into the editor that has the keyboard, through the accessibility input method:
     * reaches custom editors that aren't text fields, like a terminal. False when no editor has the keyboard.
     */
    fun keyboardType(text: String, enter: Boolean): Boolean {
        if (!keyboardReady()) return false
        return runCatching {
            val ic = inputMethod!!.currentInputConnection!!
            if (text.isNotEmpty()) ic.commitText(text, 1, null)
            if (enter) {
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
            }
            true
        }.getOrDefault(false)
    }

    /** The focused input field on the screen the task drives. */
    fun findInputFocus(): android.view.accessibility.AccessibilityNodeInfo? {
        if (!background) return findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
        val ws = runCatching { windowsOnAllDisplays.get(bgDisplay) }.getOrNull().orEmpty()
        for (w in ws) w.root?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
        return null
    }

    /** Model-space scale: long edge ≈ 1280 px. Used for screenshot size and for every coordinate. */
    val modelScale: Float
        get() = minOf(1f, 1280f / maxOf(screenWidth, screenHeight))

    /** Waits until no UI events (outside our own app) for [quietMs], at most [maxMs]. */
    suspend fun waitForIdle(quietMs: Long = 500, maxMs: Long = 4000) {
        val start = SystemClock.uptimeMillis()
        delay(150)
        while (SystemClock.uptimeMillis() - start < maxMs) {
            val last = if (background) lastBgEventAt else lastEventAt
            if (SystemClock.uptimeMillis() - last >= quietMs) return
            delay(100)
        }
    }

    /**
     * While an app on the background screen switches pages, the screen has no app window with content for a moment
     * (a second or more, longer than [waitForIdle] waits). Waits until it has one again, at most [maxMs]; returns how
     * long that took, or -1 when it stayed empty.
     */
    suspend fun waitForBgContent(maxMs: Long): Long {
        val start = SystemClock.uptimeMillis()
        while (true) {
            val ws = runCatching { windowsOnAllDisplays.get(bgDisplay) }.getOrNull().orEmpty()
            if (ws.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root != null })
                return SystemClock.uptimeMillis() - start
            if (SystemClock.uptimeMillis() - start >= maxMs) return -1
            delay(100)
        }
    }

    /**
     * Waits until the screen the task drives reports something after [since] (uptime ms), at most [maxMs]. With
     * [window], only a new window or screen counts (an app or page opening). False when nothing came.
     */
    suspend fun waitForEventSince(since: Long, maxMs: Long, window: Boolean = false): Boolean {
        val end = SystemClock.uptimeMillis() + maxMs
        while (true) {
            val last = when {
                background -> if (window) lastBgWindowEventAt else lastBgEventAt
                else -> if (window) lastWindowEventAt else lastEventAt
            }
            if (last > since) return true
            if (SystemClock.uptimeMillis() >= end) return false
            delay(50)
        }
    }

    sealed class Shot {
        data class Ok(val jpegBase64: String) : Shot()
        data class Failed(val reason: String) : Shot()
    }

    /**
     * Screenshot scaled to model space, JPEG/base64. Overlay hidden while capturing.
     * [marks] are drawn on it Set-of-Mark style: a coloured box per element and its index in a badge.
     */
    suspend fun screenshot(marks: Collection<Element> = emptyList()): Shot {
        if (background) return withContext(Dispatchers.Default) { backgroundShot(marks) }
        onMainSuspend { overlay.setVisible(false) }
        delay(120)
        try {
            for (attempt in 0..2) {
                val r = takeShotOnce(marks)
                if (r is Shot.Failed && r.reason == "too_fast") { delay(700); continue }
                return r
            }
            return Shot.Failed("screenshots taken too often")
        } finally {
            onMainSuspend { overlay.setVisible(true) }
        }
    }

    private suspend fun takeShotOnce(marks: Collection<Element>): Shot = suspendCancellableCoroutine { cont ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val out = try {
                    val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                    result.hardwareBuffer.close()
                    if (hw == null) Shot.Failed("could not read the screenshot") else {
                        val sw = hw.copy(Bitmap.Config.ARGB_8888, false)
                        hw.recycle()
                        encodeShot(sw, marks)
                    }
                } catch (e: Exception) {
                    Shot.Failed("screenshot processing failed: ${e.message}")
                }
                if (cont.isActive) cont.resume(out)
            }

            override fun onFailure(errorCode: Int) {
                val reason = when (errorCode) {
                    ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "too_fast"
                    ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "this is a secure page that blocks screenshots (e.g. payment/password)"
                    else -> "screenshot failed (error code $errorCode)"
                }
                if (cont.isActive) cont.resume(Shot.Failed(reason))
            }
        })
    }

    /** The background screen's latest frame. All-black means a secure window (FLAG_SECURE renders black here). */
    private fun backgroundShot(marks: Collection<Element>): Shot {
        val full = VirtualScreen.frame() ?: return Shot.Failed("the background screen has not rendered a frame yet")
        if (isBlack(full)) {
            full.recycle()
            return Shot.Failed("the background screen is black: this page blocks screen capture (e.g. payment/password) or nothing is drawn")
        }
        return encodeShot(full, marks)
    }

    private fun isBlack(b: Bitmap): Boolean {
        for (i in 1..9) for (j in 1..9) {
            val c = b.getPixel(b.width * i / 10, b.height * j / 10)
            if (Color.red(c) + Color.green(c) + Color.blue(c) > 24) return false
        }
        return true
    }

    /** Scales [full] to model space, draws [marks], JPEG/base64. Recycles [full]. */
    private fun encodeShot(full: Bitmap, marks: Collection<Element>): Shot {
        val s = modelScale
        var scaled = Bitmap.createScaledBitmap(full, (full.width * s).toInt(), (full.height * s).toInt(), true)
        if (scaled !== full) full.recycle()
        if (marks.isNotEmpty()) {
            if (!scaled.isMutable) scaled = scaled.copy(Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
            drawMarks(scaled, marks, s)
        }
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 70, bos)
        scaled.recycle()
        // Last image sent to the model, for debugging (adb pull …/Android/data/<pkg>/files/last_shot.jpg).
        runCatching { java.io.File(getExternalFilesDir(null), "last_shot.jpg").writeBytes(bos.toByteArray()) }
        return Shot.Ok(Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
    }

    // ---- actions (coordinates in real screen pixels) ----

    private fun drawMarks(bmp: Bitmap, marks: Collection<Element>, scale: Float) {
        val canvas = Canvas(bmp)
        val area = bmp.width.toFloat() * bmp.height
        val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 13f; typeface = Typeface.DEFAULT_BOLD
        }
        val fm = text.fontMetrics
        for (e in marks) {
            val r = RectF(e.bounds.left * scale, e.bounds.top * scale, e.bounds.right * scale, e.bounds.bottom * scale)
            if (r.width() < 2 || r.height() < 2) continue
            val color = MARK_COLORS[e.index % MARK_COLORS.size]
            // Big containers: badge only, so the box doesn't hide the content.
            if (r.width() * r.height() < area * 0.35f) {
                box.color = color
                canvas.drawRect(r, box)
            }
            val label = e.index.toString()
            val w = text.measureText(label) + 6f
            val h = fm.descent - fm.ascent + 2f
            val left = r.left.coerceIn(0f, bmp.width - w)
            val top = r.top.coerceIn(0f, bmp.height - h)
            fill.color = color
            canvas.drawRect(left, top, left + w, top + h, fill)
            canvas.drawText(label, left + 3f, top + 1f - fm.ascent, text)
        }
    }

    suspend fun tap(x: Int, y: Int) = stroke(x, y, x, y, 60)

    /**
     * Press and hold at (x1,y1) for [holdMs], move to (x2,y2) in [moveMs], hold there for [endHoldMs], release.
     * Unlike [swipe] the finger stays down the whole time, which is what dragging icons and list items needs.
     */
    suspend fun drag(x1: Int, y1: Int, x2: Int, y2: Int, holdMs: Long, moveMs: Long, endHoldMs: Long): Boolean {
        val sx = x1.toFloat().coerceIn(0f, screenWidth - 1f); val sy = y1.toFloat().coerceIn(0f, screenHeight - 1f)
        val ex = x2.toFloat().coerceIn(0f, screenWidth - 1f); val ey = y2.toFloat().coerceIn(0f, screenHeight - 1f)
        val hold = GestureDescription.StrokeDescription(Path().apply { moveTo(sx, sy) }, 0, holdMs.coerceAtLeast(1), true)
        val move = hold.continueStroke(Path().apply { moveTo(sx, sy); lineTo(ex, ey) }, 0, moveMs.coerceAtLeast(1), true)
        val end = move.continueStroke(Path().apply { moveTo(ex, ey) }, 0, endHoldMs.coerceAtLeast(1), false)
        if (!background) onMainSuspend { overlay.setTouchable(false) }
        try {
            if (!background) delay(80)
            if (chain(listOf(hold, move, end))) return true
        } finally {
            if (!background) { delay(50); onMainSuspend { overlay.setTouchable(true) } }
        }
        if (!background) return false
        android.util.Log.w("TapNeko", "drag on display $bgDisplay failed, falling back to input")
        return VirtualScreen.inputDrag(this, sx.toInt(), sy.toInt(), ex.toInt(), ey.toInt(), holdMs + moveMs)
    }

    /** Dispatches continued strokes one after another, each as soon as the previous part completes. */
    private suspend fun chain(parts: List<GestureDescription.StrokeDescription>): Boolean = suspendCancellableCoroutine { cont ->
        fun send(i: Int) {
            if (i == parts.size) { if (cont.isActive) cont.resume(true); return }
            val b = GestureDescription.Builder().addStroke(parts[i])
            if (background) b.setDisplayId(bgDisplay)
            val ok = dispatchGesture(b.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = send(i + 1)
                override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }, main)
            if (!ok && cont.isActive) cont.resume(false)
        }
        send(0)
    }

    suspend fun longPress(x: Int, y: Int) = stroke(x, y, x, y, 800)

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) =
        stroke(x1, y1, x2, y2, durationMs.coerceIn(80, 3000))

    private suspend fun stroke(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean {
        if (!background) return gesture(path(x1, y1, x2, y2), 0, ms)
        if (backgroundGesture(path(x1, y1, x2, y2), ms)) return true
        android.util.Log.w("TapNeko", "gesture on display $bgDisplay failed, falling back to input")
        // Fallback: inject through the shell (a zero-length swipe is a tap / long press).
        val c = { v: Int, max: Int -> v.coerceIn(0, max - 1) }
        return VirtualScreen.inputSwipe(this, c(x1, screenWidth), c(y1, screenHeight), c(x2, screenWidth), c(y2, screenHeight), ms)
    }

    /** Gesture on the background screen; the overlay lives on the user's screen, so no touch juggling. */
    private suspend fun backgroundGesture(p: Path, durationMs: Long): Boolean {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, durationMs))
            .setDisplayId(bgDisplay)
            .build()
        return suspendCancellableCoroutine { cont ->
            val ok = dispatchGesture(g, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }, main)
            if (!ok && cont.isActive) cont.resume(false)
        }
    }

    private fun path(x1: Int, y1: Int, x2: Int, y2: Int) = Path().apply {
        moveTo(x1.toFloat().coerceIn(0f, screenWidth - 1f), y1.toFloat().coerceIn(0f, screenHeight - 1f))
        lineTo(x2.toFloat().coerceIn(0f, screenWidth - 1f), y2.toFloat().coerceIn(0f, screenHeight - 1f))
    }

    /** Dispatches one stroke with the overlay made touch-transparent. Returns true if completed. */
    private suspend fun gesture(p: Path, startMs: Long, durationMs: Long): Boolean {
        onMainSuspend { overlay.setTouchable(false) }
        delay(80) // the window-flag change reaches the input dispatcher asynchronously
        try {
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, startMs, durationMs))
                .build()
            return suspendCancellableCoroutine { cont ->
                val ok = dispatchGesture(g, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }, main)
                if (!ok && cont.isActive) cont.resume(false)
            }
        } finally {
            delay(50)
            onMainSuspend { overlay.setTouchable(true) }
        }
    }

    /** A launcher app. [profile] is "" for the user's own apps, otherwise "work", "clone" or "private". */
    data class AppEntry(val label: String, val pkg: String, val component: android.content.ComponentName,
                        val user: android.os.UserHandle, val profile: String, val alt: List<String> = emptyList()) {
        /** How the model sees it: "Chrome" or "Chrome [work]". */
        val display get() = if (profile.isEmpty()) label else "$label [$profile]"
        /** The label and its English and Chinese names, so "美团" finds Meituan on a phone set to English (and back). */
        val names get() = listOf(label) + alt
    }

    /** Component -> the app's name in English and Simplified Chinese where it differs from [AppEntry.label]. */
    private val altLabels = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private fun altLabels(info: android.content.pm.LauncherActivityInfo): List<String> {
        val cn = info.componentName
        val key = cn.flattenToShortString() + "|" + resources.configuration.locales[0].toLanguageTag()
        altLabels[key]?.let { return it }
        val label = info.label.toString().trim()
        val names = runCatching {
            val ai = if (android.os.Build.VERSION.SDK_INT >= 31) info.activityInfo else packageManager.getActivityInfo(cn, 0)
            val res = ai.labelRes.takeIf { it != 0 } ?: info.applicationInfo.labelRes
            if (res == 0) emptyList() else {
                val pkgCtx = createPackageContext(cn.packageName, 0)
                listOf(java.util.Locale.ENGLISH, java.util.Locale.SIMPLIFIED_CHINESE).mapNotNull { loc ->
                    val cfg = android.content.res.Configuration(resources.configuration).apply { setLocale(loc) }
                    runCatching { pkgCtx.createConfigurationContext(cfg).getString(res).trim() }.getOrNull()
                }
            }
        }.getOrDefault(emptyList())
            .filter { it.isNotEmpty() && !it.equals(label, true) }.distinctBy { it.lowercase() }
        altLabels[key] = names
        return names
    }

    /** Launcher apps of every profile we can see (the work profile included), our own app excluded. */
    fun allApps(): List<AppEntry> {
        val la = getSystemService(android.content.pm.LauncherApps::class.java)
        val me = android.os.Process.myUserHandle()
        val profiles = runCatching { la.profiles }.getOrNull().orEmpty().ifEmpty { listOf(me) }
        return profiles.flatMap { user ->
            val kind = if (user == me) "" else profileKind(la, user)
            runCatching { la.getActivityList(null, user) }.getOrNull().orEmpty().map {
                AppEntry(it.label.toString(), it.componentName.packageName, it.componentName, user, kind, altLabels(it))
            }
        }.filter { !(it.pkg == packageName && it.profile.isEmpty()) }
    }

    private fun profileKind(la: android.content.pm.LauncherApps, user: android.os.UserHandle): String {
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            val type = runCatching { la.getLauncherUserInfo(user)?.userType }.getOrNull() ?: ""
            when {
                type.endsWith("CLONE") -> return "clone"
                type.endsWith("PRIVATE") -> return "private"
            }
        }
        return "work"
    }

    /** A launcher app found by (fuzzy) name, or an error message. "Chrome [work]" picks the work-profile copy. */
    fun findApp(name: String): Pair<AppEntry?, String?> {
        val m = PROFILE_SUFFIX.find(name.trim())
        val wanted = m?.groupValues?.get(1)?.lowercase()?.let { PROFILE_WORDS[it] ?: it }
        val q = (if (m != null) name.trim().removeRange(m.range) else name).trim().lowercase()
        if (q.isEmpty()) return null to "app name is empty"
        // The user's own copy first unless another profile was asked for.
        val apps = allApps().filter { wanted == null || it.profile == wanted }.sortedBy { it.profile.isNotEmpty() }
        val match = apps.firstOrNull { it.label.lowercase() == q }
            ?: apps.firstOrNull { it.pkg.lowercase() == q }
            ?: apps.firstOrNull { it.alt.any { n -> n.lowercase() == q } }
            ?: apps.filter { it.label.lowercase().contains(q) }.minByOrNull { it.label.length }
            ?: apps.mapNotNull { a -> a.alt.filter { it.lowercase().contains(q) }.minOfOrNull { it.length }?.let { a to it } }
                .minByOrNull { it.second }?.first
            ?: apps.firstOrNull { q.contains(it.label.lowercase()) && it.label.length >= 2 }
            ?: apps.firstOrNull { it.alt.any { n -> n.length >= 2 && q.contains(n.lowercase()) } }
            ?: apps.firstOrNull { it.pkg.lowercase().contains(q) }
        if (match == null) {
            val hint = apps.map { it.display }
                .filter { label -> label.any { ch -> q.contains(ch.lowercaseChar()) } }
                .distinct().take(15)
            return null to ("No app named \"$name\" was found." +
                    (if (hint.isNotEmpty()) " Similar apps: ${hint.joinToString(", ")}." else "") +
                    " Call list_apps to see the installed apps.")
        }
        return match to null
    }

    /** Starts an app found by [findApp]. Returns an error message or null. */
    suspend fun openApp(app: AppEntry): String? {
        if (background) {
            val uid = if (app.profile.isEmpty()) null else app.user.hashCode() // UserHandle.hashCode() is the user id
            return VirtualScreen.launch(this, app.pkg, app.component.flattenToShortString(), uid)
                ?.let { "Launching ${app.display} on the background screen failed: $it" }
        }
        if (app.profile.isNotEmpty()) {
            return try {
                getSystemService(android.content.pm.LauncherApps::class.java).startMainActivity(app.component, app.user, null, null); null
            } catch (e: Exception) {
                "Launching ${app.display} failed: ${e.message}"
            }
        }
        val intent = packageManager.getLaunchIntentForPackage(app.pkg) ?: return "Cannot launch ${app.display}"
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            startActivity(intent); null
        } catch (e: Exception) {
            "Launching ${app.display} failed: ${e.message}"
        }
    }

    /**
     * Starts [intent] (a link or a settings page) on the screen the task drives. Returns an error message or null.
     * The background screen needs the shell: only the action, data and string extras are carried over.
     */
    suspend fun startIntent(intent: Intent): String? {
        if (background) {
            fun q(v: String) = "'" + v.replace("'", "'\\''") + "'"
            val cmd = buildString {
                append("am start --display ").append(bgDisplay).append(" -f 0x").append(Integer.toHexString(Intent.FLAG_ACTIVITY_NEW_TASK or intent.flags))
                intent.action?.let { append(" -a ").append(q(it)) }
                intent.dataString?.let { append(" -d ").append(q(it)) }
                intent.extras?.keySet()?.forEach { k -> intent.getStringExtra(k)?.let { append(" --es ").append(q(k)).append(' ').append(q(it)) } }
            }
            val out = ShizukuShell.exec(this, cmd)
            return if (out.startsWith("exit=0") && !out.contains("Error")) null else out.substringAfter('\n').trim().take(300)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(packageManager) == null) return "No app on this phone can open it"
        return try {
            startActivity(intent); null
        } catch (e: Exception) {
            "Could not open it: ${e.message}"
        }
    }

    /** Brings our own UI up so the user can type a reply to ask_user. */
    fun openReplyScreen() {
        agent?.conversation?.let { ChatStore.show(this, it) }
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    companion object {
        @Volatile var instance: AgentService? = null
            private set
        private val PROFILE_SUFFIX = Regex("\\s*[\\[(（【]\\s*(work|工作|clone|分身|双开|private|私密)\\s*[\\])）】]$", RegexOption.IGNORE_CASE)
        private val PROFILE_WORDS = mapOf("工作" to "work", "分身" to "clone", "双开" to "clone", "私密" to "private")
    }
}
