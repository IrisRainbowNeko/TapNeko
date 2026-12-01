package com.local.phoneagent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** One entry of the agent's activity, shown in the chat's "agent view". */
data class AgentEvent(
    val type: String, // thought | action | approval | ask | reply | info | error
    val step: Int,
    val text: String,
    val detail: String? = null,
    val ok: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().put("type", type).put("step", step).put("text", text)
        .put("ok", ok).apply { if (detail != null) put("detail", detail) }

    companion object {
        fun from(o: JSONObject) = AgentEvent(o.optString("type"), o.optInt("step"), o.optString("text"),
            if (o.has("detail")) o.optString("detail") else null, o.optBoolean("ok", true))
    }
}

/** One user message and the agent run that answered it. Mutated by the running [Agent]. */
class ChatTurn(
    val id: String,
    val text: String,
    /** Absolute paths of attached JPEGs. */
    val images: List<String>,
    val startedAt: Long,
) {
    @Volatile var status: String = RUNNING
    @Volatile var result: String? = null
    @Volatile var endedAt: Long = 0
    @Volatile var steps: Int = 0
    /** "#step action → result" lines; the tail is replayed into the next turn's context. */
    val actions = CopyOnWriteArrayList<String>()
    val events = CopyOnWriteArrayList<AgentEvent>()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("text", text).put("images", JSONArray(images)).put("startedAt", startedAt)
        .put("status", status).put("result", result ?: JSONObject.NULL).put("endedAt", endedAt).put("steps", steps)
        .put("actions", JSONArray(actions.toList()))
        .put("events", JSONArray().apply { events.forEach { put(it.toJson()) } })

    companion object {
        const val RUNNING = "running"
        const val WAITING = "waiting"
        const val DONE = "done"
        const val FAILED = "failed"
        const val STOPPED = "stopped"

        fun from(o: JSONObject): ChatTurn {
            val imgs = o.optJSONArray("images") ?: JSONArray()
            val t = ChatTurn(o.getString("id"), o.optString("text"),
                (0 until imgs.length()).map { imgs.getString(it) }, o.optLong("startedAt"))
            t.status = o.optString("status", DONE)
            t.result = if (o.isNull("result")) null else o.optString("result")
            t.endedAt = o.optLong("endedAt")
            t.steps = o.optInt("steps")
            o.optJSONArray("actions")?.let { a -> for (i in 0 until a.length()) t.actions += a.getString(i) }
            o.optJSONArray("events")?.let { a -> for (i in 0 until a.length()) t.events += AgentEvent.from(a.getJSONObject(i)) }
            return t
        }
    }
}

class Conversation(val id: String, @Volatile var title: String, val createdAt: Long) {
    val turns = CopyOnWriteArrayList<ChatTurn>()
    @Volatile var updatedAt: Long = createdAt
    /** Per-conversation overrides; null = use the default from settings. */
    @Volatile var model: String? = null
    @Volatile var effort: String? = null
    /** Provider [model] belongs to; the override is ignored while another provider is selected. */
    @Volatile var modelProvider: String? = null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("createdAt", createdAt)
        .put("updatedAt", updatedAt).put("turns", JSONArray().apply { turns.forEach { put(it.toJson()) } })
        .put("model", model ?: JSONObject.NULL).put("effort", effort ?: JSONObject.NULL)
        .put("modelProvider", modelProvider ?: JSONObject.NULL)

    companion object {
        fun from(o: JSONObject): Conversation {
            val c = Conversation(o.getString("id"), o.optString("title"), o.optLong("createdAt"))
            c.updatedAt = o.optLong("updatedAt", c.createdAt)
            c.model = if (o.isNull("model")) null else o.optString("model").ifBlank { null }
            c.effort = if (o.isNull("effort")) null else o.optString("effort")
            c.modelProvider = if (o.isNull("modelProvider")) null else o.optString("modelProvider").ifBlank { null }
            o.optJSONArray("turns")?.let { a -> for (i in 0 until a.length()) c.turns += ChatTurn.from(a.getJSONObject(i)) }
            return c
        }
    }
}

data class ConversationInfo(val id: String, val title: String, val updatedAt: Long)

/**
 * Conversations live in memory while open (the agent mutates the current turn in place) and are saved
 * as one JSON file each under files/conversations. Same process for the activity and the service.
 */
object ChatStore {
    @Volatile var current: Conversation? = null
        private set

    /** Model/effort picked before the first message of a new conversation; applied when it is created. */
    @Volatile var draftModel: String? = null
        private set
    @Volatile var draftEffort: String? = null
        private set
    @Volatile private var draftProvider: String? = null

    /** The provider selected in settings (kept current by the UI); model overrides of another provider are ignored. */
    @Volatile var activeProvider: String? = null

    private fun modelFor(provider: String?): String? {
        val c = current
        val (m, p) = if (c == null) draftModel to draftProvider else c.model to c.modelProvider
        return m?.takeIf { p == null || provider == null || p == provider }
    }

    /** Overrides of the conversation on screen (or of the one about to be created). */
    val overrideModel get() = modelFor(activeProvider)
    val overrideEffort get() = current?.effort ?: if (current == null) draftEffort else null

    /** Sets (or with nulls clears) the model/effort override of the conversation on screen. */
    fun setOverride(ctx: Context, model: String?, effort: String?) {
        val c = current
        val provider = if (model != null) Prefs.load(ctx).provider else null
        if (c == null) { draftModel = model; draftEffort = effort; draftProvider = provider }
        else { c.model = model; c.effort = effort; c.modelProvider = provider; save(ctx, c) }
        AgentBus.notifyChanged()
    }

    /** The settings with this conversation's overrides applied. */
    fun effectiveConfig(base: AgentConfig): AgentConfig =
        base.copy(model = modelFor(base.provider) ?: base.model, effort = overrideEffort ?: base.effort)

    private fun dir(ctx: Context) = File(ctx.filesDir, "conversations").apply { mkdirs() }
    /** Conversations of eval runs ([Eval]), kept out of the chat list. */
    const val EVAL_PREFIX = "eval-"
    fun evalDir(ctx: Context) = File(ctx.filesDir, "eval-conversations").apply { mkdirs() }
    private fun fileFor(ctx: Context, id: String) = File(if (id.startsWith(EVAL_PREFIX)) evalDir(ctx) else dir(ctx), "$id.json")
    private fun imageDir(ctx: Context) = File(ctx.filesDir, "attachments").apply { mkdirs() }

    fun list(ctx: Context): List<ConversationInfo> = dir(ctx).listFiles { f -> f.name.endsWith(".json") }
        ?.mapNotNull { f ->
            runCatching {
                val o = JSONObject(f.readText())
                ConversationInfo(o.getString("id"), o.optString("title"), o.optLong("updatedAt"))
            }.getOrNull()
        }?.sortedByDescending { it.updatedAt } ?: emptyList()

    /** The conversation shown when the app opens: the open one, else the most recent. */
    fun ensureLoaded(ctx: Context): Conversation? {
        current?.let { return it }
        val last = Prefs.currentConversation(ctx) ?: return null
        return open(ctx, last)
    }

    fun open(ctx: Context, id: String): Conversation? {
        if (current?.id == id) return current
        // The running agent mutates its own conversation object; show that one, not a stale copy.
        val live = AgentService.instance?.agent?.conversation?.takeIf { it.id == id }
        val f = fileFor(ctx, id)
        val c = live ?: runCatching { Conversation.from(JSONObject(f.readText())) }.getOrNull()
        current = c
        Prefs.setCurrentConversation(ctx, c?.id)
        AgentBus.notifyChanged()
        return c
    }

    /** Shows [c] (e.g. the running agent's conversation when the user taps 详情 / 去回复). */
    fun show(ctx: Context, c: Conversation) {
        current = c
        Prefs.setCurrentConversation(ctx, c.id)
        AgentBus.notifyChanged()
    }

    fun newConversation(ctx: Context) {
        current = null
        draftModel = null; draftEffort = null; draftProvider = null
        Prefs.setCurrentConversation(ctx, null)
        AgentBus.notifyChanged()
    }

    /** Adds a user message to the current conversation (creating one if needed). */
    fun addTurn(ctx: Context, text: String, images: List<String>): Pair<Conversation, ChatTurn> {
        val now = System.currentTimeMillis()
        val c = current ?: Conversation(UUID.randomUUID().toString(), titleFor(text, images), now).also {
            it.model = draftModel; it.effort = draftEffort; it.modelProvider = draftProvider
            draftModel = null; draftEffort = null; draftProvider = null
            current = it
            Prefs.setCurrentConversation(ctx, it.id)
        }
        val t = ChatTurn(UUID.randomUUID().toString(), text, images, now)
        c.turns += t
        c.updatedAt = now
        save(ctx, c)
        return c to t
    }

    // ---- rewind / edit & resend / branch
    //
    // The model's context is rebuilt from [Conversation.turns] at the start of every run (Agent.history), so
    // changing the turn list changes what the model sees next time, exactly as the chat shows it. Only the chat
    // is rewound: what the agent already did on the phone stays done. None of this runs while a task is running
    // (the agent mutates its conversation in place), nor on eval conversations, which belong to the adb harness.

    /** Whether [c] may be rewound, edited or branched right now. */
    fun canRewrite(c: Conversation?): Boolean =
        c != null && !c.id.startsWith(EVAL_PREFIX) && AgentService.instance?.isRunning != true

    /** Rewind: drops every turn after [turnId] in the conversation on screen. Returns how many, or null if not allowed. */
    fun rewindAfter(ctx: Context, turnId: String): Int? {
        val c = current?.takeIf { canRewrite(it) } ?: return null
        val i = c.turns.indexOfFirst { it.id == turnId }.takeIf { it >= 0 } ?: return null
        val n = dropFrom(ctx, c, i + 1, keepImages = emptyList())
        if (n > 0) {
            c.updatedAt = System.currentTimeMillis()
            save(ctx, c)
            AgentBus.notifyChanged()
        }
        return n
    }

    /**
     * Edit & resend: replaces [turnId] and every turn after it with a new user message (the caller starts the
     * run). [images] may reuse the edited turn's attachments. Returns null if not allowed.
     */
    fun replaceFrom(ctx: Context, turnId: String, text: String, images: List<String>): Pair<Conversation, ChatTurn>? {
        val c = current?.takeIf { canRewrite(it) } ?: return null
        val i = c.turns.indexOfFirst { it.id == turnId }.takeIf { it >= 0 } ?: return null
        dropFrom(ctx, c, i, keepImages = images)
        // The title came from the first message; follow it when that is the one edited (a branch stays marked).
        if (i == 0) c.title = titleFor(text, images).let { if (c.title.startsWith(branchPrefix())) Res.str(R.string.m_branch_title, it) else it }
        return addTurn(ctx, text, images)
    }

    /** The branch marker goes in front, so it still shows when a long title is cut off in the list and top bar. */
    private fun branchPrefix() = Res.str(R.string.m_branch_title, "")

    /**
     * Branch: copies the conversation on screen up to and including [turnId] into a new conversation (own turn ids,
     * own copies of the images) and opens it. The original is left as it was. Returns null if not allowed.
     */
    fun branch(ctx: Context, turnId: String): Conversation? {
        val src = current?.takeIf { canRewrite(it) } ?: return null
        val i = src.turns.indexOfFirst { it.id == turnId }.takeIf { it >= 0 } ?: return null
        val now = System.currentTimeMillis()
        val base = src.title.removePrefix(branchPrefix()).ifBlank { src.title }
        val b = Conversation(UUID.randomUUID().toString(), Res.str(R.string.m_branch_title, base), now)
        b.model = src.model; b.effort = src.effort; b.modelProvider = src.modelProvider
        src.turns.take(i + 1).forEach { t ->
            val o = t.toJson()
                .put("id", UUID.randomUUID().toString())
                // A missing or uncopyable image is dropped, so the branch never shares a file with the original.
                .put("images", JSONArray(t.images.mapNotNull { copyImage(ctx, it) }))
            b.turns += ChatTurn.from(o)
        }
        save(ctx, b)
        show(ctx, b)
        return b
    }

    /** Removes turns [from].. of [c] and deletes their images unless still used. Returns how many were removed. */
    private fun dropFrom(ctx: Context, c: Conversation, from: Int, keepImages: Collection<String>): Int {
        val dropped = c.turns.drop(from)
        if (dropped.isEmpty()) return 0
        c.turns.removeAll(dropped.toSet())
        val used = c.turns.flatMapTo(HashSet(keepImages)) { it.images }
        val attachments = imageDir(ctx).canonicalFile
        dropped.flatMap { it.images }.filter { it !in used }.forEach { p ->
            val f = File(p)
            if (runCatching { f.canonicalFile.parentFile == attachments }.getOrDefault(false)) f.delete()
        }
        return dropped.size
    }

    private fun copyImage(ctx: Context, path: String): String? = runCatching {
        val src = File(path).takeIf { it.isFile } ?: return null
        val f = File(imageDir(ctx), UUID.randomUUID().toString() + ".jpg")
        src.copyTo(f)
        f.absolutePath
    }.getOrNull()

    private fun titleFor(text: String, images: List<String>): String {
        val t = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        return when {
            t.isNotEmpty() -> if (t.length > 24) t.take(24) + "…" else t
            images.isNotEmpty() -> Res.str(R.string.ag_title_image)
            else -> Res.str(R.string.ag_title_new_chat)
        }
    }

    fun save(ctx: Context, c: Conversation) {
        runCatching {
            val f = fileFor(ctx, c.id)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(c.toJson().toString())
            tmp.renameTo(f)
        }
    }

    fun delete(ctx: Context, id: String) {
        val f = fileFor(ctx, id)
        runCatching {
            val c = Conversation.from(JSONObject(f.readText()))
            c.turns.forEach { t -> t.images.forEach { File(it).delete() } }
        }
        f.delete()
        if (current?.id == id) newConversation(ctx)
        AgentBus.notifyChanged()
    }

    /** Copies a picked image into app storage as a JPEG (long edge ≤ [MAX_EDGE]). Returns its path. */
    fun importImage(ctx: Context, uri: Uri): String? = runCatching {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            val w = info.size.width; val h = info.size.height
            val s = MAX_EDGE.toFloat() / maxOf(w, h)
            if (s < 1f) dec.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val f = File(imageDir(ctx), UUID.randomUUID().toString() + ".jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        f.absolutePath
    }.getOrNull()

    fun base64(path: String): String? = runCatching {
        Base64.encodeToString(File(path).readBytes(), Base64.NO_WRAP)
    }.getOrNull()

    /** Downsampled bitmap for thumbnails. */
    fun thumbnail(path: String, maxPx: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxPx) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private const val MAX_EDGE = 1280
}
