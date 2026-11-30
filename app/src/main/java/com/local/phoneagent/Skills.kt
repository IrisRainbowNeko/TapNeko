package com.local.phoneagent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * A skill: a short Markdown note on how to do one kind of thing on this phone ("send a WeChat message",
 * "arrange the home screen"). The model sees each skill's name and description and reads the body with
 * use_skill when one fits, so many skills cost little context.
 *
 * Built-in skills ship in assets/skills; the user's own (and edited built-ins) live in files/skills as
 * `.md` files with a small front matter:
 *
 *     ---
 *     name: 微信发消息
 *     description: 给微信联系人发文字消息
 *     app: 微信
 *     ---
 *     steps…
 */
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val app: String,
    val body: String,
    val builtin: Boolean,
    /** A built-in skill the user edited (deleting it restores the original). */
    val modified: Boolean,
    val enabled: Boolean,
)

object Skills {
    private const val ASSETS = "skills"
    private const val PREFS = "skills"
    private const val MAX_IN_PROMPT = 60

    /** Bumped on every change so the settings screen recomposes. */
    var version by mutableIntStateOf(0)
        private set

    private fun dir(ctx: Context) = File(ctx.filesDir, "skills").apply { mkdirs() }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun disabled(ctx: Context): Set<String> = prefs(ctx).getStringSet("disabled", emptySet()).orEmpty()

    /** Built-in skills in the UI language (assets/skills = English, assets/skills-zh = Chinese; same file names). */
    private fun builtins(ctx: Context): Map<String, String> {
        val dir = if (ctx.resources.configuration.locales[0].language == "zh") "$ASSETS-zh" else ASSETS
        return runCatching { ctx.assets.list(dir).orEmpty() }.getOrDefault(emptyArray())
            .filter { it.endsWith(".md") }
            .associate { f -> f.removeSuffix(".md") to ctx.assets.open("$dir/$f").bufferedReader().use { it.readText() } }
    }

    /** Every skill, built-ins first (in file order), then the user's own by name. */
    fun all(ctx: Context): List<Skill> {
        val off = disabled(ctx)
        val user = dir(ctx).listFiles { f -> f.name.endsWith(".md") }.orEmpty()
            .associate { it.name.removeSuffix(".md") to it.readText() }
        val builtin = builtins(ctx)
        val out = mutableListOf<Skill>()
        builtin.toSortedMap().forEach { (id, text) ->
            val own = user[id]
            parse(own ?: text, id)?.let { out += it.copy(builtin = true, modified = own != null, enabled = id !in off) }
        }
        user.filterKeys { it !in builtin }.mapNotNull { (id, text) -> parse(text, id)?.copy(enabled = id !in off) }
            .sortedBy { it.name.lowercase() }.forEach { out += it }
        return out
    }

    fun enabled(ctx: Context) = all(ctx).filter { it.enabled }

    /** By name (as the model writes it) or id. */
    fun find(ctx: Context, name: String): Skill? {
        val q = name.trim().removeSurrounding("\"").lowercase()
        val list = enabled(ctx)
        return list.firstOrNull { it.name.lowercase() == q } ?: list.firstOrNull { it.id.lowercase() == q }
            ?: list.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) }
    }

    /** Saves a new skill ([id] null) or replaces one. Returns the id. */
    fun save(ctx: Context, id: String?, name: String, description: String, app: String, body: String): String {
        val sid = id ?: newId(ctx, name)
        File(dir(ctx), "$sid.md").writeText(format(name, description, app, body))
        version++
        return sid
    }

    /** Deletes a user skill; for a built-in one, drops the user's edits. */
    fun delete(ctx: Context, s: Skill) {
        File(dir(ctx), "${s.id}.md").delete()
        if (!s.builtin) setEnabled(ctx, s.id, true) // forget the flag
        version++
    }

    fun setEnabled(ctx: Context, id: String, on: Boolean) {
        val set = disabled(ctx).toMutableSet()
        if (on) set.remove(id) else set.add(id)
        prefs(ctx).edit().putStringSet("disabled", set).apply()
        version++
    }

    /** Imports a Markdown file; without front matter the file name is the skill's name. */
    fun import(ctx: Context, text: String, fileName: String): Skill? {
        val base = fileName.substringAfterLast('/').removeSuffix(".md").removeSuffix(".txt").ifBlank { ctx.getString(R.string.ag_skill_default_name) }
        val s = parse(text, "") ?: return null
        val name = s.name.ifBlank { base }
        val desc = s.description.ifBlank { s.body.lineSequence().map { it.trim().trimStart('#', '-', '*', ' ') }.firstOrNull { it.isNotEmpty() }?.take(80) ?: "" }
        if (s.body.isBlank()) return null
        val existing = all(ctx).firstOrNull { it.name == name }
        val id = save(ctx, existing?.id, name, desc, s.app, s.body)
        return all(ctx).firstOrNull { it.id == id }
    }

    fun format(name: String, description: String, app: String, body: String) = buildString {
        append("---\n")
        append("name: ").append(oneLine(name)).append('\n')
        append("description: ").append(oneLine(description)).append('\n')
        if (app.isNotBlank()) append("app: ").append(oneLine(app)).append('\n')
        append("---\n\n")
        append(body.trim()).append('\n')
    }

    /** Parses front matter + body. A file without front matter becomes a skill with an empty name. */
    fun parse(text: String, id: String): Skill? {
        val t = text.replace("\r\n", "\n").trimStart('﻿').trim()
        if (t.isEmpty()) return null
        var name = ""; var desc = ""; var app = ""
        var body = t
        if (t.startsWith("---")) {
            val end = t.indexOf("\n---", 3)
            if (end > 0) {
                t.substring(3, end).lineSequence().forEach { line ->
                    val k = line.substringBefore(':').trim().lowercase()
                    val v = line.substringAfter(':', "").trim().removeSurrounding("\"")
                    when (k) { "name" -> name = v; "description" -> desc = v; "app" -> app = v }
                }
                body = t.substring(end + 4).trimStart('-').trim()
            }
        }
        return Skill(id, name, desc, app, body, builtin = false, modified = false, enabled = true)
    }

    /** The skill list for the system prompt, or null when there are none. */
    fun promptSection(skills: List<Skill>): String? {
        if (skills.isEmpty()) return null
        return buildString {
            append("## Skills\n")
            append("Skills are notes on how to do particular things on this phone, written by the user or saved from earlier tasks. ")
            append("Before your first action, check this list: if a skill matches the task (or the app you need), call use_skill with its ")
            append("name in your first turn, together with your first action, and follow it; it is usually more reliable than guessing. ")
            append("Read each skill at most once per task. Available skills:\n")
            skills.take(MAX_IN_PROMPT).forEach { s ->
                append("- ").append(s.name)
                if (s.description.isNotBlank()) append(": ").append(s.description.take(200))
                if (s.app.isNotBlank()) append(" (app: ").append(s.app).append(')')
                append('\n')
            }
        }.trimEnd()
    }

    private fun oneLine(s: String) = s.replace('\n', ' ').trim()

    private fun newId(ctx: Context, name: String): String {
        val base = name.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(40).ifEmpty { "skill" }
        val taken = all(ctx).map { it.id }.toSet()
        if (base !in taken && !File(dir(ctx), "$base.md").exists()) return base
        var i = 2
        while ("$base-$i" in taken || File(dir(ctx), "$base-$i.md").exists()) i++
        return "$base-$i"
    }

    // ---- writing a skill from a finished task

    private val WRITER_PROMPT = """
You turn a phone-agent task that just finished into a reusable "skill": a short note that helps an agent do the same kind of task faster and more reliably next time.

Output only the skill file, nothing else:
---
name: a short name in the language of the user's task (a few words)
description: one sentence saying when to use this skill
app: the main app it is about, as its name appears on the phone (omit the line if none)
---
then the body, in the same language as the user's task:
- the steps that worked, as a short numbered list, naming the on-screen buttons and menus exactly as they appear, and the tools to use (for example open_app, scroll_to, drag, open_settings, wait_for); where a stretch of steps always goes the same way, say it can be done with run_steps, giving the on-screen texts to tap;
- what did not work or wasted steps, and how to avoid it;
- what to check before finishing.

Generalize: replace task-specific values (names, message text, numbers) with placeholders like <联系人> or <message>. Don't copy step numbers, element indexes or raw coordinates from the log (screens change); describe positions in words instead. Keep it under about 25 lines.
""".trimIndent()

    /** Asks the model to write a skill from [turns] (oldest first, the finished one last). Blocking: call off the main thread. */
    fun draftFrom(cfg: AgentConfig, turns: List<ChatTurn>): Skill {
        val client = Llm.create(cfg.copy(effort = if (cfg.provider == Prefs.PROVIDER_OPENAI) cfg.effort else "low"))
        val log = buildString {
            turns.takeLast(6).forEach { t ->
                append("## User: ").append(t.text.take(1500)).append('\n')
                val notes = t.events.filter { it.type == "thought" }.takeLast(12).joinToString("\n") { "- " + it.text.take(300) }
                if (notes.isNotBlank()) append("Agent's reasoning (excerpts):\n").append(notes).append('\n')
                if (t.actions.isNotEmpty()) append("Actions:\n").append(t.actions.takeLast(60).joinToString("\n") { it.take(200) }).append('\n')
                append("Outcome (").append(t.status).append("): ").append((t.result ?: "").take(1500)).append("\n\n")
            }
        }
        val raw = client.complete(WRITER_PROMPT, log, null).trim()
            .removePrefix("```markdown").removePrefix("```md").removePrefix("```").removeSuffix("```").trim()
        val s = parse(raw, "") ?: throw LlmException(Res.str(R.string.ag_skill_writer_empty))
        if (s.body.isBlank()) throw LlmException(Res.str(R.string.ag_skill_writer_empty))
        return s.copy(name = s.name.ifBlank { turns.last().text.take(20) })
    }
}
