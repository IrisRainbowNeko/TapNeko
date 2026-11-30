package com.local.phoneagent

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** Addresses Android 17 treats as "local network" (needs ACCESS_LOCAL_NETWORK when targeting API 37). */
private fun isLanAddress(host: String): Boolean {
    val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
    if (h.isEmpty() || h == "localhost" || h.startsWith("127.") || h == "::1") return false
    val v4 = h.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && h.count { c -> c == '.' } == 3 }
    if (v4 != null) {
        val (a, b) = v4
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
    }
    if (':' in h) return h.startsWith("fe8") || h.startsWith("fe9") || h.startsWith("fea") || h.startsWith("feb") ||
            h.startsWith("fc") || h.startsWith("fd")
    return '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal")
}

/** Chinese IMEs often type 。：／ in these fields; addresses need the ASCII forms. */
private fun halfWidth(s: String) = s.map { c ->
    when (c) { '。', '．' -> '.'; '：' -> ':'; '／' -> '/'; '＠' -> '@'; '－' -> '-'; '＿' -> '_'
        in '０'..'９' -> '0' + (c - '０'); in 'Ａ'..'Ｚ' -> 'A' + (c - 'Ａ'); in 'ａ'..'ｚ' -> 'a' + (c - 'ａ'); else -> c }
}.joinToString("")

@Composable
fun SshSection() {
    val ctx = LocalContext.current
    var hosts by remember { mutableStateOf(Ssh.hosts(ctx)) }
    var editing by remember { mutableStateOf<SshHost?>(null) }
    val cs = MaterialTheme.colorScheme
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast(ctx, "没有「本地网络」权限，Android 17 上无法连接局域网里的电脑。可以在系统设置里给 TapNeko 打开")
    }
    /** Asks for the local-network permission when [host] needs it. Returns true when the connection may proceed now. */
    fun askLocalNetwork(host: String): Boolean {
        if (Build.VERSION.SDK_INT < 37 || !isLanAddress(host)) return true
        if (ContextCompat.checkSelfPermission(ctx, LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return true
        permLauncher.launch(LOCAL_NETWORK)
        return false
    }

    Section("SSH 主机", "智能体可以登录这些电脑执行命令（只能连接这里添加的主机）。会改动电脑的命令按审批模式确认") {
        if (hosts.isEmpty()) {
            Text("还没有添加主机。添加后可以对它说「看看台式机的硬盘还剩多少」「在服务器上重启 nginx」。",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
        }
        hosts.forEachIndexed { i, h ->
            if (i > 0) HorizontalDivider(color = cs.outlineVariant)
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { editing = h }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(cs.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center) {
                    Text(">_", color = cs.primary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.titleSmall)
                    Text(h.label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (h.note.isNotBlank()) Text(h.note, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("编辑", style = MaterialTheme.typography.labelLarge, color = cs.primary)
            }
        }
        if (hosts.isNotEmpty()) Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { editing = SshHost() }) {
            Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("添加主机")
        }
    }

    editing?.let { h ->
        HostDialog(
            initial = h,
            isNew = hosts.none { it.id == h.id },
            otherNames = hosts.filter { it.id != h.id }.map { it.name.trim() }.toSet(),
            askLocalNetwork = ::askLocalNetwork,
            onDismiss = { editing = null },
            onSave = { Ssh.upsert(ctx, it); hosts = Ssh.hosts(ctx); editing = null },
            onDelete = { Ssh.delete(ctx, h.id); hosts = Ssh.hosts(ctx); editing = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostDialog(
    initial: SshHost, isNew: Boolean, otherNames: Set<String>, askLocalNetwork: (String) -> Boolean,
    onDismiss: () -> Unit, onSave: (SshHost) -> Unit, onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var d by remember { mutableStateOf(initial) }
    var portText by remember { mutableStateOf(initial.port.toString()) }
    var showPw by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val appPub = remember { runCatching { Ssh.appKey(ctx).second }.getOrElse { "生成密钥失败：${it.message}" } }


    val port = portText.toIntOrNull()
    val nameTaken = d.name.trim() in otherNames
    val valid = d.name.isNotBlank() && !nameTaken && d.host.isNotBlank() && d.user.isNotBlank() && port != null && port in 1..65535 &&
            (d.auth != SshHost.AUTH_PASSWORD || d.password.isNotEmpty()) && (d.auth != SshHost.AUTH_KEY || d.privateKey.isNotBlank())
    fun current() = d.copy(name = d.name.trim(), host = d.host.trim(), user = d.user.trim(), port = port ?: 22)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "添加 SSH 主机" else "编辑 SSH 主机") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(d.name, { d = d.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("名称") }, placeholder = { Text("例如：台式机") }, isError = nameTaken,
                    supportingText = if (nameTaken) { { Text("已经有同名的主机") } } else null)
                OutlinedTextField(d.host, { d = d.copy(host = halfWidth(it).trim(), hostKey = "") }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("地址") }, placeholder = { Text("192.168.1.10 或域名") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(d.user, { d = d.copy(user = halfWidth(it).trim()) }, Modifier.weight(1f), singleLine = true,
                        label = { Text("用户名") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(portText, { portText = it.filter(Char::isDigit).take(5); d = d.copy(hostKey = "") },
                        Modifier.width(88.dp), singleLine = true, label = { Text("端口") }, isError = port == null || port !in 1..65535,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }

                Text("登录方式", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(SshHost.AUTH_APP_KEY to "本机密钥", SshHost.AUTH_PASSWORD to "密码", SshHost.AUTH_KEY to "导入私钥").forEach { (id, label) ->
                        FilterChip(selected = d.auth == id, onClick = { d = d.copy(auth = id); result = null },
                            label = { Text(label) },
                            leadingIcon = if (d.auth == id) { { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null)
                    }
                }
                when (d.auth) {
                    SshHost.AUTH_APP_KEY -> {
                        Text("把这行公钥加到远程电脑的 ~/.ssh/authorized_keys（「复制命令」可以直接粘贴到电脑终端里执行）：",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Surface(shape = MaterialTheme.shapes.small, color = cs.surfaceContainerHighest) {
                            SelectionContainer {
                                Text(appPub, Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                            }
                        }
                        Row {
                            TextButton(onClick = { copy(ctx, appPub) }) { Text("复制公钥") }
                            TextButton(onClick = {
                                copy(ctx, "mkdir -p ~/.ssh && chmod 700 ~/.ssh && echo '$appPub' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys")
                            }) { Text("复制命令") }
                        }
                    }
                    SshHost.AUTH_PASSWORD -> OutlinedTextField(d.password, { d = d.copy(password = it) }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("密码") },
                        visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = { TextButton(onClick = { showPw = !showPw }) { Text(if (showPw) "隐藏" else "显示") } })
                    SshHost.AUTH_KEY -> {
                        OutlinedTextField(d.privateKey, { d = d.copy(privateKey = it) }, Modifier.fillMaxWidth(),
                            label = { Text("私钥") }, placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----…") },
                            minLines = 3, maxLines = 6, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        OutlinedTextField(d.passphrase, { d = d.copy(passphrase = it) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("私钥密码（没有就留空）") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    }
                }

                OutlinedTextField(d.note, { d = d.copy(note = it) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                    label = { Text("备注（会告诉智能体）") }, placeholder = { Text("例如：Arch 台式机，项目在 ~/code，用 docker 跑服务") })

                if (d.hostKey.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text("已记住主机指纹：" + Ssh.fingerprint(d.hostKey), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        TextButton(onClick = { d = d.copy(hostKey = "") }) { Text("重置") }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = valid && !testing, onClick = {
                        if (!askLocalNetwork(d.host)) { result = false to "请先允许「本地网络」权限，再点测试连接"; return@OutlinedButton }
                        testing = true; result = null
                        val h = current()
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching {
                                    val c = Ssh.connect(ctx, h)
                                    try { c to Ssh.exec(c, "whoami; uname -nsr", 15_000) } finally { c.close() }
                                }
                            }
                            testing = false
                            r.onSuccess { (c, out) ->
                                c.newHostKey?.let { k -> d = d.copy(hostKey = k) }
                                result = true to ("连接成功" + (out.stdout.trim().takeIf { it.isNotEmpty() }?.let { "：\n$it" } ?: ""))
                            }.onFailure { result = false to (it.message ?: it.toString()) }
                        }
                    }) { Text(if (testing) "连接中…" else "测试连接") }
                }
                result?.let { (ok, msg) ->
                    Text(msg, style = MaterialTheme.typography.bodySmall,
                        color = if (ok) LocalExtraColors.current.success else cs.error)
                }
                if (!isNew) {
                    TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                        Text(if (confirmDelete) "再点一次确认删除" else "删除这台主机", color = cs.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { askLocalNetwork(d.host); onSave(current()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
