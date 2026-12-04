package com.local.phoneagent

import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.IBinder
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's process space with shell (adb) privileges.
 * Instantiated by Shizuku, never by the app directly.
 */
class ShellService : IShellService.Stub {

    @Keep
    constructor() : super()

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context?) : super()

    override fun destroy() {
        releaseDisplay()
        exitProcess(0)
    }

    // ---------------------------------------------------------------- background virtual display

    @Volatile private var display: VirtualDisplay? = null
    @Volatile private var keepAwake: Thread? = null

    override fun createDisplay(surface: Surface, width: Int, height: Int, dpi: Int): String = synchronized(this) {
        releaseDisplay()
        return try {
            val dm = displayManager()
            // Trusted + own focus: other apps may be launched on it, and it never takes focus (or the
            // "top" display) from the user's screen. Some ROMs don't let shell create trusted displays.
            val d = try {
                dm.createVirtualDisplay(NAME, width, height, dpi, surface, FLAGS_BASE or FLAGS_TRUSTED)
            } catch (e: SecurityException) {
                dm.createVirtualDisplay(NAME, width, height, dpi, surface, FLAGS_BASE)
            }
            display = d
            val id = d.display.displayId
            // No soft keyboard anywhere for this display: the agent types with ACTION_SET_TEXT, and an IME
            // popping up on the user's screen would get in their way.
            runCatching { windowManager().javaClass.getMethod("setDisplayImePolicy", Int::class.java, Int::class.java)
                .invoke(windowManager(), id, 2 /* DISPLAY_IME_POLICY_HIDE */) }
            startKeepAwake(id)
            "ok:$id"
        } catch (e: Throwable) {
            "error:" + (e.cause ?: e).toString()
        }
    }

    override fun releaseDisplay() {
        keepAwake?.interrupt()
        keepAwake = null
        display?.let { runCatching { it.release() } }
        display = null
    }

    override fun removeTask(taskId: Int): Boolean = try {
        val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)!!
        atm.javaClass.getMethod("removeTask", Int::class.java).invoke(atm, taskId) as Boolean
    } catch (e: Throwable) {
        false
    }

    override fun sendShizukuBinder(binder: IBinder, packages: List<String>): String {
        val am = Class.forName("android.app.IActivityManager\$Stub").getMethod("asInterface", IBinder::class.java)
            .invoke(null, serviceBinder("activity"))!!
        val get = am.javaClass.methods.first { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
        val remove = am.javaClass.methods.firstOrNull { it.name == "removeContentProviderExternalAsUser" && it.parameterTypes.size == 3 }
        val source = AttributionSource.Builder(2000).setPackageName(SHELL).build()
        return packages.joinToString("\n") { pkg ->
            val name = "$pkg.shizuku"
            val token = android.os.Binder()
            try {
                val holder = get.invoke(am, name, 0, token, name) ?: return@joinToString "$pkg: no provider"
                val provider = holder.javaClass.getField("provider").get(holder)!!
                val call = provider.javaClass.methods.first {
                    it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java
                }
                val extras = android.os.Bundle().apply {
                    putParcelable("moe.shizuku.privileged.api.intent.extra.BINDER", moe.shizuku.api.BinderContainer(binder))
                }
                call.invoke(provider, source, name, "sendBinder", null, extras)
                "$pkg: ok"
            } catch (e: Throwable) {
                "$pkg: " + ((e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e).toString().take(200)
            } finally {
                runCatching { remove?.invoke(am, name, token, 0) }
            }
        }
    }

    /** A display in its own group has its own sleep timer, and injected input doesn't reset it. */
    private fun startKeepAwake(id: Int) {
        val pm = runCatching {
            val b = serviceBinder("power")
            Class.forName("android.os.IPowerManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, b)
        }.getOrNull() ?: return
        val m = pm.javaClass.methods.firstOrNull {
            it.name == "userActivity" && it.parameterTypes.size == 4 && it.parameterTypes[0] == Int::class.java
        } ?: return
        keepAwake = Thread {
            try {
                while (!Thread.currentThread().isInterrupted) {
                    runCatching { m.invoke(pm, id, SystemClock.uptimeMillis(), 0, 0) }
                    Thread.sleep(4000)
                }
            } catch (_: InterruptedException) {}
        }.apply { isDaemon = true; start() }
    }

    private fun serviceBinder(name: String): IBinder =
        Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, name) as IBinder

    private fun windowManager(): Any =
        Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface", IBinder::class.java)
            .invoke(null, serviceBinder("window"))!!

    /**
     * DisplayManager acting as the shell package: the system checks that the package belongs to the calling
     * uid, so the app's own context can't be used here (same trick as scrcpy / Mika).
     */
    private fun displayManager(): DisplayManager {
        val at = Class.forName("android.app.ActivityThread")
        var thread = at.getMethod("currentActivityThread").invoke(null)
        if (thread == null) {
            val c = at.getDeclaredConstructor().apply { isAccessible = true }
            thread = c.newInstance()
            at.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, thread)
            at.getDeclaredField("mSystemThread").apply { isAccessible = true }.setBoolean(thread, true)
        }
        val sys = at.getDeclaredMethod("getSystemContext").invoke(thread) as Context
        val ctx = object : ContextWrapper(sys) {
            override fun getPackageName() = SHELL
            override fun getOpPackageName() = SHELL
            override fun getAttributionSource(): AttributionSource =
                AttributionSource.Builder(2000).setPackageName(SHELL).build()
            override fun getApplicationContext(): Context = this
        }
        val c = DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        return c.newInstance(ctx)
    }

    override fun exec(command: String, timeoutMs: Long): String {
        return try {
            val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            val out = StringBuilder()
            val reader = Thread {
                p.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        if (out.length < MAX_OUTPUT) out.append(buf, 0, minOf(n, MAX_OUTPUT - out.length))
                    }
                }
            }.apply { start() }
            val finished = p.waitFor(timeoutMs.coerceIn(1000, 60_000), TimeUnit.MILLISECONDS)
            if (!finished) p.destroyForcibly()
            reader.join(1000)
            val code = if (finished) p.exitValue() else -1
            val tail = if (!finished) "\n(timed out, killed)" else if (out.length >= MAX_OUTPUT) "\n…(output too long, truncated)" else ""
            "exit=$code\n$out$tail"
        } catch (e: Exception) {
            "exit=-1\nfailed to run: ${e.message}"
        }
    }

    companion object {
        private const val MAX_OUTPUT = 6000
        private const val NAME = "TapNeko"
        private const val SHELL = "com.android.shell"
        // DisplayManager.VIRTUAL_DISPLAY_FLAG_*: PUBLIC | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | ROTATES_WITH_CONTENT |
        // DESTROY_CONTENT_ON_REMOVAL (apps on it close with it instead of jumping to the user's screen)
        private const val FLAGS_BASE = 1 or 8 or 64 or 128 or 256
        // TRUSTED | OWN_DISPLAY_GROUP | ALWAYS_UNLOCKED | TOUCH_FEEDBACK_DISABLED | OWN_FOCUS | STEAL_TOP_FOCUS_DISABLED
        private const val FLAGS_TRUSTED = (1 shl 10) or (1 shl 11) or (1 shl 12) or (1 shl 13) or (1 shl 14) or (1 shl 16)
    }
}
