package com.local.phoneagent

import android.content.Context

/** User settings, stored in plain SharedPreferences (personal-use app). */
data class AgentConfig(
    val provider: String,      // "anthropic", "openai" (chat/completions) or "responses"
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val effort: String,        // Anthropic effort / Responses reasoning effort; "" = API default
    val useScreenshot: Boolean,
    val maxSteps: Int,
    val allowShell: Boolean,       // let the agent run Shizuku shell commands
    val approvalMode: String,      // Prefs.APPROVAL_*: who approves risky actions
)

object Prefs {
    private const val NAME = "agent_prefs"

    const val PROVIDER_ANTHROPIC = "anthropic"
    const val PROVIDER_OPENAI = "openai"
    const val PROVIDER_RESPONSES = "responses"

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
            .apply()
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

    /** Model ids last fetched from the provider (for the per-conversation picker). */
    fun cachedModels(ctx: Context): List<String> =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString("cachedModels", "")!!
            .split('\n').filter { it.isNotBlank() }

    fun setCachedModels(ctx: Context, models: List<String>) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString("cachedModels", models.joinToString("\n")).apply()
    }
}
