package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.RemoteAgent
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun EffortPicker(graph: AppGraph) {
    val prefs = AiSecureStore.settings(graph.context)
    var minutes by remember { mutableIntStateOf(prefs.getInt("agent_minutes", 0)) }
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.agent_effort), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in listOf(0, 5, 15, 30, 60, 120, 240, 480)) {
            FilterChip(minutes == n, {
                minutes = n
                scope.launch { graph.settings.set("agent_minutes", n) }
            }, { Text(if (n == 0) stringResource(R.string.effort_auto) else if (n < 60) "${n}m" else "${n / 60}h") })
        }
    }
    Text(stringResource(R.string.effort_help), style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun ExecutionSettings(graph: AppGraph) {
    val prefs = AiSecureStore.settings(graph.context)
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(prefs.getBoolean("agent_remote", false)) }
    var ssh by remember { mutableStateOf(prefs.getString("agent_ssh", "").orEmpty()) }
    var browser by remember { mutableStateOf(prefs.getString("agent_browser", "off") != "off") }
    var worker by remember { mutableStateOf(prefs.getString("agent_worker_model", "").orEmpty()) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val saved = stringResource(R.string.saved)
    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.remote_agent), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(enabled, { enabled = it }, enabled = !busy)
            }
            if (enabled) {
                Text(stringResource(R.string.remote_help), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(ssh, { ssh = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("SSH · user@host:port") }, enabled = !busy)
            } else {
                OutlinedTextField(worker, { worker = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.worker_model)) }, enabled = !busy)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (enabled) R.string.remote_browser else R.string.device_browser), Modifier.weight(1f))
                Switch(browser, { browser = it }, enabled = !busy)
            }
            Text(stringResource(R.string.browser_help), style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        if (enabled) {
                            check(!graph.agent.hasRuns()) { graph.context.getString(R.string.remote_busy) }
                            RemoteAgent(graph, ssh.trim()).request(JSONObject().put("op", "list"))
                            graph.settings.set("agent_ssh", ssh.trim())
                        } else graph.settings.set("agent_worker_model", worker.trim())
                        graph.settings.set("agent_browser", if (!browser) "off" else if (enabled) "server" else "device")
                        graph.settings.set("agent_remote", enabled)
                        if (!enabled) graph.queue.wake()
                        notice = saved
                    } catch (e: Exception) { notice = e.message.orEmpty() }
                    finally { busy = false }
                }
            }) { Text(stringResource(if (enabled) R.string.remote_connect else R.string.save)) }
            if (notice.isNotBlank()) Text(notice)
        }
    }
}

private fun JSONObject.rows(name: String): List<JSONObject> {
    val arr = optJSONArray(name) ?: return emptyList()
    return List(arr.length()) { arr.getJSONObject(it) }
}

@Composable
internal fun RemoteAssistant(graph: AppGraph, settings: () -> Unit) {
    val prefs = AiSecureStore.settings(graph.context)
    val address = prefs.getString("agent_ssh", "").orEmpty()
    val client = remember(address) { RemoteAgent(graph, address) }
    var browsing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(address) { mutableStateOf("") }
    var draft by rememberSaveable(selected) { mutableStateOf("") }
    var teams by remember { mutableStateOf(emptyList<JSONObject>()) }
    var members by remember(selected) { mutableStateOf(emptyList<JSONObject>()) }
    val events = remember(selected) { mutableStateMapOf<Long, JSONObject>() }
    var approval by remember(selected) { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var effort by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val list = remember(selected) { LazyListState() }
    LaunchedEffect(selected, revision, address) {
        var cursor = events.filterValues { it.optString("role") == "stream" }.keys.minOrNull() ?: events.keys.maxOrNull() ?: 0L
        while (isActive) {
            try {
                if (selected.isEmpty()) {
                    teams = client.request(JSONObject().put("op", "list")).rows("teams")
                    error = ""
                    break
                }
                val result = client.request(JSONObject().put("op", "poll").put("agent", selected).put("cursor", cursor))
                members = result.rows("members")
                approval = result.optJSONObject("approval")
                val rows = result.rows("events")
                val follow = !list.canScrollForward
                for (row in rows) {
                    cursor = row.getLong("id")
                    events[cursor] = row
                }
                if (follow && events.isNotEmpty()) list.scrollToItem(events.size - 1)
                error = ""
                if (result.optBoolean("more")) continue
                cursor = events.filterValues { it.optString("role") == "stream" }.keys.minOrNull() ?: cursor
                if (members.none { it.optString("status") in listOf("running", "waiting") }) break
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { error = e.message.orEmpty() }
            delay(if (error.isEmpty()) 2000 else 8000)
        }
    }
    fun perform(op: String, allow: Boolean = false) {
        val request = JSONObject().put("op", op).put("agent", selected).put("text", draft)
            .put("token", approval?.optString("id")).put("allow", allow)
            .put("minutes", prefs.getInt("agent_minutes", 0)).put("browser", prefs.getString("agent_browser", "") == "server")
        busy = true
        scope.launch {
            try {
                val result = client.request(request)
                if (op in listOf("send", "start", "spawn")) draft = ""
                if (op == "start") selected = result.getString("agent")
                if (op == "approve") approval = null
                error = ""
                revision++
            } catch (e: Exception) { error = e.message.orEmpty() }
            finally { busy = false }
        }
    }
    if (browsing) {
        ServerFiles(client) { browsing = false }
        return
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SSH · $address", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton({ selected = ""; revision++ }, enabled = !busy) { Icon(Icons.Outlined.History, stringResource(R.string.assistant_conversations)) }
            IconButton({ effort = !effort }) { Icon(Icons.Outlined.Tune, stringResource(R.string.agent_effort)) }
            IconButton({ browsing=true }, enabled=!busy) { Icon(Icons.Outlined.FolderOpen, stringResource(R.string.files)) }
            IconButton(settings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
        }
        if (effort) EffortPicker(graph)
        if (error.isNotBlank()) ErrorNotice(error)
        if (selected.isBlank()) {
            Text(stringResource(R.string.assistant_conversations))
            LazyColumn(Modifier.weight(1f)) {
                items(teams) { t ->
                    OutlinedCard({ selected = t.getString("id") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        ListItem(headlineContent = { Text(t.optString("name")) }, supportingContent = { Text(t.optString("status")) })
                    }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(members) { index, m ->
                    FilterChip(selected == m.optString("id"), { selected = m.getString("id") }, enabled = !busy, label = {
                        Text((if (index == 0) stringResource(R.string.agent_team_leader) else m.optString("name")) + " · " + m.optString("status"))
                    })
                }
            }
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(events.keys.sorted(), key = { it }) { id ->
                    val row = events.getValue(id)
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(row.getString("role"), color = MaterialTheme.colorScheme.primary)
                            SelectionContainer { Text(row.getString("body")) }
                        }
                    }
                }
            }
            approval?.let { item ->
                OutlinedCard {
                    Text(item.getString("body"), Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()).padding(8.dp))
                    Row {
                        TextButton({ perform("approve", true) }, enabled = !busy) { Text(stringResource(R.string.approve)) }
                        TextButton({ perform("approve") }, enabled = !busy) { Text(stringResource(R.string.decline)) }
                    }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), maxLines = 4, enabled = !busy,
                placeholder = { Text(stringResource(if (selected.isBlank()) R.string.new_chat else R.string.prompt)) })
            if (selected.isNotBlank()) {
                if (members.firstOrNull()?.optString("id") == selected) {
                    IconButton({ perform("spawn") }, enabled = !busy && draft.isNotBlank()) {
                        Icon(Icons.Outlined.PersonAdd, stringResource(R.string.agent_team_start))
                    }
                }
                IconButton({ perform("stop") }, enabled = !busy) { Icon(Icons.Outlined.Stop, stringResource(R.string.stop)) }
            }
            FilledIconButton({ perform(if (selected.isBlank()) "start" else "send") }, enabled = !busy && draft.isNotBlank()) {
                Icon(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.send))
            }
        }
    }
}
