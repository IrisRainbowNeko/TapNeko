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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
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

/** Chinese IMEs often type 。：／ in these fields; addresses need the ASCII forms. */
private fun halfWidth(s: String) = s.map { c ->
    when (c) { '。', '．' -> '.'; '：' -> ':'; '／' -> '/'; '＠' -> '@'; '－' -> '-'; '＿' -> '_'
        in '０'..'９' -> '0' + (c - '０'); in 'Ａ'..'Ｚ' -> 'A' + (c - 'Ａ'); in 'ａ'..'ｚ' -> 'a' + (c - 'ａ'); else -> c }
}.joinToString("")

/** Group colors (pink, cyan, purple, green, orange, blue, red, teal). */
internal val GROUP_COLORS = listOf(0xFFE0567A, 0xFF2BA6C4, 0xFF9B6BD6, 0xFF3FA66B, 0xFFE08A3C, 0xFF4A7FE0, 0xFFD9534F, 0xFF2E9E95)
    .map { Color(it) }
private fun groupColor(i: Int) = GROUP_COLORS[((i % GROUP_COLORS.size) + GROUP_COLORS.size) % GROUP_COLORS.size]

@Composable
fun SshSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var hosts by remember { mutableStateOf(Ssh.hosts(ctx)) }
    var groups by remember { mutableStateOf(Ssh.groups(ctx, hosts)) }
    val prefs = remember { ctx.getSharedPreferences("agent_prefs", android.content.Context.MODE_PRIVATE) }
    var collapsed by remember { mutableStateOf(prefs.getStringSet("sshCollapsed", emptySet())!!.toSet()) }
    var editing by remember { mutableStateOf<SshHost?>(null) }
    var renaming by remember { mutableStateOf<SshGroup?>(null) }
    val cs = MaterialTheme.colorScheme
    fun reload() { hosts = Ssh.hosts(ctx); groups = Ssh.groups(ctx, hosts) }
    fun setGroups(g: List<SshGroup>) { Ssh.saveGroups(ctx, g); groups = Ssh.groups(ctx, hosts) }
    fun toggle(name: String) {
        collapsed = if (name in collapsed) collapsed - name else collapsed + name
        prefs.edit().putStringSet("sshCollapsed", collapsed).apply()
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast(ctx, "没有「本地网络」权限，Android 17 上无法连接局域网里的电脑。可以在系统设置里给 TapNeko 打开")
    }
    /** Asks for the local-network permission when [host] needs it. Returns true when the connection may proceed now. */
    fun askLocalNetwork(host: String): Boolean {
        if (Build.VERSION.SDK_INT < 37 || !Ssh.isLanAddress(host)) return true
        if (ContextCompat.checkSelfPermission(ctx, LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return true
        permLauncher.launch(LOCAL_NETWORK)
        return false
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    Ssh.importJson(ctx, text)
                }
            }
            reload()
            r.onSuccess { toast(ctx, "导入完成：新增 ${it.added} 台，更新 ${it.updated} 台" +
                    (if (it.groups > 0) "，${it.groups} 个新分组" else "") + "。导入文件里有密钥的话，记得删掉那个文件") }
                .onFailure { toast(ctx, "导入失败：" + (it.message ?: it.toString())) }
        }
    }

    Section("SSH 主机", "智能体可以登录这些电脑执行命令（只能连接这里添加的主机）。会改动电脑的命令按审批模式确认") {
        if (hosts.isEmpty()) {
            Text("还没有添加主机。添加后可以对它说「看看台式机的硬盘还剩多少」「在服务器上重启 nginx」。",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
        }
        hosts.filter { it.group.isBlank() }.forEach { h -> HostRow(h, null) { editing = h } }
        groups.forEachIndexed { gi, g ->
            val members = hosts.filter { it.group == g.name }
            GroupHeader(g, members.size, g.name in collapsed, onToggle = { toggle(g.name) },
                onRename = { renaming = g },
                onColor = { setGroups(groups.map { if (it.name == g.name) it.copy(color = (it.color + 1) % GROUP_COLORS.size) else it }) },
                onMove = if (groups.size > 1) { d: Int ->
                    val j = (gi + d).coerceIn(0, groups.lastIndex)
                    if (j != gi) setGroups(groups.toMutableList().also { l -> l.add(j, l.removeAt(gi)) })
                } else null,
                onDelete = {
                    members.forEach { Ssh.upsert(ctx, it.copy(group = "")) }
                    hosts = Ssh.hosts(ctx); setGroups(groups.filter { it.name != g.name })
                })
            if (g.name !in collapsed) members.forEach { h -> HostRow(h, groupColor(g.color)) { editing = h } }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editing = SshHost() }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("添加主机")
            }
            TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("从文件导入")
            }
        }
    }

    editing?.let { h ->
        HostDialog(
            initial = h,
            isNew = hosts.none { it.id == h.id },
            otherNames = hosts.filter { it.id != h.id }.map { it.name.trim() }.toSet(),
            groupNames = groups.map { it.name },
            askLocalNetwork = ::askLocalNetwork,
            onDismiss = { editing = null },
            onSave = { Ssh.upsert(ctx, it); reload(); editing = null },
            onDelete = { Ssh.delete(ctx, h.id); reload(); editing = null },
        )
    }
    renaming?.let { g ->
        var name by remember(g) { mutableStateOf(g.name) }
        val taken = name.trim() != g.name && groups.any { it.name == name.trim() }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("重命名分组") },
            text = {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("分组名称") }, isError = taken,
                    supportingText = if (taken) { { Text("已经有这个分组") } } else null)
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && !taken, onClick = {
                    val n = name.trim()
                    hosts.filter { it.group == g.name }.forEach { Ssh.upsert(ctx, it.copy(group = n)) }
                    hosts = Ssh.hosts(ctx)
                    setGroups(groups.map { if (it.name == g.name) it.copy(name = n) else it })
                    if (g.name in collapsed) { collapsed = collapsed - g.name + n; prefs.edit().putStringSet("sshCollapsed", collapsed).apply() }
                    renaming = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun GroupHeader(
    g: SshGroup, count: Int, collapsed: Boolean, onToggle: () -> Unit, onRename: () -> Unit, onColor: () -> Unit,
    onMove: ((Int) -> Unit)?, onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (collapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.KeyboardArrowDown, null,
            Modifier.size(20.dp), tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(groupColor(g.color)))
        Spacer(Modifier.width(8.dp))
        Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Box {
            IconButton(onClick = { menu = true }, Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, "分组选项", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("重命名") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("换颜色") }, onClick = { menu = false; onColor() })
                if (onMove != null) {
                    DropdownMenuItem(text = { Text("上移") }, onClick = { menu = false; onMove(-1) })
                    DropdownMenuItem(text = { Text("下移") }, onClick = { menu = false; onMove(1) })
                }
                DropdownMenuItem(text = { Text("删除分组（主机保留）", color = cs.error) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun HostRow(h: SshHost, color: Color?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (color != null) {
            Spacer(Modifier.width(9.dp))
            Box(Modifier.width(3.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(color))
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background((color ?: cs.primary).copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center) {
            Text(">_", color = color ?: cs.primary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(h.label + if (h.proxy.isNotBlank()) " · 经代理" else "", style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("编辑", style = MaterialTheme.typography.labelMedium, color = cs.primary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostDialog(
    initial: SshHost, isNew: Boolean, otherNames: Set<String>, groupNames: List<String>, askLocalNetwork: (String) -> Boolean,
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
    var replacingKey by remember { mutableStateOf(initial.privateKey.isBlank()) }
    val keySummary = remember(d.privateKey) {
        runCatching {
            val kp = com.jcraft.jsch.KeyPair.load(com.jcraft.jsch.JSch(), d.privateKey.trim().toByteArray() + '\n'.code.toByte(), null)
            val type = mapOf(1 to "DSA", 2 to "RSA", 3 to "ECDSA", 5 to "Ed25519", 6 to "Ed448")[kp.keyType] ?: "未知类型"
            (type + (if (kp.isEncrypted) "（有密码）" else "") + " " + kp.fingerPrint).also { kp.dispose() }
        }.getOrElse { "无法识别：" + (it.message ?: it.toString()) }
    }


    val port = portText.toIntOrNull()
    val proxyOk = runCatching { Ssh.parseProxy(d.proxy) }.isSuccess
    val nameTaken = d.name.trim() in otherNames
    val valid = d.name.isNotBlank() && !nameTaken && d.host.isNotBlank() && d.user.isNotBlank() && port != null && port in 1..65535 &&
            (d.auth != SshHost.AUTH_PASSWORD || d.password.isNotEmpty()) && (d.auth != SshHost.AUTH_KEY || d.privateKey.isNotBlank()) && proxyOk
    fun current() = d.copy(name = d.name.trim(), host = d.host.trim(), user = d.user.trim(), port = port ?: 22,
        group = d.group.trim(), proxy = d.proxy.trim())
    fun dialHost() = runCatching { Ssh.parseProxy(d.proxy)?.first }.getOrNull() ?: d.host

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "添加 SSH 主机" else "编辑 SSH 主机") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(d.name, { d = d.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("名称") }, placeholder = { Text("例如：台式机") }, isError = nameTaken,
                    supportingText = if (nameTaken) { { Text("已经有同名的主机") } } else null)
                OutlinedTextField(d.group, { d = d.copy(group = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("分组（可选）") }, placeholder = { Text("例如：实验室") })
                if (groupNames.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groupNames.forEach { g ->
                        FilterChip(selected = d.group.trim() == g, onClick = { d = d.copy(group = if (d.group.trim() == g) "" else g) },
                            label = { Text(g) })
                    }
                }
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
                        if (!replacingKey && d.privateKey.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                            Spacer(Modifier.width(6.dp))
                            Text("已导入私钥：$keySummary", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant)
                            TextButton(onClick = { replacingKey = true; d = d.copy(privateKey = "", passphrase = "") }) { Text("替换") }
                        } else OutlinedTextField(d.privateKey, { d = d.copy(privateKey = it) }, Modifier.fillMaxWidth(),
                            label = { Text("私钥") }, placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----…") },
                            minLines = 3, maxLines = 6, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        OutlinedTextField(d.passphrase, { d = d.copy(passphrase = it) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("私钥密码（没有就留空）") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    }
                }

                OutlinedTextField(d.note, { d = d.copy(note = it) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                    label = { Text("备注（会告诉智能体）") }, placeholder = { Text("例如：Arch 台式机，项目在 ~/code，用 docker 跑服务") })
                OutlinedTextField(d.proxy, { d = d.copy(proxy = halfWidth(it).trim()) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("SOCKS5 代理（可选）") }, placeholder = { Text("127.0.0.1:7890") }, isError = !proxyOk,
                    supportingText = { Text(if (proxyOk) "经代理连接，例如手机上 Clash 的混合端口；留空直连" else "格式：地址:端口") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))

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
                        if (!askLocalNetwork(dialHost())) { result = false to "请先允许「本地网络」权限，再点测试连接"; return@OutlinedButton }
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
            TextButton(enabled = valid, onClick = { askLocalNetwork(dialHost()); onSave(current()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
