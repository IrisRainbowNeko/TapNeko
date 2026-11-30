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

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("createdAt", createdAt)
        .put("updatedAt", updatedAt).put("turns", JSONArray().apply { turns.forEach { put(it.toJson()) } })
        .put("model", model ?: JSONObject.NULL).put("effort", effort ?: JSONObject.NULL)

    companion object {
        fun from(o: JSONObject): Conversation {
            val c = Conversation(o.getString("id"), o.optString("title"), o.optLong("createdAt"))
            c.updatedAt = o.optLong("updatedAt", c.createdAt)
            c.model = if (o.isNull("model")) null else o.optString("model").ifBlank { null }
            c.effort = if (o.isNull("effort")) null else o.optString("effort")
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

    /** Overrides of the conversation on screen (or of the one about to be created). */
    val overrideModel get() = current?.model ?: if (current == null) draftModel else null
    val overrideEffort get() = current?.effort ?: if (current == null) draftEffort else null

    /** Sets (or with nulls clears) the model/effort override of the conversation on screen. */
    fun setOverride(ctx: Context, model: String?, effort: String?) {
        val c = current
        if (c == null) { draftModel = model; draftEffort = effort }
        else { c.model = model; c.effort = effort; save(ctx, c) }
        AgentBus.notifyChanged()
    }

    /** The settings with this conversation's overrides applied. */
    fun effectiveConfig(base: AgentConfig): AgentConfig =
        base.copy(model = overrideModel ?: base.model, effort = overrideEffort ?: base.effort)

    private fun dir(ctx: Context) = File(ctx.filesDir, "conversations").apply { mkdirs() }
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
        val f = File(dir(ctx), "$id.json")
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
        draftModel = null; draftEffort = null
        Prefs.setCurrentConversation(ctx, null)
        AgentBus.notifyChanged()
    }

    /** Adds a user message to the current conversation (creating one if needed). */
    fun addTurn(ctx: Context, text: String, images: List<String>): Pair<Conversation, ChatTurn> {
        val now = System.currentTimeMillis()
        val c = current ?: Conversation(UUID.randomUUID().toString(), titleFor(text, images), now).also {
            it.model = draftModel; it.effort = draftEffort
            draftModel = null; draftEffort = null
            current = it
            Prefs.setCurrentConversation(ctx, it.id)
        }
        val t = ChatTurn(UUID.randomUUID().toString(), text, images, now)
        c.turns += t
        c.updatedAt = now
        save(ctx, c)
        return c to t
    }

    private fun titleFor(text: String, images: List<String>): String {
        val t = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        return when {
            t.isNotEmpty() -> if (t.length > 24) t.take(24) + "…" else t
            images.isNotEmpty() -> "图片"
            else -> "新对话"
        }
    }

    fun save(ctx: Context, c: Conversation) {
        runCatching {
            val f = File(dir(ctx), "${c.id}.json")
            val tmp = File(f.path + ".tmp")
            tmp.writeText(c.toJson().toString())
            tmp.renameTo(f)
        }
    }

    fun delete(ctx: Context, id: String) {
        val f = File(dir(ctx), "$id.json")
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
