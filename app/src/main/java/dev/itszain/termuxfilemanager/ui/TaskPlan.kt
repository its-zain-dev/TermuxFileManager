package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.AiEvent
import dev.itszain.termuxfilemanager.core.AiRequest
import kotlinx.coroutines.CancellationException

/** Drafting never goes through the tool executor. Only the edited, accepted plan starts a turn. */
@Composable
internal fun TaskPlan(graph: AppGraph, provider: String, task: String, dismiss: () -> Unit, accept: (String) -> Unit) {
    var plan by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(task, provider) {
        try {
            val instruction = "Draft an editable numbered implementation plan in the user's language. Include validation steps. Do not execute anything or call tools. Task:\n$task"
            val request = AiRequest(provider, listOf("user" to instruction), model = AiSecureStore.getModel(graph.context, provider))
            graph.ai.stream(request).collect { event ->
                when (event) {
                    is AiEvent.Text -> plan += event.value
                    is AiEvent.Complete -> plan = event.value
                    else -> Unit
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { error = e.message.orEmpty() }
        finally { loading = false }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.task_plan)) },
        text = {
            Column {
                if (loading) LinearProgressIndicator()
                if (error.isNotBlank()) ErrorNotice(error)
                OutlinedTextField(plan, { plan = it }, readOnly = loading, minLines = 5, maxLines = 14)
            }
        },
        confirmButton = {
            Button({ accept("$task\n\n[Approved plan — execute and verify]\n$plan") }, enabled = !loading && plan.isNotBlank()) {
                Text(stringResource(R.string.execute_plan))
            }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
