package com.local.phoneagent

import android.content.Context

/** User settings, stored in plain SharedPreferences (personal-use app). */
data class AgentConfig(
    val provider: String,      // "anthropic", "deepseek", "grok", "openai" (chat/completions) or "responses"
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val effort: String,        // Anthropic effort / Responses reasoning effort; "" = API default
    val useScreenshot: Boolean,
    val maxSteps: Int,
    val allowShell: Boolean,       // let the agent run Shizuku shell commands
    val approvalMode: String,      // Prefs.APPROVAL_*: who approves risky actions
    val background: Boolean = false, // run tasks on a virtual display (VirtualScreen) instead of the user's screen
)

object Prefs {
    private const val NAME = "agent_prefs"

    const val PROVIDER_ANTHROPIC = "anthropic"
    const val PROVIDER_OPENAI = "openai"
    const val PROVIDER_RESPONSES = "responses"
    /** DeepSeek's OpenAI-format API (chat/completions with thinking + reasoning_content). */
    const val PROVIDER_DEEPSEEK = "deepseek"
    /** xAI Grok through its OpenAI-format chat/completions (also what Grok gateways usually offer). */
    const val PROVIDER_GROK = "grok"

    /** Address, key, model and effort saved separately for each provider, so switching back restores them. */
    data class Profile(val baseUrl: String, val apiKey: String, val model: String, val effort: String)

    private fun defaults(provider: String) = when (provider) {
        PROVIDER_ANTHROPIC -> Profile("https://api.anthropic.com", "", "claude-opus-5-5", "")
        PROVIDER_DEEPSEEK -> Profile("https://api.deepseek.com", "", "deepseek-flash", "")
        PROVIDER_GROK -> Profile(Llm.GROK_BASE, "", "grok-4.7", "low")
        else -> Profile("", "", "", "")
    }

    fun profile(ctx: Context, provider: String): Profile {
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        if (p.contains("prof.$provider.baseUrl")) {
            return Profile(p.getString("prof.$provider.baseUrl", "")!!, p.getString("prof.$provider.apiKey", "")!!,
                p.getString("prof.$provider.model", "")!!, p.getString("prof.$provider.effort", "")!!)
        }
        // Settings saved before profiles existed belong to the provider that was selected then.
        if (p.getString("provider", null) == provider) {
            val c = load(ctx)
            return Profile(c.baseUrl, c.apiKey, c.model, c.effort)
        }
        return defaults(provider)
    }

    /** Ask the user before risky actions (pay/send/delete, shell commands that change things). */
    const val APPROVAL_ASK = "ask"
    /** An AI reviewer approves or denies risky actions; payments and doubtful cases still go to the user. */
    const val APPROVAL_AUTO = "auto"
    /** Never ask. */
    const val APPROVAL_FULL = "full"

    fun load(ctx: Context): AgentConfig {
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        return AgentConfig(
            provider = p.getString("provider", PROVIDER_ANTHROPIC)!!,
            baseUrl = p.getString("baseUrl", "https://api.anthropic.com")!!,
            apiKey = p.getString("apiKey", "")!!,
            model = p.getString("model", "claude-opus-5-5")!!,
            effort = p.getString("effort", "")!!,
            useScreenshot = p.getBoolean("useScreenshot", true),
            maxSteps = p.getInt("maxSteps", 40),
            allowShell = p.getBoolean("allowShell", true),
            approvalMode = p.getString("approvalMode", APPROVAL_ASK)!!,
            background = p.getBoolean("background", false),
        )
    }

    fun save(ctx: Context, c: AgentConfig) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putString("provider", c.provider)
            .putString("baseUrl", c.baseUrl.trim())
            .putString("apiKey", c.apiKey.trim())
            .putString("model", c.model.trim())
            .putString("effort", c.effort.trim())
            .putBoolean("useScreenshot", c.useScreenshot)
            .putInt("maxSteps", c.maxSteps)
            .putBoolean("allowShell", c.allowShell)
            .putString("approvalMode", c.approvalMode)
            .putBoolean("background", c.background)
            .putString("prof.${c.provider}.baseUrl", c.baseUrl.trim())
            .putString("prof.${c.provider}.apiKey", c.apiKey.trim())
            .putString("prof.${c.provider}.model", c.model.trim())
            .putString("prof.${c.provider}.effort", c.effort.trim())
            .apply()
    }

    /** Longest custom instructions: they go into every request's system prompt. */
    const val MAX_INSTRUCTIONS = 4000

    /** The user's custom instructions, added to the system prompt of every task. */
    fun instructions(ctx: Context): String =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString("instructions", "")!!.trim()

    fun saveInstructions(ctx: Context, s: String) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString("instructions", s.take(MAX_INSTRUCTIONS)).apply()
    }

    fun lastTask(ctx: Context): String =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString("lastTask", "")!!

    fun saveLastTask(ctx: Context, task: String) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString("lastTask", task).apply()
    }

    fun currentConversation(ctx: Context): String? =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString("currentConversation", null)

    fun setCurrentConversation(ctx: Context, id: String?) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString("currentConversation", id).apply()
    }

    /** Model ids last fetched from the current provider (for the per-conversation picker). */
    fun cachedModels(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        return p.getString("cachedModels.${load(ctx).provider}", "")!!.split('\n').filter { it.isNotBlank() }
    }

    /** Stores a fetched model list with what the provider reported about images and effort levels. */
    fun setCachedModels(ctx: Context, provider: String, list: Llm.ModelList) {
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        val reported = list.textOnly + list.withImages
        val e = p.edit().putString("cachedModels.$provider", list.ids.joinToString("\n"))
            .putStringSet("textOnlyModels", (p.getStringSet("textOnlyModels", emptySet())!! - reported) + list.textOnly)
            .putStringSet("imageModels", (p.getStringSet("imageModels", emptySet())!! - reported) + list.withImages)
        list.efforts.forEach { (model, levels) -> e.putString("efforts.$model", levels.joinToString(",")) }
        e.apply()
    }

    /** Effort levels [model] supports, if its provider reported them. */
    fun effortLevels(ctx: Context, model: String): List<String>? =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString("efforts.$model", null)
            ?.split(',')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }

    /** Models known not to accept images: as reported by a provider's model list, else the built-in list. */
    fun isTextOnly(ctx: Context, model: String): Boolean {
        val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        if (model in p.getStringSet("textOnlyModels", emptySet())!!) return true
        if (model in p.getStringSet("imageModels", emptySet())!!) return false
        return model in TEXT_ONLY_MODELS
    }

    private val TEXT_ONLY_MODELS = setOf("deepseek-v4-pro", "deepseek-chat", "deepseek-reasoner")
}
