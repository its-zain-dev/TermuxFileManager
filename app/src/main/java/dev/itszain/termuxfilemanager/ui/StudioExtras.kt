package dev.itszain.termuxfilemanager.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.RemoteAgent
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal fun parseExtension(raw: String): JSONObject {
    require(raw.length <= 32000)
    val json = JSONObject(raw)
    val title = json.getString("title")
    require(title.isNotBlank() && title.length <= 60)
    val actions = json.getJSONArray("actions")
    require(actions.length() in 1..24)
    repeat(actions.length()) { i ->
        val entry = actions.getJSONObject(i)
        require(entry.getString("type") in setOf("prompt","command","note"))
        require(entry.getString("label").isNotBlank() && entry.getString("value").isNotBlank())
    }
    return json
}

@Composable
internal fun Extensions(graph: AppGraph, send: (String) -> Unit, command: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember {
        mutableStateOf(runCatching {
            val a = JSONArray(AiSecureStore.settings(graph.context).getString("desk_extensions","[]"))
            List(a.length()) { parseExtension(a.getJSONObject(it).toString()) }
        }.getOrDefault(emptyList()))
    }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    fun save(items: List<JSONObject>) {
        list = items
        graph.scope.launch { graph.settings.set("desk_extensions",JSONArray(items).toString()) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            try {
                preview = withContext(Dispatchers.IO) {
                    val buffer = CharArray(32001)
                    val size = graph.context.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                        var count = 0
                        while (count < buffer.size) {
                            val n = reader.read(buffer,count,buffer.size-count)
                            if (n < 0) break
                            count += n
                        }
                        count
                    }
                    parseExtension(String(buffer,0,size))
                }
                error=""
            } catch(e: Exception) { error=e.message.orEmpty() }
        }
    }
    Button({ picker.launch("application/json") }) { Text(stringResource(R.string.import_extension)) }
    if (error.isNotBlank()) ErrorNotice(error)
    list.forEach { obj ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            ListItem(headlineContent = { Text(obj.getString("title")) },
                trailingContent = { IconButton({ save(list - obj) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) } })
            val actions = obj.getJSONArray("actions")
            repeat(actions.length()) { i ->
                val entry = actions.getJSONObject(i)
                val value = entry.getString("value")
                val type = entry.getString("type")
                if (type == "note") Text(value, Modifier.padding(12.dp))
                else TextButton({ if (type=="command") command(value) else send(value) }) {
                    Text(entry.getString("label") + " · " + type)
                }
            }
        }
    }
    preview?.let { extension ->
        AlertDialog(onDismissRequest = { preview=null }, title={ Text(extension.getString("title")) },
            text={ Column(Modifier.verticalScroll(rememberScrollState())) { TfmCodeBlock(extension.toString(2), language="json") } },
            confirmButton={ Button({
                save(list.filterNot { it.getString("title")==extension.getString("title") } + extension)
                preview=null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton={ TextButton({ preview=null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
internal fun ServerFiles(client: RemoteAgent, close: () -> Unit) {
    var directory by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun load(target: String, op: String) {
        busy=true
        scope.launch {
            try {
                val request = JSONObject().put("op",op).put("path",target)
                if (op=="save_file") request.put("text",body).put("fingerprint",fingerprint)
                val answer = client.request(request)
                if (op=="browse") {
                    val files=answer.getJSONArray("entries")
                    entries=List(files.length()) { files.getJSONObject(it) }
                    directory=target
                } else {
                    path=target
                    if (op=="open_file") body=answer.getString("text")
                    original=body
                    fingerprint=answer.getString("fingerprint")
                }
                error=""
            } catch(e: Exception) { error=e.message.orEmpty() }
            finally { busy=false }
        }
    }
    fun back() {
        if (busy) return
        when {
            original!=body -> discard=true
            path.isNotEmpty() -> path=""
            directory.isNotEmpty() -> load(directory.substringBeforeLast('/',""),"browse")
            else -> close()
        }
    }
    LaunchedEffect(client) { load("","browse") }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row {
            IconButton(::back) { Icon(Icons.Outlined.ArrowUpward,stringResource(R.string.close)) }
            Text("/"+path.ifBlank { directory }, Modifier.weight(1f))
            if (path.isNotEmpty()) TextButton({ load(path,"save_file") },enabled=!busy && body!=original) {
                Text(stringResource(R.string.save))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) ErrorNotice(error)
        if (path.isNotEmpty()) OutlinedTextField(body,{body=it},Modifier.fillMaxSize(),enabled=!busy,
            textStyle=MaterialTheme.typography.bodySmall.copy(fontFamily=FontFamily.Monospace))
        else LazyColumn {
            items(entries) { entry ->
                val folder=entry.getBoolean("folder")
                val name=entry.getString("name")
                ListItem(headlineContent={Text(name)},leadingContent={Icon(if(folder) Icons.Outlined.Folder else Icons.Outlined.Description,null)},
                    modifier=Modifier.clickable(enabled=!busy) {
                        load(listOf(directory,name).filter { it.isNotEmpty() }.joinToString("/"),if(folder)"browse" else "open_file")
                    })
            }
        }
    }
    if (discard) ConfirmDialog(stringResource(R.string.unsaved),stringResource(R.string.unsaved_body),{discard=false}) {
        discard=false
        body=original
        path=""
    }
}
