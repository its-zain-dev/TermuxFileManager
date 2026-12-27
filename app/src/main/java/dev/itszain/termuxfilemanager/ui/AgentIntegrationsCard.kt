package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.AgentEmbeddings
import dev.itszain.termuxfilemanager.data.AgentHttp
import dev.itszain.termuxfilemanager.data.AgentMcp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun AgentIntegrationsCard(graph: AppGraph) {
    val prefs = AiSecureStore.settings(graph.context)
    val scope = rememberCoroutineScope()
    var teamLimit by remember { mutableStateOf(prefs.getInt("agent_team_parallelism", 0).toString()) }
    var github by remember { mutableStateOf(prefs.getBoolean("agent_github_enabled", false)) }
    var mcp by remember { mutableStateOf(prefs.getBoolean("agent_mcp_enabled", false)) }
    var mcpServers by remember {
        mutableStateOf(runCatching { JSONArray(prefs.getString("agent_mcp_servers", "[]")).toString(2) }.getOrDefault("[]"))
    }
    var embeddingEndpoint by remember { mutableStateOf(prefs.getString("agent_embedding_endpoint", "").orEmpty()) }
    var embeddingModel by remember { mutableStateOf(prefs.getString("agent_embedding_model", "").orEmpty()) }
    var credential by remember { mutableStateOf<Pair<String, String>?>(null) }
    var savedServers by remember { mutableStateOf(runCatching { AgentMcp.parseServers(mcpServers) }.getOrDefault(emptyList())) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val saved = stringResource(R.string.saved)

    fun save(work: suspend () -> Unit) {
        scope.launch {
            saving = true
            try {
                withContext(Dispatchers.IO) { work() }
                failed = false
                message = saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed = true
                message = error.message.orEmpty()
            } finally {
                saving = false
            }
        }
    }

    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.agent_integrations), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(teamLimit, { teamLimit = it }, label = { Text(stringResource(R.string.agent_team_limit)) },
                supportingText = { Text(stringResource(R.string.agent_team_limit_help)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.agent_github_tools), Modifier.weight(1f))
                Switch(github, { github = it })
            }
            Text(stringResource(R.string.agent_github_setup), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(stringResource(R.string.agent_embeddings_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.agent_embeddings_help), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(embeddingEndpoint, { embeddingEndpoint = it },
                label = { Text(stringResource(R.string.agent_embedding_endpoint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(embeddingModel, { embeddingModel = it },
                label = { Text(stringResource(R.string.agent_embedding_model)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val embeddingsKey = remember(embeddingEndpoint) { runCatching { AgentEmbeddings.credentialKey(embeddingEndpoint) }.getOrNull() }
            TextButton(enabled = !saving && embeddingsKey != null, onClick = {
                embeddingsKey?.let { credential = it to "Embeddings" }
            }) { Text(stringResource(R.string.agent_token)) }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.agent_mcp_tools), Modifier.weight(1f))
                Switch(mcp, { mcp = it })
            }
            Text(stringResource(R.string.agent_mcp_help), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(mcpServers, { mcpServers = it }, label = { Text(stringResource(R.string.agent_mcp_servers)) },
                placeholder = { Text("""[{"name":"local","url":"http://127.0.0.1:8000/mcp"}]""") },
                minLines = 2, maxLines = 8, modifier = Modifier.fillMaxWidth())
            savedServers.forEach { server ->
                TextButton(enabled = !saving, onClick = { credential = AgentMcp.credentialKey(server) to server.name }) {
                    Text(stringResource(R.string.agent_server_token, server.name))
                }
            }
            if (message.isNotBlank()) Text(message, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Button(enabled = !saving, onClick = {
                val count = teamLimit.toIntOrNull()
                val gh = github
                val enabled = mcp
                val servers = mcpServers
                val url = embeddingEndpoint.trim()
                val embedModel = embeddingModel.trim()
                save {
                    require(count != null && count >= 0) { "Enter a nonnegative team limit." }
                    require(url.isBlank() == embedModel.isBlank()) { "Provide both the embedding endpoint and model, or leave both blank." }
                    if (url.isNotBlank()) AgentHttp.endpoint(url)
                    val settings = AgentMcp.parseServers(servers)
                    graph.settings.set("agent_team_parallelism", count)
                    graph.settings.set("agent_github_enabled", gh)
                    graph.settings.set("agent_mcp_servers", JSONArray(settings.map {
                        JSONObject().put("name", it.name).put("url", it.url.toString())
                    }).toString())
                    graph.settings.set("agent_mcp_enabled", enabled)
                    graph.settings.set("agent_embedding_endpoint", url)
                    graph.settings.set("agent_embedding_model", embedModel)
                    graph.mcp.reset()
                    withContext(Dispatchers.Main) { savedServers = settings }
                }
            }) { Text(stringResource(R.string.save)) }
        }
    }
    credential?.let { (key, name) ->
        var secret by remember(key) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { credential = null },
            title = { Text(stringResource(R.string.agent_server_token, name)) },
            text = {
                OutlinedTextField(secret, { secret = it }, label = { Text(stringResource(R.string.agent_token)) },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    supportingText = { Text(stringResource(R.string.agent_token_help)) })
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = secret
                    credential = null
                    save { AiSecureStore.saveKey(graph.context, key, value); graph.mcp.reset() }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { credential = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
