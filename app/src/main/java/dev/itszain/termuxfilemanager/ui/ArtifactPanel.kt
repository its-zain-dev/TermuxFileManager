package dev.itszain.termuxfilemanager.ui

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.delay

internal data class Artifact(val language: String, val source: String)
internal fun artifacts(text: String) = Regex("```([a-zA-Z0-9_+#.-]*)\\s*\\n([\\s\\S]*?)```").findAll(text)
    .map { Artifact(it.groupValues[1].lowercase(), it.groupValues[2]) }.toList()

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ArtifactPanel(editor: EditorModel, model: WorkspaceModel, files: FilesModel, open: (String,Int) -> Unit) {
    val doc by editor.state.collectAsStateWithLifecycle()
    val messages by model.messages.collectAsStateWithLifecycle()
    val dir by files.state.collectAsStateWithLifecycle()
    val snippets = remember(messages) {
        messages.asReversed().filter { it.role == "assistant" && it.status == "complete" }
            .flatMap { artifacts(it.text) }.take(30)
    }
    var index by remember(doc.path) { mutableIntStateOf(if (doc.path.isBlank()) 0 else -1) }
    var name by remember { mutableStateOf("") }
    var save by remember { mutableStateOf(false) }
    val current = if (index == -1) Artifact(doc.path.substringAfterLast('.').lowercase(), doc.text) else snippets.getOrNull(index)
    var scripts by remember(current) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(index == -2, { index = -2 }, { Text("URL") })
            if (doc.path.isNotBlank()) FilterChip(index == -1, { index = -1 }, { Text(doc.path.substringAfterLast('/')) })
            snippets.forEachIndexed { i, snippet ->
                FilterChip(index == i, { index = i }, { Text("#${i+1} ${snippet.language}") })
            }
        }
        if (index == -2) { LiveSite(); return@Column }
        if (current == null) { Text(stringResource(R.string.preview_empty)); return@Column }
        val web = current.language in listOf("html","htm","svg","js","javascript","css")
        Row {
            if (index >= 0) TextButton({ save = true }) { Text(stringResource(R.string.save)) }
            if (web) FilterChip(scripts, { scripts = !scripts }, { Text(stringResource(R.string.offline_scripts)) })
        }
        if (web) {
            var page by remember(current) { mutableStateOf("") }
            LaunchedEffect(current) {
                delay(350)
                page = when (current.language) {
                    "javascript", "js" -> "<script>${current.source}</script>"
                    "css" -> "<style>${current.source}</style><h1>CodeSkiff</h1><button>Button</button>"
                    else -> current.source
                }
            }
            key(scripts) {
                AndroidView(factory = { ctx ->
                    WebView(ctx).apply {
                        settings.allowContentAccess = false
                        settings.allowFileAccess = false
                        settings.blockNetworkLoads = true
                        settings.javaScriptEnabled = scripts
                        webViewClient = object : WebViewClient() {
                            @Deprecated("Legacy Android")
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?) = true
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        }
                    }
                }, modifier = Modifier.fillMaxSize(), onRelease = { it.destroy() }, update = {
                    if (it.tag != page) {
                        it.tag = page
                        it.loadDataWithBaseURL(null, "<meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; form-action 'none'\">" + page, "text/html","UTF-8",null)
                    }
                })
            }
        } else Column(Modifier.verticalScroll(rememberScrollState())) {
            if (current.language in listOf("md","markdown")) TfmMarkdownView(current.source)
            else TfmCodeBlock(current.source, language = current.language, copy = true)
        }
        if (save) AlertDialog(onDismissRequest = { save = false },
            title = { Text(dir.path) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }) },
            confirmButton = { Button({
                files.createFileWithContent(dir.path, name, current.source) { open(it,1) }
                save = false
            }, enabled = name.isNotBlank() && '/' !in name) { Text(stringResource(R.string.save)) } })
    }
}
