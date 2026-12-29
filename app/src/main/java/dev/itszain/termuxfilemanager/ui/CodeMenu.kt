package dev.itszain.termuxfilemanager.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.itszain.termuxfilemanager.graph
import kotlinx.coroutines.*

internal val LocalCodeEditor = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun CodeMenu(text: String, language: String, numbers: Boolean, toggle: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val editor = LocalCodeEditor.current
    val scope = rememberCoroutineScope()
    val suffix = when (language) {
        "python" -> "py"
        "kotlin" -> "kt"
        "javascript" -> "js"
        "typescript" -> "ts"
        else -> language.filter { it.isLetterOrDigit() }.take(8).ifBlank { "txt" }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.writer().use { it.write(text) } } }
            catch (e: Exception) { error=e.message.orEmpty() }
        }
    }
    Box {
        IconButton({ menu=true },Modifier.size(32.dp)) { Icon(Icons.Outlined.MoreVert,tr("Code actions","خيارات الكود")) }
        DropdownMenu(menu,{menu=false}) {
            DropdownMenuItem({Text(tr("Line numbers","أرقام الأسطر"))},{toggle();menu=false},trailingIcon={
                if (numbers) Icon(Icons.Outlined.Check,null)
            })
            DropdownMenuItem({Text(tr("Full screen","ملء الشاشة"))},{full=true;menu=false})
            DropdownMenuItem({Text(tr("Save as","حفظ باسم"))},{menu=false;save.launch("snippet.$suffix")})
            if (editor!=null) DropdownMenuItem({Text(tr("Create and edit","إنشاء وفتح في المحرر"))},{create=true;menu=false})
        }
    }
    if (full) Dialog({full=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                IconButton({full=false}) { Icon(Icons.Outlined.Close,tr("Close","إغلاق")) }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(LocalCodeEditor provides null) { TfmCodeBlock(text,language=language,copy=true) }
                }
            }
        }
    }
    if (create) TextEntryDialog(tr("New workspace file","ملف جديد في مساحة العمل"),
        context.graph().workspace.directory.trimEnd('/')+"/snippet.$suffix",dismiss={create=false}) { path ->
        create=false
        val graph = context.graph()
        scope.launch {
            try {
                val file = graph.files.action("create",path.substringBeforeLast('/',"~/").ifEmpty { "/" },
                    mapOf("name" to path.substringAfterLast('/')))
                val blank = graph.files.read(file)
                check(blank.text.isEmpty()) { "File changed" }
                graph.files.write(blank.copy(text=text))
                editor?.invoke(file)
            } catch (e: Exception) { error=e.message.orEmpty() }
        }
    }
    if (error.isNotBlank()) AlertDialog(onDismissRequest={error=""},text={Text(error)},
        confirmButton={TextButton({error=""}) {Text(tr("Close","إغلاق"))}})
}
