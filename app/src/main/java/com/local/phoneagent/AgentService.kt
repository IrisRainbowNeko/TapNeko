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
    lateinit var overlay: Overlay
        private set
    val reader by lazy { ScreenReader(this) }
    var agent: Agent? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        android.util.Log.i("TapNeko", "service connected")
        instance = this
        overlay = Overlay(this) { stopTask("用户点击了停止") }
        AgentBus.notifyChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName?.toString() == packageName) return
        lastEventAt = SystemClock.uptimeMillis()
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
        runCatching { overlay.hideResult() }
        stopTask("辅助功能服务已关闭")
        scope.cancel()
        if (instance === this) instance = null
        AgentBus.notifyChanged()
        super.onDestroy()
    }

    // ---- task control ----

    val isRunning get() = job?.isActive == true

    fun startTask(conversation: Conversation, turn: ChatTurn, config: AgentConfig) {
        if (isRunning) return
        val a = Agent(this, config, conversation, turn)
        agent = a
        onMain { overlay.show(); overlay.setStatus("开始：${a.task}") }
        job = scope.launch {
            try {
                a.run()
            } finally {
                if (!a.isFinished) a.finish(false, "任务意外结束")
                onMain {
                    overlay.hide()
                    // A user-pressed Stop needs no summary; everything else gets a result card.
                    if (!a.stoppedByUser) {
                        overlay.showResult(a.status, a.task, a.resultMessage ?: "") { openReplyScreen() }
                    }
                }
                AgentBus.notifyChanged()
            }
        }
        AgentBus.notifyChanged()
    }

    fun stopTask(reason: String) {
        val a = agent ?: return
        if (!isRunning) return
        a.log("■ 已停止：$reason")
        a.stoppedByUser = true
        a.finish(false, reason)
        job?.cancel()
        onMain { overlay.hide() }
        AgentBus.notifyChanged()
    }

    fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    suspend fun <T> onMainSuspend(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    // ---- observation ----

    val screenWidth get() = resources.displayMetrics.widthPixels
    val screenHeight get() = resources.displayMetrics.heightPixels

    /** Model-space scale: long edge ≈ 1280 px. Used for screenshot size and for every coordinate. */
    val modelScale: Float
        get() = minOf(1f, 1280f / maxOf(screenWidth, screenHeight))

    /** Waits until no UI events (outside our own app) for [quietMs], at most [maxMs]. */
    suspend fun waitForIdle(quietMs: Long = 500, maxMs: Long = 4000) {
        val start = SystemClock.uptimeMillis()
        delay(150)
        while (SystemClock.uptimeMillis() - start < maxMs) {
            if (SystemClock.uptimeMillis() - lastEventAt >= quietMs) return
            delay(100)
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
                        val s = modelScale
                        var scaled = Bitmap.createScaledBitmap(sw, (sw.width * s).toInt(), (sw.height * s).toInt(), true)
                        if (scaled !== sw) sw.recycle()
                        if (marks.isNotEmpty()) {
                            if (!scaled.isMutable) scaled = scaled.copy(Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
                            drawMarks(scaled, marks, s)
                        }
                        val bos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 70, bos)
                        scaled.recycle()
                        // Last image sent to the model, for debugging (adb pull …/Android/data/<pkg>/files/last_shot.jpg).
                        runCatching { java.io.File(getExternalFilesDir(null), "last_shot.jpg").writeBytes(bos.toByteArray()) }
                        Shot.Ok(Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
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

    suspend fun tap(x: Int, y: Int) = gesture(path(x, y, x, y), 0, 60)

    suspend fun longPress(x: Int, y: Int) = gesture(path(x, y, x, y), 0, 800)

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) =
        gesture(path(x1, y1, x2, y2), 0, durationMs.coerceIn(80, 3000))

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

    /** Finds a launcher app by (fuzzy) name and starts it. Returns an error message or null. */
    fun openApp(name: String): String? {
        val pm = packageManager
        val q = name.trim().lowercase()
        if (q.isEmpty()) return "app name is empty"
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
        val match = apps.firstOrNull { it.first.lowercase() == q }
            ?: apps.firstOrNull { it.second.lowercase() == q }
            ?: apps.filter { it.first.lowercase().contains(q) }.minByOrNull { it.first.length }
            ?: apps.firstOrNull { q.contains(it.first.lowercase()) && it.first.length >= 2 }
            ?: apps.firstOrNull { it.second.lowercase().contains(q) }
        if (match == null) {
            val hint = apps.map { it.first }
                .filter { label -> label.any { ch -> q.contains(ch.lowercaseChar()) } }
                .take(15)
            return "No app named \"$name\" was found." +
                    if (hint.isNotEmpty()) " Similar apps: ${hint.joinToString(", ")}" else ""
        }
        val intent = pm.getLaunchIntentForPackage(match.second) ?: return "Cannot launch ${match.first}"
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            startActivity(intent); null
        } catch (e: Exception) {
            "Launching ${match.first} failed: ${e.message}"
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
    }
}
