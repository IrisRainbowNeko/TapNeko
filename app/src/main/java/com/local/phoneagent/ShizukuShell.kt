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

    /**
     * After Shizuku restarts it hands its binder to an app only when the app comes to the front, so apps already
     * running in the background (a call recorder, a freeform-window helper) stay without it. Hands it to every running
     * app that asks for Shizuku, as Shizuku's server would. Returns a line per app, or why it couldn't.
     */
    suspend fun relayBinder(ctx: Context): String {
        if (state() != State.READY) return "Shizuku not ready"
        val binder = Shizuku.getBinder() ?: return "no binder"
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val wanting = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).filter { p ->
            p.packageName != ctx.packageName && p.packageName != "moe.shizuku.privileged.api" &&
                p.requestedPermissions?.contains("moe.shizuku.manager.permission.API_V23") == true
        }.map { it.packageName }
        if (wanting.isEmpty()) return "no apps use Shizuku"
        // Only running ones: calling a provider would start the others for nothing.
        val running = exec(ctx, wanting.joinToString("; ") { "pidof $it >/dev/null && echo $it" } + "; true")
            .lineSequence().drop(1).map { it.trim() }.filter { it in wanting }.toList()
        if (running.isEmpty()) return "none of ${wanting.size} apps running"
        val s = bind(ctx) ?: return "cannot connect to the Shizuku service"
        return withContext(Dispatchers.IO) {
            runCatching { s.sendShizukuBinder(binder, running) }.getOrElse { "failed: $it" }
        }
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
