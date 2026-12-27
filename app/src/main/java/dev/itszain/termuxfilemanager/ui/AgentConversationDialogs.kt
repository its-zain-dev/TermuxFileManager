package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.features.AgentAssignment
import dev.itszain.termuxfilemanager.features.AgentTeamLink
import dev.itszain.termuxfilemanager.features.ConversationSearch
import dev.itszain.termuxfilemanager.features.WorkspaceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

@Composable
internal fun AgentTeamDialog(
    model: WorkspaceModel,
    chat: ChatRecord,
    chats: List<ChatRecord>,
    active: Set<String>,
    pending: Set<String>,
    dismiss: () -> Unit
) {
    val controller = model.graph.agent
    val leader = controller.team.leaderFor(chat, chats)
    val members = controller.team.members(leader, chats)
    val scope = rememberCoroutineScope()
    var assignments by remember(chat.id) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.agent_team)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (member in members) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { model.selectChat(member.id); dismiss() }, modifier = Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth()) {
                                val role = stringResource(if (member.id == leader) R.string.agent_team_leader else R.string.agent_team_worker)
                                Text("${member.name} · $role", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    stringResource(when (member.id) {
                                        in pending -> R.string.at_waiting
                                        in active -> R.string.at_running
                                        else -> R.string.agent_team_idle
                                    }),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                AgentTeamLink.from(member)?.assignment?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (member.id in active) TextButton(onClick = { controller.stop(member.id) }) {
                            Text(stringResource(R.string.stop))
                        }
                    }
                }
                if (chat.id == leader) {
                    val runningWorkers = members.filter { it.id != leader && it.id in active }
                    if (runningWorkers.isNotEmpty()) TextButton(onClick = {
                        runningWorkers.forEach { controller.stop(it.id) }
                    }) { Text(stringResource(R.string.at_team_stop)) }
                    OutlinedTextField(assignments, { assignments = it }, label = { Text(stringResource(R.string.agent_team_assignments)) },
                        supportingText = { Text(stringResource(R.string.agent_team_assignments_help)) },
                        minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (chat.id == leader) Button(enabled = !busy && assignments.isNotBlank(), onClick = {
                val tasks = assignments.lineSequence().map(String::trim).filter(String::isNotBlank).map { line ->
                    if ('|' in line) AgentAssignment(line.substringBefore('|').trim(), line.substringAfter('|').trim())
                    else AgentAssignment("", line)
                }.toList()
                scope.launch {
                    busy = true
                    try {
                        val result = withContext(Dispatchers.IO) { controller.team.spawn(leader, tasks) }
                        assignments = ""
                        error = result.guidance.joinToString("\n")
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
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
internal fun ConversationSearchDialog(
    model: WorkspaceModel,
    dismiss: () -> Unit,
    open: (chatId: String, messageId: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<JSONArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.at_search_conversations)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (results?.length() == 0) Text(stringResource(R.string.agent_history_empty))
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                results?.let { array ->
                    for (index in 0 until array.length()) {
                        val result = array.getJSONObject(index)
                        OutlinedCard(
                            onClick = { open(result.getString("chat_id"), result.getString("message_id")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(result.optString("chat"), style = MaterialTheme.typography.labelLarge)
                                Text(result.optString("excerpt"), style = MaterialTheme.typography.bodySmall,
                                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = query.isNotBlank() && !busy, onClick = {
                val queryText = query
                scope.launch {
                    busy = true
                    error = ""
                    try {
                        results = withContext(Dispatchers.IO) {
                            ConversationSearch(model.graph).search(queryText).getJSONArray("results")
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message.orEmpty()
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.search)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } }
    )
}
