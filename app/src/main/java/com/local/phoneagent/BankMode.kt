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
    private fun get(ctx: Context, key: String) = Settings.Global.getInt(ctx.contentResolver, key, 0)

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
        val e = prefs(ctx).edit().clear().putBoolean("on", true).putString(A11Y, a11y)
            .putBoolean("shizuku", ShizukuShell.state() != ShizukuShell.State.NOT_RUNNING)
        GLOBAL.forEach { e.putInt(it, get(ctx, it)) }
        e.commit()
        return try {
            val keep = a11y.split(':').filter { s -> s.isNotBlank() && ComponentName.unflattenFromString(s)?.packageName?.let { trusted(ctx, it) } == true }
            Settings.Secure.putString(cr, A11Y, keep.joinToString(":"))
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

    fun shizukuLaunch(ctx: Context) = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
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
                msg = m ?: if (stopped) getString(R.string.bank_off_shizuku) else null
                shizuku = m == null && stopped && BankMode.shizukuLaunch(this@BankModeTile) != null
            }
            update()
            // A dialog rather than a toast: toasts from the background don't show when TapNeko's notifications are off.
            if (msg != null) {
                val i = Intent(this@BankModeTile, BankModeDialog::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("msg", msg).putExtra("shizuku", shizuku)
                if (android.os.Build.VERSION.SDK_INT >= 34)
                    startActivityAndCollapse(PendingIntent.getActivity(this@BankModeTile, 0, i,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                else @Suppress("DEPRECATION") startActivityAndCollapse(i)
            }
        }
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
