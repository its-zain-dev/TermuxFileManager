package dev.itszain.termuxfilemanager.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.features.AgentAction
import dev.itszain.termuxfilemanager.features.WorkspaceModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(
    model: WorkspaceModel,
    settings: () -> Unit,
    setup: () -> Unit,
    terminal: (String, String) -> Unit,
    openOpenCode: () -> Unit,
    files: dev.itszain.termuxfilemanager.features.FilesModel? = null
) {
    if (AiSecureStore.settings(model.graph.context).getBoolean("agent_remote", false)) {
        RemoteAssistant(model.graph, settings)
        return
    }
    val chats by model.chats.collectAsStateWithLifecycle()
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val chatId by model.chatId.collectAsStateWithLifecycle()
    val messages by model.messages.collectAsStateWithLifecycle()
    val active by model.graph.agent.active.collectAsStateWithLifecycle()
    val pending by model.graph.agent.pending.collectAsStateWithLifecycle()
    val suggested by model.suggestedPrompt.collectAsStateWithLifecycle()
    val chat = chats.firstOrNull { it.id == chatId }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var prompt by rememberSaveable { mutableStateOf("") }
    var image by rememberSaveable { mutableStateOf("") }
    var newChat by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var planning by remember(chatId) { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showChats by remember { mutableStateOf(false) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    val sessionId by model.sessionId.collectAsStateWithLifecycle()
    val workspace = sessions.firstOrNull { it.id == chat?.sessionId } ?: sessions.firstOrNull { it.id == sessionId }
    val workdir = workspace?.workdir.orEmpty()
    val leader = chat?.let { model.graph.agent.team.leaderFor(it, chats) }
    val team = remember(leader, chats) { leader?.let { model.graph.agent.team.members(it, chats) }.orEmpty() }
    var showHistory by remember { mutableStateOf(false) }
    var historyTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val running = chatId in active
    var attachmentSheet by remember { mutableStateOf(false) }
    var broadcast by remember { mutableStateOf(false) }
    var autoConfirm by remember { mutableStateOf(false) }
    var preferredProvider by remember { mutableStateOf(AiSecureStore.getActiveProvider(context)) }
    var modelChoices by remember { mutableStateOf<List<String>?>(null) }
    var modelSearch by rememberSaveable { mutableStateOf("") }
    val providerId = chat?.provider ?: preferredProvider
    var chosenModel by remember(providerId) { mutableStateOf(AiSecureStore.getModel(context, providerId)) }
    val installedSkills = remember(chatId) {
        val arr = AgentSkillManager.loadAll(context)
        List(arr.length()) { idx ->
            val obj = arr.getJSONObject(idx)
            obj.optString("name") to obj.optString("description")
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            try {
                image = withContext(Dispatchers.IO) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
                    check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image" }
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = generateSequence(1) { it * 2 }.first { bounds.outWidth / it <= 1600 && bounds.outHeight / it <= 1600 }
                    }
                    val bitmap = context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) } ?: error("Invalid image")
                    val file = File(context.filesDir, "attachments/${UUID.randomUUID()}.jpg")
                    file.parentFile?.mkdirs()
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    bitmap.recycle()
                    file.path
                }
            } catch (error: Exception) {
                model.error.value = error.message
            }
        }
    }

    LaunchedEffect(suggested) { suggested?.let { prompt = it; model.suggestedPrompt.value = null } }

    val list = rememberLazyListState()
    val visibleMessages = remember(chatId, messages) { collapseAgentActivity(messages.filter { it.chatId == chatId && it.role !in setOf("agent_run","queued") }) }
    var scrolledChat by remember { mutableStateOf("") }
    LaunchedEffect(section, chatId, visibleMessages.lastOrNull()?.text, visibleMessages.size, historyTarget) {
        if (section != 0) return@LaunchedEffect
        val target = historyTarget
        if (target?.first == chatId) {
            val index = visibleMessages.indexOfFirst { it.id == target.second }
            if (index >= 0) {
                list.scrollToItem(index)
                scrolledChat = chatId
                historyTarget = null
            }
        } else {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (visibleMessages.isNotEmpty() && visibleMessages.first().chatId == chatId &&
                (scrolledChat != chatId || last >= visibleMessages.size - 3 || visibleMessages.size < 3)) {
                list.scrollToItem(visibleMessages.lastIndex)
                scrolledChat = chatId
            }
        }
    }

    val compactHint = stringResource(R.string.at_compact_desc)
    val slashMatches = remember(prompt, installedSkills, compactHint) {
        if (prompt.startsWith("/") && !prompt.contains(' ') && !prompt.contains('\n')) {
            val needle = prompt.removePrefix("/").lowercase()
            (listOf("compact" to compactHint, "team" to "Swarm", "plan" to "Plan", "review" to "Review", "fix" to "Fix", "undo" to "Changes") + installedSkills).filter { it.first.lowercase().contains(needle) }
        } else emptyList()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            chat?.name ?: stringResource(R.string.assistant),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 8.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (section == 1) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AssistantAgentsPanel(model, chat, team, leader, active, pending.keys) {
                    model.selectChat(it)
                    section = 0
                }
            }
        } else if (section == 2) {
            Box(Modifier.weight(1f).fillMaxWidth()) { AssistantChangesPanel(model, workdir, messages) }
        } else {
            // Chat transcript
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (visibleMessages.isEmpty()) {
                    item {
                        EmptyPane(stringResource(R.string.chat_empty), stringResource(R.string.chat_empty_body), Icons.Outlined.AutoAwesome) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val starters = listOf(
                                    R.string.starter_inspect to "Inspect the current workspace directory, list key files, and summarize the project.",
                                    R.string.starter_git to "Check Git status and recent commit history, then summarize what changed.",
                                    R.string.starter_runtimes to "Inspect installed developer runtimes and tools in Termux.",
                                    R.string.starter_todos to "Search the project for TODO or FIXME comments and summarize them."
                                )
                                starters.forEach { (labelId, text) ->
                                    OutlinedCard(
                                        onClick = { prompt = text },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = cs.primary)
                                            Text(stringResource(labelId), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(onClick = settings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings)) }
                            }
                        }
                    }
                }
                items(visibleMessages, key = { it.id }) { row ->
                    MessageBubble(
                        message = row,
                        run = { code -> terminal(workdir.ifBlank { "~/" }, code) },
                        approve = when {
                            chatId !in active -> null
                            row.role == "activity" && pending[chatId] != null -> { allowed ->
                                pending[chatId]?.id?.let { model.graph.agent.approve(chatId, allowed, it) }
                            }
                            pending[chatId]?.id == row.id -> { allowed ->
                                model.graph.agent.approve(chatId, allowed, row.id)
                            }
                            else -> null
                        }
                    )
                }
            }

            if (prompt.substringAfterLast(" ").startsWith("@") && files != null) {
                val state by files.state.collectAsStateWithLifecycle()
                val commands by model.commands.collectAsStateWithLifecycle()
                val needle = prompt.substringAfterLast("@")
                val entries = buildList {
                    add("folder" to state.path)
                    add("browser" to "Use the browser to inspect ")
                    commands.firstOrNull()?.let { last ->
                        add("terminal" to ("[Terminal output]\n" + (last.stdout + "\n" + last.stderr).takeLast(3000)))
                    }
                    team.filter { it.id != chatId }.forEach { add("agent " + it.name to ("Contact " + it.name + " via team_message ID " + it.id)) }
                    state.entries.forEach { add((if(it.directory) "folder " else "file ") + it.name to it.path) }
                }.filter { it.first.contains(needle,true) }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(entries) { (label, content) ->
                        AssistChip({ prompt = prompt.substringBeforeLast("@") + content + " " }, { Text(label) })
                    }
                }
            }
            // Slash skill autocomplete popup
            if (slashMatches.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(6.dp)) {
                        slashMatches.take(4).forEach { (name, desc) ->
                            ListItem(
                                headlineContent = { Text("/$name", fontFamily = FontFamily.Monospace, color = cs.primary) },
                                supportingContent = { Text(desc, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.clickable { if (name == "undo") { section=2; prompt="" } else prompt = "/$name " }
                            )
                        }
                    }
                }
            }

            if (image.isNotBlank()) {
                InputChip(
                    selected = true,
                    onClick = { image = "" },
                    label = { Text(stringResource(R.string.attachment_ready)) },
                    leadingIcon = { Icon(Icons.Outlined.Image, null, Modifier.size(16.dp)) },
                    trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.remove_attachment), Modifier.size(16.dp)) }
                )
            }

            // Composer bar
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.Bottom) {
                    IconButton(enabled = !running, onClick = { attachmentSheet = true }) {
                        Icon(Icons.Outlined.AttachFile, stringResource(R.string.attach_image))
                    }
                    TextField(
                        prompt, { prompt = it },
                        placeholder = { Text(stringResource(if (running) R.string.agent_steer_prompt else R.string.prompt)) },
                        maxLines = 5,
                        modifier = Modifier.weight(1f),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                    if (running) {
                        IconButton(onClick = { model.graph.agent.stop(chatId) }) {
                            Icon(Icons.Outlined.Stop, stringResource(R.string.stop), tint = cs.error)
                        }
                    }
                    FilledIconButton(
                        enabled = prompt.isNotBlank(),
                        onClick = {
                            if (prompt.trim() == "/undo") {
                                section = 2
                                prompt = ""
                            } else if (running && model.graph.agent.steer(chatId, prompt)) {
                                prompt = ""
                            } else if (!running || !model.graph.agent.isRunning(chatId)) {
                                model.send(prompt, image)
                                prompt = ""
                                image = ""
                            } else {
                                model.send(prompt)
                                prompt = ""
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, stringResource(if (running) R.string.agent_steer else R.string.send))
                    }
                }
            }
        }
        AssistantWorkspaceBar(section, { section = it }, { showChats = true }, { showOptions = true })
    }

    if (showChats) AssistantChatsSheet(chats, active, chatId, dismiss = { showChats = false },
        newChat = { showChats = false; section = 0; newChat = true },
        search = { showChats = false; showHistory = true },
        select = { id -> model.selectChat(id); showChats = false; section = 0 }
    )
    if (planning) TaskPlan(model.graph, providerId, prompt, { planning = false }) {
        model.send(it, image)
        planning = false
        prompt = ""
        image = ""
    }
    if (showOptions) ModalBottomSheet(onDismissRequest = { showOptions = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(stringResource(R.string.assistant_options), style = MaterialTheme.typography.titleLarge)
            ModePicker(model)
            EffortPicker(model.graph)
            OutlinedButton(onClick = { showOptions = false; planning = true },
                enabled = !running && prompt.isNotBlank() && providerId != "opencode") {
                Text(stringResource(R.string.task_plan))
            }
            // Provider & Session selectors
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceMenu(
                    AiProvider.byId(providerId).name,
                    AiProvider.all(),
                    { it.name },
                    { provider ->
                        if (chat != null) model.saveChat(chat.copy(provider = provider.id))
                        else { preferredProvider = provider.id; scope.launch { model.graph.settings.set("provider", provider.id) } }
                    },
                    Modifier.weight(1f)
                )
                ChoiceMenu(
                    workspace?.name ?: stringResource(R.string.session),
                    sessions,
                    { it.name },
                    { if (chat != null) model.saveChat(chat.copy(sessionId = it.id)) else model.selectSession(it.id) },
                    Modifier.weight(1f)
                )
            }

            // Model search and Auto-Execute status
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    chosenModel.ifBlank { stringResource(R.string.at_model_hint) },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        showOptions = false
                        modelSearch = ""
                        scope.launch {
                            try {
                                val found = withContext(Dispatchers.IO) { model.graph.ai.models(providerId) }
                                modelChoices = found
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                model.error.value = error.message
                            }
                        }
                    }
                ) { Icon(Icons.Outlined.Search, stringResource(R.string.search_models)) }
                val autoOn = chat?.autoExecute ?: AiSecureStore.settings(context).getBoolean("agent_auto_execute", false)
                if (autoOn) TfmStatusBadge(stringResource(R.string.auto_short), LocalTfmColors.current.warning)
            }


            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, enabled = chat != null, onClick = { showOptions = false; rename = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.regenerate)) }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) }, enabled = chat != null && chatId !in active && messages.any { it.role == "user" }, onClick = { showOptions = false; model.regenerateLast() })
            DropdownMenuItem(text = { Text(stringResource(R.string.export_chat)) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, enabled = messages.isNotEmpty(), onClick = { showOptions = false; clipboard.setText(AnnotatedString(model.exportChatMarkdown())) })
            DropdownMenuItem(text = { Text(stringResource(R.string.auto_execute)) }, leadingIcon = { Icon(Icons.Outlined.Bolt, null) }, enabled = chat != null, onClick = { showOptions = false; autoConfirm = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.chat_broadcast)) }, leadingIcon = { Icon(Icons.Outlined.Campaign, null) }, enabled = prompt.isNotBlank() && chats.isNotEmpty(), onClick = { showOptions = false; broadcast = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.clear_chat)) }, leadingIcon = { Icon(Icons.Outlined.ClearAll, null) }, enabled = chat != null && messages.isNotEmpty(), onClick = { showOptions = false; clearConfirm = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = cs.error) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = cs.error) }, enabled = chat != null, onClick = { showOptions = false; delete = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.connect_termux)) }, leadingIcon = { Icon(Icons.Outlined.Link, null) }, onClick = { showOptions = false; setup() })
            DropdownMenuItem(text = { Text(stringResource(R.string.settings)) }, leadingIcon = { Icon(Icons.Outlined.Settings, null) }, onClick = { showOptions = false; settings() })
        }
    }
    if (showHistory) ConversationSearchDialog(model, { showHistory = false }) { selectedChat, selectedMessage ->
        showHistory = false
        section = 0
        historyTarget = selectedChat to selectedMessage
        model.selectChat(selectedChat)
    }

    if (newChat) TextEntryDialog(stringResource(R.string.new_chat), label = stringResource(R.string.chat_name), dismiss = { newChat = false }) { newChat = false; model.newChat(it) }
    if (rename && chat != null) TextEntryDialog(stringResource(R.string.rename), chat.name, dismiss = { rename = false }) { rename = false; model.saveChat(chat.copy(name = it)) }
    if (delete && chat != null) ConfirmDialog(stringResource(R.string.delete), stringResource(R.string.chat_delete_confirm), { delete = false }, destructive = true) { delete = false; model.deleteChat(chat.id) }
    if (clearConfirm && chat != null) ConfirmDialog(stringResource(R.string.clear_chat), stringResource(R.string.clear_chat_confirm), { clearConfirm = false }, destructive = true) { clearConfirm = false; model.clearChat(chat.id) }
    if (autoConfirm && chat != null) ConfirmDialog(stringResource(R.string.auto_execute), stringResource(R.string.auto_execute_body), { autoConfirm = false }) {
        val enabled = chat.autoExecute ?: AiSecureStore.settings(context).getBoolean("agent_auto_execute", false)
        model.saveChat(chat.copy(autoExecute = !enabled))
        autoConfirm = false
    }
    if (broadcast) ConfirmDialog(stringResource(R.string.chat_broadcast), stringResource(R.string.chat_broadcast_notice), { broadcast = false }) { model.broadcastPrompt(prompt); prompt = ""; broadcast = false }

    modelChoices?.let { choices ->
        val filtered = remember(choices, modelSearch) {
            choices.filter {
                modelSearch.isBlank() ||
                    it.contains(modelSearch, ignoreCase = true) ||
                    (model.graph.ai.modelNames[it]?.contains(modelSearch, ignoreCase = true) == true)
            }
        }
        AlertDialog(
            onDismissRequest = { modelChoices = null },
            title = { Text(stringResource(R.string.search_models)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text(stringResource(R.string.search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (filtered.isEmpty()) {
                        Text(stringResource(R.string.no_models_found), color = cs.onSurfaceVariant)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(filtered, key = { it }) { choice ->
                                TextButton(
                                    onClick = {
                                        chosenModel = choice
                                        modelChoices = null
                                        scope.launch { model.graph.settings.set("model_$providerId", choice) }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        model.graph.ai.modelNames[choice]?.let { "$it  ·  $choice" } ?: choice,
                                        modifier = Modifier.fillMaxWidth(),
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { modelChoices = null }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    if (attachmentSheet) {
        ModalBottomSheet(onDismissRequest = { attachmentSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.attach_image), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onClick = { attachmentSheet = false; imagePicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.attach_image))
                }
                Text(stringResource(R.string.screen_capture_help), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                OutlinedButton(onClick = { attachmentSheet = false; context.startActivity(Intent(context, ScreenCaptureActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Screenshot, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.attach_screenshot))
                }
                OutlinedButton(
                    onClick = { val path = AiSecureStore.lastScreenshot(context); if (File(path).isFile) { image = path; attachmentSheet = false } },
                    enabled = AiSecureStore.lastScreenshot(context).isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.attach_last_capture)) }
                TextButton(
                    onClick = { context.startService(Intent(context, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP)); attachmentSheet = false },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.stop_capture)) }
            }
        }
    }
}

/**
 * Converts the internal assistant/tool event stream into one activity row per user turn.
 * Tool execution records remain persisted for export/debugging, but are presented together.
 */
private fun collapseAgentActivity(messages: List<MessageRecord>): List<MessageRecord> {
    val result = mutableListOf<MessageRecord>()
    var first: MessageRecord? = null
    val thinking = StringBuilder()
    val tools = linkedMapOf<String, JSONObject>()
    var streaming = false
    var sequence = 0

    fun begin(message: MessageRecord) {
        if (first == null) first = message
    }

    fun appendThinking(value: String) {
        if (value.isBlank()) return
        if (thinking.isNotEmpty()) thinking.append('\n').append('\n')
        thinking.append(value.trim())
    }

    fun entryKey(callId: String, name: String): String =
        callId.takeIf { it.isNotBlank() } ?: "legacy-${name}-${sequence++}"

    fun call(name: String, callId: String, arguments: String): JSONObject {
        val key = entryKey(callId, name)
        return tools.getOrPut(key) {
            JSONObject()
                .put("call_id", callId)
                .put("name", name.ifBlank { "tool" })
                .put("arguments", arguments)
                .put("status", "queued")
                .put("elapsed_ms", 0)
                .put("output", "")
        }
    }

    fun ingestResponseOutput(meta: JSONObject) {
        val output = meta.optJSONArray("response_output") ?: return
        for (index in 0 until output.length()) {
            val item = output.optJSONObject(index) ?: continue
            if (item.optString("type") != "function_call") continue
            call(
                item.optString("name"),
                item.optString("call_id"),
                item.optString("arguments", "{}")
            )
        }
    }

    fun flush() {
        val head = first
        if (head != null && (thinking.isNotBlank() || tools.isNotEmpty())) {
            val metadata = JSONObject()
                .put("activity_items", JSONArray(tools.values.toList()))
                .put("tool_count", tools.size)
            result += MessageRecord(
                id = "activity-${head.id}",
                chatId = head.chatId,
                role = "activity",
                text = "",
                time = head.time,
                thinking = thinking.toString(),
                status = if (streaming) "streaming" else "complete",
                metadata = metadata.toString()
            )
        }
        first = null
        thinking.setLength(0)
        tools.clear()
        streaming = false
        sequence = 0
    }

    messages.forEach { message ->
        when (message.role) {
            "user", "team_message" -> {
                flush()
                result += message
            }
            "agent_control" -> Unit
            "assistant" -> {
                val meta = runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
                val internal = meta.optBoolean("tool_request") ||
                    meta.has("response_output")
                if (message.thinking.isNotBlank() || internal) {
                    begin(message)
                    appendThinking(message.thinking)
                    ingestResponseOutput(meta)
                    if (message.status == "streaming") streaming = true
                }
                if (message.text.isNotBlank() && !meta.optBoolean("tool_request")) {
                    flush()
                    result += message.copy(thinking = "")
                }
            }
            "tool_call" -> {
                begin(message)
                val meta = runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
                val action = runCatching { JSONObject(message.text) }.getOrDefault(JSONObject())
                val name = meta.optString("tool_name", action.optString("tool"))
                val item = call(name, meta.optString("call_id"), message.text)
                item.put("record_id", message.id)
                    .put("review_preview", meta.optString("review_preview"))
                    .put("status", meta.optString("tool_status", message.status))
                item.put("elapsed_ms", meta.optLong("elapsed_ms", 0L))
            }
            "tool_output" -> {
                begin(message)
                val meta = runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
                val id = meta.optString("call_id")
                val name = meta.optString("tool_name", "tool")
                val item = tools[id.takeIf { it.isNotBlank() } ?: "legacy-output-${sequence++}"]
                    ?: call(name, id, "")
                item.put("output", message.text)
                    .put("status", meta.optString("tool_status", if (message.text.contains("\"ok\":false")) "failed" else "complete"))
                    .put("elapsed_ms", meta.optLong("elapsed_ms", 0L))
            }
            else -> {
                flush()
                result += message
            }
        }
    }
    flush()
    return result
}

@Composable
private fun AgentActivityBubble(message: MessageRecord, approve: ((Boolean) -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val metadata = remember(message.id, message.metadata) {
        runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
    }
    val tools = remember(message.id, message.metadata) {
        val array = metadata.optJSONArray("activity_items") ?: JSONArray()
        List(array.length()) { array.optJSONObject(it) ?: JSONObject() }
    }
    val groups = remember(tools) { tools.groupBy { it.optString("name", "tool") }.toSortedMap() }
    var expanded by remember(message.id) { mutableStateOf(false) }
    var thinkingExpanded by remember(message.id) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tools.isNotEmpty()) Surface(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainerHigh
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(17.dp), tint = cs.primary)
                    Text(
                        stringResource(R.string.tools_used_count, tools.size),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (message.status == "streaming") {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    }
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(17.dp))
                }
            }
            if (groups.isNotEmpty()) {
                Text(
                    groups.entries.joinToString("  ·  ") { "${it.value.size} × ${it.key}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val awaiting = tools.firstOrNull { it.optString("status") == "awaiting_approval" }
            if (awaiting != null && approve != null) {
                val preview = awaiting.optString("review_preview")
                if (preview.isNotBlank()) {
                    Text(awaiting.optString("name"), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                        TfmCodeBlock(preview, copy = true)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { approve(true) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.approve))
                    }
                    OutlinedButton(onClick = { approve(false) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.decline))
                    }
                }
            }
            tools.filter { it.optString("name") == "generate_image" }.forEach { entry ->
                val path = runCatching { JSONObject(entry.optString("output")).optString("preview") }.getOrDefault("")
                val bitmap = remember(path) { if (path.isBlank()) null else BitmapFactory.decodeFile(path) }
                if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 360.dp))
            }
            if (expanded) {
                groups.forEach { (name, entries) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${name}  ·  ${entries.size}", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                        entries.forEach { entry ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            entry.optString("status", "complete"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (entry.optString("status") in setOf("failed", "declined")) cs.error else cs.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "${entry.optLong("elapsed_ms")} ms",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    val arguments = entry.optString("arguments")
                                    if (arguments.isNotBlank()) {
                                        Text(arguments, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    }
                                    val output = entry.optString("output")
                                    val diff = runCatching { JSONObject(output).optString("diff") }.getOrDefault("")
                                    if (diff.isNotBlank()) {
                                        Box(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { TfmDiffView(diff) }
                                    } else if (output.isNotBlank()) {
                                        Text(output, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (message.thinking.isNotBlank()) {
                Surface(
                    onClick = { thinkingExpanded = !thinkingExpanded },
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerHigh
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(Icons.Outlined.Psychology, null, Modifier.size(16.dp), tint = cs.primary)
                        Text(stringResource(R.string.thinking), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        Icon(if (thinkingExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(16.dp))
                    }
                }
                if (thinkingExpanded) {
                    Text(message.thinking, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: MessageRecord, run: (String) -> Unit, approve: ((Boolean) -> Unit)? = null) {
    val user = message.role == "user" || message.role == "team_message"
    val label = remember(message.metadata) {
        runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
    }
    val clipboard = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    var expanded by remember(message.id) { mutableStateOf(false) }
    var thinking by remember(message.id) { mutableStateOf(false) }
    val retryInfo = remember(message.id, message.metadata) {
        val meta = runCatching { JSONObject(message.metadata) }.getOrDefault(JSONObject())
        Triple(meta.optInt("retry_delay_seconds"), meta.optInt("retry_attempt"), meta.optInt("retry_max"))
    }

    if (message.role == "agent_control") return
    if (message.role == "activity") {
        AgentActivityBubble(message, approve)
        return
    }
    if (message.role == "tool_call" || message.role == "tool_output") return

    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (user) cs.primaryContainer else cs.surfaceContainer,
            shape = RoundedCornerShape(
                topStart = 20.dp, topEnd = 20.dp,
                bottomStart = if (user) 20.dp else 6.dp,
                bottomEnd = if (user) 6.dp else 20.dp
            ),
            border = BorderStroke(1.dp, if (user) cs.primary.copy(alpha = 0.25f) else cs.outlineVariant),
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(if (user) 0.88f else 1f)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (message.role == "team_message") {
                    Text(stringResource(R.string.agent_from_teammate, label.optString("sender")), style = MaterialTheme.typography.labelSmall)
                } else if (user && label.optBoolean("steering")) {
                    Text(stringResource(R.string.agent_steer), style = MaterialTheme.typography.labelSmall)
                }
                when (message.role) {
                    "summary" -> {
                        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.compacted)) }
                        if (expanded) TfmMarkdownView(message.text, null)
                    }
                    "status" -> Text(errorText(message.text), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    "error" -> ErrorNotice(message.text)
                    "terminal" -> {
                        TextButton(onClick = { expanded = !expanded }) {
                            Icon(Icons.Outlined.Terminal, null); Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.tool_output))
                            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        }
                        if (expanded) CodeText(message.text, copy = true, ansi = true)
                    }
                    else -> {
                        if (message.thinking.isNotBlank()) {
                            Surface(
                                onClick = { thinking = !thinking },
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerHigh
                            ) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Outlined.Psychology, null, Modifier.size(16.dp), tint = cs.primary)
                                    Text(stringResource(R.string.thinking), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                    Icon(if (thinking) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(16.dp))
                                }
                            }
                            if (thinking) {
                                Text(message.thinking, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        if (message.status == "invalid") {
                            Text(stringResource(R.string.at_invalid), color = cs.error)
                            return@Column
                        }
                        val action = if (user) null else AgentAction.parse(message.text)
                        if (action != null) {
                            Text(action.value("message").ifBlank { action.value("reason").ifBlank { action.tool } })
                            if (action.value("command").isNotBlank()) {
                                Box(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                                    TfmCodeBlock(action.value("command"), language = "bash", copy = true)
                                }
                            }
                        } else {
                            TfmMarkdownView(message.text, if (user) null else run)
                        }
                        if (message.status == "streaming") {
                            if (retryInfo.second > 0) {
                                Text(
                                    stringResource(R.string.provider_retrying, retryInfo.first, retryInfo.second, retryInfo.third),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(Modifier.width(80.dp))
                        }
                        if (message.status == "failed") {
                            Text(stringResource(R.string.failed), style = MaterialTheme.typography.labelSmall, color = cs.error)
                        }
                        if (message.status == "interrupted") {
                            Text(stringResource(R.string.interrupted), style = MaterialTheme.typography.labelSmall, color = cs.error)
                        }
                        if (!user && message.status == "complete" && message.text.isNotBlank()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                IconButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy), Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
