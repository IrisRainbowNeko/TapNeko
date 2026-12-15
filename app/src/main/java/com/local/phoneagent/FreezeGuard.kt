package com.local.phoneagent

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Freezer guard: lets Android freeze cached apps (they then use no CPU in the background) while chosen messaging
 * apps keep receiving messages.
 *
 * The rule is simple: the freezer is on only while [GuardService] runs, and that needs Shizuku. Whenever Shizuku
 * isn't there (after a reboot until it is started, in bank mode, when it dies) the freezer is turned off, so the
 * chosen apps are never frozen without the guard watching. Optionally starts Shizuku by itself once the screen is
 * unlocked on Wi-Fi (wireless debugging), since Shizuku can't start on boot without root.
 */
object FreezeGuard {
    private const val TAG = "TapNeko"
    private const val PREFS = "freeze_guard"
    private const val FREEZER = "cached_apps_freezer"
    const val DEFAULT_PACKAGES = "com.tencent.mobileqq"
    private const val MAX_START_ATTEMPTS = 3
    private const val START_RETRY_MS = 10 * 60_000L

    enum class Status { OFF, ACTIVE, WAITING_SHIZUKU, BANK_MODE, NO_PERMISSION, ERROR }

    var status by mutableStateOf(Status.OFF)
        private set
    var detail by mutableStateOf("")
        private set

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    @Volatile private var guard: IGuardService? = null
    @Volatile private var pending: CompletableDeferred<IGuardService?>? = null
    private var startAttempts = 0
    private var lastStartAttempt = 0L
    /** Why Shizuku wasn't started by itself the last time it could have been (for the eval harness). */
    @Volatile private var lastSkip = ""

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("enabled", false)
    fun packagesText(ctx: Context): String = prefs(ctx).getString("packages", DEFAULT_PACKAGES)!!
    fun packages(ctx: Context): List<String> =
        packagesText(ctx).split(Regex("[\\s,;，；]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    fun autoStartShizuku(ctx: Context) = prefs(ctx).getBoolean("autoStartShizuku", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("enabled", on).apply()
        sync("setting")
    }

    fun setPackages(ctx: Context, text: String) {
        prefs(ctx).edit().putString("packages", text).apply()
        sync("packages")
    }

    fun setAutoStartShizuku(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("autoStartShizuku", on).apply()
        if (on) startAttempts = 0
        sync("setting")
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        Shizuku.addBinderReceivedListenerSticky { sync("shizuku up") }
        Shizuku.addBinderDeadListener {
            guard = null
            // Right away rather than in the coroutine: the chosen apps must not stay frozen without the guard.
            if (enabled(app)) setFreezer(false)
            sync("shizuku gone")
        }
        // What starting Shizuku by itself waits for: the screen unlocked, Wi-Fi up.
        val unlocked = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = sync("unlocked")
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = sync("wifi")
                })
        }
    }

    /** Bank mode is about to turn debugging off, which stops Shizuku and the guard with it. */
    fun beforeShizukuStops() {
        if (::app.isInitialized && enabled(app)) setFreezer(false)
    }

    fun sync(reason: String) {
        if (!::app.isInitialized) return
        scope.launch {
            mutex.withLock {
                runCatching { doSync(reason) }.onFailure { Log.w(TAG, "freeze guard ($reason): $it") }
            }
        }
    }

    private suspend fun doSync(reason: String) {
        val ctx = app
        val p = prefs(ctx)
        if (!enabled(ctx)) {
            if (p.getBoolean("owned", false)) {
                stopGuard(ctx)
                restoreFreezer()
                p.edit().putBoolean("owned", false).apply()
            }
            set(Status.OFF)
            return
        }
        if (!p.getBoolean("owned", false)) {
            // Remember the setting as it was, to put it back when the guard is turned off.
            val original = Settings.Global.getString(ctx.contentResolver, FREEZER) ?: "device_default"
            p.edit().putBoolean("owned", true).putString("original", original).apply()
        }
        if (BankMode.isOn(ctx)) {
            setFreezer(false)
            set(Status.BANK_MODE)
            return
        }
        when (ShizukuShell.state()) {
            ShizukuShell.State.READY -> {
                startAttempts = 0
                if (!canWrite(ctx)) ShizukuShell.exec(ctx, "pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS")
                val r = startGuard(ctx)
                when {
                    r != "ok" -> {
                        setFreezer(false)
                        set(Status.ERROR, r)
                    }
                    setFreezer(true) -> set(Status.ACTIVE)
                    else -> set(Status.NO_PERMISSION)
                }
            }
            ShizukuShell.State.NO_PERMISSION -> {
                setFreezer(false)
                set(Status.WAITING_SHIZUKU)
            }
            ShizukuShell.State.NOT_RUNNING -> {
                guard = null
                setFreezer(false)
                set(Status.WAITING_SHIZUKU)
                maybeStartShizuku(ctx, reason)
            }
        }
        Log.i(TAG, "freeze guard ($reason): $status $detail")
    }

    private fun set(s: Status, d: String = "") {
        status = s
        detail = d
    }

    private fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Returns false when the setting couldn't be changed (no WRITE_SECURE_SETTINGS yet). */
    private fun setFreezer(on: Boolean): Boolean {
        val v = if (on) "enabled" else "disabled"
        val cr = app.contentResolver
        if (Settings.Global.getString(cr, FREEZER) == v) return true
        return runCatching { Settings.Global.putString(cr, FREEZER, v) }.getOrDefault(false)
            .also { Log.i(TAG, "freeze guard: freezer $v ${if (it) "" else "FAILED"}") }
    }

    private fun restoreFreezer() {
        val v = prefs(app).getString("original", null) ?: return
        runCatching { Settings.Global.putString(app.contentResolver, FREEZER, v) }
    }

    // ---------------------------------------------------------------- the guard service (shell user, daemon)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = if (binder != null && binder.pingBinder()) IGuardService.Stub.asInterface(binder) else null
            guard = s
            pending?.complete(s)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            guard = null
            if (enabled(app)) scope.launch { delay(5000); sync("guard gone") }
        }
    }

    private fun guardArgs(ctx: Context) = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, GuardService::class.java.name))
        .daemon(true) // keeps guarding while TapNeko itself is stopped or being updated
        .processNameSuffix("guard")
        .debuggable(false)
        .version(guardVersion(ctx))

    /** Changes with every install (even at the same versionCode), so Shizuku replaces a daemon running old code. */
    private fun guardVersion(ctx: Context): Int =
        (ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime / 1000 % Int.MAX_VALUE).toInt()

    private suspend fun bindGuard(ctx: Context): IGuardService? {
        guard?.let { if (it.asBinder().pingBinder()) return it }
        val d = CompletableDeferred<IGuardService?>()
        pending = d
        withContext(Dispatchers.Main) { Shizuku.bindUserService(guardArgs(ctx), connection) }
        return withTimeoutOrNull(10_000) { d.await() }
    }

    private suspend fun startGuard(ctx: Context): String {
        val g = bindGuard(ctx) ?: return "cannot connect to the Shizuku service"
        return runCatching { g.start(packages(ctx)) }.getOrElse {
            guard = null
            "failed: ${it.message ?: it.javaClass.simpleName}"
        }
    }

    private suspend fun stopGuard(ctx: Context) {
        runCatching { guard?.stop() }
        guard = null
        if (ShizukuShell.state() == ShizukuShell.State.READY)
            withContext(Dispatchers.Main) { runCatching { Shizuku.unbindUserService(guardArgs(ctx), connection, true) } }
    }

    /** For the eval harness: TapNeko's view, the guard's own, and the setting. */
    fun debugStatus(ctx: Context): String {
        val g = runCatching { guard?.status() }.getOrNull() ?: "guard not connected"
        return "enabled=${enabled(ctx)} status=$status $detail | $g | freezer=${Settings.Global.getString(ctx.contentResolver, FREEZER)}" +
            " | packages=${packages(ctx).joinToString(",")} autoStartShizuku=${autoStartShizuku(ctx)} attempts=$startAttempts lastSkip=$lastSkip" +
            " | as apps see it (masked on Android 17): adb=${Settings.Global.getString(ctx.contentResolver, Settings.Global.ADB_ENABLED)}" +
            " dev=${Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)}" +
            " adbWifi=${Settings.Global.getString(ctx.contentResolver, "adb_wifi_enabled")}"
    }

    // ---------------------------------------------------------------- starting Shizuku by itself

    private fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    /**
     * Shizuku can't start on boot without root, but TapNeko can start it the way bank mode does: wireless debugging
     * on (it needs Wi-Fi), Shizuku opened, its Start tapped through the accessibility service. Only with the screen
     * unlocked and no task running, at most [MAX_START_ATTEMPTS] times [START_RETRY_MS] apart until it works.
     */
    private suspend fun maybeStartShizuku(ctx: Context, reason: String) {
        lastSkip = startSkipReason(ctx) ?: run {
            // Bank mode being turned off starts Shizuku itself: give it a moment to say so.
            delay(3000)
            startSkipReason(ctx)
        } ?: ""
        if (lastSkip.isNotEmpty()) return
        val svc = AgentService.instance ?: return
        startAttempts++
        lastStartAttempt = SystemClock.elapsedRealtime()
        Log.i(TAG, "freeze guard: starting Shizuku ($reason), attempt $startAttempts")
        // Written without reading first: Android 17 shows apps 0 for the debugging settings whatever they are.
        runCatching { Settings.Global.putInt(ctx.contentResolver, "adb_wifi_enabled", 1) }
        withContext(Dispatchers.Main) {
            runCatching { svc.startActivity(BankMode.shizukuLaunch(ctx)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            BankMode.restartShizuku(ctx, null)
        }
    }

    /** Null when TapNeko can start Shizuku now, otherwise why not. */
    private fun startSkipReason(ctx: Context): String? {
        val now = SystemClock.elapsedRealtime()
        val svc = AgentService.instance
        return when {
            !autoStartShizuku(ctx) -> "auto start off"
            BankMode.isOn(ctx) -> "bank mode"
            BankMode.restarting -> "bank mode is starting it"
            ShizukuShell.state() != ShizukuShell.State.NOT_RUNNING -> "already running"
            startAttempts >= MAX_START_ATTEMPTS -> "gave up after $startAttempts attempts"
            lastStartAttempt != 0L && now - lastStartAttempt < START_RETRY_MS -> "tried ${(now - lastStartAttempt) / 1000}s ago"
            BankMode.shizukuLaunch(ctx) == null -> "Shizuku not installed"
            svc == null -> "accessibility service off"
            svc.isRunning -> "a task is running"
            !ctx.getSystemService(PowerManager::class.java).isInteractive -> "screen off"
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked -> "locked"
            !onWifi(ctx) -> "no Wi-Fi"
            else -> null
        }
    }
}

/** After a reboot: until Shizuku is started the guard keeps the freezer off. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = FreezeGuard.sync("boot")
}
