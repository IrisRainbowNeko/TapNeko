package com.local.phoneagent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** Bumped whenever the agent or the services change; the UI re-reads its state from it. */
    private var tick by mutableIntStateOf(0)
    private val listener: () -> Unit = { tick++ }
    private val shizukuListener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { tick++ } }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuListener)
        setContent { AgentTheme { App(tick) } }
    }

    override fun onDestroy() {
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuListener)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        resumed = java.lang.ref.WeakReference(this)
        AgentService.instance?.let { s -> s.onMain { s.overlay.setAppInFront(true) } }
        AgentBus.add(listener)
        tick++
    }

    override fun onPause() {
        if (resumed?.get() === this) resumed = null
        AgentService.instance?.let { s -> s.onMain { s.overlay.setAppInFront(false) } }
        AgentBus.remove(listener)
        super.onPause()
    }

    companion object {
        @Volatile private var resumed: java.lang.ref.WeakReference<MainActivity>? = null

        /** Moves our UI out of the way so a task on the user's screen sees the phone, not TapNeko. Main thread. */
        fun stepAside() { resumed?.get()?.moveTaskToBack(true) }

        /** True while our chat UI is on the user's screen. */
        fun inFront() = resumed?.get() != null
    }
}


// ---------------------------------------------------------------- state

/** Immutable copy of a turn for one frame (the live objects are mutated by the agent thread). */
private data class TurnView(
    val id: String,
    val text: String,
    val images: List<String>,
    val status: String,
    val result: String?,
    val events: List<AgentEvent>,
    val steps: Int,
    val startedAt: Long,
    val endedAt: Long,
    /** This turn is the one the agent is running right now. */
    val live: Boolean,
)

private data class Snap(
    val serviceOn: Boolean,
    val shizuku: ShizukuShell.State,
    val running: Boolean,
    val waiting: Boolean,
    val question: String?,
    val questionOptions: List<String>,
    val currentStatus: String,
    val conversationId: String?,
    val title: String,
    val turns: List<TurnView>,
    /** This conversation's model/effort overrides (null = the settings default). */
    val overrideModel: String?,
    val overrideEffort: String?,
)

private fun snapshot(ctx: Context): Snap {
    val svc = AgentService.instance
    val agent = svc?.agent
    val running = svc?.isRunning == true
    val conv = ChatStore.ensureLoaded(ctx)
    val liveTurn = if (running) agent?.turn else null
    val turns = conv?.turns?.map { t ->
        val live = t === liveTurn
        TurnView(t.id, t.text, t.images,
            // A turn left "running" in a saved file whose agent is gone was interrupted.
            if (!live && (t.status == ChatTurn.RUNNING || t.status == ChatTurn.WAITING)) "interrupted" else t.status,
            t.result, t.events.toList(), maxOf(t.steps, t.events.maxOfOrNull { it.step } ?: 0), t.startedAt, t.endedAt, live)
    } ?: emptyList()
    return Snap(
        serviceOn = svc != null,
        shizuku = ShizukuShell.state(),
        running = running,
        waiting = running && agent?.status == Agent.Status.WAITING_USER,
        question = agent?.question,
        questionOptions = agent?.questionOptions ?: emptyList(),
        currentStatus = agent?.currentStatus ?: "",
        conversationId = conv?.id,
        title = conv?.title ?: "新对话",
        turns = turns,
        overrideModel = ChatStore.overrideModel,
        overrideEffort = ChatStore.overrideEffort,
    )
}

internal fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

internal fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("TapNeko", text))
    toast(ctx, "已复制")
}

/** Models sometimes still use Markdown emphasis; the chat shows plain text. */
private fun plain(s: String) = s.replace("**", "").replace("__", "")

private fun secs(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s < 60) "$s 秒" else "${s / 60} 分 ${s % 60} 秒"
}

// ---------------------------------------------------------------- app

@Composable
private fun App(tick: Int) {
    val ctx = LocalContext.current
    val snap = remember(tick) { snapshot(ctx) }
    var cfg by remember { mutableStateOf(Prefs.load(ctx).also { ChatStore.activeProvider = it.provider }) }
    val setCfg: (AgentConfig) -> Unit = {
        cfg = it; Prefs.save(ctx, it)
        if (ChatStore.activeProvider != it.provider) { ChatStore.activeProvider = it.provider; AgentBus.notifyChanged() }
    }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { Updater.maybeAutoCheck(ctx) }
    UpdateDialog()

    BackHandler(enabled = showSettings) { showSettings = false }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    if (showSettings) {
        SettingsScreen(snap.shizuku, cfg, setCfg, onBack = { showSettings = false })
        return
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ChatDrawer(snap, tick, cfg,
                onNew = { ChatStore.newConversation(ctx); scope.launch { drawer.close() } },
                onOpen = { ChatStore.open(ctx, it); scope.launch { drawer.close() } },
                onSettings = { showSettings = true; scope.launch { drawer.close() } })
        },
    ) {
        ChatScreen(snap, cfg, setCfg,
            openDrawer = { scope.launch { drawer.open() } },
            openSettings = { showSettings = true })
    }
}

// ---------------------------------------------------------------- drawer

@Composable
private fun ChatDrawer(
    snap: Snap, tick: Int, cfg: AgentConfig,
    onNew: () -> Unit, onOpen: (String) -> Unit, onSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val list = remember(tick) { ChatStore.list(ctx) }
    var confirmDelete by remember { mutableStateOf<ConversationInfo?>(null) }
    val runningId = if (snap.running) AgentService.instance?.agent?.conversation?.id else null

    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(310.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher_bg), null, Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)))
            Spacer(Modifier.width(12.dp))
            Text("TapNeko", style = MaterialTheme.typography.titleLarge)
        }
        NavigationDrawerItem(
            label = { Text("新对话") }, icon = { Icon(Icons.Default.Create, null) }, selected = false, onClick = onNew,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
        Text("最近", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 28.dp, top = 14.dp, bottom = 6.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (list.isEmpty()) item {
                Text("还没有对话", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            }
            items(list, key = { it.id }) { c ->
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(DateUtils.getRelativeTimeSpanString(c.updatedAt).toString() + if (c.id == runningId) " · 运行中" else "",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    selected = c.id == snap.conversationId,
                    onClick = { onOpen(c.id) },
                    badge = {
                        if (c.id != runningId) IconButton(onClick = { confirmDelete = c }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, "删除", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(snap.serviceOn, if (snap.serviceOn) "无障碍已开启" else "开启无障碍") {
                if (!snap.serviceOn) ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            when (snap.shizuku) {
                ShizukuShell.State.READY -> StatusChip(true, if (cfg.allowShell) "Shizuku 已授权" else "Shizuku（shell 关）") {}
                ShizukuShell.State.NO_PERMISSION -> StatusChip(false, "授权 Shizuku") { ShizukuShell.requestPermission() }
                ShizukuShell.State.NOT_RUNNING -> StatusChip(null, "Shizuku 未运行") {}
            }
        }
        NavigationDrawerItem(
            label = { Text("设置") }, icon = { Icon(Icons.Default.Settings, null) }, selected = false, onClick = onSettings,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).padding(bottom = 12.dp),
        )
    }
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除对话？") },
            text = { Text("「${c.title}」和它附带的图片会被删除，无法恢复。") },
            confirmButton = { TextButton(onClick = { ChatStore.delete(ctx, c.id); confirmDelete = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("取消") } },
        )
    }
}

// ---------------------------------------------------------------- chat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    snap: Snap, cfg: AgentConfig, setCfg: (AgentConfig) -> Unit,
    openDrawer: () -> Unit, openSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<String>() }
    var viewing by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val drafter = remember { SkillDrafter() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val room = MAX_ATTACHMENTS - attachments.size
            if (uris.size > room) toast(ctx, "最多附 $MAX_ATTACHMENTS 张图片")
            val paths = withContext(Dispatchers.IO) { uris.take(room).mapNotNull { ChatStore.importImage(ctx, it) } }
            attachments.addAll(paths)
        }
    }

    fun send(text: String, images: List<String>) {
        val agent = AgentService.instance?.agent
        if (snap.waiting && agent != null) {
            if (text.isBlank()) return
            agent.provideReply(text.trim())
            draft = ""
            return
        }
        val svc = AgentService.instance ?: return toast(ctx, "请先开启无障碍服务")
        if (snap.running) return toast(ctx, "上一条消息还在执行")
        if (text.isBlank() && images.isEmpty()) return
        val run = ChatStore.effectiveConfig(cfg)
        if (run.apiKey.isBlank() || run.model.isBlank()) { toast(ctx, "请先在设置里填写 API Key 和模型"); openSettings(); return }
        val (conv, turn) = ChatStore.addTurn(ctx, text.trim(), images)
        svc.startTask(conv, turn, run)
        draft = ""
        attachments.clear()
        // Stay in the chat: the agent leaves it itself (open_app / hide_chat) only when it needs the phone screen.
    }

    // Keep the newest message in view as the agent works.
    val lastEvents = snap.turns.lastOrNull()?.events?.size ?: 0
    LaunchedEffect(snap.conversationId, snap.turns.size, lastEvents, snap.turns.lastOrNull()?.status, snap.waiting, snap.questionOptions) {
        // Let the composer settle first: it grows a "回复它的问题" line while a question waits, which would
        // otherwise cover the end of the question card (and its option chips).
        kotlinx.coroutines.delay(60)
        if (snap.turns.isNotEmpty()) listState.animateScrollToItem(snap.turns.size - 1, Int.MAX_VALUE / 2)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = openDrawer) { Icon(Icons.Default.Menu, "对话列表") } },
                title = {
                    Column {
                        Text(snap.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(modelLabel(LocalContext.current, snap, cfg), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = { ChatStore.newConversation(ctx) }, enabled = snap.turns.isNotEmpty()) {
                        Icon(Icons.Default.Create, "新对话")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            if (!snap.serviceOn) ServiceBanner()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (snap.turns.isEmpty()) EmptyState { draft = it }
                else LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(snap.turns, key = { _, t -> t.id }) { i, t ->
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            UserMessage(t) { viewing = it }
                            AgentMessage(t, snap, isLast = i == snap.turns.size - 1,
                                onRetry = { send(t.text, t.images) }, onReply = { send(it, emptyList()) },
                                onSaveSkill = { drafter.start(ctx, scope, cfg, t.id) })
                        }
                    }
                }
            }
            Composer(
                draft = draft, onDraft = { draft = it },
                attachments = attachments, onRemove = { attachments.remove(it) }, onView = { viewing = it },
                onAttach = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                snap = snap, cfg = cfg, setCfg = setCfg,
                onSend = { send(draft, attachments.toList()) },
                onStop = { AgentService.instance?.stopTask("用户点击了停止") },
            )
        }
    }
    viewing?.let { ImageViewer(it) { viewing = null } }
    SkillDraftDialogs(drafter)
}

private const val MAX_ATTACHMENTS = 4

@Composable
private fun ServiceBanner() {
    val ctx = LocalContext.current
    Surface(
        onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("无障碍服务未开启", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                Text("开启后才能读取屏幕、替你操作。点这里去开启", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

private data class Suggestion(val icon: ImageVector, val title: String, val text: String)

private val SUGGESTIONS = listOf(
    Suggestion(Icons.Default.Info, "查状态", "查看电量和剩余存储空间"),
    Suggestion(Icons.Default.Settings, "改设置", "把屏幕亮度调到最高"),
    Suggestion(Icons.Default.Search, "去搜索", "打开 Chrome 搜索今天的天气"),
    Suggestion(Icons.Default.Face, "看图片", "看看我附的这张图，告诉我上面写了什么"),
)

@Composable
private fun EmptyState(onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher_bg), null, Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)))
        Spacer(Modifier.height(18.dp))
        Text("今天想让我做点什么？", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text("我会读取屏幕、像人一样点按和输入。可以附上图片，也可以接着上一条继续说。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        SUGGESTIONS.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s ->
                    Surface(
                        onClick = { onPick(s.text) }, shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).height(104.dp),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Icon(s.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text(s.title, style = MaterialTheme.typography.titleSmall)
                            Text(s.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

// ---- messages

@Composable
private fun UserMessage(t: TurnView, onView: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (t.images.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                t.images.forEach { Thumb(it, 112.dp) { onView(it) } }
            }
            if (t.text.isNotBlank()) Spacer(Modifier.height(6.dp))
        }
        if (t.text.isNotBlank()) Surface(
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            SelectionContainer {
                Text(t.text, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentMessage(t: TurnView, snap: Snap, isLast: Boolean, onRetry: () -> Unit, onReply: (String) -> Unit, onSaveSkill: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val extra = LocalExtraColors.current
    val waiting = t.live && snap.waiting
    Column(Modifier.fillMaxWidth()) {
        // header: avatar, name, state
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher_bg), null, Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(8.dp))
            Text("TapNeko", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            val (label, color) = when {
                waiting -> "等待你回复" to extra.warning
                t.live -> "正在操作手机" to cs.primary
                t.status == ChatTurn.DONE -> "完成" to extra.success
                t.status == ChatTurn.STOPPED -> "已停止" to cs.outline
                t.status == "interrupted" -> "已中断" to cs.outline
                else -> "未完成" to cs.error
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = color)
        }
        Spacer(Modifier.height(10.dp))

        if (t.events.isNotEmpty() || t.live) ActivityBlock(t, snap)

        if (waiting && snap.question != null) {
            Spacer(Modifier.height(10.dp))
            Surface(color = cs.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("它在问你", style = MaterialTheme.typography.labelLarge, color = cs.onTertiaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text(snap.question, style = MaterialTheme.typography.bodyLarge, color = cs.onTertiaryContainer)
                    // Tapping an option only selects it; 确定 sends it, so a stray tap doesn't answer.
                    var picked by remember(snap.question, snap.questionOptions) { mutableStateOf<String?>(null) }
                    if (snap.questionOptions.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            snap.questionOptions.forEach { opt ->
                                val sel = opt == picked
                                Surface(onClick = { picked = opt }, shape = CircleShape, color = if (sel) cs.tertiary else cs.surface,
                                    border = BorderStroke(if (sel) 2.dp else 1.dp, cs.tertiary.copy(alpha = if (sel) 1f else 0.5f))) {
                                    Text((if (sel) "✓ " else "") + opt, Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        style = MaterialTheme.typography.labelLarge, color = if (sel) cs.onTertiary else cs.onSurface)
                                }
                            }
                        }
                        picked?.let { opt ->
                            Spacer(Modifier.height(10.dp))
                            androidx.compose.material3.Button(onClick = { picked = null; onReply(opt) }, modifier = Modifier.fillMaxWidth()) { Text("确定：$opt", maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (snap.questionOptions.isEmpty()) "在下方输入框里回复" else "选一个选项再点确定，或在下方输入框里回复",
                        style = MaterialTheme.typography.bodySmall, color = cs.onTertiaryContainer.copy(alpha = 0.7f))
                }
            }
        }

        val result = t.result
        if (!t.live && result != null) {
            Spacer(Modifier.height(12.dp))
            SelectionContainer {
                Text(plain(result), style = MaterialTheme.typography.bodyLarge,
                    color = if (t.status == ChatTurn.DONE) cs.onSurface else cs.onSurfaceVariant)
            }
        } else if (!t.live && t.status == "interrupted") {
            Spacer(Modifier.height(12.dp))
            Text("这次执行被中断了（应用或服务被关闭）。", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }

        if (!t.live) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (result != null) TextButton(onClick = { copy(ctx, plain(result)) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text("复制", style = MaterialTheme.typography.labelLarge)
            }
            if (isLast && !snap.running) TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                Text("重新执行", style = MaterialTheme.typography.labelLarge)
            }
            // A finished task that actually used the phone can become a skill.
            if (t.status == ChatTurn.DONE && t.events.any { it.type == "action" }) TextButton(onClick = onSaveSkill,
                contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text("存为技能", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.weight(1f))
            if (t.endedAt > 0) Text("${t.steps} 步 · ${secs(t.endedAt - t.startedAt)}",
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}

/** The agent's steps (thoughts, actions, approvals), collapsed into one line once the turn is over. */
@Composable
private fun ActivityBlock(t: TurnView, snap: Snap) {
    val cs = MaterialTheme.colorScheme
    var expanded by rememberSaveable(t.id) { mutableStateOf<Boolean?>(null) }
    val open = expanded ?: t.live
    val angle by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    val actions = t.events.count { it.type == "action" }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { expanded = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (t.live && !snap.waiting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (t.live) "第 ${t.steps.coerceAtLeast(1)} 步 · ${snap.currentStatus.lineSequence().firstOrNull()?.substringAfter("：")?.take(40) ?: "准备中"}"
                    else if (actions == 0) "没有操作手机，直接回答" else "执行了 $actions 个操作，共 ${t.steps} 步",
                    style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(angle), tint = cs.onSurfaceVariant)
            }
            if (open) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                    t.events.forEachIndexed { i, e -> EventRow(e, isLast = i == t.events.size - 1) }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: AgentEvent, isLast: Boolean) {
    val cs = MaterialTheme.colorScheme
    val extra = LocalExtraColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp)) {
        // timeline rail
        Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(7.dp))
            val (dot, ring) = when (e.type) {
                "action" -> (if (e.ok) cs.primary else cs.error) to false
                "approval" -> (if (e.ok) extra.success else cs.error) to false
                "ask", "reply" -> extra.warning to false
                "error" -> cs.error to false
                "pending" -> cs.primary to true
                else -> cs.outline to true
            }
            Box(Modifier.size(9.dp).clip(CircleShape).then(
                if (ring) Modifier.border(1.5.dp, dot, CircleShape) else Modifier.background(dot)))
        }
        Column(Modifier.weight(1f).padding(start = 6.dp, bottom = if (isLast) 0.dp else 8.dp)) {
            when (e.type) {
                "thought" -> Text(e.text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                "action" -> {
                    Text(e.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    e.detail?.takeIf { it.isNotBlank() }?.let {
                        Text(it.lineSequence().map { l -> l.trim() }.filter { l -> l.isNotEmpty() }.take(3).joinToString(" · "), style = MonoStyle,
                            color = if (e.ok) cs.onSurfaceVariant else cs.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                "approval" -> {
                    Text(e.text, style = MaterialTheme.typography.bodyMedium, color = if (e.ok) extra.success else cs.error,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    e.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                }
                "ask" -> Text("问你：${e.text}", style = MaterialTheme.typography.bodyMedium)
                "reply" -> Text("你回复：${e.text}", style = MaterialTheme.typography.bodyMedium)
                "error" -> Text(e.text + (e.detail?.let { "：${it.take(160)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = cs.error)
                "pending" -> Text(e.text, style = MaterialTheme.typography.bodySmall, color = cs.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                else -> Text(e.text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

// ---- composer

@Composable
private fun Composer(
    draft: String, onDraft: (String) -> Unit,
    attachments: List<String>, onRemove: (String) -> Unit, onView: (String) -> Unit, onAttach: () -> Unit,
    snap: Snap, cfg: AgentConfig, setCfg: (AgentConfig) -> Unit,
    onSend: () -> Unit, onStop: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val busy = snap.running && !snap.waiting
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
    ) {
        Column(Modifier.padding(top = 6.dp)) {
            if (snap.waiting) Text("回复它的问题", style = MaterialTheme.typography.labelMedium, color = LocalExtraColors.current.warning,
                modifier = Modifier.padding(start = 20.dp, top = 6.dp))
            if (attachments.isNotEmpty() && !snap.waiting) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.forEach { p ->
                        Box {
                            Thumb(p, 64.dp) { onView(p) }
                            Surface(onClick = { onRemove(p) }, shape = CircleShape, color = cs.inverseSurface,
                                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp)) {
                                Icon(Icons.Default.Close, "移除", Modifier.padding(3.dp), tint = cs.inverseOnSurface)
                            }
                        }
                    }
                }
            }
            TextField(
                value = draft, onValueChange = onDraft,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                placeholder = {
                    Text(when {
                        snap.waiting -> "输入回复…"
                        busy -> "正在执行，完成后可以接着说"
                        snap.turns.isEmpty() -> "让它帮你做点什么…"
                        else -> "接着说，或提出新的要求…"
                    })
                },
                enabled = !busy,
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onAttach, enabled = !snap.running && attachments.size < MAX_ATTACHMENTS) {
                    Icon(Icons.Default.Add, "添加图片")
                }
                // The model pill gives up width first (its name ellipsizes) so nothing slides under the send button.
                Row(Modifier.weight(1f).padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ApprovalPill(cfg, setCfg)
                    ModelPill(snap, cfg, Modifier.weight(1f, fill = false))
                }
                if (busy) {
                    FilledIconButton(onClick = onStop, colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = cs.errorContainer, contentColor = cs.onErrorContainer)) {
                        Icon(Icons.Default.Close, "停止")
                    }
                } else {
                    val canSend = if (snap.waiting) draft.isNotBlank() else (draft.isNotBlank() || attachments.isNotEmpty()) && snap.serviceOn
                    FilledIconButton(onClick = onSend, enabled = canSend) {
                        Icon(Icons.AutoMirrored.Filled.Send, "发送", Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ---- per-conversation model / effort




private fun modelLabel(ctx: Context, snap: Snap, cfg: AgentConfig): String {
    val model = snap.overrideModel ?: cfg.model
    val e = shownEffort(ctx, cfg, model, snap.overrideEffort ?: cfg.effort)
    val m = model.ifBlank { "未设置模型" }
    return if (e.isBlank()) m else "$m · ${effortTitle(e)}"
}

private val EFFORT_NAMES = mapOf("" to "默认", "none" to "不思考", "minimal" to "最低", "low" to "低", "medium" to "中",
    "high" to "高", "xhigh" to "超高", "max" to "极限")

private fun effortName(e: String) = EFFORT_NAMES[e] ?: e

/** "X强度", or just "不思考" when thinking is off. */
private fun effortTitle(e: String) = when (e) { "" -> "默认强度"; "none" -> "不思考"; else -> "${effortName(e)}强度" }

/** [effort] as the level it really means for [model] (e.g. DeepSeek treats medium as high). */
private fun shownEffort(ctx: Context, cfg: AgentConfig, model: String, effort: String) =
    Llm.normalizeEffort(effort, Llm.effortLevels(ctx, cfg.provider, model))

/**
 * ChatGPT-style model control: a pill showing "model effort"; tapping it pops up an effort slider with
 * the model name under the title, and the model name opens the model list in the same popup.
 * Changes apply to this conversation only.
 */
@Composable
private fun ModelPill(snap: Snap, cfg: AgentConfig, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) } // 0 = effort, 1 = model list
    val model = snap.overrideModel ?: cfg.model
    val effort = shownEffort(ctx, cfg, model, snap.overrideEffort ?: cfg.effort)
    val custom = snap.overrideModel != null || snap.overrideEffort != null

    Box(modifier) {
        Surface(onClick = { page = 0; open = true }, shape = CircleShape, color = cs.surfaceContainerHighest) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(model.ifBlank { "选择模型" }, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 130.dp),
                    color = if (custom) cs.primary else cs.onSurface)
                if (effort.isNotBlank()) {
                    Spacer(Modifier.width(5.dp))
                    Text(effortName(effort), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            shape = RoundedCornerShape(22.dp), containerColor = cs.surfaceContainerLow,
        ) {
            if (page == 0) EffortPage(model, effort, cfg, custom, onModels = { page = 1 })
            else ModelPage(snap, cfg, effort, onBack = { page = 0 })
        }
    }
}

@Composable
private fun EffortPage(model: String, effort: String, cfg: AgentConfig, custom: Boolean, onModels: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val levels = Llm.effortLevels(ctx, cfg.provider, model)
    val idx = levels.indexOf(effort).coerceAtLeast(0)
    Box(Modifier.width(290.dp).padding(horizontal = 18.dp, vertical = 10.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(effortTitle(levels[idx]), style = MaterialTheme.typography.titleLarge, color = cs.primary)
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onModels).padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(model.ifBlank { "选择模型" }, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "选择模型", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Slider(
                value = idx.toFloat(),
                onValueChange = { v ->
                    val e = levels[v.toInt()]
                    ChatStore.setOverride(ctx, ChatStore.overrideModel, e.takeIf { it != cfg.effort })
                },
                valueRange = 0f..(levels.size - 1).toFloat(), steps = levels.size - 2,
            )
            Row(Modifier.fillMaxWidth()) {
                Text("默认", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(effortName(levels.last()), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        if (custom) IconButton(
            onClick = { ChatStore.setOverride(ctx, null, null) },
            modifier = Modifier.align(Alignment.TopEnd).size(36.dp),
        ) { Icon(Icons.Default.Refresh, "跟随设置", Modifier.size(20.dp), tint = cs.onSurfaceVariant) }
    }
}

@Composable
private fun ModelPage(snap: Snap, cfg: AgentConfig, effort: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var fetched by remember { mutableStateOf(Prefs.cachedModels(ctx)) }
    var loading by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val models = remember(fetched, cfg.model, snap.overrideModel) {
        (listOfNotNull(cfg.model, snap.overrideModel) + fetched).filter { it.isNotBlank() }.distinct()
    }
    fun refresh() {
        loading = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Llm.listModels(cfg) } }
            loading = false
            r.onSuccess { fetched = it.ids; Prefs.setCachedModels(ctx, cfg.provider, it) }.onFailure { toast(ctx, "获取模型列表失败：${it.message}") }
        }
    }
    LaunchedEffect(Unit) { if (fetched.isEmpty() && cfg.apiKey.isNotBlank()) refresh() }
    fun pick(m: String?) {
        ChatStore.setOverride(ctx, m?.takeIf { it != cfg.model }, ChatStore.overrideEffort)
        onBack()
    }

    Column(Modifier.width(290.dp)) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", Modifier.size(20.dp)) }
            Text("选择模型", style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (loading) CircularProgressIndicator(Modifier.padding(12.dp).size(18.dp), strokeWidth = 2.dp)
            else IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, "刷新列表", Modifier.size(20.dp)) }
        }
        if (models.size > 8) {
            TextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = { Text("搜索或输入模型名") }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(20.dp)) },
                trailingIcon = {
                    val t = query.trim()
                    if (t.isNotEmpty() && t !in models) TextButton(onClick = { pick(t) }) { Text("使用") }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = cs.surfaceContainerHighest, unfocusedContainerColor = cs.surfaceContainerHighest,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        val q = query.trim()
        if (q.isEmpty()) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text("默认", style = MaterialTheme.typography.bodyLarge)
                        Text("跟随设置 · ${cfg.model.ifBlank { "未设置" }}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                },
                trailingIcon = { if (snap.overrideModel == null) Icon(Icons.Default.Check, null, tint = cs.primary) },
                onClick = { pick(null) },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 2.dp), color = cs.outlineVariant)
        }
        models.filter { q.isEmpty() || it.contains(q, ignoreCase = true) }.forEach { m ->
            DropdownMenuItem(
                text = {
                    Column {
                        Text(m, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (Prefs.isTextOnly(ctx, m)) Text("只看文字，不看截图", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                },
                trailingIcon = { if (m == snap.overrideModel) Icon(Icons.Default.Check, null, tint = cs.primary) },
                onClick = { pick(m) },
            )
        }
    }
}

// ---- images

@Composable
private fun Thumb(path: String, size: Dp, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { ChatStore.thumbnail(path, 384)?.asImageBitmap() }
    }
    Box(Modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(onClick = onClick)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun ImageViewer(path: String, onClose: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { ChatStore.thumbnail(path, 2048)?.asImageBitmap() }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).clickable(onClick = onClose),
            contentAlignment = Alignment.Center) {
            bmp?.let { Image(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
private fun StatusChip(ok: Boolean?, text: String, onClick: () -> Unit) {
    val extra = LocalExtraColors.current
    val cs = MaterialTheme.colorScheme
    val (bg, fg, dot) = when (ok) {
        true -> Triple(extra.successContainer, extra.onSuccessContainer, extra.success)
        false -> Triple(cs.errorContainer, cs.onErrorContainer, cs.error)
        null -> Triple(cs.surfaceContainerHigh, cs.onSurfaceVariant, cs.outline)
    }
    Surface(onClick = onClick, shape = CircleShape, color = bg) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(7.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        }
    }
}

// ---- approval mode

private data class ModeInfo(val id: String, val title: String, val desc: String, val icon: ImageVector)

private val MODES = listOf(
    ModeInfo(Prefs.APPROVAL_ASK, "每次询问",
        "付款、发送、删除等操作，以及会改动系统的 shell 命令，都先在悬浮窗里问你。", Icons.Default.Person),
    ModeInfo(Prefs.APPROVAL_AUTO, "替我审批",
        "由 AI 审查员判断：任务要求内的操作自动放行，可疑的直接拒绝；付款等花钱的操作仍然问你。", Icons.Default.Star),
    ModeInfo(Prefs.APPROVAL_FULL, "完全访问",
        "不再询问任何操作，包括危险的 shell 命令。只在你完全信任当前任务时使用。", Icons.Default.Warning),
)

private fun modeInfo(id: String) = MODES.firstOrNull { it.id == id } ?: MODES[0]

/** Codex-style permission switch under the composer. */
@Composable
private fun ApprovalPill(cfg: AgentConfig, setCfg: (AgentConfig) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var confirmFull by remember { mutableStateOf(false) }
    val m = modeInfo(cfg.approvalMode)
    val tint = if (m.id == Prefs.APPROVAL_FULL) LocalExtraColors.current.warning else MaterialTheme.colorScheme.primary
    Box {
        Surface(onClick = { open = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(m.icon, null, Modifier.size(16.dp), tint = tint)
                Spacer(Modifier.width(6.dp))
                Text(m.title, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.medium) {
            MODES.forEach { mode ->
                DropdownMenuItem(
                    leadingIcon = { Icon(mode.icon, null, tint = if (mode.id == Prefs.APPROVAL_FULL) LocalExtraColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant) },
                    text = {
                        Column(Modifier.width(240.dp).padding(vertical = 6.dp)) {
                            Text(mode.title, style = MaterialTheme.typography.titleSmall,
                                color = if (mode.id == m.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(mode.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = {
                        open = false
                        if (mode.id == Prefs.APPROVAL_FULL && cfg.approvalMode != Prefs.APPROVAL_FULL) confirmFull = true
                        else setCfg(cfg.copy(approvalMode = mode.id))
                    },
                )
            }
        }
    }
    if (confirmFull) FullAccessDialog(onDismiss = { confirmFull = false }) {
        confirmFull = false; setCfg(cfg.copy(approvalMode = Prefs.APPROVAL_FULL))
    }
}

@Composable
private fun FullAccessDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null, tint = LocalExtraColors.current.warning) },
        title = { Text("开启完全访问？") },
        text = {
            Text("智能体将不再询问就执行付款、发送消息、删除数据和任意 shell 命令。网页或消息里的恶意文字也可能诱导它做出这些操作。\n\n更稳妥的选择是「替我审批」。")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("仍然开启", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}


// ---------------------------------------------------------------- settings screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(shizuku: ShizukuShell.State, cfg: AgentConfig, setCfg: (AgentConfig) -> Unit, onBack: () -> Unit) {
    var confirmFull by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                title = { Text("设置") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { pad ->
    Column(
        Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {

        ModelSection(cfg, setCfg)

        Section("审批模式", "智能体遇到付款、发送、删除等难以撤回的操作时，由谁来批准") {
            MODES.forEach { m ->
                ModeOption(m, selected = cfg.approvalMode == m.id) {
                    if (m.id == Prefs.APPROVAL_FULL && cfg.approvalMode != Prefs.APPROVAL_FULL) confirmFull = true
                    else setCfg(cfg.copy(approvalMode = m.id))
                }
            }
        }

        Section("能力", null) {
            SwitchRow("每一步附带截图", "截图上会标出元素编号。模型需要支持图片输入", cfg.useScreenshot) {
                setCfg(cfg.copy(useScreenshot = it))
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow("允许执行 shell 命令", when (shizuku) {
                ShizukuShell.State.READY -> "通过 Shizuku 以 adb 权限执行，Shizuku 已授权"
                ShizukuShell.State.NO_PERMISSION -> "Shizuku 正在运行，但还没有授权（在侧边栏底部点「授权 Shizuku」）"
                ShizukuShell.State.NOT_RUNNING -> "需要先安装并启动 Shizuku"
            }, cfg.allowShell) { setCfg(cfg.copy(allowShell = it)) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow("后台运行（虚拟屏幕）", when {
                !VirtualScreen.supported() -> "需要 Android 14 或更高版本"
                shizuku != ShizukuShell.State.READY -> "需要 Shizuku。智能体在看不见的虚拟屏幕上操作，你可以继续用手机"
                else -> "智能体在看不见的虚拟屏幕上操作，你可以继续用手机；悬浮窗里有小预览"
            }, cfg.background) { setCfg(cfg.copy(background = it)) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("最大步数", style = MaterialTheme.typography.bodyLarge)
                    Text(if (cfg.maxSteps > 0) "到达后自动停止；点数字可直接输入，0 表示不限" else "不限步数，直到完成或你按停止", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Stepper(cfg.maxSteps, 0, step = 5) { setCfg(cfg.copy(maxSteps = it)) }
            }
        }

        SkillsSection()

        SshSection()

        UpdateSection()

        Text(
            "屏幕内容（包括截图）会发送给你配置的模型服务。\nChat 兼容 = /chat/completions；Responses = OpenAI /responses。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
    }
    }
    if (confirmFull) FullAccessDialog(onDismiss = { confirmFull = false }) {
        confirmFull = false; setCfg(cfg.copy(approvalMode = Prefs.APPROVAL_FULL))
    }
}

@Composable
internal fun Section(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelSection(cfg: AgentConfig, setCfg: (AgentConfig) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var showKey by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var loadingModels by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }

    Section("模型服务", null) {
        val providers = listOf(Prefs.PROVIDER_ANTHROPIC to "Claude", Prefs.PROVIDER_DEEPSEEK to "DeepSeek",
            Prefs.PROVIDER_OPENAI to "Chat 兼容", Prefs.PROVIDER_RESPONSES to "Responses")
        // Chips wrap onto a second line on narrow screens (segmented buttons truncated "DeepSeek" at 360dp).
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            providers.forEach { (id, label) ->
                FilterChip(
                    selected = cfg.provider == id,
                    onClick = {
                        if (id != cfg.provider) {
                            // Each provider keeps its own address/key/model. Save the current ones under their provider
                            // first (settings from before 0.10 have no per-provider copy yet).
                            Prefs.save(ctx, cfg)
                            val p = Prefs.profile(ctx, id)
                            setCfg(cfg.copy(provider = id, baseUrl = p.baseUrl, apiKey = p.apiKey, model = p.model, effort = p.effort))
                            testResult = null
                        }
                    },
                    label = { Text(label, maxLines = 1) },
                    leadingIcon = if (cfg.provider == id) {
                        { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                )
            }
        }
        if (cfg.provider == Prefs.PROVIDER_DEEPSEEK) {
            Spacer(Modifier.height(8.dp))
            Text("在 platform.deepseek.com 创建 API Key。deepseek-flash 能看截图；deepseek-v4-pro 只看文字（仍可通过元素列表操作手机）。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(cfg.baseUrl, { setCfg(cfg.copy(baseUrl = it)) }, Modifier.fillMaxWidth(),
            label = { Text("API 地址") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(cfg.apiKey, { setCfg(cfg.copy(apiKey = it)) }, Modifier.fillMaxWidth(),
            label = { Text("API Key") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            leadingIcon = { Icon(Icons.Default.Lock, null) },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "隐藏" else "显示") } })
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(cfg.model, { setCfg(cfg.copy(model = it)) }, Modifier.fillMaxWidth(),
            label = { Text("模型") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            trailingIcon = {
                TextButton(enabled = !loadingModels, onClick = {
                    loadingModels = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { Llm.listModels(cfg) } }
                        loadingModels = false
                        r.onSuccess { models = it.ids; Prefs.setCachedModels(ctx, cfg.provider, it) }.onFailure { toast(ctx, "获取模型列表失败：${it.message}") }
                    }
                }) { Text(if (loadingModels) "获取中…" else "选择") }
            })

        Spacer(Modifier.height(18.dp))
        val levels = Llm.effortLevels(ctx, cfg.provider, cfg.model)
        val idx = levels.indexOf(Llm.normalizeEffort(cfg.effort.lowercase(), levels)).coerceAtLeast(0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("推理强度", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            Text(effortName(levels[idx]), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = idx.toFloat(), onValueChange = { setCfg(cfg.copy(effort = levels[it.toInt()])) },
            valueRange = 0f..(levels.size - 1).toFloat(), steps = levels.size - 2)
        Row(Modifier.fillMaxWidth()) {
            levels.forEachIndexed { i, l ->
                Text(effortName(l), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = if (i == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; levels.size - 1 -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center })
            }
        }
        if (cfg.provider == Prefs.PROVIDER_DEEPSEEK) {
            Spacer(Modifier.height(4.dp))
            Text("DeepSeek 只有低 / 高 / 极限三档，默认为高；「不思考」会关闭思考，更快更省。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = !testing, onClick = {
                testing = true; testResult = null
                scope.launch {
                    testResult = withContext(Dispatchers.IO) {
                        try { true to "连接成功：" + Llm.create(cfg).complete("Reply with exactly: OK", "ping", null).trim().take(60) }
                        catch (e: Exception) { false to (e.message ?: "失败") }
                    }
                    testing = false
                }
            }) { Icon(Icons.Default.Build, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (testing) "测试中…" else "测试连接") }
        }
        testResult?.let { (ok, msg) ->
            Spacer(Modifier.height(8.dp))
            Text(msg, style = MaterialTheme.typography.bodySmall,
                color = if (ok) LocalExtraColors.current.success else MaterialTheme.colorScheme.error)
        }
    }

    models?.let { list ->
        AlertDialog(
            onDismissRequest = { models = null },
            title = { Text("选择模型") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(list) { _, m ->
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .clickable { setCfg(cfg.copy(model = m)); models = null }
                            .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = m == cfg.model, onClick = { setCfg(cfg.copy(model = m)); models = null })
                            Text(m, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { models = null }) { Text("关闭") } },
        )
    }
}

@Composable
private fun ModeOption(m: ModeInfo, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val warn = m.id == Prefs.APPROVAL_FULL
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) cs.primaryContainer else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape)
                .background(if (selected) cs.primary.copy(alpha = 0.15f) else cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center) {
                Icon(m.icon, null, Modifier.size(20.dp),
                    tint = if (warn) LocalExtraColors.current.warning else if (selected) cs.primary else cs.onSurfaceVariant)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleSmall,
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(m.desc, style = MaterialTheme.typography.bodySmall,
                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Stepper(value: Int, min: Int, max: Int = Int.MAX_VALUE, step: Int, onChange: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    // The number is also a text field: tap it to type any value (kept while typing, saved once it parses).
    var text by remember(value) { mutableStateOf("$value") }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    Row(Modifier.clip(CircleShape).background(cs.surfaceContainerHighest), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onChange((value - step).coerceAtLeast(min)) }, enabled = value > min) { Text("−", style = MaterialTheme.typography.titleMedium) }
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = { t ->
                val digits = t.filter(Char::isDigit).take(6)
                text = digits
                digits.toIntOrNull()?.takeIf { it in min..max }?.let { if (it != value) onChange(it) }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(color = cs.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(cs.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.width(56.dp).onFocusChanged { if (!it.isFocused) text = "$value" },
        )
        TextButton(onClick = { onChange((value + step).coerceAtMost(max)) }, enabled = value < max) { Text("+", style = MaterialTheme.typography.titleMedium) }
    }
}


// ---------------------------------------------------------------- updates

@Composable
private fun UpdateSection() {
    val ctx = LocalContext.current
    val st = Updater.state
    var auto by remember { mutableStateOf(Updater.autoCheck(ctx)) }
    Section("更新", "当前版本 ${Updater.currentVersion(ctx)}") {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("检查更新", style = MaterialTheme.typography.bodyLarge)
                Text(when (st) {
                    Updater.State.Idle -> "从 GitHub 获取最新版本"
                    Updater.State.Checking -> "正在检查…"
                    is Updater.State.UpToDate -> "已是最新版本（GitHub 上最新为 ${st.latest}）"
                    is Updater.State.Available -> "有新版本 ${st.release.version}"
                    is Updater.State.Downloading -> "正在下载 ${st.release.version}…"
                    is Updater.State.Installing -> "等待你确认安装"
                    is Updater.State.Failed -> st.message
                }, style = MaterialTheme.typography.bodySmall,
                    color = if (st is Updater.State.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { Updater.check(ctx) },
                enabled = st !is Updater.State.Checking && st !is Updater.State.Downloading) { Text("检查") }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("自动检查更新", "每天第一次打开时看看 GitHub 上有没有新版本", auto) { auto = it; Updater.setAutoCheck(ctx, it) }
    }
}

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)

/** New version found, download progress, waiting for the installer, or a failed update. */
@Composable
private fun UpdateDialog() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    when (val st = Updater.state) {
        is Updater.State.Available -> {
            val r = st.release
            AlertDialog(
                onDismissRequest = { Updater.dismiss() },
                title = { Text("发现新版本 ${r.version}") },
                text = {
                    Column {
                        Text("当前 ${Updater.currentVersion(ctx)} → ${r.version}" + if (r.apkSize > 0) " · ${mb(r.apkSize)}" else "",
                            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        if (r.notes.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                                Text(plain(r.notes).replace(Regex("(?m)^#+\\s*"), "").replace("`", ""),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { Updater.downloadAndInstall(ctx, r) }) { Text("下载并安装") } },
                dismissButton = {
                    TextButton(onClick = { if (st.auto) Updater.skip(ctx, r) else Updater.dismiss() }) {
                        Text(if (st.auto) "跳过这个版本" else "以后再说")
                    }
                },
            )
        }
        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("正在下载 ${st.release.version}") },
            text = {
                Column {
                    val total = st.total.takeIf { it > 0 }
                    if (total != null) LinearProgressIndicator(progress = { (st.done.toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(mb(st.done) + (total?.let { " / " + mb(it) } ?: ""), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { Updater.dismiss() }) { Text("取消") } },
        )
        is Updater.State.Installing -> AlertDialog(
            onDismissRequest = { Updater.dismiss() },
            title = { Text("安装 ${st.release.version}") },
            text = { Text("下载完成，校验通过。请在系统弹出的窗口里确认安装；安装后 TapNeko 会重新启动。") },
            confirmButton = { TextButton(onClick = { Updater.dismiss() }) { Text("好的") } },
        )
        is Updater.State.Failed -> if (st.release != null) AlertDialog(
            onDismissRequest = { Updater.dismiss() },
            title = { Text("更新没有完成") },
            text = { Text(st.message + "\n\n也可以在浏览器里打开 GitHub 发布页手动下载。") },
            confirmButton = { TextButton(onClick = { Updater.downloadAndInstall(ctx, st.release) }) { Text("重试") } },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(st.release.page))) }
                        Updater.dismiss()
                    }) { Text("打开发布页") }
                    TextButton(onClick = { Updater.dismiss() }) { Text("关闭") }
                }
            },
        )
        else -> {}
    }
}
