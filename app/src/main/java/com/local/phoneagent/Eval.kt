package com.local.phoneagent

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Entry point of the evaluation harness (eval/run_eval.py), for adb only: the receiver requires
 * android.permission.DUMP, which the adb shell has and ordinary apps don't.
 *
 *   adb shell am broadcast -n com.local.phoneagent/.EvalReceiver -a com.local.phoneagent.EVAL_RUN \
 *       --es id RUN_ID --es task_b64 BASE64 [--es replies_b64 BASE64_JSON_ARRAY] \
 *       [--es provider grok] [--es model M] [--es effort low] [--ei max_steps 30] [--es approval auto] \
 *       [--ez screenshot true] [--ez background false] [--ez confirm false] [--ez bare false]
 *   ... -a com.local.phoneagent.EVAL_STOP    stops the running eval task (never a task of the user)
 *   ... -a com.local.phoneagent.EVAL_CLEAN   deletes eval results and eval conversations
 *   ... -a com.local.phoneagent.EVAL_STATUS  "idle", "running eval <id>", "running user task" or "error: …"
 *   ... -a com.local.phoneagent.EVAL_SCREEN  writes the element list the model would see now, and the raw
 *       accessibility tree, to files/eval/screen.txt (for working out why something can't be found or tapped)
 *
 * A run uses the saved settings (the provider's saved profile when `provider` is given) with these
 * overrides, without changing them. Its conversation is stored apart from the user's chats, and the
 * result is written to Android/data/<package>/files/eval/<id>.json when it ends. The broadcast's result
 * data says "started" or "error: …".
 */
object Eval {
    const val RUN = "com.local.phoneagent.EVAL_RUN"
    const val STOP = "com.local.phoneagent.EVAL_STOP"
    const val CLEAN = "com.local.phoneagent.EVAL_CLEAN"
    const val STATUS = "com.local.phoneagent.EVAL_STATUS"
    const val SCREEN = "com.local.phoneagent.EVAL_SCREEN"
    /** Copies the user's chats whose title contains match_b64 to the result dir as chat-<id>.json, to look into a run. */
    const val EXPORT = "com.local.phoneagent.EVAL_EXPORT"
    /** Starts Shizuku through its own Start button, as bank mode does when it is turned off (to test that). */
    const val SHIZUKU_START = "com.local.phoneagent.EVAL_SHIZUKU_START"
    /** Puts text_b64 (or text) on the clipboard, for importing lists into other apps. */
    const val CLIPBOARD = "com.local.phoneagent.EVAL_CLIPBOARD"
    /** The freezer guard's state; with --ez sync true it re-checks first (the result shows the state before that). */
    const val GUARD = "com.local.phoneagent.EVAL_GUARD"

    /** What an eval run needs that a chat run doesn't: canned replies, a fixed approval answer, records. */
    class Run(
        val id: String,
        replies: List<String>,
        /** Answer to approval requests that would go to the user (nobody is watching). */
        val approve: Boolean,
        /** Leave out the user's skills and SSH computers, for results that don't depend on this phone's setup. */
        val bare: Boolean,
    ) {
        val replies = ArrayDeque(replies)
        val questions = CopyOnWriteArrayList<String>()
        val confirms = CopyOnWriteArrayList<String>()
        val startedAt = System.currentTimeMillis()
    }

    fun resultDir(ctx: Context) = File(ctx.getExternalFilesDir(null), "eval").apply { mkdirs() }

    fun handle(ctx: Context, intent: Intent): String = when (intent.action) {
        RUN -> start(ctx, intent)
        STATUS -> {
            val svc = AgentService.instance
            when {
                svc == null -> "error: the accessibility service is off"
                !svc.isRunning -> "idle"
                svc.agent?.eval != null -> "running eval ${svc.agent?.eval?.id}"
                else -> "running user task"
            }
        }
        STOP -> {
            val svc = AgentService.instance
            if (svc?.agent?.eval != null && svc.isRunning) { svc.stopTask("eval: stopped by the runner"); "stopped" }
            else "error: no eval task running"
        }
        CLEAN -> {
            if (AgentService.instance?.let { it.isRunning && it.agent?.eval != null } == true) "error: an eval task is running"
            else {
                resultDir(ctx).listFiles()?.forEach { it.delete() }
                ChatStore.evalDir(ctx).listFiles()?.forEach { it.delete() }
                "cleaned"
            }
        }
        SCREEN -> {
            val svc = AgentService.instance ?: return "error: the accessibility service is off"
            val bg = intent.getBooleanExtra("background", false)
            val display = if (bg) svc.bgDisplay else -1
            val st = svc.reader.read(svc.modelScale, svc.screenWidth, svc.screenHeight, display)
            val f = File(resultDir(ctx), "screen.txt")
            f.writeText("app: ${st.appLabel} (${st.packageName}) scale=${st.scale} keyboard=${st.keyboardOpen}\n\n" +
                    st.description + "\n\n==== raw accessibility tree ====\n" + svc.reader.rawDump(display))
            "written ${f.path}"
        }
        SHIZUKU_START -> if (intent.getBooleanExtra("fetch_only", false)) {
            val before = ShizukuShell.state()
            // Read the result with a second call: the activity needs the main thread this receiver runs on.
            if (before == ShizukuShell.State.NOT_RUNNING) AgentService.instance?.let { BankMode.pokeShizuku(it) }
            if (before == ShizukuShell.State.READY && intent.getBooleanExtra("relay", false))
                kotlinx.coroutines.MainScope().launch {
                    android.util.Log.i("TapNeko", "eval: Shizuku binder relay:\n" + ShizukuShell.relayBinder(ctx))
                }
            "state=$before"

        } else {
            val svc = AgentService.instance
            val launch = BankMode.shizukuLaunch(ctx)
            if (svc == null || launch == null) "error: no accessibility service or no Shizuku"
            else if (!BankMode.canRestartShizuku(ctx)) "error: wireless debugging off or not on Wi-Fi"
            else { svc.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); BankMode.restartShizuku(ctx, "eval: Shizuku did not start"); "started" }
        }
        EXPORT -> {
            val match = intent.getStringExtra("match_b64")?.let { b64(it) }?.trim()
            if (match.isNullOrEmpty()) "error: missing match_b64"
            else {
                val hits = ChatStore.list(ctx).filter { it.title.contains(match, ignoreCase = true) }
                hits.forEach { c -> File(File(ctx.filesDir, "conversations"), "${c.id}.json").copyTo(File(resultDir(ctx), "chat-${c.id}.json"), true) }
                "exported ${hits.size}: " + hits.joinToString(", ") { it.id }
            }
        }
        CLIPBOARD -> {
            val text = intent.getStringExtra("text_b64")?.let { b64(it) } ?: intent.getStringExtra("text")
            if (text == null) "error: no text_b64 or text"
            else {
                ctx.getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("TapNeko", text))
                "ok: ${text.length} chars"
            }
        }
        GUARD -> {
            val r = FreezeGuard.debugStatus(ctx)
            if (intent.getBooleanExtra("sync", false)) FreezeGuard.sync("eval")
            r
        }
        else -> "error: unknown action ${intent.action}"
    }

    private fun start(ctx: Context, intent: Intent): String {
        val svc = AgentService.instance ?: return "error: the accessibility service is off"
        if (svc.isRunning) return "error: busy (a task is running)"
        val id = intent.getStringExtra("id")?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) }
            ?: return "error: missing or bad id"
        val task = (intent.getStringExtra("task_b64")?.let { b64(it) } ?: intent.getStringExtra("task"))?.trim()
        if (task.isNullOrEmpty()) return "error: missing task"
        val replies = intent.getStringExtra("replies_b64")?.let { s ->
            runCatching { JSONArray(b64(s)).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrNull()
                ?: return "error: bad replies_b64"
        } ?: emptyList()

        val saved = Prefs.load(ctx)
        val provider = intent.getStringExtra("provider")?.takeIf { it.isNotBlank() } ?: saved.provider
        val p = if (provider == saved.provider) Prefs.Profile(saved.baseUrl, saved.apiKey, saved.model, saved.effort)
            else Prefs.profile(ctx, provider)
        val cfg = saved.copy(
            provider = provider, baseUrl = p.baseUrl, apiKey = p.apiKey,
            model = intent.getStringExtra("model")?.takeIf { it.isNotBlank() } ?: p.model,
            effort = intent.getStringExtra("effort") ?: p.effort,
            maxSteps = intent.getIntExtra("max_steps", saved.maxSteps),
            approvalMode = intent.getStringExtra("approval")?.takeIf { it in setOf(Prefs.APPROVAL_ASK, Prefs.APPROVAL_AUTO, Prefs.APPROVAL_FULL) }
                ?: Prefs.APPROVAL_AUTO,
            useScreenshot = intent.getBooleanExtra("screenshot", saved.useScreenshot),
            background = intent.getBooleanExtra("background", false),
            allowShell = intent.getBooleanExtra("shell", saved.allowShell),
        )
        if (cfg.apiKey.isBlank() || cfg.model.isBlank()) return "error: no API key or model saved for $provider"

        val run = Run(id, replies, intent.getBooleanExtra("confirm", false), intent.getBooleanExtra("bare", false))
        File(resultDir(ctx), "$id.json").delete()
        val now = System.currentTimeMillis()
        val conv = Conversation(ChatStore.EVAL_PREFIX + id, "eval $id", now)
        val turn = ChatTurn(UUID.randomUUID().toString(), task, emptyList(), now)
        conv.turns += turn
        ChatStore.save(ctx, conv)
        svc.startTask(conv, turn, cfg, run)
        android.util.Log.i("TapNekoEval", "started $id (${cfg.provider} ${cfg.model} ${cfg.effort})")
        return "started"
    }

    /** Called by [Agent.finish]: writes the result file the runner waits for. */
    fun finished(ctx: Context, a: Agent, run: Run, cfg: AgentConfig) {
        val u = a.usage
        val o = JSONObject()
            .put("id", run.id)
            .put("task", a.task)
            .put("status", a.status.name.lowercase())
            .put("success", a.status == Agent.Status.DONE)
            .put("end_reason", a.endReason.ifEmpty { a.status.name.lowercase() })
            .put("message", a.resultMessage ?: "")
            .put("steps", a.stepCount)
            .put("requests", a.requestCount)
            .put("usage", JSONObject().put("input", u.input).put("cached", u.cached).put("output", u.output).put("reasoning", u.reasoning))
            .put("seconds", a.elapsedMs / 1000.0)
            .put("provider", cfg.provider).put("model", cfg.model).put("effort", cfg.effort)
            .put("screenshot", cfg.useScreenshot).put("background", cfg.background)
            .put("approval", cfg.approvalMode).put("max_steps", cfg.maxSteps).put("bare", run.bare)
            .put("questions", JSONArray(run.questions.toList()))
            .put("confirms", JSONArray(run.confirms.toList()))
            .put("actions", JSONArray(a.actions()))
            .put("app_version", runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "")
            .put("started_at", run.startedAt)
            .put("ended_at", System.currentTimeMillis())
            .put("log", a.logText())
            .put("events", JSONArray().apply { a.turn.events.forEach { put(it.toJson()) } })
        runCatching {
            val f = File(resultDir(ctx), "${run.id}.json")
            val tmp = File(f.path + ".tmp")
            tmp.writeText(o.toString(1))
            tmp.renameTo(f)
        }.onFailure { android.util.Log.w("TapNekoEval", "could not write result of ${run.id}", it) }
        android.util.Log.i("TapNekoEval", "finished ${run.id}: ${o.getString("status")}")
    }

    private fun b64(s: String) = String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
}

class EvalReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val r = runCatching { Eval.handle(ctx, intent) }.getOrElse { "error: ${it.message}" }
        resultCode = if (r.startsWith("error")) Activity.RESULT_CANCELED else Activity.RESULT_OK
        resultData = r
    }
}
