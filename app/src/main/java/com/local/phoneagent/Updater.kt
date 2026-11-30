package com.local.phoneagent

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates from the GitHub releases of this app: finds the latest release, downloads its APK (checked against
 * the SHA-256 GitHub publishes) and hands it to the system installer, which asks the user to confirm.
 */
object Updater {
    const val REPO = "IrisRainbowNeko/TapNeko"
    const val RELEASES_URL = "https://github.com/$REPO/releases"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val PREFS = "updater"
    private const val AUTO_INTERVAL_MS = 24 * 3600_000L

    data class Release(val version: String, val notes: String, val apkUrl: String, val apkSize: Long, val sha256: String?, val page: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val latest: String) : State
        /** [auto]: found by the daily check (the dialog offers to skip this version). */
        data class Available(val release: Release, val auto: Boolean) : State
        data class Downloading(val release: Release, val done: Long, val total: Long) : State
        data class Installing(val release: Release) : State
        data class Failed(val message: String, val release: Release?) : State
    }

    /** Observed by the UI (settings row and the update dialog). */
    var state by mutableStateOf<State>(State.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    fun currentVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** True when dotted version [a] is newer than [b] ("0.14.1" > "0.14.0"; a leading "v" is ignored). */
    fun isNewer(a: String, b: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun autoCheck(ctx: Context) = prefs(ctx).getBoolean("auto", true)
    fun setAutoCheck(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("auto", on).apply()

    /** Daily check when the app opens; quiet unless there is a version the user hasn't skipped. */
    fun maybeAutoCheck(ctx: Context) {
        if (!autoCheck(ctx) || state != State.Idle) return
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        if (now - p.getLong("lastCheck", 0) < AUTO_INTERVAL_MS) return
        p.edit().putLong("lastCheck", now).apply()
        val app = ctx.applicationContext
        job = scope.launch {
            val r = runCatching { fetchLatest() }.getOrNull() ?: return@launch
            if (isNewer(r.version, currentVersion(app)) && r.version != p.getString("skipped", null)) {
                state = State.Available(r, auto = true)
            }
        }
    }

    /** Check started by the user from settings. */
    fun check(ctx: Context) {
        if (state is State.Checking || state is State.Downloading) return
        val app = ctx.applicationContext
        state = State.Checking
        job = scope.launch {
            state = try {
                val r = fetchLatest()
                prefs(app).edit().putLong("lastCheck", System.currentTimeMillis()).apply()
                if (isNewer(r.version, currentVersion(app))) State.Available(r, auto = false) else State.UpToDate(r.version)
            } catch (e: Exception) {
                State.Failed(app.getString(R.string.upd_check_failed, e.message ?: e.javaClass.simpleName), null)
            }
        }
    }

    /** "Later" on an automatically found version: don't offer it again automatically. */
    fun skip(ctx: Context, r: Release) {
        prefs(ctx).edit().putString("skipped", r.version).apply()
        dismiss()
    }

    fun dismiss() {
        if (state is State.Downloading) job?.cancel()
        state = State.Idle
    }

    fun downloadAndInstall(ctx: Context, r: Release) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            // The user grants "install unknown apps" once; they come back and tap again.
            app.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            toast(app, app.getString(R.string.upd_allow_install))
            return
        }
        job?.cancel()
        state = State.Downloading(r, 0, r.apkSize)
        job = scope.launch {
            try {
                val file = download(app, r)
                state = State.Installing(r)
                install(app, file)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                state = State.Failed(app.getString(R.string.upd_failed, e.message ?: e.javaClass.simpleName), r)
            }
        }
    }

    private suspend fun fetchLatest(): Release = withContext(Dispatchers.IO) {
        val c = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "TapNeko-updater")
        }
        try {
            if (c.responseCode != 200) throw Exception(Res.str(R.string.upd_github_http, c.responseCode))
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val assets = j.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: throw Exception(Res.str(R.string.upd_no_apk))
            Release(
                version = j.optString("tag_name").removePrefix("v"),
                notes = j.optString("body"),
                apkUrl = apk.getString("browser_download_url"),
                apkSize = apk.optLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
                page = j.optString("html_url", RELEASES_URL),
            )
        } finally {
            c.disconnect()
        }
    }

    private suspend fun download(ctx: Context, r: Release): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only the newest download is kept
        val file = File(dir, "TapNeko-${r.version}.apk")
        val c = (URL(r.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("User-Agent", "TapNeko-updater")
        }
        try {
            if (c.responseCode != 200) throw Exception(ctx.getString(R.string.upd_download_failed_http, c.responseCode))
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.apkSize
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var shown = 0L
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        val t = SystemClock.elapsedRealtime()
                        if (t - shown > 200) { shown = t; state = State.Downloading(r, done, total) }
                    }
                }
            }
            if (r.apkSize > 0 && done != r.apkSize) throw Exception(ctx.getString(R.string.upd_download_incomplete, done, r.apkSize))
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (r.sha256 != null && !hex.equals(r.sha256, ignoreCase = true)) {
                file.delete(); throw Exception(ctx.getString(R.string.upd_checksum_failed))
            }
            file
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) file.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    private suspend fun install(ctx: Context, file: File) = withContext(Dispatchers.IO) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(file.length())
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("TapNeko.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val status = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(status.intentSender)
        }
    }

    /** Called by [UpdateReceiver] when the installer reports a result. */
    internal fun onInstallResult(ctx: Context, intent: Intent) {
        when (val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> state = State.Idle // usually we're restarted before this arrives
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val r = (state as? State.Installing)?.release
                state = if (st == PackageInstaller.STATUS_FAILURE_ABORTED) State.Idle
                else State.Failed(ctx.getString(R.string.upd_install_failed, msg ?: ctx.getString(R.string.upd_error_code, st)), r)
            }
        }
    }

    private fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
}

/** Receives the installer's status for an update session. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onInstallResult(context, intent)
}
