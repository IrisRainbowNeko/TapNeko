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
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
        title = conv?.title ?: ctx.getString(R.string.m_new_chat),
        turns = turns,
        overrideModel = ChatStore.overrideModel,
        overrideEffort = ChatStore.overrideEffort,
    )
}

internal fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

internal fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("TapNeko", text))
    toast(ctx, ctx.getString(R.string.m_copied))
}

/** Models sometimes still use Markdown emphasis; the chat shows plain text. */
private fun plain(s: String) = s.replace("**", "").replace("__", "")

private fun secs(ctx: Context, ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s < 60) ctx.getString(R.string.m_secs, s) else ctx.getString(R.string.m_mins_secs, s / 60, s % 60)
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
    // A task the app starts for the user (e.g. setting up Shizuku), sent by the chat screen.
    var autoTask by remember { mutableStateOf<String?>(null) }
    var askShizuku by remember { mutableStateOf(false) }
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
                onSettings = { showSettings = true; scope.launch { drawer.close() } },
                onSetupShizuku = { askShizuku = true })
        },
    ) {
        ChatScreen(snap, cfg, setCfg,
            openDrawer = { scope.launch { drawer.open() } },
            openSettings = { showSettings = true },
            autoTask = autoTask, onAutoTaskTaken = { autoTask = null })
    }
    if (askShizuku) AlertDialog(
        onDismissRequest = { askShizuku = false },
        title = { Text(stringResource(R.string.m_shizuku_setup_title)) },
        text = { Text(stringResource(R.string.m_shizuku_setup_text)) },
        confirmButton = {
            TextButton(onClick = {
                askShizuku = false
                scope.launch { drawer.close() }
                ChatStore.newConversation(ctx)
                autoTask = ctx.getString(R.string.m_shizuku_setup_task)
            }) { Text(stringResource(R.string.m_shizuku_setup_go)) }
        },
        dismissButton = { TextButton(onClick = { askShizuku = false }) { Text(stringResource(R.string.m_cancel)) } },
    )
}

// ---------------------------------------------------------------- drawer

@Composable
private fun ChatDrawer(
    snap: Snap, tick: Int, cfg: AgentConfig,
    onNew: () -> Unit, onOpen: (String) -> Unit, onSettings: () -> Unit, onSetupShizuku: () -> Unit,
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
            label = { Text(stringResource(R.string.m_new_chat)) }, icon = { Icon(Icons.Default.Create, null) }, selected = false, onClick = onNew,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
        Text(stringResource(R.string.m_recent), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 28.dp, top = 14.dp, bottom = 6.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (list.isEmpty()) item {
                Text(stringResource(R.string.m_no_chats), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            }
            items(list, key = { it.id }) { c ->
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(DateUtils.getRelativeTimeSpanString(c.updatedAt).toString().let { if (c.id == runningId) stringResource(R.string.m_drawer_time_running, it) else it },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    selected = c.id == snap.conversationId,
                    onClick = { onOpen(c.id) },
                    badge = {
                        if (c.id != runningId) IconButton(onClick = { confirmDelete = c }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, stringResource(R.string.m_delete), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(snap.serviceOn, stringResource(if (snap.serviceOn) R.string.m_accessibility_on else R.string.m_accessibility_turn_on)) {
                if (!snap.serviceOn) ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            when (snap.shizuku) {
                ShizukuShell.State.READY -> StatusChip(true, stringResource(if (cfg.allowShell) R.string.m_shizuku_granted else R.string.m_shizuku_shell_off)) {}
                ShizukuShell.State.NO_PERMISSION -> StatusChip(false, stringResource(R.string.m_shizuku_grant)) { ShizukuShell.requestPermission() }
                ShizukuShell.State.NOT_RUNNING -> StatusChip(null, stringResource(R.string.m_shizuku_not_running)) { onSetupShizuku() }
            }
        }
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.m_settings)) }, icon = { Icon(Icons.Default.Settings, null) }, selected = false, onClick = onSettings,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).padding(bottom = 12.dp),
        )
    }
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.m_delete_chat_title)) },
            text = { Text(stringResource(R.string.m_delete_chat_text, c.title)) },
            confirmButton = { TextButton(onClick = { ChatStore.delete(ctx, c.id); confirmDelete = null }) { Text(stringResource(R.string.m_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.m_cancel)) } },
        )
    }
}

// ---------------------------------------------------------------- chat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    snap: Snap, cfg: AgentConfig, setCfg: (AgentConfig) -> Unit,
    openDrawer: () -> Unit, openSettings: () -> Unit,
    autoTask: String? = null, onAutoTaskTaken: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    val attachments = rememberSaveable(saver = PathListSaver) { mutableStateListOf() }
    var viewing by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val drafter = remember { SkillDrafter() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val room = MAX_ATTACHMENTS - attachments.size
            if (uris.size > room) toast(ctx, ctx.resources.getQuantityString(R.plurals.m_max_attachments, MAX_ATTACHMENTS, MAX_ATTACHMENTS))
            val paths = withContext(Dispatchers.IO) { uris.take(room).mapNotNull { ChatStore.importImage(ctx, it) } }
            attachments.addAll(paths)
        }
    }

    // Edit & resend: the composer holds the message being edited (what was typed before is set aside and comes
    // back afterwards); sending replaces that message and everything after it.
    var editConv by rememberSaveable { mutableStateOf<String?>(null) }
    var editTurn by rememberSaveable { mutableStateOf<String?>(null) }
    var savedDraft by rememberSaveable { mutableStateOf("") }
    val savedAttachments = rememberSaveable(saver = PathListSaver) { mutableStateListOf() }
    val editIndex = editTurn?.takeIf { editConv == snap.conversationId }
        ?.let { id -> snap.turns.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
    var confirmRewind by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun endEdit() {
        if (editTurn == null) return
        editTurn = null; editConv = null
        draft = savedDraft; savedDraft = ""
        attachments.clear(); attachments.addAll(savedAttachments); savedAttachments.clear()
    }

    fun startEdit(t: TurnView) {
        if (editTurn == null) { savedDraft = draft; savedAttachments.clear(); savedAttachments.addAll(attachments) }
        editConv = snap.conversationId; editTurn = t.id
        draft = t.text
        attachments.clear(); attachments.addAll(t.images.filter { java.io.File(it).isFile }.take(MAX_ATTACHMENTS))
    }

    // Nothing can be rewritten while a task runs; another chat (or the edited message going away) ends the edit.
    LaunchedEffect(snap.running, snap.conversationId, editIndex) { if (editTurn != null && (snap.running || editIndex == null)) endEdit() }
    LaunchedEffect(editTurn) {
        if (editTurn == null) return@LaunchedEffect
        kotlinx.coroutines.delay(150) // let the menu's popup give the focus back first
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }

    fun branch(turnId: String) {
        endEdit()
        toast(ctx, ctx.getString(if (ChatStore.branch(ctx, turnId) == null) R.string.m_rewrite_busy else R.string.m_branched))
    }

    /** [replaceId]: the turn being edited; it and every turn after it are replaced by this message. */
    fun send(text: String, images: List<String>, replaceId: String? = null) {
        val agent = AgentService.instance?.agent
        if (snap.waiting && agent != null && replaceId == null) {
            if (text.isBlank()) return
            agent.provideReply(text.trim())
            draft = ""
            return
        }
        val svc = AgentService.instance ?: return toast(ctx, ctx.getString(R.string.m_enable_service_first))
        if (snap.running) return toast(ctx, ctx.getString(R.string.m_previous_running))
        if (text.isBlank() && images.isEmpty()) return
        val run = ChatStore.effectiveConfig(cfg)
        if (run.apiKey.isBlank() || run.model.isBlank()) { toast(ctx, ctx.getString(R.string.m_fill_key_model)); openSettings(); return }
        val (conv, turn) = if (replaceId == null) ChatStore.addTurn(ctx, text.trim(), images)
            else ChatStore.replaceFrom(ctx, replaceId, text.trim(), images) ?: return toast(ctx, ctx.getString(R.string.m_rewrite_busy))
        svc.startTask(conv, turn, run)
        if (replaceId != null) endEdit() else { draft = ""; attachments.clear() }
        // Stay in the chat: the agent leaves it itself (open_app / hide_chat) only when it needs the phone screen.
    }

    LaunchedEffect(autoTask) { autoTask?.let { onAutoTaskTaken(); send(it, emptyList()) } }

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
                navigationIcon = { IconButton(onClick = openDrawer) { Icon(Icons.Default.Menu, stringResource(R.string.m_chat_list)) } },
                title = {
                    Column {
                        Text(snap.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(modelLabel(LocalContext.current, snap, cfg), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = { ChatStore.newConversation(ctx) }, enabled = snap.turns.isNotEmpty()) {
                        Icon(Icons.Default.Create, stringResource(R.string.m_new_chat))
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
                    // Eval conversations (adb harness) are never rewritten.
                    val rewritable = snap.conversationId?.startsWith(ChatStore.EVAL_PREFIX) == false
                    itemsIndexed(snap.turns, key = { _, t -> t.id }) { i, t ->
                        val actions = if (!rewritable) null else TurnActions(
                            enabled = !snap.running,
                            onEdit = { startEdit(t) },
                            onRewind = if (i < snap.turns.size - 1) ({ confirmRewind = t.id }) else null,
                            onBranch = { branch(t.id) },
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            UserMessage(t, actions) { viewing = it }
                            AgentMessage(t, snap, isLast = i == snap.turns.size - 1, actions = actions,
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
                editAfter = editIndex?.let { snap.turns.size - 1 - it }, onCancelEdit = { endEdit() }, focus = focus,
                onSend = { send(draft, attachments.toList(), editIndex?.let { editTurn }) },
                onStop = { AgentService.instance?.stopTask(ctx.getString(R.string.m_stop_reason_user)) },
            )
        }
    }
    viewing?.let { ImageViewer(it) { viewing = null } }
    SkillDraftDialogs(drafter)
    confirmRewind?.let { id ->
        val after = snap.turns.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { snap.turns.size - 1 - it } ?: 0
        if (after > 0) AlertDialog(
            onDismissRequest = { confirmRewind = null },
            title = { Text(stringResource(R.string.m_rewind_title)) },
            text = { Text(pluralStringResource(R.plurals.m_rewind_text, after, after)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRewind = null
                    endEdit()
                    toast(ctx, ctx.getString(if (ChatStore.rewindAfter(ctx, id) == null) R.string.m_rewrite_busy else R.string.m_rewound))
                }) { Text(stringResource(R.string.m_rewind), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRewind = null }) { Text(stringResource(R.string.m_cancel)) } },
        )
    }
}

/** The message menu of one turn (user message + reply); null on eval conversations. */
private class TurnActions(
    /** False while a task runs: the conversation can't be rewritten then. */
    val enabled: Boolean,
    val onEdit: () -> Unit,
    /** Null on the last turn: there is nothing after it to drop. */
    val onRewind: (() -> Unit)?,
    val onBranch: () -> Unit,
)

/** A small icon button under a message, named by a long-press tooltip; while a task runs it only says why it's off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MsgIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val ctx = LocalContext.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = { if (enabled) onClick() else toast(ctx, ctx.getString(R.string.m_rewrite_busy)) }, Modifier.size(36.dp)) {
            Icon(icon, label, Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f))
        }
    }
}

private const val MAX_ATTACHMENTS = 4

/** Keeps picked images (and a message being edited) across activity recreation. */
private val PathListSaver = listSaver<SnapshotStateList<String>, String>({ it.toList() }, { it.toMutableStateList() })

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
                Text(stringResource(R.string.m_service_off_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(stringResource(R.string.m_service_off_text), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

private data class Suggestion(val icon: ImageVector, @StringRes val title: Int, @StringRes val text: Int)

private val SUGGESTIONS = listOf(
    Suggestion(Icons.Default.Info, R.string.m_sugg_status_title, R.string.m_sugg_status_text),
    Suggestion(Icons.Default.Settings, R.string.m_sugg_settings_title, R.string.m_sugg_settings_text),
    Suggestion(Icons.Default.Search, R.string.m_sugg_search_title, R.string.m_sugg_search_text),
    Suggestion(Icons.Default.Face, R.string.m_sugg_image_title, R.string.m_sugg_image_text),
)

@Composable
private fun EmptyState(onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher_bg), null, Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)))
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.m_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.m_empty_text),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        SUGGESTIONS.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s ->
                    val text = stringResource(s.text)
                    Surface(
                        onClick = { onPick(text) }, shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).height(104.dp),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Icon(s.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(s.title), style = MaterialTheme.typography.titleSmall)
                            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun UserMessage(t: TurnView, actions: TurnActions?, onView: (String) -> Unit) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (t.images.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                t.images.forEach { Thumb(it, 112.dp) { onView(it) } }
            }
            if (t.text.isNotBlank()) Spacer(Modifier.height(6.dp))
        }
        if (t.text.isNotBlank()) Surface(shape = shape, color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.widthIn(max = 300.dp)) {
            Text(t.text, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        // copy, edit & resend, rewind (not on the last turn: nothing comes after it)
        Row(Modifier.padding(top = 2.dp)) {
            if (t.text.isNotBlank()) MsgIcon(AppIcons.Copy, stringResource(R.string.m_copy)) { copy(ctx, t.text) }
            if (actions != null) {
                MsgIcon(Icons.Default.Edit, stringResource(R.string.m_edit_resend), actions.enabled, actions.onEdit)
                actions.onRewind?.let { MsgIcon(AppIcons.Rewind, stringResource(R.string.m_rewind_here), actions.enabled, it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentMessage(
    t: TurnView, snap: Snap, isLast: Boolean, actions: TurnActions?,
    onRetry: () -> Unit, onReply: (String) -> Unit, onSaveSkill: () -> Unit,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val extra = LocalExtraColors.current
    val waiting = t.live && snap.waiting
    Column(Modifier.fillMaxWidth()) {
        // header: avatar, name, state, message menu
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher_bg), null, Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(8.dp))
            Text("TapNeko", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            val (label, color) = when {
                waiting -> R.string.m_state_waiting to extra.warning
                t.live -> R.string.m_state_working to cs.primary
                t.status == ChatTurn.DONE -> R.string.m_state_done to extra.success
                t.status == ChatTurn.STOPPED -> R.string.m_state_stopped to cs.outline
                t.status == "interrupted" -> R.string.m_state_interrupted to cs.outline
                else -> R.string.m_state_unfinished to cs.error
            }
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = color)
        }
        Spacer(Modifier.height(10.dp))

        if (t.events.isNotEmpty() || t.live) ActivityBlock(t, snap)

        if (waiting && snap.question != null) {
            Spacer(Modifier.height(10.dp))
            Surface(color = cs.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(stringResource(R.string.m_asking_you), style = MaterialTheme.typography.labelLarge, color = cs.onTertiaryContainer)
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
                            androidx.compose.material3.Button(onClick = { picked = null; onReply(opt) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.m_send_option, opt), maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(if (snap.questionOptions.isEmpty()) R.string.m_reply_below else R.string.m_pick_or_reply),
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
            Text(stringResource(R.string.m_interrupted_text), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }

        if (!t.live) Row(Modifier.padding(top = 4.dp).offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
            if (result != null) MsgIcon(AppIcons.Copy, stringResource(R.string.m_copy)) { copy(ctx, plain(result)) }
            if (isLast && !snap.running) MsgIcon(Icons.Default.Refresh, stringResource(R.string.m_run_again), onClick = onRetry)
            // A finished task that actually used the phone can become a skill.
            if (t.status == ChatTurn.DONE && t.events.any { it.type == "action" })
                MsgIcon(AppIcons.SaveSkill, stringResource(R.string.m_save_as_skill), onClick = onSaveSkill)
            if (actions != null) MsgIcon(AppIcons.Branch, stringResource(R.string.m_branch_here), actions.enabled, actions.onBranch)
            Spacer(Modifier.weight(1f))
            if (t.endedAt > 0) Text(pluralStringResource(R.plurals.m_steps_count, t.steps, t.steps) + " · " + secs(ctx, t.endedAt - t.startedAt),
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
                    // The status line reads "Step N: …" / "第 N 步：…"; drop that label (up to the first colon).
                    if (t.live) stringResource(R.string.m_step_status, t.steps.coerceAtLeast(1),
                        snap.currentStatus.lineSequence().firstOrNull()?.replaceFirst(Regex("^.*?[：:]\\s*"), "")?.take(40) ?: stringResource(R.string.m_preparing))
                    else if (actions == 0) stringResource(R.string.m_no_actions)
                    else stringResource(R.string.m_activity_summary, pluralStringResource(R.plurals.m_actions_count, actions, actions),
                        pluralStringResource(R.plurals.m_steps_count, t.steps, t.steps)),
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
                "ask" -> Text(stringResource(R.string.m_event_ask, e.text), style = MaterialTheme.typography.bodyMedium)
                "reply" -> Text(stringResource(R.string.m_event_reply, e.text), style = MaterialTheme.typography.bodyMedium)
                "error" -> Text(e.detail?.let { stringResource(R.string.m_event_error_detail, e.text, it.take(160)) } ?: e.text, style = MaterialTheme.typography.bodySmall, color = cs.error)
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
    /** While editing a message: how many turns come after it (they are replaced too); null otherwise. */
    editAfter: Int?, onCancelEdit: () -> Unit, focus: FocusRequester,
    onSend: () -> Unit, onStop: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val busy = snap.running && !snap.waiting
    // Held as a TextFieldValue so text put in from outside (a message to edit) starts with the cursor at its end.
    var field by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
    val value = if (field.text == draft) field else TextFieldValue(draft, TextRange(draft.length))
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
    ) {
        Column(Modifier.padding(top = 6.dp)) {
            if (snap.waiting) Text(stringResource(R.string.m_reply_to_question), style = MaterialTheme.typography.labelMedium, color = LocalExtraColors.current.warning,
                modifier = Modifier.padding(start = 20.dp, top = 6.dp))
            if (editAfter != null && !snap.running) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Edit, null, Modifier.size(16.dp), tint = cs.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.m_editing_title), style = MaterialTheme.typography.labelMedium, color = cs.primary)
                    Text(if (editAfter == 0) stringResource(R.string.m_editing_note_last) else pluralStringResource(R.plurals.m_editing_note, editAfter, editAfter),
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                IconButton(onClick = onCancelEdit, Modifier.size(36.dp)) {
                    Icon(Icons.Default.Close, stringResource(R.string.m_cancel_edit), Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                }
            }
            if (attachments.isNotEmpty() && !snap.waiting) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.forEach { p ->
                        Box {
                            Thumb(p, 64.dp) { onView(p) }
                            Surface(onClick = { onRemove(p) }, shape = CircleShape, color = cs.inverseSurface,
                                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp)) {
                                Icon(Icons.Default.Close, stringResource(R.string.m_remove), Modifier.padding(3.dp), tint = cs.inverseOnSurface)
                            }
                        }
                    }
                }
            }
            TextField(
                value = value, onValueChange = { field = it; onDraft(it.text) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).focusRequester(focus),
                placeholder = {
                    Text(stringResource(when {
                        snap.waiting -> R.string.m_hint_reply
                        busy -> R.string.m_hint_busy
                        snap.turns.isEmpty() -> R.string.m_hint_first
                        else -> R.string.m_hint_next
                    }))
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
                    Icon(Icons.Default.Add, stringResource(R.string.m_add_image))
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
                        Icon(Icons.Default.Close, stringResource(R.string.m_stop))
                    }
                } else {
                    val canSend = if (snap.waiting) draft.isNotBlank() else (draft.isNotBlank() || attachments.isNotEmpty()) && snap.serviceOn
                    FilledIconButton(onClick = onSend, enabled = canSend) {
                        Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.m_send), Modifier.size(20.dp))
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
    val m = model.ifBlank { ctx.getString(R.string.m_no_model) }
    return if (e.isBlank()) m else "$m · ${effortTitle(ctx, e)}"
}

private val EFFORT_NAMES = mapOf("" to R.string.m_default, "none" to R.string.m_effort_none, "minimal" to R.string.m_effort_minimal,
    "low" to R.string.m_effort_low, "medium" to R.string.m_effort_medium, "high" to R.string.m_effort_high,
    "xhigh" to R.string.m_effort_xhigh, "max" to R.string.m_effort_max)

private fun effortName(ctx: Context, e: String) = EFFORT_NAMES[e]?.let { ctx.getString(it) } ?: e

/** "X effort", or just "No thinking" when thinking is off. */
private fun effortTitle(ctx: Context, e: String) = when (e) {
    "" -> ctx.getString(R.string.m_effort_title_default)
    "none" -> ctx.getString(R.string.m_effort_none)
    else -> ctx.getString(R.string.m_effort_title, effortName(ctx, e))
}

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
                Text(model.ifBlank { stringResource(R.string.m_choose_model) }, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 130.dp),
                    color = if (custom) cs.primary else cs.onSurface)
                if (effort.isNotBlank()) {
                    Spacer(Modifier.width(5.dp))
                    Text(effortName(ctx, effort), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, maxLines = 1)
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
            Text(effortTitle(ctx, levels[idx]), style = MaterialTheme.typography.titleLarge, color = cs.primary)
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onModels).padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(model.ifBlank { stringResource(R.string.m_choose_model) }, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.m_choose_model), Modifier.size(18.dp), tint = cs.onSurfaceVariant)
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
                Text(stringResource(R.string.m_default), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(effortName(ctx, levels.last()), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        if (custom) IconButton(
            onClick = { ChatStore.setOverride(ctx, null, null) },
            modifier = Modifier.align(Alignment.TopEnd).size(36.dp),
        ) { Icon(Icons.Default.Refresh, stringResource(R.string.m_follow_settings), Modifier.size(20.dp), tint = cs.onSurfaceVariant) }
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
            r.onSuccess { fetched = it.ids; Prefs.setCachedModels(ctx, cfg.provider, it) }.onFailure { toast(ctx, ctx.getString(R.string.m_model_fetch_failed, it.message ?: "")) }
        }
    }
    LaunchedEffect(Unit) { if (fetched.isEmpty() && cfg.apiKey.isNotBlank()) refresh() }
    fun pick(m: String?) {
        ChatStore.setOverride(ctx, m?.takeIf { it != cfg.model }, ChatStore.overrideEffort)
        onBack()
    }

    Column(Modifier.width(290.dp)) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m_back), Modifier.size(20.dp)) }
            Text(stringResource(R.string.m_choose_model), style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (loading) CircularProgressIndicator(Modifier.padding(12.dp).size(18.dp), strokeWidth = 2.dp)
            else IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, stringResource(R.string.m_refresh_list), Modifier.size(20.dp)) }
        }
        if (models.size > 8) {
            TextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = { Text(stringResource(R.string.m_search_or_enter_model)) }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(20.dp)) },
                trailingIcon = {
                    val t = query.trim()
                    if (t.isNotEmpty() && t !in models) TextButton(onClick = { pick(t) }) { Text(stringResource(R.string.m_use)) }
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
                        Text(stringResource(R.string.m_default), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.m_follow_settings_model, cfg.model.ifBlank { stringResource(R.string.m_not_set) }), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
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
                        if (Prefs.isTextOnly(ctx, m)) Text(stringResource(R.string.m_text_only), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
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
private fun Thumb(path: String, size: Dp, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { ChatStore.thumbnail(path, 384)?.asImageBitmap() }
    }
    Box(Modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .combinedClickable(onLongClick = onLongClick, onClick = onClick)) {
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

private data class ModeInfo(val id: String, @StringRes val title: Int, @StringRes val desc: Int, val icon: ImageVector)

private val MODES = listOf(
    ModeInfo(Prefs.APPROVAL_ASK, R.string.m_mode_ask_title, R.string.m_mode_ask_desc, Icons.Default.Person),
    ModeInfo(Prefs.APPROVAL_AUTO, R.string.m_mode_auto_title, R.string.m_mode_auto_desc, Icons.Default.Star),
    ModeInfo(Prefs.APPROVAL_FULL, R.string.m_mode_full_title, R.string.m_mode_full_desc, Icons.Default.Warning),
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
                Text(stringResource(m.title), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.medium) {
            MODES.forEach { mode ->
                DropdownMenuItem(
                    leadingIcon = { Icon(mode.icon, null, tint = if (mode.id == Prefs.APPROVAL_FULL) LocalExtraColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant) },
                    text = {
                        Column(Modifier.width(240.dp).padding(vertical = 6.dp)) {
                            Text(stringResource(mode.title), style = MaterialTheme.typography.titleSmall,
                                color = if (mode.id == m.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(stringResource(mode.desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        title = { Text(stringResource(R.string.m_full_access_title)) },
        text = {
            Text(stringResource(R.string.m_full_access_text))
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.m_turn_on_anyway), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.m_cancel)) } },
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
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m_back)) } },
                title = { Text(stringResource(R.string.m_settings)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { pad ->
    Column(
        Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {

        ModelSection(cfg, setCfg)

        InstructionsSection()

        Section(stringResource(R.string.m_approval_mode), stringResource(R.string.m_approval_mode_desc)) {
            MODES.forEach { m ->
                ModeOption(m, selected = cfg.approvalMode == m.id) {
                    if (m.id == Prefs.APPROVAL_FULL && cfg.approvalMode != Prefs.APPROVAL_FULL) confirmFull = true
                    else setCfg(cfg.copy(approvalMode = m.id))
                }
            }
        }

        Section(stringResource(R.string.m_capabilities), null) {
            SwitchRow(stringResource(R.string.m_screenshot_each_step), stringResource(R.string.m_screenshot_each_step_desc), cfg.useScreenshot) {
                setCfg(cfg.copy(useScreenshot = it))
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(stringResource(R.string.m_allow_shell), stringResource(when (shizuku) {
                ShizukuShell.State.READY -> R.string.m_shell_ready
                ShizukuShell.State.NO_PERMISSION -> R.string.m_shell_no_permission
                ShizukuShell.State.NOT_RUNNING -> R.string.m_shell_not_running
            }), cfg.allowShell) { setCfg(cfg.copy(allowShell = it)) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(stringResource(R.string.m_background_mode), stringResource(when {
                !VirtualScreen.supported() -> R.string.m_background_unsupported
                shizuku != ShizukuShell.State.READY -> R.string.m_background_needs_shizuku
                else -> R.string.m_background_desc
            }), cfg.background) { setCfg(cfg.copy(background = it)) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val ctx = LocalContext.current
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.m_bank_tile), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.m_bank_tile_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = {
                        // The system asks the user; already added shows nothing.
                        ctx.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                            android.content.ComponentName(ctx, BankModeTile::class.java), ctx.getString(R.string.bank_tile_label),
                            android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_tile_bank), ctx.mainExecutor) { }
                    }) { Text(stringResource(R.string.m_bank_tile_add)) }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.m_max_steps), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(if (cfg.maxSteps > 0) R.string.m_max_steps_desc else R.string.m_max_steps_unlimited), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Stepper(cfg.maxSteps, 0, step = 5) { setCfg(cfg.copy(maxSteps = it)) }
            }
        }

        FreezeGuardSection()

        SkillsSection()

        SshSection()

        UpdateSection()

        Text(
            stringResource(R.string.m_privacy_note),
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

@Composable
private fun FreezeGuardSection() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(FreezeGuard.enabled(ctx)) }
    var auto by remember { mutableStateOf(FreezeGuard.autoStartShizuku(ctx)) }
    var pkgs by remember { mutableStateOf(FreezeGuard.packagesText(ctx)) }
    // Saved a moment after typing stops: each save makes the guard rescan.
    LaunchedEffect(pkgs) {
        kotlinx.coroutines.delay(800)
        if (pkgs != FreezeGuard.packagesText(ctx)) FreezeGuard.setPackages(ctx, pkgs)
    }
    val status = when (FreezeGuard.status) {
        FreezeGuard.Status.OFF -> stringResource(R.string.fg_status_off)
        FreezeGuard.Status.ACTIVE -> stringResource(R.string.fg_status_active)
        FreezeGuard.Status.WAITING_SHIZUKU -> stringResource(R.string.fg_status_waiting)
        FreezeGuard.Status.BANK_MODE -> stringResource(R.string.fg_status_bank)
        FreezeGuard.Status.NO_PERMISSION -> stringResource(R.string.fg_status_permission)
        FreezeGuard.Status.ERROR -> stringResource(R.string.fg_status_error, FreezeGuard.detail)
    }
    Section(stringResource(R.string.fg_title), stringResource(R.string.fg_desc)) {
        SwitchRow(stringResource(R.string.fg_enable), status, on) { on = it; FreezeGuard.setEnabled(ctx, it) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        OutlinedTextField(pkgs, { pkgs = it }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
            label = { Text(stringResource(R.string.fg_packages)) },
            placeholder = { Text(stringResource(R.string.fg_packages_hint)) }, minLines = 2, maxLines = 8)
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(stringResource(R.string.fg_autostart), stringResource(R.string.fg_autostart_desc), auto) {
            auto = it; FreezeGuard.setAutoStartShizuku(ctx, it)
        }
    }
}

@Composable
private fun InstructionsSection() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(Prefs.instructions(ctx)) }
    Section(stringResource(R.string.m_instructions), stringResource(R.string.m_instructions_desc)) {
        OutlinedTextField(text, { text = it.take(Prefs.MAX_INSTRUCTIONS); Prefs.saveInstructions(ctx, text) }, Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.m_instructions_hint)) }, minLines = 4, maxLines = 12,
            supportingText = { Text("${text.length} / ${Prefs.MAX_INSTRUCTIONS}") })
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

    Section(stringResource(R.string.m_model_service), null) {
        val providers = listOf(Prefs.PROVIDER_ANTHROPIC to "Claude", Prefs.PROVIDER_DEEPSEEK to "DeepSeek", Prefs.PROVIDER_GROK to "Grok",
            Prefs.PROVIDER_OPENAI to stringResource(R.string.m_provider_chat), Prefs.PROVIDER_RESPONSES to "Responses")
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
            Text(stringResource(R.string.m_deepseek_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (cfg.provider == Prefs.PROVIDER_GROK) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.m_grok_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(cfg.baseUrl, { setCfg(cfg.copy(baseUrl = it)) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.m_api_url)) }, singleLine = true, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(cfg.apiKey, { setCfg(cfg.copy(apiKey = it)) }, Modifier.fillMaxWidth(),
            label = { Text("API Key") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            leadingIcon = { Icon(Icons.Default.Lock, null) },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(stringResource(if (showKey) R.string.m_hide else R.string.m_show)) } })
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(cfg.model, { setCfg(cfg.copy(model = it)) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.m_model)) }, singleLine = true, shape = MaterialTheme.shapes.medium,
            trailingIcon = {
                TextButton(enabled = !loadingModels, onClick = {
                    loadingModels = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { Llm.listModels(cfg) } }
                        loadingModels = false
                        r.onSuccess { models = it.ids; Prefs.setCachedModels(ctx, cfg.provider, it) }.onFailure { toast(ctx, ctx.getString(R.string.m_model_fetch_failed, it.message ?: "")) }
                    }
                }) { Text(stringResource(if (loadingModels) R.string.m_loading else R.string.m_choose)) }
            })

        Spacer(Modifier.height(18.dp))
        val levels = Llm.effortLevels(ctx, cfg.provider, cfg.model)
        val idx = levels.indexOf(Llm.normalizeEffort(cfg.effort.lowercase(), levels)).coerceAtLeast(0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.m_reasoning_effort), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            Text(effortName(ctx, levels[idx]), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = idx.toFloat(), onValueChange = { setCfg(cfg.copy(effort = levels[it.toInt()])) },
            valueRange = 0f..(levels.size - 1).toFloat(), steps = levels.size - 2)
        Row(Modifier.fillMaxWidth()) {
            levels.forEachIndexed { i, l ->
                Text(effortName(ctx, l), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = if (i == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; levels.size - 1 -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center })
            }
        }
        if (cfg.provider == Prefs.PROVIDER_DEEPSEEK) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.m_deepseek_effort_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = !testing, onClick = {
                testing = true; testResult = null
                scope.launch {
                    testResult = withContext(Dispatchers.IO) {
                        try { true to ctx.getString(R.string.m_connected, Llm.create(cfg).complete("Reply with exactly: OK", "ping", null).trim().take(60)) }
                        catch (e: Exception) { false to (e.message ?: ctx.getString(R.string.m_failed)) }
                    }
                    testing = false
                }
            }) { Icon(Icons.Default.Build, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(if (testing) R.string.m_testing else R.string.m_test_connection)) }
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
            title = { Text(stringResource(R.string.m_choose_model)) },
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
            confirmButton = { TextButton(onClick = { models = null }) { Text(stringResource(R.string.m_close)) } },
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
                Text(stringResource(m.title), style = MaterialTheme.typography.titleSmall,
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(stringResource(m.desc), style = MaterialTheme.typography.bodySmall,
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
    Section(stringResource(R.string.m_updates), stringResource(R.string.m_current_version, Updater.currentVersion(ctx))) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.m_check_updates), style = MaterialTheme.typography.bodyLarge)
                Text(when (st) {
                    Updater.State.Idle -> stringResource(R.string.m_update_idle)
                    Updater.State.Checking -> stringResource(R.string.m_update_checking)
                    is Updater.State.UpToDate -> stringResource(R.string.m_update_up_to_date, st.latest)
                    is Updater.State.Available -> stringResource(R.string.m_update_available, st.release.version)
                    is Updater.State.Downloading -> stringResource(R.string.m_update_downloading, st.release.version)
                    is Updater.State.Installing -> stringResource(R.string.m_update_installing)
                    is Updater.State.Failed -> st.message
                }, style = MaterialTheme.typography.bodySmall,
                    color = if (st is Updater.State.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { Updater.check(ctx) },
                enabled = st !is Updater.State.Checking && st !is Updater.State.Downloading) { Text(stringResource(R.string.m_check)) }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(stringResource(R.string.m_auto_check), stringResource(R.string.m_auto_check_desc), auto) { auto = it; Updater.setAutoCheck(ctx, it) }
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
                title = { Text(stringResource(R.string.m_update_found, r.version)) },
                text = {
                    Column {
                        Text(stringResource(R.string.m_update_current_to, Updater.currentVersion(ctx), r.version) + if (r.apkSize > 0) " · ${mb(r.apkSize)}" else "",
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
                confirmButton = { TextButton(onClick = { Updater.downloadAndInstall(ctx, r) }) { Text(stringResource(R.string.m_download_install)) } },
                dismissButton = {
                    TextButton(onClick = { if (st.auto) Updater.skip(ctx, r) else Updater.dismiss() }) {
                        Text(stringResource(if (st.auto) R.string.m_skip_version else R.string.m_later))
                    }
                },
            )
        }
        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.m_downloading_title, st.release.version)) },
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
            dismissButton = { TextButton(onClick = { Updater.dismiss() }) { Text(stringResource(R.string.m_cancel)) } },
        )
        is Updater.State.Installing -> AlertDialog(
            onDismissRequest = { Updater.dismiss() },
            title = { Text(stringResource(R.string.m_install_title, st.release.version)) },
            text = { Text(stringResource(R.string.m_install_text)) },
            confirmButton = { TextButton(onClick = { Updater.dismiss() }) { Text(stringResource(R.string.m_ok)) } },
        )
        is Updater.State.Failed -> if (st.release != null) AlertDialog(
            onDismissRequest = { Updater.dismiss() },
            title = { Text(stringResource(R.string.m_update_failed_title)) },
            text = { Text(stringResource(R.string.m_update_failed_text, st.message)) },
            confirmButton = { TextButton(onClick = { Updater.downloadAndInstall(ctx, st.release) }) { Text(stringResource(R.string.m_retry)) } },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(st.release.page))) }
                        Updater.dismiss()
                    }) { Text(stringResource(R.string.m_open_release_page)) }
                    TextButton(onClick = { Updater.dismiss() }) { Text(stringResource(R.string.m_close)) }
                }
            },
        )
        else -> {}
    }
}
