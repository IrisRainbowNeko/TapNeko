package com.local.phoneagent

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class LlmException(message: String, val retryable: Boolean = false) : Exception(message)

interface LlmClient {
    /** One-shot request: system prompt + one user turn (text + optional JPEG). Used by the connection test. */
    fun complete(system: String, userText: String, imageJpegBase64: String?): String

    /** Multi-turn conversation with native tool calling, used by the agent. */
    fun session(system: String, tools: List<ToolDef>): AgentSession
}

object Llm {
    fun create(c: AgentConfig): LlmClient {
        if (c.apiKey.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_api_key))
        if (c.model.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_model))
        return when (c.provider) {
            Prefs.PROVIDER_ANTHROPIC -> AnthropicClient(c)
            Prefs.PROVIDER_RESPONSES -> OpenAiResponsesClient(c)
            // DeepSeek speaks OpenAI chat/completions; its thinking mode needs reasoning_content sent back,
            // which ChatSession always does.
            Prefs.PROVIDER_DEEPSEEK -> OpenAiCompatClient(c.copy(baseUrl = c.baseUrl.ifBlank { DEEPSEEK_BASE }))
            // Grok: chat/completions works on xAI and on Grok gateways alike (some gateways can't take the
            // Responses API's stateless tool-result turns); reasoning_content is replayed like DeepSeek's.
            Prefs.PROVIDER_GROK -> OpenAiCompatClient(c.copy(baseUrl = c.baseUrl.ifBlank { GROK_BASE }))
            else -> OpenAiCompatClient(c)
        }
    }

    /** Effort ladder shown on the slider; "" = let the API pick its default. */
    val EFFORT_LEVELS = listOf("", "low", "medium", "high", "xhigh", "max")

    private val EFFORT_ORDER = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")
    private val DEEPSEEK_EFFORTS = listOf("low", "high", "max")

    /**
     * The slider's levels for [model]: "" (API default) followed by what the model supports, weakest first.
     * DeepSeek reports its levels in /models (low/high/max) and can also turn thinking off ("none").
     * Other providers don't say, so they get the full [EFFORT_LEVELS].
     */
    fun effortLevels(ctx: android.content.Context, provider: String, model: String): List<String> {
        val supported = Prefs.effortLevels(ctx, model)
            ?: when (provider) {
                Prefs.PROVIDER_DEEPSEEK -> DEEPSEEK_EFFORTS
                Prefs.PROVIDER_GROK -> grokEfforts(model)
                else -> return EFFORT_LEVELS
            }
        val sorted = supported.distinct().sortedBy { EFFORT_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
        val withOff = if (provider == Prefs.PROVIDER_DEEPSEEK && "none" !in sorted) listOf("none") + sorted else sorted
        return listOf("") + withOff
    }

    /** A saved effort shown as a level of [ladder], mapped the way DeepSeek does (medium/xhigh → high, minimal → low). */
    fun normalizeEffort(e: String, ladder: List<String>): String {
        if (e in ladder) return e
        val near = mapOf(
            "minimal" to listOf("low"), "low" to listOf("minimal", "medium"),
            "medium" to listOf("high", "low"), "high" to listOf("medium", "xhigh"),
            "xhigh" to listOf("high", "max"), "max" to listOf("xhigh", "high"),
        )
        return near[e]?.firstOrNull { it in ladder } ?: ""
    }

    const val DEEPSEEK_BASE = "https://api.deepseek.com"
    const val GROK_BASE = "https://api.x.ai/v1"

    /** xAI's documented reasoning_effort values when the API doesn't list them (grok-4.3 can turn thinking off). */
    private fun grokEfforts(model: String): List<String> = when {
        model.startsWith("grok-4.3") -> listOf("none", "low", "medium")
        model.startsWith("grok-4.5") -> listOf("low", "medium", "high")
        else -> listOf("low", "medium", "high", "xhigh")
    }

    /** Model ids plus what the provider says about image input (DeepSeek reports input_modalities). */
    data class ModelList(
        val ids: List<String>, val textOnly: Set<String>, val withImages: Set<String>,
        /** Supported effort levels per model, when the provider reports them. */
        val efforts: Map<String, List<String>> = emptyMap(),
    )

    /** Fetches the model ids the configured endpoint offers (GET …/models), sorted. */
    fun listModels(c: AgentConfig): ModelList {
        if (c.apiKey.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_api_key))
        val headers: Map<String, String>
        val url: String
        if (c.provider == Prefs.PROVIDER_ANTHROPIC) {
            var base = c.baseUrl.trim().trimEnd('/').ifEmpty { "https://api.anthropic.com" }
            base = base.removeSuffix("/messages").removeSuffix("/v1")
            url = "$base/v1/models?limit=1000"
            headers = mapOf("x-api-key" to c.apiKey, "anthropic-version" to "2026-10-21")
        } else {
            val base = c.baseUrl.trim().trimEnd('/').ifEmpty {
                when (c.provider) { Prefs.PROVIDER_DEEPSEEK -> DEEPSEEK_BASE; Prefs.PROVIDER_GROK -> GROK_BASE; else -> "" }
            }
                .removeSuffix("/chat/completions").removeSuffix("/responses")
            if (base.isEmpty()) throw LlmException(Res.str(R.string.llm_err_no_base_url))
            url = "$base/models"
            headers = mapOf("Authorization" to "Bearer ${c.apiKey}")
        }
        val resp = request("GET", url, headers, null)
        val data = resp.optJSONArray("data") ?: resp.optJSONArray("models")
            ?: throw LlmException(Res.str(R.string.llm_err_no_model_list, resp.toString().take(300)))
        val textOnly = HashSet<String>()
        val withImages = HashSet<String>()
        val efforts = HashMap<String, List<String>>()
        val ids = (0 until data.length()).mapNotNull { i ->
            when (val item = data.opt(i)) {
                is JSONObject -> item.optString("id").ifEmpty { item.optString("name") }.ifEmpty { null }?.also { id ->
                    item.optJSONArray("input_modalities")?.let { m ->
                        val kinds = (0 until m.length()).map { m.optString(it) }
                        if ("image" in kinds) withImages += id else textOnly += id
                    }
                    item.optJSONObject("effort")?.optJSONArray("supported_levels")?.let { l ->
                        efforts[id] = (0 until l.length()).map { l.optString(it) }.filter { it.isNotBlank() }
                    }
                    // Some gateways (e.g. for Grok) list them as reasoningEfforts: [{"value": "low", …}, …]
                    item.optJSONArray("reasoningEfforts")?.let { l ->
                        efforts[id] = (0 until l.length()).map { l.optJSONObject(it)?.optString("value") ?: l.optString(it) }.filter { it.isNotBlank() }
                    }
                }
                is String -> item
                else -> null
            }
        }.distinct()
        if (ids.isEmpty()) throw LlmException(Res.str(R.string.llm_err_model_list_empty))
        // Anthropic lists newest first; keep that. Others: alphabetical.
        return ModelList(if (c.provider == Prefs.PROVIDER_ANTHROPIC) ids else ids.sorted(), textOnly, withImages, efforts)
    }

    /** POST JSON with a couple of retries on 429/5xx/network errors. */
    fun postJson(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        var lastError: Exception? = null
        for (attempt in 0..2) {
            if (attempt > 0) Thread.sleep(1500L * attempt)
            try {
                return request("POST", url, headers, body)
            } catch (e: LlmException) {
                if (!e.retryable) throw e
                lastError = e
            } catch (e: IOException) {
                lastError = LlmException(Res.str(R.string.llm_err_network, e.message.toString()), retryable = true)
            }
        }
        throw lastError ?: LlmException(Res.str(R.string.llm_err_request_failed))
    }

    private fun request(method: String, url: String, headers: Map<String, String>, body: JSONObject?): JSONObject {
        val conn = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw LlmException(Res.str(R.string.llm_err_invalid_url, url))
        }
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = if (body == null) 30_000 else 180_000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val retryable = code == 408 || code == 429 || code >= 500
                throw LlmException("HTTP $code: ${text.take(500)}", retryable)
            }
            return try {
                JSONObject(text)
            } catch (e: Exception) {
                throw LlmException(Res.str(R.string.llm_err_not_json, text.take(300)))
            }
        } finally {
            conn.disconnect()
        }
    }
}

/** Claude Messages API over raw HTTP (also works with Anthropic-compatible endpoints). */
class AnthropicClient(private val c: AgentConfig) : LlmClient {

    private val endpoint: String = run {
        val base = c.baseUrl.trim().trimEnd('/').ifEmpty { "https://api.anthropic.com" }
        when {
            base.endsWith("/v1/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }
    }
    private val isOfficialHost = URL(endpoint).host == "api.anthropic.com"

    override fun session(system: String, tools: List<ToolDef>): AgentSession = AnthropicSession(c, endpoint, system, tools)

    override fun complete(system: String, userText: String, imageJpegBase64: String?): String {
        val content = JSONArray()
        if (imageJpegBase64 != null) {
            content.put(JSONObject()
                .put("type", "image")
                .put("source", JSONObject()
                    .put("type", "base64")
                    .put("media_type", "image/jpeg")
                    .put("data", imageJpegBase64)))
        }
        content.put(JSONObject().put("type", "text").put("text", userText))

        val body = JSONObject()
            .put("model", c.model)
            .put("max_tokens", 16000)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        if (c.effort.isNotBlank()) {
            body.put("output_config", JSONObject().put("effort", c.effort))
        }

        val headers = mutableMapOf(
            "x-api-key" to c.apiKey,
            "anthropic-version" to "2026-10-21",
        )
        // Server-side refusal fallback, only on Anthropic's own API for the models that support it.
        if (isOfficialHost && c.model in FALLBACK_MODELS) {
            headers["anthropic-beta"] = "server-side-fallback-2026-07-01"
            body.put("fallbacks", "default")
        }

        val resp = try {
            Llm.postJson(endpoint, headers, body)
        } catch (e: LlmException) {
            // If this account/proxy rejects the fallback beta, retry once without it.
            if (body.has("fallbacks") && e.message?.startsWith("HTTP 400") == true) {
                body.remove("fallbacks")
                headers.remove("anthropic-beta")
                Llm.postJson(endpoint, headers, body)
            } else throw e
        }
        val stopReason = resp.optString("stop_reason")
        if (stopReason == "refusal") {
            val category = resp.optJSONObject("stop_details")?.optString("category") ?: ""
            throw LlmException(Res.str(R.string.llm_err_refused_category, category))
        }
        val blocks = resp.optJSONArray("content") ?: throw LlmException(Res.str(R.string.llm_err_missing_field, "content", resp.toString().take(300)))
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.getJSONObject(i)
            if (b.optString("type") == "text") sb.append(b.optString("text"))
        }
        if (sb.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_text, "stop_reason=$stopReason"), retryable = true)
        return sb.toString()
    }

    companion object {
        private val FALLBACK_MODELS = setOf(
            "claude-fable-5-2", "claude-fable-5-1", "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5",
        )
    }
}

/** OpenAI-style /chat/completions: OpenAI, GLM, Qwen (DashScope), OpenRouter, local servers, … */
class OpenAiCompatClient(private val c: AgentConfig) : LlmClient {

    private val endpoint: String = run {
        val base = c.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw LlmException(Res.str(R.string.llm_err_no_base_url))
        if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    override fun session(system: String, tools: List<ToolDef>): AgentSession = ChatSession(c, endpoint, system, tools)

    override fun complete(system: String, userText: String, imageJpegBase64: String?): String {
        val userContent: Any = if (imageJpegBase64 != null) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", userText))
                .put(JSONObject().put("type", "image_url").put("image_url",
                    JSONObject().put("url", "data:image/jpeg;base64,$imageJpegBase64")))
        } else userText

        val body = JSONObject()
            .put("model", c.model)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", userContent)))
        if (c.effort.isNotBlank()) body.put("reasoning_effort", c.effort)

        val resp = Llm.postJson(endpoint, mapOf("Authorization" to "Bearer ${c.apiKey}"), body)
        val choice = resp.optJSONArray("choices")?.optJSONObject(0)
            ?: throw LlmException(Res.str(R.string.llm_err_missing_field, "choices", resp.toString().take(300)))
        val message = choice.optJSONObject("message") ?: throw LlmException(Res.str(R.string.llm_err_missing_field_short, "message"))
        val content = message.opt("content")
        val text = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    append(part.optString("text"))
                }
            }
            else -> ""
        }
        if (text.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_text, "finish_reason=${choice.optString("finish_reason")}"), retryable = true)
        return text
    }
}

/** OpenAI Responses API (/v1/responses), for gateways that only speak this format. */
class OpenAiResponsesClient(private val c: AgentConfig) : LlmClient {

    private val endpoint: String = run {
        val base = c.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw LlmException(Res.str(R.string.llm_err_no_base_url))
        if (base.endsWith("/responses")) base else "$base/responses"
    }

    override fun session(system: String, tools: List<ToolDef>): AgentSession = ResponsesSession(c, endpoint, system, tools)

    override fun complete(system: String, userText: String, imageJpegBase64: String?): String {
        val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", userText))
        if (imageJpegBase64 != null) {
            content.put(JSONObject().put("type", "input_image")
                .put("image_url", "data:image/jpeg;base64,$imageJpegBase64"))
        }
        val body = JSONObject()
            .put("model", c.model)
            .put("instructions", system)
            .put("store", false)
            .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        if (c.effort.isNotBlank()) body.put("reasoning", JSONObject().put("effort", c.effort))

        val resp = Llm.postJson(endpoint, mapOf("Authorization" to "Bearer ${c.apiKey}"), body)
        resp.optJSONObject("error")?.let { throw LlmException(Res.str(R.string.llm_err_api, it.optString("message", it.toString()))) }
        val output = resp.optJSONArray("output") ?: throw LlmException(Res.str(R.string.llm_err_missing_field, "output", resp.toString().take(300)))
        val sb = StringBuilder()
        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            if (item.optString("type") != "message") continue
            val parts = item.optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val part = parts.optJSONObject(j) ?: continue
                when (part.optString("type")) {
                    "output_text" -> sb.append(part.optString("text"))
                    "refusal" -> throw LlmException(Res.str(R.string.llm_err_refused, part.optString("refusal")))
                }
            }
        }
        if (sb.isBlank()) throw LlmException(Res.str(R.string.llm_err_no_text, "status=${resp.optString("status")}"), retryable = true)
        return sb.toString()
    }
}
