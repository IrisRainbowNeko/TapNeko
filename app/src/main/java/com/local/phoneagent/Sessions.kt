package com.local.phoneagent

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

/** A tool the model can call. One definition, translated per provider. */
data class ToolDef(val name: String, val description: String, val schema: JSONObject)

data class ToolCall(val id: String, val name: String, val args: JSONObject, val error: String? = null)

/** Token usage of one request. [input] includes [cached]; [output] includes [reasoning]. */
data class Usage(val input: Int, val cached: Int, val output: Int, val reasoning: Int) {
    operator fun plus(o: Usage) = Usage(input + o.input, cached + o.cached, output + o.output, reasoning + o.reasoning)
    companion object { val ZERO = Usage(0, 0, 0, 0) }
}

/** What the model said this turn (visible text, may be empty), the tools it called, and token usage. */
data class ModelTurn(val text: String, val calls: List<ToolCall>, val usage: Usage? = null)

data class ToolResult(val callId: String, val output: String, val isError: Boolean = false)

/**
 * One multi-turn conversation with native tool calling.
 *
 * Each [next] sends the results of the previous turn's tool calls plus a new observation
 * (text + optional screenshot) and returns the model's next turn. History is append-only:
 * the model's own output (including Claude thinking blocks and OpenAI encrypted reasoning)
 * is sent back verbatim, and nothing already sent is ever edited. A request that fails
 * leaves the history untouched, so the same call can simply be retried.
 */
interface AgentSession {
    /**
     * [brief] is a short stand-in for [observation] (no screenshot). Sessions that support it send old
     * observations in this brief form, keeping only the newest [KEEP_FULL_OBSERVATIONS] in full.
     * [attachments] are images the user attached to their message (base64 JPEG); they are sent with this
     * request and never masked.
     */
    fun next(
        results: List<ToolResult>, observation: String, imageJpegBase64: String?, brief: String? = null,
        attachments: List<String> = emptyList(),
    ): ModelTurn

    /** Rough size of what the next request will send (characters; an image counts as ~6000). */
    val approxChars: Int

    /** True when old observations are sent in brief form (so the conversation grows slowly). */
    val masksObservations: Boolean get() = false
}

private const val IMAGE_CHARS = 6000
const val ATTACHMENT_LABEL = "[Images attached by the user] The following images were attached to the user's message (they are not the current screen):"
const val KEEP_FULL_OBSERVATIONS = 2

/**
 * Request history where old screen observations are replaced by their brief form ("observation
 * masking"). An observation is masked once [keepFull] newer observations exist, and stays masked, so
 * every request's prefix matches the previous request's up to the second-newest observation and the
 * provider's prompt cache keeps working. Not used for Claude: there, editing an earlier turn would
 * invalidate the thinking blocks after it.
 */
private class MaskedHistory(private val keepFull: Int, private var baseChars: Int) {
    private val items = mutableListOf<JSONObject>()
    private val sizes = mutableListOf<Int>()
    private val briefs = HashMap<Int, Pair<JSONObject, Int>>()
    private val obsIndices = mutableListOf<Int>()

    /** Items to send: history (old observations masked) followed by [pending] (sent in full). */
    fun request(pending: List<JSONObject>, pendingHasObservation: Boolean): JSONArray {
        val masked = masked(if (pendingHasObservation) 1 else 0)
        val out = JSONArray()
        items.forEachIndexed { i, item -> out.put(if (i in masked) briefs.getValue(i).first else item) }
        pending.forEach { out.put(it) }
        return out
    }

    fun add(item: JSONObject, size: Int, brief: JSONObject? = null) {
        if (brief != null) {
            briefs[items.size] = brief to brief.toString().length
            obsIndices += items.size
        }
        items += item; sizes += size
    }

    private fun masked(newer: Int): Set<Int> = obsIndices.dropLast(maxOf(0, keepFull - newer)).toSet()

    /** Size of the next request, assuming it adds one observation. */
    val chars: Int
        get() {
            val m = masked(1)
            return baseChars + sizes.indices.sumOf { if (it in m) briefs.getValue(it).second else sizes[it] }
        }
}

private fun parseArgs(id: String, name: String, raw: Any?): ToolCall = when (raw) {
    is JSONObject -> ToolCall(id, name, raw)
    is String -> try {
        ToolCall(id, name, if (raw.isBlank()) JSONObject() else JSONObject(raw))
    } catch (e: Exception) {
        ToolCall(id, name, JSONObject(), "Arguments are not valid JSON: ${raw.take(200)}")
    }
    else -> ToolCall(id, name, JSONObject())
}

// ---------------------------------------------------------------- Claude Messages API

class AnthropicSession(
    private val c: AgentConfig,
    private val endpoint: String,
    private val system: String,
    tools: List<ToolDef>,
) : AgentSession {

    private val messages = JSONArray()
    private val toolsJson = JSONArray().apply {
        tools.forEach { put(JSONObject().put("name", it.name).put("description", it.description).put("input_schema", it.schema)) }
    }
    private val isOfficialHost = URL(endpoint).host == "api.anthropic.com"
    private var useFallback = isOfficialHost && c.model in FALLBACK_MODELS
    override var approxChars = system.length + toolsJson.toString().length
        private set

    // Claude keeps the full history (append-only): its thinking blocks are bound to the exact prefix,
    // so masking old observations would invalidate them. Prompt caching keeps the repeated prefix cheap.
    override fun next(
        results: List<ToolResult>, observation: String, imageJpegBase64: String?, brief: String?, attachments: List<String>,
    ): ModelTurn {
        // tool_result blocks must come first in the user turn; the new observation follows them.
        val content = JSONArray()
        for (r in results) {
            content.put(JSONObject().put("type", "tool_result").put("tool_use_id", r.callId).put("content", r.output)
                .apply { if (r.isError) put("is_error", true) })
        }
        content.put(JSONObject().put("type", "text").put("text", observation))
        if (imageJpegBase64 != null) {
            content.put(JSONObject().put("type", "image").put("source", JSONObject()
                .put("type", "base64").put("media_type", "image/jpeg").put("data", imageJpegBase64)))
        }
        if (attachments.isNotEmpty()) {
            content.put(JSONObject().put("type", "text").put("text", ATTACHMENT_LABEL))
            attachments.forEach { a ->
                content.put(JSONObject().put("type", "image").put("source", JSONObject()
                    .put("type", "base64").put("media_type", "image/jpeg").put("data", a)))
            }
        }
        val user = JSONObject().put("role", "user").put("content", content)

        // Cache breakpoints: end of system (covers tools + system) and the newest block, added only to
        // the copy we send so history never accumulates more than the API's 4 breakpoints.
        val sendMessages = JSONArray()
        for (i in 0 until messages.length()) sendMessages.put(messages.get(i))
        val userCopy = JSONObject(user.toString())
        val blocks = userCopy.getJSONArray("content")
        blocks.getJSONObject(blocks.length() - 1).put("cache_control", JSONObject().put("type", "ephemeral"))
        sendMessages.put(userCopy)

        val body = JSONObject()
            .put("model", c.model)
            .put("max_tokens", 16000)
            .put("system", JSONArray().put(JSONObject().put("type", "text").put("text", system)
                .put("cache_control", JSONObject().put("type", "ephemeral"))))
            .put("tools", toolsJson)
            .put("messages", sendMessages)
        if (c.effort.isNotBlank()) body.put("output_config", JSONObject().put("effort", c.effort))

        val resp = send(body)
        val stopReason = resp.optString("stop_reason")
        if (stopReason == "refusal") {
            val category = resp.optJSONObject("stop_details")?.optString("category") ?: ""
            throw LlmException(Res.str(R.string.llm_err_refused_category, category))
        }
        var assistantContent = resp.optJSONArray("content") ?: JSONArray()
        if (assistantContent.length() == 0) {
            assistantContent = JSONArray().put(JSONObject().put("type", "text").put("text", "(no output)"))
        }

        messages.put(user)
        messages.put(JSONObject().put("role", "assistant").put("content", assistantContent))
        approxChars += observation.length + results.sumOf { it.output.length } +
                (if (imageJpegBase64 != null) IMAGE_CHARS else 0) + attachments.size * IMAGE_CHARS + assistantContent.toString().length

        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        for (i in 0 until assistantContent.length()) {
            val b = assistantContent.getJSONObject(i)
            when (b.optString("type")) {
                "text" -> text.append(b.optString("text"))
                "tool_use" -> {
                    val call = parseArgs(b.optString("id"), b.optString("name"), b.opt("input"))
                    calls += if (stopReason == "max_tokens") call.copy(error = "Output was cut off in the middle of this call; not run") else call
                }
            }
        }
        val usage = resp.optJSONObject("usage")?.let { u ->
            val read = u.optInt("cache_read_input_tokens"); val write = u.optInt("cache_creation_input_tokens")
            Usage(u.optInt("input_tokens") + read + write, read, u.optInt("output_tokens"), 0)
        }
        return ModelTurn(text.toString().trim(), calls, usage)
    }

    private fun send(body: JSONObject): JSONObject {
        val headers = mutableMapOf("x-api-key" to c.apiKey, "anthropic-version" to "2026-10-21")
        if (useFallback) {
            headers["anthropic-beta"] = "server-side-fallback-2026-07-01"
            body.put("fallbacks", "default")
        }
        return try {
            Llm.postJson(endpoint, headers, body)
        } catch (e: LlmException) {
            // If this account rejects the fallback beta, stop using it for the rest of the task.
            if (useFallback && e.message?.startsWith("HTTP 400") == true) {
                useFallback = false
                body.remove("fallbacks")
                headers.remove("anthropic-beta")
                Llm.postJson(endpoint, headers, body)
            } else throw e
        }
    }

    companion object {
        val FALLBACK_MODELS = setOf(
            "claude-fable-5-2", "claude-fable-5-1", "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5",
        )
    }
}

// ---------------------------------------------------------------- OpenAI Responses API

class ResponsesSession(
    private val c: AgentConfig,
    private val endpoint: String,
    private val system: String,
    tools: List<ToolDef>,
) : AgentSession {

    private val toolsJson = JSONArray().apply {
        tools.forEach {
            put(JSONObject().put("type", "function").put("name", it.name)
                .put("description", it.description).put("parameters", it.schema))
        }
    }
    private val history = MaskedHistory(KEEP_FULL_OBSERVATIONS, system.length + toolsJson.toString().length)
    /** Lets the provider route every request of this conversation to the same prompt cache. */
    private var cacheKey: String? = "aa-" + java.util.UUID.randomUUID().toString()
    override val approxChars get() = history.chars
    override val masksObservations get() = true

    override fun next(
        results: List<ToolResult>, observation: String, imageJpegBase64: String?, brief: String?, attachments: List<String>,
    ): ModelTurn {
        val pending = mutableListOf<JSONObject>()
        for (r in results) {
            pending += JSONObject().put("type", "function_call_output").put("call_id", r.callId)
                .put("output", if (r.isError) "Error: ${r.output}" else r.output)
        }
        val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", observation))
        if (imageJpegBase64 != null) {
            content.put(JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64,$imageJpegBase64"))
        }
        if (attachments.isNotEmpty()) {
            val parts = JSONArray().put(JSONObject().put("type", "input_text").put("text", ATTACHMENT_LABEL))
            attachments.forEach { parts.put(JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64,$it")) }
            pending += JSONObject().put("role", "user").put("content", parts)
        }
        val userItem = JSONObject().put("role", "user").put("content", content)
        pending += userItem

        val body = JSONObject()
            .put("model", c.model)
            .put("instructions", system)
            .put("input", history.request(pending, brief != null && brief != observation))
            .put("tools", toolsJson)
            // Some gateways default this off, which forces update_plan into a model call of its own.
            .put("parallel_tool_calls", true)
            .put("store", false)
            // with store=false, reasoning only survives across turns as encrypted content we send back
            .put("include", JSONArray().put("reasoning.encrypted_content"))
        if (c.effort.isNotBlank()) body.put("reasoning", JSONObject().put("effort", c.effort))
        cacheKey?.let { body.put("prompt_cache_key", it) }

        val headers = mapOf("Authorization" to "Bearer ${c.apiKey}")
        val resp = try {
            Llm.postJson(endpoint, headers, body)
        } catch (e: LlmException) {
            // A gateway that doesn't know prompt_cache_key: drop it for the rest of the task.
            if (cacheKey != null && e.message?.startsWith("HTTP 400") == true && e.message!!.contains("prompt_cache_key")) {
                cacheKey = null
                body.remove("prompt_cache_key")
                Llm.postJson(endpoint, headers, body)
            } else throw e
        }
        resp.optJSONObject("error")?.let { throw LlmException(Res.str(R.string.llm_err_api, it.optString("message", it.toString()))) }
        val output = resp.optJSONArray("output") ?: throw LlmException(Res.str(R.string.llm_err_missing_field, "output", resp.toString().take(300)))

        for (item in pending) {
            // An observation is only masked if it has a shorter brief (not e.g. the plan-only follow-up).
            if (item === userItem && brief != null && brief != observation) {
                val briefItem = JSONObject().put("role", "user").put("content", JSONArray()
                    .put(JSONObject().put("type", "input_text").put("text", brief)))
                history.add(item, observation.length + (if (imageJpegBase64 != null) IMAGE_CHARS else 0), briefItem)
            } else history.add(item, if (item.toString().contains(ATTACHMENT_LABEL)) IMAGE_CHARS * attachments.size else item.toString().length)
        }
        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        for (i in 0 until output.length()) {
            val item = JSONObject(output.getJSONObject(i).toString())
            // Unstored items can't be referenced by id; the content itself is what we replay.
            item.remove("id"); item.remove("status")
            history.add(item, item.toString().length)
            when (item.optString("type")) {
                "message" -> {
                    val parts = item.optJSONArray("content") ?: JSONArray()
                    for (j in 0 until parts.length()) {
                        val p = parts.optJSONObject(j) ?: continue
                        when (p.optString("type")) {
                            "output_text" -> text.append(p.optString("text"))
                            "refusal" -> throw LlmException(Res.str(R.string.llm_err_refused, p.optString("refusal")))
                        }
                    }
                }
                "function_call" -> calls += parseArgs(item.optString("call_id"), item.optString("name"), item.opt("arguments"))
            }
        }
        val usage = resp.optJSONObject("usage")?.let { u ->
            Usage(u.optInt("input_tokens"), u.optJSONObject("input_tokens_details")?.optInt("cached_tokens") ?: 0,
                u.optInt("output_tokens"), u.optJSONObject("output_tokens_details")?.optInt("reasoning_tokens") ?: 0)
        }
        if (resp.optString("status") == "incomplete") {
            val reason = resp.optJSONObject("incomplete_details")?.optString("reason") ?: ""
            return ModelTurn(text.toString().trim(), calls.map { it.copy(error = "Output incomplete ($reason); not run") }, usage)
        }
        return ModelTurn(text.toString().trim(), calls, usage)
    }
}

// ---------------------------------------------------------------- OpenAI-style /chat/completions

class ChatSession(
    private val c: AgentConfig,
    private val endpoint: String,
    system: String,
    tools: List<ToolDef>,
) : AgentSession {

    private val toolsJson = JSONArray().apply {
        tools.forEach {
            put(JSONObject().put("type", "function").put("function", JSONObject()
                .put("name", it.name).put("description", it.description).put("parameters", it.schema)))
        }
    }
    private val history = MaskedHistory(KEEP_FULL_OBSERVATIONS, toolsJson.toString().length).apply {
        val sys = JSONObject().put("role", "system").put("content", system)
        add(sys, system.length)
    }
    override val approxChars get() = history.chars
    override val masksObservations get() = true

    override fun next(
        results: List<ToolResult>, observation: String, imageJpegBase64: String?, brief: String?, attachments: List<String>,
    ): ModelTurn {
        val pending = mutableListOf<JSONObject>()
        for (r in results) {
            pending += JSONObject().put("role", "tool").put("tool_call_id", r.callId)
                .put("content", if (r.isError) "Error: ${r.output}" else r.output)
        }
        val userContent: Any = if (imageJpegBase64 != null) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", observation))
                .put(JSONObject().put("type", "image_url").put("image_url",
                    JSONObject().put("url", "data:image/jpeg;base64,$imageJpegBase64")))
        } else observation
        if (attachments.isNotEmpty()) {
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", ATTACHMENT_LABEL))
            attachments.forEach {
                parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$it")))
            }
            pending += JSONObject().put("role", "user").put("content", parts)
        }
        val userItem = JSONObject().put("role", "user").put("content", userContent)
        pending += userItem

        val body = JSONObject().put("model", c.model).put("messages", history.request(pending, brief != null && brief != observation)).put("tools", toolsJson)
        if (c.effort.isNotBlank()) body.put("reasoning_effort", c.effort)

        val resp = Llm.postJson(endpoint, mapOf("Authorization" to "Bearer ${c.apiKey}"), body)
        val choice = resp.optJSONArray("choices")?.optJSONObject(0)
            ?: throw LlmException(Res.str(R.string.llm_err_missing_field, "choices", resp.toString().take(300)))
        val msg = choice.optJSONObject("message") ?: throw LlmException(Res.str(R.string.llm_err_missing_field_short, "message"))

        val text = when (val content = msg.opt("content")) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) append(content.optJSONObject(i)?.optString("text") ?: "")
            }
            else -> ""
        }
        val toolCalls = msg.optJSONArray("tool_calls")
        // Replay only the standard fields (+ reasoning_content, which some reasoning models require back).
        val assistant = JSONObject().put("role", "assistant").put("content", text)
        if (toolCalls != null && toolCalls.length() > 0) assistant.put("tool_calls", toolCalls)
        msg.optString("reasoning_content").takeIf { it.isNotEmpty() }?.let { assistant.put("reasoning_content", it) }

        for (item in pending) {
            // An observation is only masked if it has a shorter brief (not e.g. the plan-only follow-up).
            if (item === userItem && brief != null && brief != observation) {
                val briefItem = JSONObject().put("role", "user").put("content", brief)
                history.add(item, observation.length + (if (imageJpegBase64 != null) IMAGE_CHARS else 0), briefItem)
            } else history.add(item, if (item.toString().contains(ATTACHMENT_LABEL)) IMAGE_CHARS * attachments.size else item.toString().length)
        }
        history.add(assistant, assistant.toString().length)

        val calls = mutableListOf<ToolCall>()
        if (toolCalls != null) {
            for (i in 0 until toolCalls.length()) {
                val tc = toolCalls.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val call = parseArgs(tc.optString("id"), fn.optString("name"), fn.opt("arguments"))
                calls += if (choice.optString("finish_reason") == "length") call.copy(error = "Output was cut off; not run") else call
            }
        }
        val usage = resp.optJSONObject("usage")?.let { u ->
            // DeepSeek reports cache hits as prompt_cache_hit_tokens (cached_tokens may be 0 there).
            val cached = maxOf(u.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens") ?: 0, u.optInt("prompt_cache_hit_tokens"))
            Usage(u.optInt("prompt_tokens"), cached,
                u.optInt("completion_tokens"), u.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens") ?: 0)
        }
        return ModelTurn(text.trim(), calls, usage)
    }
}
