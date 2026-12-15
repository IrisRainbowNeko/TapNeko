package com.local.phoneagent

import android.content.Context
import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Keeps chosen apps (QQ's push process, for one) out of Android's cached-apps freezer, so they can still receive
 * messages in the background while every other cached app is frozen.
 *
 * Runs in Shizuku's process space as the shell user, as a daemon user service (it outlives TapNeko's own process).
 * Every [INTERVAL_MS] it looks for new processes of the chosen apps and marks each one "sticky unfrozen"
 * (`am unfreeze --sticky <pid>`): the freezer then leaves that process alone until it dies. A restarted process is a
 * new pid and gets marked on the next scan. Sleeping in a plain thread costs nothing while the phone is asleep.
 */
class GuardService : IGuardService.Stub {

    @Keep
    constructor() : super()

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context?) : super()

    @Volatile private var packages: List<String> = emptyList()
    @Volatile private var running = false
    @Volatile private var thread: Thread? = null
    @Volatile private var lastError = ""

    /** Pids marked sticky unfrozen. */
    private val marked = HashSet<Int>()
    /** Pids seen that aren't one of the apps' processes (their names never change once set). */
    private val others = HashSet<Int>()

    override fun destroy() {
        stop()
        exitProcess(0)
    }

    override fun start(packages: List<String>): String = synchronized(this) {
        if (!stickySupported) return "this Android version has no \"am unfreeze --sticky\""
        val list = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val changed = list != this.packages
        this.packages = list
        if (changed) others.clear() // a new list may match processes skipped before
        running = true
        val t = thread
        if (t == null || !t.isAlive) {
            thread = Thread(::loop, "freeze-guard").apply { isDaemon = true; start() }
        } else if (changed) {
            t.interrupt() // scan now with the new list
        }
        "ok"
    }

    override fun stop() = synchronized(this) {
        running = false
        thread?.interrupt()
        thread = null
        marked.clear()
        others.clear()
    }

    override fun status(): String = synchronized(this) {
        "guard running=${thread?.isAlive == true} packages=${packages.joinToString(",")} marked=${marked.sorted()}" +
            if (lastError.isNotEmpty()) " lastError=$lastError" else ""
    }

    /** `am unfreeze --sticky` is recent (it's in Android 17); without it the chosen apps would be frozen too. */
    private val stickySupported: Boolean by lazy {
        runCatching {
            val p = ProcessBuilder("cmd", "activity", "help").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(10, TimeUnit.SECONDS)
            Regex("""unfreeze\s+\[--sticky]""").containsMatchIn(out)
        }.getOrDefault(false)
    }

    private fun loop() {
        while (running) {
            runCatching { scan() }.onFailure { lastError = it.toString().take(200) }
            try {
                Thread.sleep(INTERVAL_MS)
            } catch (_: InterruptedException) {
            }
        }
    }

    private fun scan() {
        val pkgs = packages
        val alive = HashSet<Int>()
        File("/proc").list()?.forEach { entry ->
            val pid = entry.toIntOrNull() ?: return@forEach
            alive += pid
            val known = synchronized(this) { pid in marked || pid in others }
            if (known) return@forEach
            val name = processName(pid) ?: return@forEach
            if (name.isEmpty() && isKernelThread(pid)) { // hundreds of them; don't re-read every scan
                synchronized(this) { others += pid }
                return@forEach
            }
            if (!matches(name, pkgs)) {
                // A freshly forked app process is still called zygote/usap/<pre-initialized> for a moment: look again.
                if (name.isNotEmpty() && !name.startsWith("zygote") && !name.startsWith("usap") && !name.startsWith("<pre"))
                    synchronized(this) { others += pid }
                return@forEach
            }
            if (unfreeze(pid)) synchronized(this) { marked += pid }
        }
        synchronized(this) {
            marked.retainAll(alive)
            others.retainAll(alive)
        }
    }

    private fun processName(pid: Int): String? = runCatching {
        val b = File("/proc/$pid/cmdline").readBytes()
        val end = b.indexOf(0.toByte()).let { if (it < 0) b.size else it }
        String(b, 0, end)
    }.getOrNull()

    /** Kernel threads have an empty cmdline and kthreadd (pid 2) as parent. */
    private fun isKernelThread(pid: Int): Boolean = pid == 2 || runCatching {
        val stat = File("/proc/$pid/stat").readText()
        stat.substring(stat.lastIndexOf(')') + 2).split(' ')[1] == "2" // fields after "(comm)": state, ppid, ...
    }.getOrDefault(false)

    private fun matches(name: String, pkgs: List<String>): Boolean {
        if ("sandboxed_process" in name || "privileged_process" in name) return false // WebView renderers etc.
        return pkgs.any { name == it || name.startsWith("$it:") }
    }

    /** True once the system took it (a process too new for the system to know yet is tried again next scan). */
    private fun unfreeze(pid: Int): Boolean = try {
        val p = ProcessBuilder("cmd", "activity", "unfreeze", "--sticky", pid.toString()).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly()
        val ok = "sticky=true" in out
        if (!ok) lastError = "pid $pid: ${out.trim().take(160)}"
        else if (lastError.startsWith("pid $pid:")) lastError = "" // an earlier try failed, this one worked
        ok
    } catch (e: Exception) {
        lastError = "pid $pid: $e"
        false
    }

    companion object {
        private const val INTERVAL_MS = 10_000L
    }
}
