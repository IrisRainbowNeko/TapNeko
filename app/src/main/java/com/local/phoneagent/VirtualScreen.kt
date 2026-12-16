package com.local.phoneagent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The background screen: a virtual display (created by the Shizuku shell service) that the agent drives
 * while the user keeps using the phone. It renders into an [ImageReader] here, which serves both the
 * model's screenshots and the floating preview.
 *
 * The display outlives a task so follow-up messages can continue where the last one stopped; it is
 * released when the user closes the preview, after [IDLE_RELEASE_MS] without a task, or when the
 * accessibility service goes away.
 */
object VirtualScreen {
    const val MIN_SDK = 34 // OWN_FOCUS / STEAL_TOP_FOCUS_DISABLED: the display must never take the user's focus

    @Volatile var displayId = -1; private set
    val active get() = displayId > 0
    @Volatile var width = 0; private set
    @Volatile var height = 0; private set
    /** Increases with every rendered frame; lets the preview skip work when nothing changed. */
    @Volatile var frameCount = 0L; private set
    /** When the last task on this screen ended (0 while one is running). */
    @Volatile var idleSince = 0L

    private val mutex = Mutex()
    private val frameLock = Any()
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var latest: Image? = null
    /** Apps muted while they run here: package → app-op mode to restore. */
    private val muted = LinkedHashMap<String, String>()

    fun supported() = Build.VERSION.SDK_INT >= MIN_SDK

    private const val PREFS = "vscreen"
    private const val KEY_MUTED = "muted"

    /** Creates the display unless it exists. Returns null on success, otherwise why it failed. */
    suspend fun ensure(ctx: Context, w: Int, h: Int, dpi: Int): String? = mutex.withLock {
        if (active && width == w && height == h) return null
        releaseLocked()
        return try {
            val t = HandlerThread("vscreen").apply { start() }
            // 3 buffers: we keep holding the newest frame while the next one is being acquired.
            val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
            r.setOnImageAvailableListener({ ir ->
                val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                synchronized(frameLock) {
                    latest?.close()
                    latest = img
                    frameCount++
                }
            }, Handler(t.looper))
            val id = ShizukuShell.createDisplay(ctx, r.surface, w, h, dpi)
            reader = r; thread = t
            width = w; height = h; displayId = id
            idleSince = 0L
            null
        } catch (e: Exception) {
            releaseLocked()
            e.message ?: e.toString()
        }
    }

    /** The current frame (full size, or scaled to at most [maxWidth] px wide), or null before the first frame. */
    fun frame(maxWidth: Int = 0): Bitmap? = synchronized(frameLock) {
        val img = latest ?: return null
        return try {
            val p = img.planes[0]
            val rowPx = p.rowStride / p.pixelStride
            val full = Bitmap.createBitmap(rowPx, img.height, Bitmap.Config.ARGB_8888)
            p.buffer.rewind()
            full.copyPixelsFromBuffer(p.buffer)
            val cropped = if (rowPx != img.width) Bitmap.createBitmap(full, 0, 0, img.width, img.height).also { full.recycle() } else full
            if (maxWidth in 1 until cropped.width) {
                val h = cropped.height * maxWidth / cropped.width
                Bitmap.createScaledBitmap(cropped, maxWidth, h, true).also { cropped.recycle() }
            } else cropped
        } catch (e: Exception) {
            null
        }
    }

    /** Starts [component] ("pkg/.Activity") on the background screen. Returns an error message or null. */
    suspend fun launch(ctx: Context, pkg: String, component: String, userId: Int? = null): String? {
        if (!active) return "background screen is not running"
        // Bring the app's other tasks along (the caller already asked if it's visible on the user's screen):
        // a page it opens later may land in one of them, and that one would open on the user's screen.
        val list = ShizukuShell.exec(ctx, "am stack list | grep -E '^RootTask|taskId=' | grep -B1 'taskId=[0-9]*: $pkg/'")
        Regex("RootTask id=(\\d+)[^\\n]*displayId=0\\b").findAll(list).forEach {
            ShizukuShell.exec(ctx, "am display move-stack ${it.groupValues[1]} $displayId")
        }
        val user = if (userId != null) "--user $userId " else ""
        val out = ShizukuShell.exec(ctx, "am start $user--display $displayId -a android.intent.action.MAIN " +
                "-c android.intent.category.LAUNCHER -f 0x10200000 -n '$component'")
        if (!out.startsWith("exit=0") || out.contains("Error")) return out.substringAfter('\n').trim().take(300)
        mute(ctx, pkg)
        return null
    }

    /** Back key on the background screen only. */
    suspend fun back(ctx: Context): Boolean =
        active && ShizukuShell.exec(ctx, "input -d $displayId keyevent 4").startsWith("exit=0")

    /** Gesture fallback when dispatchGesture can't reach the display. */
    suspend fun inputSwipe(ctx: Context, x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean =
        active && ShizukuShell.exec(ctx, "input -d $displayId swipe $x1 $y1 $x2 $y2 $ms").startsWith("exit=0")

    /** Drag fallback when dispatchGesture can't reach the display. */
    suspend fun inputDrag(ctx: Context, x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean =
        active && ShizukuShell.exec(ctx, "input -d $displayId draganddrop $x1 $y1 $x2 $y2 $ms").startsWith("exit=0")

    /** Root task ids on the background screen, top first, from `am stack list`. */
    private suspend fun tasks(ctx: Context): List<Int> {
        // Only the header lines: the full listing is long and the shell output gets truncated.
        val out = ShizukuShell.exec(ctx, "am stack list | grep '^RootTask'")
        return Regex("RootTask id=(\\d+)[^\\n]*displayId=$displayId\\b").findAll(out).map { it.groupValues[1].toInt() }.toList()
    }

    enum class Moved { EMPTY, MOVED, FAILED }

    /** Moves what is on the background screen to the user's screen (to take over or look at it). */
    suspend fun bringToFront(ctx: Context): Moved {
        if (!active) return Moved.EMPTY
        val ids = tasks(ctx)
        if (ids.isEmpty()) return Moved.EMPTY
        unmuteAll(ctx)
        // Move the top task last so it ends up in front.
        ids.reversed().forEach {
            val out = ShizukuShell.exec(ctx, "am display move-stack $it 0")
            if (!out.startsWith("exit=0")) android.util.Log.w("TapNeko", "move-stack $it: $out")
        }
        // Whatever is still here would be closed with the display, so the caller must keep the display then.
        return if (tasks(ctx).isEmpty()) Moved.MOVED else Moved.FAILED
    }

    /** True when [pkg] has a visible window on the user's screen right now. */
    fun inUseOnMainScreen(svc: android.accessibilityservice.AccessibilityService, pkg: String): Boolean =
        runCatching {
            svc.windowsOnAllDisplays.get(android.view.Display.DEFAULT_DISPLAY).orEmpty().any {
                it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                        it.root?.packageName?.toString() == pkg
            }
        }.getOrDefault(false)

    /** Background apps shouldn't play sound or take audio focus from what the user is doing. */
    private suspend fun mute(ctx: Context, pkg: String) {
        if (pkg in muted || pkg == ctx.packageName) return
        val cur = ShizukuShell.exec(ctx, "appops get $pkg PLAY_AUDIO")
        // An app that never had the op set prints "No operations." and "Default mode: allow".
        val mode = Regex("PLAY_AUDIO: (\\w+)").find(cur)?.groupValues?.get(1)
            ?: Regex("Default mode: (\\w+)").find(cur)?.groupValues?.get(1) ?: "allow"
        // Never put back "default": Android 17's AudioFlinger mutes every track unless the op is exactly
        // "allow", so a restored "default" left apps (WeChat calls, music players) silent for good.
        val restore = if (mode == "default") "allow" else mode
        if (ShizukuShell.exec(ctx, "appops set $pkg PLAY_AUDIO deny").startsWith("exit=0")) {
            muted[pkg] = restore
            saveMuted(ctx)
        }
    }

    private suspend fun unmuteAll(ctx: Context) {
        val all = muted.toMap(); muted.clear()
        all.forEach { (pkg, mode) -> ShizukuShell.exec(ctx, "appops set $pkg PLAY_AUDIO $mode") }
        saveMuted(ctx)
    }

    /** Kept on disk so apps muted by a process that was killed mid-task get their sound back later. */
    private fun saveMuted(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MUTED, muted.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
    }

    /**
     * Unmutes apps left muted by an earlier TapNeko process (killed or updated while the background screen
     * was open). Call once Shizuku is available; does nothing while this process has its own screen.
     */
    suspend fun restoreLeftovers(ctx: Context) = mutex.withLock {
        if (active) return@withLock
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_MUTED, "").orEmpty()
        if (saved.isEmpty() || ShizukuShell.state() != ShizukuShell.State.READY) return@withLock
        saved.split(';').mapNotNull { e -> e.split('=').takeIf { it.size == 2 } }.forEach { (pkg, mode) ->
            ShizukuShell.exec(ctx, "appops set $pkg PLAY_AUDIO ${if (mode == "default") "allow" else mode}")
        }
        prefs.edit().remove(KEY_MUTED).apply()
        android.util.Log.i("TapNeko", "background screen: restored sound of apps muted by an earlier run: $saved")
    }

    suspend fun release(ctx: Context) = mutex.withLock {
        if (active) {
            unmuteAll(ctx)
            // Close what's still open here: Android doesn't reliably destroy it with the display, and the
            // tasks would linger invisibly on a display that no longer exists.
            tasks(ctx).forEach { ShizukuShell.removeTask(it) }
        }
        releaseLocked()
    }

    private fun releaseLocked() {
        if (displayId > 0) ShizukuShell.releaseDisplay()
        displayId = -1
        synchronized(frameLock) { latest?.close(); latest = null }
        reader?.close(); reader = null
        thread?.quitSafely(); thread = null
    }

    /** True when the display has been idle long enough to be released. */
    fun idleExpired() = active && idleSince > 0 && SystemClock.elapsedRealtime() - idleSince > IDLE_RELEASE_MS

    private const val IDLE_RELEASE_MS = 15 * 60_000L
}
