package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.CliTool
import dev.itszain.termuxfilemanager.data.TerminalChoice
import dev.itszain.termuxfilemanager.features.AgentAction
import dev.itszain.termuxfilemanager.features.WorkspaceModel
import kotlinx.coroutines.launch

@Composable
fun TerminalScreen(
    model: WorkspaceModel,
    incomingPath: String,
    incomingCommand: String,
    askAi: (String) -> Unit = {},
    consumed: () -> Unit
) {
    if (model.graph.remote) {
        SshTerminal(model,incomingPath,incomingCommand,askAi,consumed)
        return
    }
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val activeId by model.sessionId.collectAsStateWithLifecycle()
    val commands by model.commands.collectAsStateWithLifecycle()
    val snippets by model.snippets.collectAsStateWithLifecycle()
    val prefs by model.settings.collectAsStateWithLifecycle()
    val current = sessions.firstOrNull { it.id == activeId }
    val clipboard = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val primary = prefs.primaryTerminal
    val builtinHome = model.graph.builtin.home.absolutePath

    var command by rememberSaveable { mutableStateOf("") }
    var directory by rememberSaveable { mutableStateOf("~/") }
    var newSession by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var historyDialog by remember { mutableStateOf(false) }
    var addSnippetDialog by remember { mutableStateOf(false) }
    var manageSnippetsDialog by remember { mutableStateOf(false) }
    var interactive by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var broadcast by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var exportedNote by remember { mutableStateOf(false) }

    LaunchedEffect(current?.id, current?.workdir) { directory = current?.workdir ?: "~/" }
    LaunchedEffect(incomingPath, incomingCommand) {
        if (incomingPath.isNotBlank() || incomingCommand.isNotBlank()) {
            directory = incomingPath.ifBlank { "~/" }
            command = incomingCommand
            if (command.isNotBlank()) confirm = true
            consumed()
        }
    }

    fun requestRun(cmd: String, runInteractive: Boolean = interactive) {
        if (cmd.isBlank()) return
        val foreground = runInteractive || (primary == TerminalChoice.TERMUX && CliTool.matches(cmd))
        val dangerous = AgentAction("run_shell", org.json.JSONObject().put("command", cmd).toString()).unsafe()
        if (prefs.terminalConfirmRun || dangerous) {
            command = cmd
            interactive = foreground
            confirm = true
        } else {
            model.runCommand(cmd, directory, interactive = foreground)
            if (cmd == command) command = ""
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Session pill bar
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                sessions.forEach { session ->
                    FilterChip(
                        selected = session.id == activeId,
                        onClick = { model.selectSession(session.id) },
                        label = { Text(session.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp)) }
                    )
                }
            }
            IconButton(onClick = { newSession = true }) { Icon(Icons.Outlined.Add, stringResource(R.string.new_session)) }
            Box {
                IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { more = false; rename = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.command_history)) }, leadingIcon = { Icon(Icons.Outlined.History, null) }, onClick = { more = false; historyDialog = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.manage_snippets)) }, leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) }, onClick = { more = false; manageSnippetsDialog = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.export_log)) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = {
                        more = false
                        clipboard.setText(AnnotatedString(model.exportSessionLog()))
                        exportedNote = true
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.broadcast)) }, leadingIcon = { Icon(Icons.Outlined.Campaign, null) }, enabled = command.isNotBlank(), onClick = { more = false; broadcast = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.clear_history)) }, leadingIcon = { Icon(Icons.Outlined.ClearAll, null) }, onClick = { more = false; clearConfirm = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = cs.error) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = cs.error) }, enabled = sessions.size > 1, onClick = { more = false; delete = true })
                }
            }
        }

        // Terminal switcher: built-in Linux or Termux
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = primary == TerminalChoice.BUILTIN,
                onClick = { scope.launch { model.graph.settings.set(TerminalChoice.KEY_PRIMARY, TerminalChoice.BUILTIN) } },
                label = { Text(stringResource(R.string.terminal_builtin)) },
                leadingIcon = { Icon(Icons.Outlined.Bolt, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = primary == TerminalChoice.TERMUX,
                onClick = { scope.launch { model.graph.settings.set(TerminalChoice.KEY_PRIMARY, TerminalChoice.TERMUX) } },
                label = { Text(stringResource(R.string.terminal_termux)) },
                leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp)) }
            )
            val agentName = stringResource(
                when (prefs.agentTerminal) {
                    TerminalChoice.TERMUX -> R.string.terminal_termux
                    TerminalChoice.BUILTIN -> R.string.terminal_builtin
                    else -> if (primary == TerminalChoice.TERMUX) R.string.terminal_termux else R.string.terminal_builtin
                }
            )
            Text(
                stringResource(R.string.agent_uses_terminal, agentName),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (primary == TerminalChoice.BUILTIN) {
            Text(
                stringResource(R.string.terminal_builtin_home, builtinHome),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Working directory + Open shell button
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                directory, { directory = it },
                singleLine = true,
                label = { Text(stringResource(R.string.working_directory)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
                trailingIcon = {
                    IconButton(onClick = { current?.let { model.saveSession(it.copy(workdir = directory.ifBlank { "~/" })) } }) {
                        Icon(Icons.Outlined.Save, stringResource(R.string.save))
                    }
                }
            )
            FilledTonalIconButton(
                onClick = {
                    val builtinCommand = if (model.graph.builtin.hasBundledBash) "bash" else "sh"
                    model.runCommand(if (primary == TerminalChoice.BUILTIN) builtinCommand else "bash -l", directory, interactive = true, label = "Interactive Shell")
                },
                modifier = Modifier.size(50.dp)
            ) {
                Icon(Icons.Outlined.OpenInNew, stringResource(R.string.open_terminal))
            }
        }

        // Quick command snippets strip
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            items(CliTool.entries, key = { "cli-${it.name}" }) { tool ->
                Launcher(model, directory, tool)
            }
            items(snippets, key = { it.id }) { snippet ->
                AssistChip(
                    onClick = {
                        if (snippet.interactive) requestRun(snippet.command, true)
                        else command = snippet.command
                    },
                    label = { Text(snippet.label, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = { Icon(if (snippet.interactive) Icons.Outlined.OpenInNew else Icons.Outlined.Bolt, null, Modifier.size(15.dp)) }
                )
            }
            item(key = "add-snippet") {
                AssistChip(
                    onClick = { addSnippetDialog = true },
                    label = { Text(stringResource(R.string.add_snippet)) },
                    leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(15.dp)) }
                )
            }
        }

        if (exportedNote) {
            Surface(color = LocalTfmColors.current.successContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.copied), color = LocalTfmColors.current.success, modifier = Modifier.weight(1f))
                    IconButton(onClick = { exportedNote = false }, modifier = Modifier.size(24.dp)) { Icon(Icons.Outlined.Close, null, Modifier.size(16.dp)) }
                }
            }
        }

        // Output timeline
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            items(commands, key = { it.id }) { cmd ->
                CommandCard(
                    command = cmd,
                    onRerun = { requestRun(cmd.command, false) },
                    onEdit = { command = cmd.command; directory = cmd.workdir },
                    onAskAi = {
                        val output = listOf(cmd.stdout, cmd.stderr).filter { it.isNotBlank() }.joinToString("\n").take(3000)
                        askAi("Help me analyze or fix this Termux command in ${cmd.workdir}:\n```bash\n${cmd.command}\n```\nExit code: ${cmd.exitCode}\nOutput:\n```\n${AnsiParser.strip(output)}\n```")
                    }
                )
            }
            if (current?.output?.isNotBlank() == true) item { CodeText(current.output, copy = true, ansi = true) }
            if (commands.isEmpty() && current?.output.isNullOrBlank()) {
                item { EmptyPane(stringResource(R.string.session_empty), stringResource(R.string.session_empty_body), Icons.Outlined.Terminal) }
            }
        }

        // Command composer
        Surface(shape = RoundedCornerShape(18.dp), color = cs.surfaceContainer, border = BorderStroke(1.dp, cs.outlineVariant)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val suggestions = remember(commands,command) {
                    if (command.isBlank()) emptyList() else commands.map { it.command }
                        .filter { it.startsWith(command) && it != command }.distinct().take(4)
                }
                if (suggestions.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    suggestions.forEach { value ->
                        SuggestionChip({ command = value }, { Text(value.take(70),maxLines=1) })
                    }
                }
                OutlinedTextField(
                    command, { command = it },
                    label = { Text(stringResource(R.string.command)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    minLines = 2, maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(interactive, { interactive = it })
                    Text(
                        stringResource(if (primary == TerminalChoice.BUILTIN) R.string.run_interactive_builtin else R.string.run_interactive),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = { historyDialog = true }, enabled = commands.isNotEmpty()) {
                        Icon(Icons.Outlined.History, stringResource(R.string.command_history))
                    }
                    Button(enabled = command.isNotBlank(), onClick = { requestRun(command, interactive) }, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.run))
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }

    if (confirm || broadcast) CommandConfirmation(command, directory, broadcast, builtin = primary == TerminalChoice.BUILTIN, dismiss = { confirm = false; broadcast = false }) {
        if (broadcast) model.broadcast(command, interactive) else model.runCommand(command, directory, interactive = interactive)
        confirm = false; broadcast = false; command = ""
    }
    if (newSession) TextEntryDialog(stringResource(R.string.new_session), label = stringResource(R.string.session_name), dismiss = { newSession = false }) { newSession = false; model.newSession(it, directory) }
    if (rename && current != null) TextEntryDialog(stringResource(R.string.rename), current.name, dismiss = { rename = false }) { rename = false; model.saveSession(current.copy(name = it)) }
    if (delete && current != null) ConfirmDialog(stringResource(R.string.delete), stringResource(R.string.delete_session_confirm), { delete = false }, destructive = true) { delete = false; model.deleteSession(current.id) }
    if (clearConfirm && current != null) ConfirmDialog(stringResource(R.string.clear_history), stringResource(R.string.clear_history_confirm), { clearConfirm = false }, destructive = true) { clearConfirm = false; model.clearSessionHistory(current.id) }

    if (historyDialog) {
        var search by remember { mutableStateOf("") }
        val unique = remember(commands, search) {
            commands.map { it.command }.distinct().filter { search.isBlank() || it.contains(search, true) }
        }
        AlertDialog(
            onDismissRequest = { historyDialog = false },
            title = { Text(stringResource(R.string.command_history)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(search, { search = it }, placeholder = { Text(stringResource(R.string.search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(unique) { past ->
                            Surface(
                                onClick = { command = past; historyDialog = false },
                                shape = RoundedCornerShape(10.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(past, Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyDialog = false }) { Text(stringResource(R.string.close)) } }
        )
    }

    if (addSnippetDialog) {
        var label by remember { mutableStateOf("") }
        var cmd by remember { mutableStateOf(command) }
        var isInteractive by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { addSnippetDialog = false },
            title = { Text(stringResource(R.string.add_snippet)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(cmd, { cmd = it }, label = { Text(stringResource(R.string.command)) }, minLines = 2, maxLines = 4, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(isInteractive, { isInteractive = it })
                        Text(stringResource(R.string.run_interactive), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(enabled = cmd.isNotBlank(), onClick = {
                    model.addSnippet(label.trim(), cmd.trim(), isInteractive)
                    addSnippetDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { addSnippetDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (manageSnippetsDialog) {
        AlertDialog(
            onDismissRequest = { manageSnippetsDialog = false },
            title = { Text(stringResource(R.string.manage_snippets)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(snippets, key = { it.id }) { s ->
                        ListItem(
                            headlineContent = { Text(s.label) },
                            supportingContent = { Text(s.command, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = { IconButton(onClick = { model.deleteSnippet(s.id) }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete)) } }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { manageSnippetsDialog = false }) { Text(stringResource(R.string.close)) } }
        )
    }
}

@Composable
fun CommandConfirmation(command: String, path: String, broadcast: Boolean = false, builtin: Boolean = false, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.review_command)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(when {
                    broadcast -> R.string.broadcast_notice
                    builtin -> R.string.command_notice_builtin
                    else -> R.string.command_notice
                }))
                Text(path, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                Box(Modifier.heightIn(max = 300.dp)) {
                    LazyColumn { item { TfmCodeBlock(command, language = "bash", copy = true) } }
                }
            }
        },
        confirmButton = { Button(onClick = confirm) { Text(stringResource(R.string.approve)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
@Composable
private fun SshTerminal(model: WorkspaceModel, incomingPath: String, incomingCommand: String,
                        askAi: (String) -> Unit, consumed: () -> Unit, tool: CliTool? = null) {
    val graph = model.graph
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val id by model.sessionId.collectAsStateWithLifecycle()
    val current = sessions.firstOrNull { it.id == id } ?: return
    val consoleId = if (tool == null) id else "$id:${tool.executable}"
    val console = remember(graph, consoleId) { graph.terminals.getOrPut(consoleId) { SshConsole(graph, consoleId) } }
    val terminal = console.terminal
    val online by terminal.connected.collectAsStateWithLifecycle()
    val failure by terminal.failure.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var create by remember { mutableStateOf(false) }
    var delete by remember(id) { mutableStateOf(false) }
    var command by rememberSaveable(id) { mutableStateOf("") }
    var composer by rememberSaveable(id) { mutableStateOf(false) }

    var copying by remember(console) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(copying) { copying = false }
    DisposableEffect(console, copying) {
        if (copying) console.copyMode(true)
        onDispose { if (copying) console.copyMode(false) }
    }
    LaunchedEffect(console) {
        if (tool == null) console.start(incomingPath.ifBlank { current.workdir }, model.takeLaunch(id))
    }
    LaunchedEffect(id, incomingPath, incomingCommand) {
        if (incomingCommand.isNotBlank() || incomingPath.isNotBlank()) {
            val cd = if (incomingPath.isNotBlank()) "cd " + dev.itszain.termuxfilemanager.features.shellPath(incomingPath) else ""
            command = listOf(cd, incomingCommand).filter(String::isNotBlank).joinToString(" && ")
            composer = true
            consumed()
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        if (tool != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tool.title, Modifier.weight(1f))
            if (online) TextButton({ terminal.close() }) { Text(stringResource(R.string.stop)) }
            else Launcher(model, current.workdir, tool, tab = true) { command ->
                scope.launch { console.start(current.workdir, command, keepShell = false) }
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            ChoiceMenu(current.name, sessions, { it.name }, { model.selectSession(it.id) }, Modifier.weight(1f))
            IconButton({ create = true }) { Icon(Icons.Outlined.Add, tr("Session", "جلسة")) }
            IconButton({
                if (online) terminal.close() else {
                    graph.ssh?.paused = false
                    scope.launch { console.start(current.workdir) }
                }
            }) {
                Icon(if (online) Icons.Outlined.LinkOff else Icons.Outlined.Refresh, tr("Connection", "الاتصال"))
            }
            IconButton({ console.snapshot(askAi) }, enabled = online) {
                Icon(Icons.Outlined.AutoAwesome, stringResource(R.string.assistant))
            }
            if (sessions.size > 1) IconButton({ delete = true }) {
                Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete))
            }
        }
        if (failure.isNotEmpty()) ErrorNotice(failure)
        if (!composer && tool == null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tool in CliTool.entries) Launcher(model, current.workdir, tool)
        }
        if (tool != null && !online) {
            Text(current.workdir, fontFamily = FontFamily.Monospace)
            Text(tr("Choose Run or install to start a session on this server.",
                "اختر تشغيل أو تثبيت لبدء جلسة على هذا السيرفر."))
        }
        console.Display(Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ copying = !copying }) {
                Icon(if (copying) Icons.Outlined.Close else Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                Text(if (copying) tr("Done", "تم") else tr("Copy & links", "نسخ وروابط"))
            }
            if (copying) {
                TextButton({
                    console.snapshot({ clipboard.setText(AnnotatedString(it)) }, copyPanel = true)
                }) { Text(tr("Copy all", "نسخ الكل")) }
                Text(tr("Hold to select. Tap a link to open.", "اضغط مطوّلًا للتحديد أو المس رابطًا لفتحه."))
            } else {
                IconButton({ console.keyboard() }, enabled = online) {
                    Icon(Icons.Outlined.Keyboard, tr("Keyboard", "لوحة المفاتيح"))
                }
                IconButton({ composer = !composer }) { Icon(Icons.Outlined.Edit, stringResource(R.string.command)) }
                IconButton({ clipboard.getText()?.let { console.paste(it.text) } }, enabled = online) {
                    Icon(Icons.Outlined.ContentPaste, tr("Paste", "لصق"))
                }
                for ((label, key) in listOf("Esc" to "Escape", "Tab" to "Tab", "←" to "ArrowLeft",
                    "↑" to "ArrowUp", "↓" to "ArrowDown", "→" to "ArrowRight", "↵" to "Enter", "⌫" to "Backspace")) {
                    TextButton({ console.keyPress(key) }, enabled = online, modifier = Modifier.width(48.dp)) { Text(label) }
                }
                for ((label, value) in listOf("Ctrl C" to "\u0003", "Ctrl D" to "\u0004", "Ctrl Z" to "\u001a")) {
                    TextButton({ terminal.send(value) }, enabled = online) { Text(label) }
                }
            }
        }
        if (composer && !copying) Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(command, { command = it }, Modifier.weight(1f), maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace,
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr), placeholder = { Text("SSH") })
            FilledIconButton({
                terminal.send(command + "\r")
                command = ""
                composer = false
                console.keyboard()
            }, enabled = online) {
                Icon(Icons.Outlined.KeyboardReturn, stringResource(R.string.run))
            }
        }
    }
    if (create) TextEntryDialog(tr("Session","جلسة"), dismiss = { create = false }) {
        model.newSession(it, graph.workspace.directory)
        create = false
    }
    if (delete) ConfirmDialog(stringResource(R.string.delete), stringResource(R.string.delete_session_confirm),
        { delete = false }, destructive = true) {
        delete = false
        model.deleteSession(id)
    }
}

@Composable
internal fun ToolTab(model: WorkspaceModel, tab: String) {
    val tool = CliTool.entries.single { it.name.equals(tab, ignoreCase = true) }
    val graph = model.graph
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val id by model.sessionId.collectAsStateWithLifecycle()
    val directory = sessions.firstOrNull { it.id == id }?.workdir ?: graph.workspace.directory
    if (graph.remote) {
        SshTerminal(model, "", "", { model.suggestedPrompt.value = it }, {}, tool)
    } else {
        Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text(tool.title, style = MaterialTheme.typography.headlineSmall)
            Text("Termux · $directory")
            Launcher(model, directory, tool, tab = true)
        }
    }
}

@Composable
private fun Launcher(model: WorkspaceModel, directory: String, tool: CliTool,
                     tab: Boolean = false, start: ((String) -> Unit)? = null) {
    var review by remember { mutableStateOf(false) }
    var install by remember { mutableStateOf(false) }
    val ssh = model.graph.ssh
    AssistChip(onClick = { install = false; review = true }, label = { Text(if (tab) tr("Run or install", "تشغيل أو تثبيت") else tool.title) },
        leadingIcon = { Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp)) })
    if (!review) return
    val command = tool.launch(termux = ssh == null, installFirst = install)
    AlertDialog(
        onDismissRequest = { review = false },
        title = { Text(tool.title + " · " + (ssh?.profile?.address ?: "Termux")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (ssh == null) tr("Opens an interactive session in Termux.", "يفتح جلسة تفاعلية في Termux.")
                    else tr("Opens a new SSH terminal on the server.", "يفتح جلسة SSH جديدة على السيرفر."))
                Text(directory, fontFamily = FontFamily.Monospace)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(install, { install = it })
                    Text(tr("Install before running", "تثبيت قبل التشغيل"))
                }
                if (install) Text(tr("Review the installer before running. It downloads software on this target.",
                    "راجع أمر التثبيت قبل التشغيل. سيتم تنزيل البرنامج على الجهاز المحدد."))
                TfmCodeBlock(command, language = "bash", copy = true)
            }
        },
        confirmButton = {
            Button({
                review = false
                if (ssh != null) {
                    ssh.paused = false
                    if (start != null) start(command) else model.newSession(tool.title, directory, command)
                } else model.runCommand(command, directory, interactive = true, label = tool.title, terminal = TerminalChoice.TERMUX)
            }) { Text(if (install) tr("Install and run", "تثبيت وتشغيل") else stringResource(R.string.run)) }
        },
        dismissButton = { TextButton({ review = false }) { Text(stringResource(R.string.cancel)) } }
    )
}
