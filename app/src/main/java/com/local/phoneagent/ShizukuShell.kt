package com.local.phoneagent

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** Thin wrapper around Shizuku: status, permission, and a bound [IShellService]. */
object ShizukuShell {
    const val REQUEST_CODE = 4711

    enum class State { NOT_RUNNING, NO_PERMISSION, READY }

    @Volatile private var service: IShellService? = null
    private var connection: ServiceConnection? = null

    fun state(): State = try {
        when {
            !Shizuku.pingBinder() -> State.NOT_RUNNING
            Shizuku.isPreV11() -> State.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> State.NO_PERMISSION
            else -> State.READY
        }
    } catch (e: Exception) {
        State.NOT_RUNNING
    }

    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    private fun args(ctx: Context) = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellService::class.java.name))
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(false)
        .version(ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt())

    private suspend fun bind(ctx: Context): IShellService? {
        service?.let { if (it.asBinder().pingBinder()) return it }
        val d = CompletableDeferred<IShellService?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val s = if (binder != null && binder.pingBinder()) IShellService.Stub.asInterface(binder) else null
                service = s
                d.complete(s)
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }
        }
        withContext(Dispatchers.Main) {
            connection = conn
            Shizuku.bindUserService(args(ctx), conn)
        }
        return withTimeoutOrNull(10_000) { d.await() }
    }

    /** Creates the background virtual display (see [ShellService.createDisplay]). Returns its id, or throws. */
    suspend fun createDisplay(ctx: Context, surface: android.view.Surface, w: Int, h: Int, dpi: Int): Int {
        if (state() != State.READY) throw IllegalStateException(ctx.getString(R.string.ag_shizuku_not_ready))
        val s = bind(ctx) ?: throw IllegalStateException(ctx.getString(R.string.ag_shizuku_connect_failed))
        val r = withContext(Dispatchers.IO) { s.createDisplay(surface, w, h, dpi) }
        return r.removePrefix("ok:").toIntOrNull() ?: throw IllegalStateException(r.removePrefix("error:"))
    }

    fun removeTask(taskId: Int): Boolean = runCatching { service?.removeTask(taskId) == true }.getOrDefault(false)

    fun releaseDisplay() {
        runCatching { service?.releaseDisplay() }
    }

    /** Runs a shell command with adb privileges. Returns the output, or an error message. */
    suspend fun exec(ctx: Context, command: String, timeoutMs: Long = 20_000): String {
        when (state()) {
            State.NOT_RUNNING -> return "Shizuku is not running"
            State.NO_PERMISSION -> return "no Shizuku permission"
            State.READY -> {}
        }
        val s = bind(ctx) ?: return "cannot connect to the Shizuku service"
        return withContext(Dispatchers.IO) {
            try {
                s.exec(command, timeoutMs)
            } catch (e: Exception) {
                service = null
                "failed to run: ${e.message ?: e.javaClass.simpleName} (the Shizuku service connection was lost; try again)"
            }
        }
    }
}
