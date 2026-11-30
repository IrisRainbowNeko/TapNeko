package com.local.phoneagent

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → 技能: list, enable/disable, edit, create and import skills. */
@Composable
internal fun SkillsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = Skills.version
    val skills = remember(v) { Skills.all(ctx) }
    var editing by remember { mutableStateOf<Skill?>(null) }
    var creating by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val names = withContext(Dispatchers.IO) { uris.mapNotNull { importSkill(ctx, it) } }
            toast(ctx, if (names.isEmpty()) "没有导入任何技能（文件是空的或无法读取）" else "已导入：" + names.joinToString("、"))
        }
    }
    val on = skills.count { it.enabled }
    Section("技能", "教智能体怎么做某类事的说明（Markdown）。它会看到已启用技能的名称和简介，需要时再读全文。已启用 $on / ${skills.size} 个") {
        skills.forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable { editing = s }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name.ifBlank { s.id }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (s.builtin) {
                            Spacer(Modifier.width(6.dp))
                            Badge(if (s.modified) "内置·已改" else "内置")
                        }
                    }
                    val sub = listOf(s.description, s.app.takeIf { it.isNotBlank() }?.let { "应用：$it" }).filter { !it.isNullOrBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Switch(checked = s.enabled, onCheckedChange = { Skills.setEnabled(ctx, s.id, it) })
            }
        }
        if (skills.isEmpty()) Text("还没有技能", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { creating = true }) { Text("新建技能") }
            OutlinedButton(onClick = { importer.launch(arrayOf("text/markdown", "text/plain", "text/*", "application/octet-stream")) }) { Text("从文件导入") }
        }
        Spacer(Modifier.padding(top = 4.dp))
        Text("任务完成后，可以在对话里点「存为技能」，让模型把这次的做法总结成技能。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    editing?.let { s ->
        SkillEditor(
            title = if (s.builtin) "内置技能" else "编辑技能", initial = s,
            deleteLabel = when { !s.builtin -> "删除"; s.modified -> "恢复默认"; else -> null },
            onDelete = { Skills.delete(ctx, s); editing = null },
            onDismiss = { editing = null },
        ) { name, desc, app, body -> Skills.save(ctx, s.id, name, desc, app, body); editing = null }
    }
    if (creating) SkillEditor("新建技能", null, null, {}, { creating = false }) { name, desc, app, body ->
        Skills.save(ctx, null, name, desc, app, body); creating = false
    }
}

private fun importSkill(ctx: Context, uri: Uri): String? = runCatching {
    val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment ?: "技能"
    val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().take(200_000).toByteArray().decodeToString() } ?: return null
    Skills.import(ctx, text, name)?.name
}.getOrNull()

@Composable
private fun Badge(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, Modifier.padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Edits a skill's name, description, app and body. [initial] null = a new, empty skill. */
@Composable
internal fun SkillEditor(
    title: String, initial: Skill?, deleteLabel: String?, onDelete: () -> Unit, onDismiss: () -> Unit,
    onSave: (name: String, desc: String, app: String, body: String) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var app by remember { mutableStateOf(initial?.app ?: "") }
    var body by remember { mutableStateOf(initial?.body ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("什么时候用（一句话）") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(app, { app = it }, label = { Text("相关应用（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text("内容（Markdown：步骤、注意事项）") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp), textStyle = MaterialTheme.typography.bodyMedium)
                if (deleteLabel != null) TextButton(onClick = { confirmDelete = true }) {
                    Text(deleteLabel, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), desc.trim(), app.trim(), body.trim()) },
                enabled = name.isNotBlank() && body.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("$deleteLabel「${name.ifBlank { "技能" }}」？") },
        text = { Text(if (deleteLabel == "删除") "删除后无法恢复。" else "你对这个内置技能的修改会被丢弃。") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(deleteLabel ?: "", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
    )
}

/**
 * "存为技能" on a finished turn: the model drafts a skill from the conversation up to [turnId], then the
 * user reviews it in the editor and saves (nothing is saved without that).
 */
internal class SkillDrafter {
    var drafting by mutableStateOf(false)
        private set
    var draft by mutableStateOf<Skill?>(null)
    private var job: Job? = null

    fun start(ctx: Context, scope: kotlinx.coroutines.CoroutineScope, cfg: AgentConfig, turnId: String) {
        val turns = ChatStore.current?.turns?.toList() ?: return
        val upTo = turns.indexOfFirst { it.id == turnId }.takeIf { it >= 0 } ?: return
        drafting = true
        job = scope.launch {
            try {
                draft = withContext(Dispatchers.IO) { Skills.draftFrom(ChatStore.effectiveConfig(cfg), turns.subList(0, upTo + 1)) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(ctx, "生成技能失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                drafting = false
            }
        }
    }

    fun cancel() { job?.cancel(); drafting = false }
}

@Composable
internal fun SkillDraftDialogs(d: SkillDrafter) {
    val ctx = LocalContext.current
    if (d.drafting) AlertDialog(
        onDismissRequest = {},
        title = { Text("存为技能") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.padding(end = 16.dp))
                Text("正在让模型总结这次的做法…")
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { d.cancel() }) { Text("取消") } },
    )
    d.draft?.let { s ->
        SkillEditor("检查后保存为技能", s, null, {}, { d.draft = null }) { name, desc, app, body ->
            Skills.save(ctx, null, name, desc, app, body)
            d.draft = null
            toast(ctx, "已保存技能「$name」，可在设置 → 技能里修改")
        }
    }
}
