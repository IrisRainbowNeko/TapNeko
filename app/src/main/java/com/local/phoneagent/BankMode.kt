package com.local.phoneagent

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Bank mode: many banking apps refuse to run while developer options or USB/wireless debugging are on, or while an
 * app that didn't come from an app store has an accessibility service on (TapNeko's own included). Turning it on
 * switches those off and remembers how they were; turning it off puts them back exactly as they were. Writing the
 * settings directly (unlike the switch in Settings) leaves the other developer options as they are.
 * Needs WRITE_SECURE_SETTINGS, which TapNeko grants itself once through Shizuku (it stays granted after that).
 */
object BankMode {
    // Developer options alone isn't enough (HSBC HK also checks USB debugging). Turning debugging off stops Shizuku.
    private val GLOBAL = listOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, Settings.Global.ADB_ENABLED, "adb_wifi_enabled")
    private const val A11Y = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("bank_mode", Context.MODE_PRIVATE)

    /**
     * The debugging settings as they are. Android 17 shows apps 0 for them whatever they are, so ask the shell through
     * Shizuku. Without it, assume developer options and USB debugging were on (bank mode is for when they are): putting
     * them back off would leave the user without USB debugging, and Shizuku without a way to start.
     */
    private suspend fun readGlobal(ctx: Context): Map<String, Int> {
        if (ShizukuShell.state() == ShizukuShell.State.READY) {
            val out = ShizukuShell.exec(ctx, GLOBAL.joinToString("; ") { "settings get global $it" })
            val values = out.lineSequence().drop(1).map { it.trim() }.filter { it.isNotEmpty() }.toList() // after "exit=0"
            if (out.startsWith("exit=0") && values.size == GLOBAL.size)
                return GLOBAL.zip(values).associate { (k, v) -> k to (v.toIntOrNull() ?: 0) }
        }
        val seen = GLOBAL.associateWith { Settings.Global.getInt(ctx.contentResolver, it, 0) }
        if (seen.values.any { it != 0 }) return seen // not masked
        return mapOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED to 1, Settings.Global.ADB_ENABLED to 1, "adb_wifi_enabled" to 0)
    }

    fun isOn(ctx: Context) = prefs(ctx).getBoolean("on", false)

    private fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Returns null, or why the permission is missing. */
    private suspend fun ensurePermission(ctx: Context): String? {
        if (canWrite(ctx)) return null
        if (ShizukuShell.state() != ShizukuShell.State.READY) return ctx.getString(R.string.bank_need_shizuku)
        ShizukuShell.exec(ctx, "pm grant ${ctx.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        return if (canWrite(ctx)) null else ctx.getString(R.string.bank_grant_failed)
    }

    /** Accessibility services banks accept: those of system apps and of apps installed from Google Play. */
    private fun trusted(ctx: Context, pkg: String): Boolean = runCatching {
        val pm = ctx.packageManager
        pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
            pm.getInstallSourceInfo(pkg).installingPackageName == "com.android.vending"
    }.getOrDefault(false)

    /** Returns null when done, otherwise a message for the user. */
    suspend fun turnOn(ctx: Context): String? {
        ensurePermission(ctx)?.let { return it }
        val svc = AgentService.instance
        if (svc?.isRunning == true) return ctx.getString(R.string.bank_busy)
        svc?.closeBackground() // the background screen lives in the Shizuku process, which stops with debugging
        val cr = ctx.contentResolver
        val a11y = Settings.Secure.getString(cr, A11Y).orEmpty()
        val global = readGlobal(ctx)
        val e = prefs(ctx).edit().clear().putBoolean("on", true).putString(A11Y, a11y)
            .putBoolean("shizuku", ShizukuShell.state() != ShizukuShell.State.NOT_RUNNING)
        GLOBAL.forEach { e.putInt(it, global[it] ?: 0) }
        e.commit()
        return try {
            val keep = a11y.split(':').filter { s -> s.isNotBlank() && ComponentName.unflattenFromString(s)?.packageName?.let { trusted(ctx, it) } == true }
            Settings.Secure.putString(cr, A11Y, keep.joinToString(":"))
            // The freezer guard needs Shizuku, which stops with debugging: no freezing without it.
            FreezeGuard.beforeShizukuStops()
            // Debugging first: with developer options off, the system may not let it change any more.
            GLOBAL.reversed().forEach { Settings.Global.putInt(cr, it, 0) }
            null
        } catch (e: Exception) {
            turnOff(ctx)
            ctx.getString(R.string.bank_failed, e.message ?: e.javaClass.simpleName)
        }
    }

    /** Puts the settings back. Returns null when done, otherwise a message for the user; and whether Shizuku stopped. */
    fun turnOff(ctx: Context): Pair<String?, Boolean> {
        val p = prefs(ctx)
        val cr = ctx.contentResolver
        return try {
            GLOBAL.forEach { k -> if (p.contains(k)) Settings.Global.putInt(cr, k, p.getInt(k, 0)) }
            p.getString(A11Y, null)?.let { Settings.Secure.putString(cr, A11Y, it) }
            val stopped = p.getBoolean("shizuku", false) && ShizukuShell.state() == ShizukuShell.State.NOT_RUNNING
            p.edit().clear().apply()
            null to stopped
        } catch (e: Exception) {
            ctx.getString(R.string.bank_failed, e.message ?: e.javaClass.simpleName) to false
        }
    }

    /** Opens Shizuku on its main page (where Start is), not wherever the user last left it. */
    fun shizukuLaunch(ctx: Context) = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** Outlives the tile, which Android unbinds soon after the panel closes. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val START_LABELS = setOf("Start", "启动", "啟動", "開始", "开始")

    /**
     * Whether TapNeko can start Shizuku again by itself: through wireless debugging (turned on for it), which needs
     * Wi-Fi. Shizuku was paired with it when it was set up, so its Start button needs nothing
     * more.
     */
    fun canRestartShizuku(ctx: Context): Boolean {
        // (Whether wireless debugging is on can't be read on Android 17: apps are shown 0.)
        if (shizukuLaunch(ctx) == null) return false
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    /** True while [restartShizuku] is at work (the freezer guard then doesn't start Shizuku too). */
    @Volatile var restarting = false
        private set

    /**
     * With Shizuku just opened in front: taps its "Start" (via wireless debugging) through TapNeko's accessibility
     * service, waits for it to run, and goes back to where the user was. Shows [failMsg] when that didn't work
     * (nothing when it is null).
     */
    fun restartShizuku(ctx: Context, failMsg: String?) {
        val app = ctx.applicationContext
        restarting = true
        // Shizuku's Start goes through wireless debugging (written blind: apps can't read it on Android 17).
        if (canWrite(app)) runCatching { Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1) }
        scope.launch {
            var ok = false
            // The accessibility service was just switched back on: it takes a moment to connect again.
            val svc = waitFor(5000) { AgentService.instance }
            if (svc != null) {
                delay(1000) // wireless debugging needs a moment to listen again
                val tapped = waitFor(8000) { startButton(svc)?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it } }
                if (tapped == true) {
                    delay(2000) // Shizuku's own start takes a second or two
                    ok = waitFor(25_000, 2000) {
                        if (ShizukuShell.state() == ShizukuShell.State.NOT_RUNNING) pokeShizuku(svc)
                        ShizukuShell.state().takeIf { it != ShizukuShell.State.NOT_RUNNING }
                    } != null
                }
                if (ok) android.util.Log.i("TapNeko", "bank mode: Shizuku binder to running apps:\n" + ShizukuShell.relayBinder(app))
                if (ok) repeat(4) {
                    if (svc.rootInActiveWindow?.packageName?.toString() != SHIZUKU_PKG) return@repeat
                    svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    delay(500)
                }
            }
            android.util.Log.i("TapNeko", "bank mode: Shizuku restart ${if (ok) "done" else "failed"}")
            if (!ok && failMsg != null) (svc ?: app).startActivity(Intent(app, BankModeDialog::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("msg", failMsg).putExtra("shizuku", true))
        }.invokeOnCompletion { restarting = false }
    }

    /** Shizuku's "Start" button, scrolling its page down if it isn't on screen; null until Shizuku is in front. */
    private fun startButton(svc: AgentService): android.view.accessibility.AccessibilityNodeInfo? {
        val root = svc.rootInActiveWindow ?: return null
        if (root.packageName?.toString() != SHIZUKU_PKG) return null
        val hit = START_LABELS.asSequence().flatMap { root.findAccessibilityNodeInfosByText(it).asSequence() }
            .firstOrNull { it.text?.toString()?.trim() in START_LABELS }
        if (hit == null) {
            fun scrollable(n: android.view.accessibility.AccessibilityNodeInfo): android.view.accessibility.AccessibilityNodeInfo? {
                if (n.isScrollable) return n
                for (i in 0 until n.childCount) n.getChild(i)?.let { c -> scrollable(c)?.let { return it } }
                return null
            }
            scrollable(root)?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            return null
        }
        var n: android.view.accessibility.AccessibilityNodeInfo? = hit
        while (n != null && !n.isClickable) n = n.parent
        return n
    }

    /**
     * A restarted Shizuku hands its binder to an app only when the app comes to the front (and its own provider is
     * closed to other apps), so show an invisible activity for a moment.
     */
    fun pokeShizuku(ctx: Context) = runCatching {
        ctx.startActivity(Intent(ctx, ShizukuPokeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }.onFailure { android.util.Log.w("TapNeko", "bank mode: poke Shizuku: $it") }

    private suspend fun <T> waitFor(ms: Long, every: Long = 300, get: () -> T?): T? {
        val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) {
            runCatching(get).getOrNull()?.let { return it }
            if (android.os.SystemClock.uptimeMillis() >= end) return null
            delay(every)
        }
    }
}

/** Shown for a moment to bring TapNeko to the front, so a restarted Shizuku sends it its binder. */
class ShizukuPokeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.postDelayed({ finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }, 300)
    }
}

/** The Quick Settings tile for [BankMode]. */
class BankModeTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() = update()

    private fun update() {
        val t = qsTile ?: return
        val on = BankMode.isOn(this)
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.subtitle = getString(if (on) R.string.bank_tile_on else R.string.bank_tile_off)
        t.updateTile()
    }

    override fun onClick() {
        scope.launch {
            val msg: String?
            var shizuku = false
            if (!BankMode.isOn(this@BankModeTile)) msg = BankMode.turnOn(this@BankModeTile)
            else BankMode.turnOff(this@BankModeTile).let { (m, stopped) ->
                // Shizuku stopped with USB debugging: start it again by itself where it can, else tell the user.
                if (m == null && stopped && BankMode.canRestartShizuku(this@BankModeTile)) {
                    update()
                    collapseInto(BankMode.shizukuLaunch(this@BankModeTile)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 1)
                    BankMode.restartShizuku(this@BankModeTile, getString(R.string.bank_off_shizuku))
                    return@launch
                }
                msg = m ?: if (stopped) getString(R.string.bank_off_shizuku) else null
                shizuku = m == null && stopped && BankMode.shizukuLaunch(this@BankModeTile) != null
            }
            update()
            // A dialog rather than a toast: toasts from the background don't show when TapNeko's notifications are off.
            if (msg != null) collapseInto(Intent(this@BankModeTile, BankModeDialog::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("msg", msg).putExtra("shizuku", shizuku), 0)
        }
    }

    private fun collapseInto(i: Intent, code: Int) {
        if (android.os.Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** A small dialog for what the tile has to tell the user. */
class BankModeDialog : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.bank_tile_label)
            .setMessage(intent.getStringExtra("msg"))
            .setOnDismissListener { finish() }
        if (intent.getBooleanExtra("shizuku", false)) {
            b.setPositiveButton(R.string.bank_open_shizuku) { _, _ ->
                BankMode.shizukuLaunch(this)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }.setNegativeButton(android.R.string.cancel, null)
        } else b.setPositiveButton(android.R.string.ok, null)
        b.show()
    }
}
