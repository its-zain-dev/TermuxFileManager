package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.TaskNotifications
import dev.itszain.termuxfilemanager.features.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun EffortPicker(graph: AppGraph) {
    val prefs = graph.prefs
    var minutes by remember { mutableIntStateOf(prefs.getInt("agent_minutes", 0)) }
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.agent_effort), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in listOf(0, 5, 15, 30, 60, 120, 240, 480)) {
            FilterChip(minutes == n, {
                minutes = n
                if (graph.remote) prefs.edit().putInt("agent_minutes",n).apply()
                else scope.launch { graph.settings.set("agent_minutes", n) }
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
    ServerSettings(graph)
    if (graph.remote) return
    ApprovalEditor(graph, "*")
    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Termux SSH · " + stringResource(R.string.remote_agent), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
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
                            RemoteAgent(graph, ssh.trim()).request(JSONObject().put("op", "install"))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteAssistant(graph: AppGraph, settings: () -> Unit, openFile: ((String) -> Unit)? = null,
                             focus: Boolean = false, suggestion: kotlinx.coroutines.flow.MutableStateFlow<String?>? = null,
                             toolbar: ChatControls? = null) {
    val controls = toolbar ?: rememberChatControls()
    val prefs = graph.prefs
    val address = graph.ssh?.profile?.address ?: prefs.getString("agent_ssh", "").orEmpty()
    val client = remember(address) { RemoteAgent(graph,address) }
    val scope = rememberCoroutineScope()
    val database = remember(graph,address) {
        if (graph.remote) graph.database else AppDatabase.create(graph.context,"legacy-" + WorkerSpace.digest(address))
    }
    DisposableEffect(database) { onDispose { if (!graph.remote) database.close() } }
    val history = remember(database) { RemoteHistory(database) }
    val selected by graph.selectedRemote.collectAsStateWithLifecycle()
    val records by remember(database,selected) { database.dao().messages(selected) }.collectAsStateWithLifecycle(emptyList())
    var draft by remember(selected) { mutableStateOf(prefs.getString("remote_draft:$selected","").orEmpty()) }
    var tasks by remember { mutableStateOf(emptyList<JSONObject>()) }
    var members by remember(selected) { mutableStateOf(emptyList<JSONObject>()) }
    var approval by remember(selected) { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var missing by remember(client) { mutableStateOf(false) }
    var install by remember(client) { mutableStateOf(false) }
    var configure by remember(client) { mutableStateOf(false) }
    var effort by controls.options
    var revision by remember { mutableIntStateOf(0) }
    var initialEvent by rememberSaveable { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf(prefs.getString("project_root","").orEmpty()) }
    val requestedTask by graph.requestedTask.collectAsStateWithLifecycle()
    LaunchedEffect(selected,requestedTask) {
        if (requestedTask.isNotBlank()) {
            runCatching {
                val target = client.request(JSONObject().put("op","tasks")).rows("tasks")
                    .find { it.optString("id")==requestedTask && it.optString("agent")==selected }
                initialEvent = target?.optLong("first_event")?.takeIf { it>0 }?.let { "ssh:$selected:$it" }
            }
            graph.requestedTask.value = ""
        }
    }
    var browsing by controls.files
    val running = members.any { it.optString("id")==selected && it.optString("status") in setOf("running","waiting") }
    fun select(id: String) {
        graph.selectedRemote.value = id
        prefs.edit().putString("remote_chat", id).apply()
    }
    LaunchedEffect(suggestion) { suggestion?.collect { if (it != null) { draft=it; suggestion.value=null } } }
    LaunchedEffect(selected,draft) { prefs.edit().putString("remote_draft:$selected",draft).apply() }
    LaunchedEffect(selected,revision,address) {
        while (isActive) {
            try {
                if (selected.isBlank()) {
                    val data = client.request(JSONObject().put("op","tasks"))
                    tasks = data.rows("tasks")
                    val old = client.request(JSONObject().put("op","list")).rows("teams")
                    tasks = tasks + old.filter { team -> tasks.none { it.optString("agent") == team.optString("id") } }
                } else {
                    val result = client.request(JSONObject().put("op", "sync").put("agent", selected)
                        .put("cursor",history.cursor(selected)))
                    history.merge(selected, result)
                    members = result.rows("members")
                    approval = result.optJSONObject("approval")
                    root = result.optString("workspace")
                    prefs.edit().putString("project_root",root).apply()
                    if (result.optBoolean("more")) continue
                }
                missing = false
                error = ""
                if (selected.isNotBlank() && members.none { it.optString("status") in setOf("running","waiting") }) break
            } catch (e: CancellationException) { throw e }
            catch (e: MissingRemoteAgent) {
                missing = true
                error = ""
                break
            }
            catch (e: Exception) { error=Secrets.mask(e.message.orEmpty()) }
            delay(if (error.isNotBlank()) 8000 else if (selected.isBlank()) 6000 else 1200)
        }
    }
    fun perform(op: String, allow: Boolean = false, input: String = draft) {
        if (busy) return
        val id = selected
        val pending = approval?.optString("id")
        val request = JSONObject().put("op",op).put("agent",id).put("text",input)
            .put("token",pending).put("allow",allow).put("minutes",prefs.getInt("agent_minutes",0))
            .put("browser",prefs.getString("agent_browser","")=="server")
        busy = true
        scope.launch {
            try {
                if (graph.remote && op in setOf("start","send","spawn")) {
                    val health = client.request(JSONObject().put("op","health"))
                    if (!health.optBoolean("ready")) {
                        configure = true
                        return@launch
                    }
                    root = health.getString("workspace")
                    val rule = prefs.getString("approval:$root",null) ?: prefs.getString("approval:*",null)
                        ?: ApprovalPolicy().json().toString()
                    val policy = JSONObject(rule).put("max_steps",prefs.getInt("steps",120))
                        .put("max_tokens",prefs.getInt("tokens",500000)).put("max_cost",prefs.getString("cost","0"))
                        .put("command_seconds",prefs.getInt("timeout",300))
                    val disabled=remoteToolNames.filterNot { prefs.getBoolean("remote_tool:$it",true) }
                        .map { if (it=="spawn_agents") "spawn_agent" else it }
                    policy.put("disabled",org.json.JSONArray(disabled))
                    request.put("policy",policy).put("workspace",root)
                }
                val requestKey = "request:$id:$op"
                val signature = WorkerSpace.digest(input + pending + allow)
                val previous = prefs.getString(requestKey,"").orEmpty()
                val token = if (previous.startsWith("$signature:")) previous else "$signature:" + java.util.UUID.randomUUID()
                prefs.edit().putString(requestKey,token).commit()
                val result = client.request(request.put("request_id",token))
                prefs.edit().remove(requestKey).apply()
                if (op in listOf("send","start","spawn")) {
                    if (input == draft) {
                        draft = ""
                        prefs.edit().remove("remote_draft:$id").apply()
                    }
                    if (graph.remote) TaskNotifications.watch(graph.context,graph.workspaceId)
                }
                if (op=="start") select(result.getString("agent"))
                if (op=="approve") approval=null
                error=""
                revision++
            } catch (e: CancellationException) { throw e }
            catch (e: MissingRemoteAgent) { missing = true; error = "" }
            catch (e: Exception) { error=Secrets.mask(e.message.orEmpty()) }
            finally { busy=false }
        }
    }
    val title = tr("Background tasks","مهام الخلفية")
    SideEffect {
        controls.remote = true
        controls.legacyFiles = !graph.remote
        controls.title = title
        controls.model = ""
        controls.section.intValue = 0
    }
    LaunchedEffect(controls.history.value) {
        if (controls.history.value) {
            controls.history.value = false
            browsing = false
            select("")
            revision++
        }
    }
    if (install) AlertDialog(
        onDismissRequest = { install = false },
        title = { Text(tr("Install background agent?", "تثبيت وكيل الخلفية؟")) },
        text = { Text(address + "\n" + tr(
            "Upload the bundled Python agent to ~/.tfm-agent/remote_agent.py. Existing settings and history are preserved.",
            "سيتم رفع وكيل Python المرفق إلى ‎~/.tfm-agent/remote_agent.py مع الاحتفاظ بالإعدادات والسجل."
        )) },
        confirmButton = { TextButton({
            install = false
            busy = true
            scope.launch {
                try {
                    val health = client.request(JSONObject().put("op", "install"))
                    check(health.optInt("version") == 2)
                    missing = false
                    error = ""
                    configure = !health.optBoolean("ready") && graph.remote
                    revision++
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = Secrets.mask(e.message.orEmpty()) }
                finally { busy = false }
            }
        }) { Text(tr("Install", "تثبيت")) } },
        dismissButton = { TextButton({ install = false }) { Text(stringResource(R.string.cancel)) } }
    )
    if (configure) ModalBottomSheet(onDismissRequest = { configure = false; revision++ }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            AgentSetup(graph) {
                configure = false
                missing = false
                error = ""
                revision++
            }
        }
    }
    if (browsing) { ServerFiles(client) { browsing=false }; return }
    if (effort) {
        ModalBottomSheet(onDismissRequest = { effort = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                EffortPicker(graph)
                if (graph.remote) {
                    ApprovalEditor(graph,root.ifBlank { "*" })
                    var browser by remember { mutableStateOf(prefs.getString("agent_browser","")=="server") }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(browser, { browser=it; prefs.edit().putString("agent_browser",if (it) "server" else "off").apply() })
                        Text(stringResource(R.string.remote_browser))
                    }
                }
                TextButton({ effort = false; settings() }) { Text(stringResource(R.string.settings)) }
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        if (toolbar == null && !focus) PaneChatToolbar(controls)
        if (missing) {
            Text(tr("The background agent is missing on this server.", "وكيل الخلفية غير مثبّت على هذا السيرفر."))
            Row {
                Button({ if (graph.remote) configure = true else install = true }, enabled = !busy) { Text(tr("Set up agent", "إعداد الوكيل")) }
                TextButton({ revision++ }, enabled = !busy) { Text(stringResource(R.string.retry)) }
            }
        }
        if (error.isNotBlank()) RemoteConnectionNotice(error) {
            // A cold start with auto-connect off requires an explicit user action.
            // Retry only the read-only sync, never the preceding tool command.
            graph.ssh?.paused = false
            revision++
        }
        if (selected.isBlank()) {
            LazyColumn(Modifier.weight(1f)) {
                items(tasks,key={it.getString("id")}) { t ->
                    val status = t.optString("status")
                    val id = t.optString("agent",t.getString("id"))
                    ListItem(headlineContent={ Text(t.optString("prompt").ifBlank { t.optString("name") },maxLines=2) },
                        supportingContent={
                            Text(stateName(status) + if (t.has("step")) " · " + tr("Step ","خطوة ") + t.optInt("step") else "")
                            if (t.has("result")) Text(t.optString("result"),maxLines=3)
                            t.optJSONArray("modified")?.let { paths ->
                                if (paths.length()>0) Text(List(paths.length()) { paths.optString(it) }.joinToString(" · "),maxLines=2)
                            }
                        }, leadingContent={ Icon(if (t.optString("team",id)==id) Icons.Outlined.Dns else Icons.Outlined.AccountTree,null) },
                        trailingContent={
                            if (status in setOf("running","waiting")) Elapsed((t.optDouble("started",0.0)*1000).toLong())
                        }, modifier=Modifier.clickable { if (!busy) { initialEvent=t.optLong("first_event").takeIf { it>0 }?.let { "ssh:$id:$it" }; select(id) } })
                }
            }
        } else {
            if (members.size>1) LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                items(members) { m ->
                    FilterChip(selected==m.optString("id"),{ select(m.getString("id")) }, enabled=!busy,
                        label={ Text(m.optString("name")+" · "+stateName(m.optString("status"))) })
                }
            }
            val resume = tr("Review the previous request and resume from verified results.",
                "راجع الطلب السابق وتابع من آخر نتيجة مؤكدة.")
            Conversation(selected,records,running,{ draft=it },if (!graph.remote) null else { path ->
                if (selected == members.firstOrNull()?.optString("id") && ".." !in path.split('/'))
                    openFile?.invoke(root.trimEnd('/')+"/"+path.removePrefix("/work/"))
            },regenerate={ perform("send",input=resume) },find=initialEvent,found={initialEvent=null})
            approval?.let { item ->
                Box(Modifier.heightIn(max=120.dp).verticalScroll(rememberScrollState())) {
                    CodeText(Secrets.mask(item.getString("body")),copy=true)
                }
                Row {
                    Button({ perform("approve",true) },enabled=!busy) { Text(stringResource(R.string.approve)) }
                    TextButton({ perform("approve") },enabled=!busy) { Text(stringResource(R.string.decline)) }
                }
            }
            if (!running && members.any { it.optString("id")==selected && it.optString("status") in setOf("failed","stopped") }) {
                TextButton({ perform("send",input=resume) }) {
                    Text(tr("Retry","إعادة المحاولة"))
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.padding(bottom=8.dp), verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(draft,{ draft=it },Modifier.weight(1f),maxLines=5,enabled=!busy,
                placeholder={ Text(stringResource(if (running) R.string.agent_steer_prompt else R.string.prompt)) })
            if (selected.isNotBlank() && members.firstOrNull()?.optString("id")==selected) {
                IconButton({ perform("spawn") },enabled=!busy && !missing && draft.isNotBlank()) {
                    Icon(Icons.Outlined.PersonAdd,stringResource(R.string.agent_team_start))
                }
            }
            if (running) IconButton({ perform("stop") },enabled=!busy) { Icon(Icons.Outlined.Stop,stringResource(R.string.stop)) }
            FilledIconButton({ perform(if (selected.isBlank()) "start" else "send") },enabled=!busy && !missing && draft.isNotBlank()) {
                Icon(Icons.AutoMirrored.Outlined.Send,stringResource(R.string.send))
            }
        }
    }
}

@Composable
private fun RemoteConnectionNotice(message: String, retry: () -> Unit) {
    var details by remember(message) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val label = errorText(message)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = colors.error)
        Text(label, Modifier.weight(1f).clickable { details = true }.padding(8.dp),
            color = colors.onSurface, style = MaterialTheme.typography.bodySmall, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        TextButton(retry) { Text(stringResource(R.string.retry)) }
    }
    if (details) AlertDialog(
        onDismissRequest = { details = false },
        text = { SelectionContainer { Text(label, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = { TextButton({ details = false; retry() }) { Text(stringResource(R.string.retry)) } },
        dismissButton = { TextButton({ details = false }) { Text(stringResource(R.string.close)) } }
    )
}
