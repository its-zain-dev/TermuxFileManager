package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun AssistantWorkspaceBar(section: Int, select: (Int) -> Unit, chats: () -> Unit, options: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
            val labels = listOf(R.string.conversation, R.string.assistant_agents, R.string.assistant_changes)
            val icons = listOf(Icons.Outlined.ChatBubbleOutline, Icons.Outlined.Groups, Icons.Outlined.Difference)
            labels.forEachIndexed { index, label ->
                val title = stringResource(label)
                val selected = section == index
                Surface(
                    modifier = Modifier.weight(1f).padding(horizontal = 3.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Column(
                        Modifier.height(50.dp).selectable(selected, role = Role.Tab) { select(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(icons[index], null, modifier = Modifier.size(20.dp))
                        Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            IconButton(onClick = chats) { Icon(Icons.Outlined.History, stringResource(R.string.assistant_conversations)) }
            IconButton(onClick = options) { Icon(Icons.Outlined.Tune, stringResource(R.string.assistant_options)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssistantChatsSheet(
    chats: List<ChatRecord>, active: Set<String>, current: String,
    dismiss: () -> Unit, newChat: () -> Unit, search: () -> Unit, select: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val roots = remember(chats, active, query) {
        val ids = chats.mapTo(hashSetOf()) { it.id }
        chats.asReversed().filter { chat ->
            AgentTeamLink.from(chat)?.leaderId !in ids && chat.name.contains(query, ignoreCase = true)
        }.sortedByDescending { it.id in active }
    }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.assistant_conversations), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = search) { Icon(Icons.AutoMirrored.Outlined.ManageSearch, stringResource(R.string.at_search_conversations)) }
                IconButton(onClick = newChat) { Icon(Icons.Outlined.Add, stringResource(R.string.new_chat)) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.assistant_filter_chats)) })
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp)) {
                if (roots.isEmpty()) item { Text(stringResource(R.string.assistant_no_chats), Modifier.padding(vertical = 16.dp)) }
                items(roots, key = { it.id }) { chat ->
                    NavigationDrawerItem(
                        label = { Text(chat.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        selected = current == chat.id,
                        badge = { if (chat.id in active) Text(stringResource(R.string.at_running)) },
                        onClick = { select(chat.id) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun AssistantAgentsPanel(
    model: WorkspaceModel, chat: ChatRecord?, members: List<ChatRecord>, leader: String?,
    active: Set<String>, pending: Set<String>, openChat: (String) -> Unit
) {
    val controller = model.graph.agent
    val scope = rememberCoroutineScope()
    var showHistory by rememberSaveable(leader) { mutableStateOf(false) }
    var query by rememberSaveable(leader) { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var assignments by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    if (chat == null || leader == null) {
        Text(stringResource(R.string.assistant_agents_start_chat), Modifier.padding(vertical = 18.dp))
        return
    }
    val lead = members.firstOrNull { it.id == leader }
    val working = members.filter { it.id != leader && it.id in active }
    val workers = members.asReversed().filter { it.id != leader && (it.id in active) != showHistory && it.name.contains(query, true) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
        if (lead != null) item(key = lead.id) {
            ElevatedCard(onClick = { openChat(lead.id) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    headlineContent = { Text(lead.name) },
                    supportingContent = { Text(stringResource(R.string.agent_team_leader) + " · " + agentStatus(lead.id, active, pending)) },
                    leadingContent = { Icon(Icons.Outlined.AccountTree, null) },
                    trailingContent = { Icon(Icons.Outlined.ChevronRight, null) }
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(!showHistory, { showHistory = false }, { Text(stringResource(R.string.assistant_active_agents, working.size)) })
                FilterChip(showHistory, { showHistory = true }, { Text(stringResource(R.string.assistant_past_agents)) })
                Spacer(Modifier.weight(1f))
                if (chat.id == leader) IconButton(onClick = { adding = true }) {
                    Icon(Icons.Outlined.PersonAdd, stringResource(R.string.agent_team_start))
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.assistant_filter_agents)) })
        }
        if (workers.isEmpty()) item { Text(stringResource(R.string.assistant_no_agents), Modifier.padding(vertical = 10.dp)) }
        items(workers, key = { it.id }) { worker ->
            OutlinedCard(onClick = { openChat(worker.id) }) {
                ListItem(
                    headlineContent = { Text(worker.name) },
                    supportingContent = {
                        val assignment = AgentTeamLink.from(worker)?.assignment.orEmpty()
                        Text(listOf(agentStatus(worker.id, active, pending) + " · /work", assignment).joinToString("\n"),
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        if (worker.id in active) IconButton(onClick = { controller.stop(worker.id) }) {
                            Icon(Icons.Outlined.Stop, stringResource(R.string.stop))
                        } else Icon(Icons.Outlined.ChevronRight, null)
                    }
                )
            }
        }
        if (chat.id == leader && working.isNotEmpty()) item {
            TextButton(onClick = { working.forEach { controller.stop(it.id) } }) { Text(stringResource(R.string.at_team_stop)) }
        }
    }
    if (adding) AlertDialog(
        onDismissRequest = { if (!busy) adding = false },
        title = { Text(stringResource(R.string.agent_team_assignments)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(assignments, { assignments = it }, minLines = 3, maxLines = 8,
                    supportingText = { Text(stringResource(R.string.agent_team_assignments_help)) })
                if (error.isNotBlank()) Text(error)
            }
        },
        confirmButton = {
            Button(enabled = !busy && assignments.isNotBlank(), onClick = {
                val tasks = assignments.lineSequence().map(String::trim).filter(String::isNotBlank).map { line ->
                    if ('|' in line) AgentAssignment(line.substringBefore('|').trim(), line.substringAfter('|').trim())
                    else AgentAssignment("", line)
                }.toList()
                scope.launch {
                    busy = true
                    try {
                        val result = controller.team.spawn(leader, tasks)
                        assignments = ""
                        error = result.guidance.joinToString("\n")
                        if (error.isBlank()) adding = false
                        showHistory = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message.orEmpty()
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.agent_team_start)) }
        },
        dismissButton = { TextButton(onClick = { adding = false }, enabled = !busy) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun agentStatus(id: String, active: Set<String>, pending: Set<String>): String =
    stringResource(when (id) {
        in pending -> R.string.at_waiting
        in active -> R.string.at_running
        else -> R.string.agent_team_idle
    })

@Composable
internal fun AssistantChangesPanel(model: WorkspaceModel, workdir: String, messages: List<MessageRecord>) {
    var selection by rememberSaveable(workdir) { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var workspace by remember(workdir) { mutableStateOf<WorkspaceChanges?>(null) }
    val restored = stringResource(R.string.revision_done)
    val gitFailure = stringResource(R.string.assistant_git_diff_failed)
    LaunchedEffect(workdir, refresh, selection) {
        if (selection != 0) { if (error != restored) error = ""; return@LaunchedEffect }
        loading = true
        error = ""
        workspace = null
        try {
            workspace = model.workspaceChanges(workdir)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message?.takeUnless { it.isBlank() || it == "git_diff_failed" } ?: gitFailure
        } finally {
            loading = false
        }
    }
    val toolDiffs = remember(messages) {
        messages.asReversed().mapNotNull { row ->
            if (row.role != "tool_output") return@mapNotNull null
            val data = runCatching { JSONObject(row.text) }.getOrNull() ?: return@mapNotNull null
            data.optString("diff").takeIf(String::isNotBlank)?.let {
                WorkspaceDiff(data.optString("path"), it, row.metadata.takeIf { m -> runCatching { JSONObject(m).has("revision") }.getOrDefault(false) }.orEmpty())
            }
        }
    }
    var restore by remember { mutableStateOf<WorkspaceDiff?>(null) }
    val scope = rememberCoroutineScope()
    restore?.let { change ->
        AlertDialog(onDismissRequest = { restore = null },
            title = { Text(stringResource(R.string.restore_revision)) },
            text = { Text(change.name + "\n" + stringResource(R.string.restore_warning)) },
            confirmButton = { Button(onClick = {
                restore = null
                scope.launch {
                    try {
                        AgentCheckpoint.restore(model.graph, change)
                        error = restored
                        refresh++
                    } catch (e: Exception) { error = e.message.orEmpty() }
                }
            }) { Text(stringResource(R.string.restore_revision)) } },
            dismissButton = { TextButton(onClick = { restore = null }) { Text(stringResource(R.string.cancel)) } })
    }
    val diffs = if (selection == 0) workspace?.diffs.orEmpty() else toolDiffs
    var expanded by remember(selection, workdir) { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selection == 0, { selection = 0 }, { Text(stringResource(R.string.assistant_project_diff)) })
            FilterChip(selection == 1, { selection = 1 }, { Text(stringResource(R.string.assistant_chat_diff)) })
            Spacer(Modifier.weight(1f))
            if (selection == 0) IconButton(onClick = { refresh++ }, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.regenerate))
            }
        }
        if (loading && selection == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error == restored) Text(error) else if (error.isNotBlank()) ErrorNotice(error)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selection == 0 && workspace?.outsideWorkTree == true) {
                item {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.changes_folder_title), style = MaterialTheme.typography.titleMedium)
                            Text(AgentPaths.sessionWorkdir(workdir), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(R.string.changes_folder_hint))
                            FilledTonalButton(onClick = { selection = 1 }) {
                                Text(stringResource(R.string.changes_view_chat, toolDiffs.size))
                            }
                        }
                    }
                }
            } else if (diffs.isEmpty() && (selection == 1 || workspace?.untracked.isNullOrEmpty()) &&
                (!loading || selection == 1) && (error.isBlank() || selection == 1)) {
                item { Text(stringResource(R.string.assistant_no_diff), Modifier.padding(vertical = 10.dp)) }
            }
            diffs.forEachIndexed { index, change ->
                item {
                    OutlinedCard(onClick = { expanded = if (expanded == index) -1 else index }, modifier = Modifier.fillMaxWidth()) {
                        ListItem(
                            headlineContent = { Text(change.name.ifBlank { stringResource(R.string.at_git_diff) }) },
                            trailingContent = { Icon(if (expanded == index) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) }
                        )
                    }
                }
                if (expanded == index) {
                    if (change.revision.isNotBlank()) item {
                        TextButton(onClick = { restore = change }) { Text(stringResource(R.string.restore_revision)) }
                    }
                    items(change.patch.lineSequence().chunked(80).map { it.joinToString("\n") }.toList()) { chunk -> TfmDiffView(chunk) }
                }
            }
            if (selection == 0) {
                val untracked = workspace?.untracked.orEmpty()
                if (untracked.isNotEmpty()) {
                    item { Text(stringResource(R.string.assistant_untracked), style = MaterialTheme.typography.titleSmall) }
                    items(untracked) { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                if (workspace?.limited == true) item { Text(stringResource(R.string.assistant_diff_limited)) }
            }
        }
    }
}
