package dev.itszain.termuxfilemanager.ui

import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.features.CustomAgentTool
import dev.itszain.termuxfilemanager.features.CustomAgentTools
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

@Composable
internal fun CustomToolsPanel(query: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tools by remember { mutableStateOf(CustomAgentTools.list(context)) }
    var editor by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CustomAgentTool?>(null) }
    var error by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf<List<CustomAgentTool>?>(null) }

    DisposableEffect(context) {
        val prefs = AiSecureStore.settings(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == CustomAgentTools.KEY) tools = CustomAgentTools.list(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun change(action: () -> Unit) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                error = ""
                editor = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message.orEmpty()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                importing = withContext(Dispatchers.IO) {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        val content = StringBuilder()
                        val buffer = CharArray(8192)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            require(content.length + count <= 1_000_000) { "The tool import exceeds 1 MB." }
                            content.append(buffer, 0, count)
                        }
                        content.toString()
                    } ?: error("Could not read the tool definition.")
                    when (val json = JSONTokener(raw).nextValue()) {
                        is JSONObject -> listOf(CustomAgentTools.parse(json))
                        is JSONArray -> List(json.length()) { CustomAgentTools.parse(json.getJSONObject(it)) }
                        else -> error("Choose a JSON tool definition or an array of definitions.")
                    }
                }
                error = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message.orEmpty()
            }
        }
    }

    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.agent_custom_tools), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selected = null; error = ""; editor = true }) { Text(stringResource(R.string.agent_new_tool)) }
                OutlinedButton(onClick = { picker.launch(arrayOf("application/json", "text/plain")) }) {
                    Text(stringResource(R.string.agent_import_tool))
                }
            }
            tools.filter { query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true) }.forEach { tool ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tool.name, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
                        Text(tool.description, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { selected = tool; error = ""; editor = true }) { Text(stringResource(R.string.edit)) }
                    Switch(tool.enabled, { enabled ->
                        change { CustomAgentTools.save(context, listOf(tool.copy(enabled = enabled)), replace = tool.name) }
                    })
                }
            }
            if (error.isNotBlank() && !editor) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }

    importing?.let { definitions ->
        AlertDialog(
            onDismissRequest = { importing = null },
            title = { Text(stringResource(R.string.agent_import_tool)) },
            text = { Text(definitions.joinToString("\n") { it.name } + "\n\n" + stringResource(R.string.agent_import_help)) },
            confirmButton = {
                TextButton(onClick = {
                    importing = null
                    change { CustomAgentTools.save(context, definitions.map { it.copy(enabled = false) }, createOnly = true) }
                }) { Text(stringResource(R.string.agent_import_tool)) }
            },
            dismissButton = { TextButton(onClick = { importing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (editor) {
        val original = selected
        var name by remember(original) { mutableStateOf(original?.name.orEmpty()) }
        var description by remember(original) { mutableStateOf(original?.description.orEmpty()) }
        var parameters by remember(original) { mutableStateOf(original?.parameters.orEmpty().joinToString(", ")) }
        var script by remember(original) { mutableStateOf(original?.script.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editor = false },
            title = { Text(stringResource(if (original == null) R.string.agent_new_tool else R.string.edit)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                    OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.agent_tool_description)) })
                    OutlinedTextField(parameters, { parameters = it }, label = { Text(stringResource(R.string.agent_tool_parameters)) }, singleLine = true)
                    OutlinedTextField(script, { script = it }, label = { Text(stringResource(R.string.agent_tool_script)) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), minLines = 4, maxLines = 10)
                    Text(stringResource(R.string.agent_tool_script_help), style = MaterialTheme.typography.bodySmall)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    if (original != null) TextButton(onClick = {
                        change { CustomAgentTools.delete(context, original.name) }
                    }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val draft = CustomAgentTool(name, description, script, parameters.split(',').map(String::trim)
                        .filter(String::isNotBlank), original?.enabled ?: true)
                    change { CustomAgentTools.save(context, listOf(CustomAgentTools.parse(draft.json())), original?.name, createOnly = true) }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editor = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
