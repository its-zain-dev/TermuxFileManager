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
import dev.itszain.termuxfilemanager.features.AgentPaths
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
    files: dev.itszain.termuxfilemanager.features.FilesModel? = null,
    focus: Boolean = false,
    openFile: ((String) -> Unit)? = null
) {
    if (model.graph.remote || AiSecureStore.settings(model.graph.context).getBoolean("agent_remote", false)) {
        RemoteAssistant(model.graph, settings, openFile, focus, model.suggestedPrompt)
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

    val drafts = model.graph.prefs
    var prompt by remember(chatId) { mutableStateOf(drafts.getString("draft:$chatId", "").orEmpty()) }
    var image by remember(chatId) { mutableStateOf(drafts.getString("attachments:$chatId", "").orEmpty()) }
    LaunchedEffect(chatId,prompt,image) {
        drafts.edit().putString("draft:$chatId",prompt).putString("attachments:$chatId",image).apply()
    }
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

    fun attach(uris: List<android.net.Uri>) {
        scope.launch {
            for (uri in uris.take((6 - image.lines().count(String::isNotEmpty)).coerceAtLeast(0))) {
            try {
                val path = withContext(Dispatchers.IO) {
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
                image = listOf(image,path).filter(String::isNotEmpty).joinToString("\n")
            } catch (error: Exception) {
                model.error.value = error.message
            }
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents(),::attach)
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use {
                        val buf = CharArray(65537)
                        var size = 0
                        while (size < buf.size) {
                            val n = it.read(buf, size, buf.size-size)
                            if (n < 0) break
                            size += n
                        }
                        require(size < buf.size) { "64 KiB" }
                        String(buf,0,size)
                    }
                }
                prompt += "\n\n" + text
            } catch (e: Exception) { model.error.value = e.message }
        }
    }

    LaunchedEffect(suggested) { suggested?.let { prompt = it; model.suggestedPrompt.value = null } }

    LaunchedEffect(focus) { if (focus) section = 0 }

    val compactHint = stringResource(R.string.at_compact_desc)
    val slashMatches = remember(prompt, installedSkills, compactHint) {
        if (prompt.startsWith("/") && !prompt.contains(' ') && !prompt.contains('\n')) {
            val needle = prompt.removePrefix("/").lowercase()
            (listOf("compact" to compactHint, "team" to "Swarm", "plan" to "Plan", "review" to "Review", "fix" to "Fix", "undo" to "Changes") + installedSkills).filter { it.first.lowercase().contains(needle) }
        } else emptyList()
    }

    Column(Modifier.widthIn(max=820.dp).fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!focus) Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ showChats = true }) { Icon(Icons.Outlined.History,stringResource(R.string.assistant_conversations)) }
            Column(Modifier.weight(1f).clickable { showOptions = true }) {
                Text(chat?.name ?: stringResource(R.string.assistant), style=MaterialTheme.typography.titleSmall, maxLines=1,
                    overflow=TextOverflow.Ellipsis)
                Text(chosenModel.ifBlank { AiProvider.byId(providerId).name },style=MaterialTheme.typography.labelSmall,
                    maxLines=1,overflow=TextOverflow.Ellipsis,color=cs.onSurfaceVariant)
            }
            IconButton({ section = if (section == 1) 0 else 1 }) {
                Icon(if (section==1) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Groups,stringResource(R.string.assistant_agents))
            }
            IconButton({ section = if (section == 2) 0 else 2 }) {
                Icon(if (section==2) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Difference,stringResource(R.string.assistant_changes))
            }
            IconButton({ showOptions = true }) { Icon(Icons.Outlined.Tune,stringResource(R.string.assistant_options)) }
        }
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
            Conversation(chatId, messages, running, { prompt = it }, openFile,
                approve = { id, allow ->
                    if (pending[chatId]?.id == id) model.graph.agent.approve(chatId, allow, id)
                },
                regenerate = model::regenerateLast, run = { terminal(workdir.ifBlank { "~/" }, it) },
                find = historyTarget?.takeIf { it.first == chatId }?.second, found = { historyTarget = null })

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

            if (image.isNotBlank()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(image.lines()) { path ->
                    Box(Modifier.size(88.dp)) {
                        ChatImage(path,stringResource(R.string.attachment_ready),true)
                        FilledTonalIconButton({ image = image.lines().minus(path).joinToString("\n") },
                            Modifier.size(28.dp).align(Alignment.TopEnd)) {
                            Icon(Icons.Outlined.Close,stringResource(R.string.remove_attachment))
                        }
                    }
                }
            }

            // Composer bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.Bottom) {
                    IconButton(onClick = { attachmentSheet = true }) {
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
                        enabled = prompt.isNotBlank() && (!running || image.isBlank()),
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
            }
            ApprovalEditor(model.graph, AgentPaths.sessionWorkdir(workdir))

            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, enabled = chat != null, onClick = { showOptions = false; rename = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.regenerate)) }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) }, enabled = chat != null && chatId !in active && messages.any { it.role == "user" }, onClick = { showOptions = false; model.regenerateLast() })
            DropdownMenuItem(text = { Text(stringResource(R.string.export_chat)) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, enabled = messages.isNotEmpty(), onClick = { showOptions = false; clipboard.setText(AnnotatedString(model.exportChatMarkdown())) })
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
                TextButton({ prompt += " @"; attachmentSheet = false }) { Text(tr("Workspace context","ملف أو مجلد من المشروع")) }
                TextButton({ filePicker.launch("text/*"); attachmentSheet = false }) { Text(tr("Attach text or code","إرفاق نص أو كود")) }
                TextButton({ attachmentSheet=false; showOptions=true }) { Text(stringResource(R.string.assistant_options)) }
                if (running && prompt.isNotBlank()) TextButton({
                    model.graph.queue.schedule(chatId,prompt,0,false)
                    prompt=""
                    attachmentSheet=false
                }) { Text(tr("Send when finished","إرسال بعد انتهاء المهمة")) }
                if (!running) {
                    val paste = (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    TextButton({
                        paste.primaryClip?.getItemAt(0)?.uri?.let { attach(listOf(it)) }
                        attachmentSheet=false
                    }, enabled = paste.primaryClipDescription?.hasMimeType("image/*") == true) { Text(tr("Paste image","لصق صورة")) }
                }
                if (!running) FilledTonalButton(onClick = { attachmentSheet = false; imagePicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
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
