package com.local.phoneagent

import android.content.Context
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
        exitProcess(0)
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
    }
}
