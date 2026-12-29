package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.features.EditorModel
import kotlinx.coroutines.*

internal fun completions(text: String, cursor: Int): List<String> {
    val prefix = text.substring((cursor-60).coerceAtLeast(0),cursor).takeLastWhile { it.isLetterOrDigit() || it == '_' }
    if (prefix.length < 2) return emptyList()
    return Regex("[a-zA-Z_][a-zA-Z_0-9]*").findAll(text).map { it.value }
        .filter { it != prefix && it.startsWith(prefix) }.distinct().take(5).toList()
}

@Composable
internal fun MiniMap(text: String, scroll: ScrollState, modifier: Modifier) {
    val lines = remember(text) { text.lines().map { it.trimEnd().length.coerceAtMost(80) } }
    val scope = rememberCoroutineScope()
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.pointerInput(scroll) {
        detectTapGestures { pos -> scope.launch { scroll.scrollTo((scroll.maxValue * pos.y / size.height).toInt()) } }
    }) {
        val delta = (size.height/lines.size).coerceAtMost(4f)
        val stride = (lines.size / size.height.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        for (i in lines.indices step stride) {
            drawLine(color.copy(alpha=.45f),Offset(0f,i*delta),Offset(size.width*lines[i]/80f,i*delta),1f)
        }
        val y = (size.height-12f)*scroll.value/scroll.maxValue.coerceAtLeast(1)
        drawLine(color,Offset(0f,y),Offset(size.width,y),3f)
    }
}

@Composable
internal fun EditorAssist(model: EditorModel, doc: TextFieldValue, language: String, insert: (String) -> Unit) {
    val graph = model.graph
    val prefs = AiSecureStore.settings(graph.context)
    val provider = AiSecureStore.getActiveProvider(graph.context)
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var suggestion by remember(doc) { mutableStateOf("") }
    var error by remember(doc) { mutableStateOf("") }
    val local = remember(doc) { if (doc.selection.collapsed && doc.text.length < 120000) completions(doc.text,doc.selection.end) else emptyList() }
    val prefix = doc.text.take(doc.selection.min).takeLastWhile { it.isLetterOrDigit() || it == '_' }
    if (!graph.remote && !prefs.getBoolean("agent_remote",false) && provider != "opencode") {
        IconButton({ confirm = true },enabled = !pending) {
            if (pending) CircularProgressIndicator(Modifier.size(18.dp))
            else Icon(Icons.Outlined.AutoAwesome,stringResource(R.string.complete_code))
        }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    if (suggestion.isNotBlank()) AssistChip({ insert(suggestion); suggestion="" },
        { Text(suggestion.take(120),maxLines=1) }, leadingIcon={ Icon(Icons.Outlined.Check,stringResource(R.string.local_completion)) })
    for (word in local) AssistChip({ insert(word.drop(prefix.length)) }, { Text(word) })
    if (confirm) AlertDialog(onDismissRequest={confirm=false}, title={Text(stringResource(R.string.complete_code))},
        text={Text(stringResource(R.string.editor_assist)+"\n"+provider)},
        confirmButton={Button({
            confirm=false
            pending=true
            scope.launch {
                try {
                    val task = "Complete $language at <CURSOR>. Return only the new text to insert. Do not call tools.\n" +
                        doc.text.take(doc.selection.min).takeLast(4000) + "<CURSOR>" + doc.text.drop(doc.selection.max).take(1200)
                    val req = AiRequest(provider,listOf("user" to task), model=AiSecureStore.getModel(graph.context,provider))
                    graph.ai.stream(req).collect { event ->
                        if (event is AiEvent.Complete) suggestion = artifacts(event.value).firstOrNull()?.source ?: event.value
                    }
                } catch (e: CancellationException) { throw e }
                catch(e: Exception) { error=e.message.orEmpty().take(100) }
                finally { pending=false }
            }
        }) { Text(stringResource(R.string.send)) } },
        dismissButton={TextButton({confirm=false}) { Text(stringResource(R.string.cancel)) } })
}
