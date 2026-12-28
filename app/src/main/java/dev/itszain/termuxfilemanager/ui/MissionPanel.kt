package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.DateFormat
import java.util.*

@Composable
internal fun ModePicker(model: WorkspaceModel) {
    val graph = model.graph
    var selected by remember { mutableStateOf(AiSecureStore.settings(graph.context).getString("workspace_mode","Agent")) }
    val modes = listOf("Ask","Plan","Agent","Swarm","Autonomous","Research")
    val labels = stringArrayResourceCompat()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        modes.forEachIndexed { i, mode ->
            FilterChip(selected == mode, {
                selected = mode
                graph.scope.launch { graph.settings.set("workspace_mode", mode) }
            }, { Text(labels[i]) })
        }
    }
}

@Composable
private fun stringArrayResourceCompat() = stringResource(R.string.desk_modes).split("|")

@Composable
internal fun MissionPanel(model: WorkspaceModel, open: () -> Unit) {
    val graph = model.graph
    val chats by model.chats.collectAsStateWithLifecycle()
    val id by model.chatId.collectAsStateWithLifecycle()
    val agent = graph.agent
    val active by agent.active.collectAsStateWithLifecycle()
    val pausedTeam by agent.paused.collectAsStateWithLifecycle()
    val pending by agent.pending.collectAsStateWithLifecycle()
    val messages by model.messages.collectAsStateWithLifecycle()
    val queue by remember { graph.dao.queued() }.collectAsStateWithLifecycle(emptyList())
    val prefs = AiSecureStore.settings(graph.context)
    val chat = chats.find { it.id == id }
    if (prefs.getBoolean("agent_remote",false) || chat == null) {
        Button(open) { Text(stringResource(R.string.assistant)) }
        return
    }
    val leader = agent.team.leaderFor(chat,chats)
    val team = agent.team.members(leader,chats)
    val running = team.filter { it.id in active }
    val rows = remember(messages,id) { messages.filter { it.chatId == id && it.role !in setOf("agent_run","queued") } }
    val tokens = remember(rows) { AgentHistory.estimateTokens(AgentHistory.activeRows(rows)) }
    val limit = prefs.getInt("context_window_tokens",32000).coerceAtLeast(1)
    val calls = rows.filter { it.role == "tool_call" }
    val failures = calls.count { it.status == "failed" }
    var section by remember { mutableIntStateOf(0) }
    var task by remember(id) { mutableStateOf("") }
    var minutes by remember { mutableStateOf("0") }
    var priority by remember { mutableStateOf(false) }
    var after by remember(id) { mutableStateOf("") }
    val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item {
            Text(stringResource(R.string.mission), style = MaterialTheme.typography.headlineSmall)
            Text(chat.name, color = MaterialTheme.colorScheme.primary)
        }
        item {
            ElevatedCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.team_counts, running.size, team.size, team.count { it.id in pending }))
                    Text(stringResource(R.string.context_usage, tokens, limit))
                    LinearProgressIndicator(progress = { (tokens.toFloat()/limit).coerceIn(0f,1f) }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.call_counts, calls.size, failures))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        val resume = running.any { it.id in pausedTeam }
                        TextButton({ running.forEach { agent.pause(it.id,!resume) } },enabled=running.isNotEmpty()) {
                            Text(stringResource(if (resume) R.string.team_resume else R.string.team_pause))
                        }
                        TextButton({ agent.start(id,"/compact") }, enabled = id !in active) { Text(stringResource(R.string.at_compact)) }
                        TextButton({ running.forEach { agent.stop(it.id) } }, enabled = running.isNotEmpty()) { Text(stringResource(R.string.at_team_stop)) }
                    }
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(R.string.assistant_agents,R.string.timeline,R.string.task_queue,R.string.context_items,R.string.usage_board).forEachIndexed { i, label ->
                    FilterChip(section == i, { section = i }, { Text(stringResource(label)) })
                }
            }
        }
        when (section) {
            0 -> items(team.sortedBy { when(it.id) { leader -> 0; in pending -> 1; in active -> 2; else -> 3 } }, key = { it.id }) { member ->
                val isLead = member.id == leader
                val latest by remember(member.id) { graph.dao.latestActivity(member.id) }.collectAsStateWithLifecycle(null)
                OutlinedCard({ model.selectChat(member.id); open() }, Modifier.padding(start = if (isLead) 0.dp else 16.dp)) {
                    ListItem(leadingContent = { Icon(if(isLead) Icons.Outlined.AccountTree else Icons.Outlined.PersonOutline, null) },
                        headlineContent = { Text(member.name) },
                        supportingContent = { Text(when {
                            member.id in pending -> stringResource(R.string.at_waiting)
                            member.id in pausedTeam -> stringResource(R.string.team_paused)
                            member.id in active -> stringResource(R.string.at_running)
                            else -> latest?.text ?: stringResource(R.string.agent_team_idle)
                        }, maxLines=2, overflow=TextOverflow.Ellipsis) },
                        trailingContent = {
                            if (member.id in active) IconButton({ agent.stop(member.id) }) { Icon(Icons.Outlined.Stop, stringResource(R.string.stop)) }
                        })
                }
            }
            1 -> items(rows.asReversed().filter { it.role in setOf("tool_call","error","status","team_message") }) { row ->
                val meta = runCatching { JSONObject(row.metadata) }.getOrNull()
                ListItem(headlineContent = { Text(meta?.optString("tool_name")?.takeIf(String::isNotBlank) ?: row.text, maxLines = 3) },
                    supportingContent = { Text(time.format(Date(row.time)) + " · " + row.status +
                        if (meta?.has("elapsed_ms") == true) " · ${meta.optLong("elapsed_ms")} ms" else "") })
            }
            2 -> {
                item {
                    Text(stringResource(R.string.queue_help))
                    OutlinedTextField(task, { task = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.prompt)) })
                    OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(6) }, label = { Text(stringResource(R.string.delay_minutes)) })
                    val prior = queue.lastOrNull { it.chatId == id }
                    if (prior != null) FilterChip(after == prior.id, { after = if (after == prior.id) "" else prior.id },
                        { Text(stringResource(R.string.after_task, prior.text.take(40))) })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(priority, { priority = !priority }, { Text(stringResource(R.string.urgent_task)) })
                        Spacer(Modifier.weight(1f))
                        Button({ graph.queue.schedule(id,task.trim(),minutes.toInt(),priority,after); task=""; after="" },
                            enabled = task.isNotBlank() && !task.trim().startsWith("/") && minutes.toIntOrNull() != null) { Text(stringResource(R.string.task_queue)) }
                    }
                }
                items(queue.filter { it.chatId == id }, key = { it.id }) { item ->
                    val meta = JSONObject(item.metadata)
                    ListItem(headlineContent = { Text(item.text, maxLines = 3) },
                        supportingContent = { Text(DateFormat.getDateTimeInstance().format(Date(meta.getLong("due")))) },
                        trailingContent = { if (item.status == "running") Text(stringResource(R.string.at_running)) else Row {
                            val paused = item.status == "paused"
                            IconButton({ scope.launch { graph.dao.queueState(item.id, if (paused) "pending" else "paused") } }) {
                                Icon(if(paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, stringResource(R.string.task_queue))
                            }
                            IconButton({ scope.launch { graph.dao.cancelQueued(item.id) } }) { Icon(Icons.Outlined.Close, stringResource(R.string.cancel)) }
                        } })
                }
            }
            4 -> item { UsageBoard(model) }
            3 -> items(rows.asReversed().filter { it.role in setOf("user","assistant","team_message") && it.text.isNotBlank() && it.status=="complete" }) { row ->
                OutlinedCard {
                    Column(Modifier.padding(12.dp)) {
                        Text(row.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Row {
                            val meta = JSONObject(row.metadata)
                            val pinned = meta.optBoolean("context_pin")
                            IconToggleButton(pinned, { value -> scope.launch {
                                graph.dao.saveMessage(row.copy(metadata = meta.put("context_pin",value).toString()))
                            } }) { Icon(Icons.Outlined.PushPin, stringResource(R.string.pin_tab)) }
                            val excluded = meta.optBoolean("context_exclude")
                            IconToggleButton(excluded, { value -> scope.launch {
                                graph.dao.saveMessage(row.copy(metadata = meta.put("context_exclude",value).toString()))
                            } }) { Icon(if (excluded) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(R.string.omit_context)) }
                            TextButton({ scope.launch {
                                val fork = UUID.randomUUID().toString()
                                graph.database.withTransaction {
                                    graph.dao.saveChat(chat.copy(id=fork,name=chat.name+" · "+time.format(Date())))
                                    rows.take(rows.indexOf(row)+1).filter { it.role in setOf("user","assistant","team_message") && it.status=="complete" && it.text.isNotBlank() }.forEach {
                                        graph.dao.saveMessage(it.copy(id=UUID.randomUUID().toString(),chatId=fork,thinking="",metadata="{}"))
                                    }
                                }
                                model.selectChat(fork)
                                open()
                            } }) { Text(stringResource(R.string.fork_chat)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageBoard(model: WorkspaceModel) {
    val data by remember { model.graph.dao.usage() }.collectAsStateWithLifecycle(emptyList())
    val chats by model.chats.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var rates by remember { mutableStateOf(AiSecureStore.settings(model.graph.context).getString("usage_rates","{}").orEmpty()) }
    val groups = remember(data) {
        data.mapNotNull { row ->
            runCatching { row.chatId to JSONObject(row.metadata) }.getOrNull()
        }.groupBy { (_, obj) -> obj.optString("request_provider") + "/" + obj.optString("request_model") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.usage_help))
        groups.forEach { (name, results) ->
            key(name) {
                val config = remember(rates) { runCatching { JSONObject(rates) }.getOrDefault(JSONObject()) }
                var input by remember { mutableStateOf(config.optJSONObject(name)?.optString("in").orEmpty()) }
                var output by remember { mutableStateOf(config.optJSONObject(name)?.optString("out").orEmpty()) }
                val sent = results.sumOf { it.second.optLong("usage_in") }
                val received = results.sumOf { it.second.optLong("usage_out") }
                val duration = results.sumOf { it.second.optLong("duration_ms") }
                OutlinedCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name,style=MaterialTheme.typography.titleMedium)
                        Text("↑ $sent   ↓ $received   ·   ${duration / results.size} ms")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(input,{input=it},Modifier.weight(1f),singleLine=true,label={Text("↑ USD / 1M")})
                            OutlinedTextField(output,{output=it},Modifier.weight(1f),singleLine=true,label={Text("↓ USD / 1M")})
                        }
                        val a = input.toDoubleOrNull()
                        val b = output.toDoubleOrNull()
                        if (a != null && b != null && a.isFinite() && b.isFinite() && a>=0 && b>=0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("≈ USD %.4f".format((sent*a+received*b)/1000000.0),Modifier.weight(1f))
                                TextButton({
                                    rates = JSONObject(rates).put(name,JSONObject().put("in",input).put("out",output)).toString()
                                    scope.launch { model.graph.settings.set("usage_rates",rates) }
                                }) { Text(stringResource(R.string.save)) }
                            }
                        }
                        results.groupBy { it.first }.forEach { (chatId, rows) ->
                            val label = chats.find { it.id==chatId }?.name.orEmpty()
                            Text(label + "   ↑ " + rows.sumOf { it.second.optLong("usage_in") } + "   ↓ " + rows.sumOf { it.second.optLong("usage_out") })
                        }
                    }
                }
            }
        }
    }
}
