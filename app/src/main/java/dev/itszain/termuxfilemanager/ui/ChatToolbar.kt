package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R

/** Only the controls are shared with the workbench. Messages and draft edits stay in the chat. */
@Stable
internal class ChatControls(val section: MutableIntState) {
    val history = mutableStateOf(false)
    val options = mutableStateOf(false)
    val create = mutableStateOf(false)
    val files = mutableStateOf(false)
    var title by mutableStateOf("")
    var model by mutableStateOf("")
    var remote by mutableStateOf(false)
    var legacyFiles by mutableStateOf(false)
}

@Composable
internal fun rememberChatControls(): ChatControls {
    val section = rememberSaveable { mutableIntStateOf(0) }
    return remember(section) { ChatControls(section) }
}

@Composable
internal fun ChatActions(controls: ChatControls, focus: (() -> Unit)? = null, palette: (() -> Unit)? = null) {
    var expanded by remember { mutableStateOf(false) }
    var section by controls.section
    val history = stringResource(R.string.assistant_conversations)
    if (section != 0) {
        IconButton({ section = 0 }) {
            Icon(Icons.Outlined.ChatBubbleOutline, tr("Back to chat", "العودة للمحادثة"), Modifier.size(20.dp))
        }
    } else {
        IconButton({ controls.history.value = true }) {
            Icon(Icons.Outlined.History, history, Modifier.size(20.dp))
        }
    }
    if (focus != null) IconButton(focus) {
        Icon(Icons.Outlined.Fullscreen, tr("Focus","تركيز"), Modifier.size(22.dp))
    }
    Box {
        IconButton({ expanded = true }) {
            Icon(Icons.Outlined.MoreHoriz, tr("Chat menu","قائمة المحادثة"), Modifier.size(22.dp))
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.widthIn(max = 280.dp)) {
            @Composable fun item(icon: ImageVector, label: String, click: () -> Unit) {
                DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon,null,Modifier.size(20.dp)) },
                    onClick = { expanded = false; click() })
            }
            if (controls.title.isNotBlank() || controls.model.isNotBlank()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(controls.title.ifBlank { stringResource(R.string.assistant) },
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (controls.model.isNotBlank()) Text(controls.model, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
            }
            if (!controls.remote) {
                item(Icons.Outlined.Add, stringResource(R.string.new_chat)) { controls.create.value = true; section = 0 }
                if (section != 1) item(Icons.Outlined.Groups, stringResource(R.string.assistant_agents)) { section = 1 }
                if (section != 2) item(Icons.Outlined.Difference, stringResource(R.string.assistant_changes)) { section = 2 }
                if (section != 0) item(Icons.Outlined.History, history) { controls.history.value = true }
            } else if (controls.legacyFiles) {
                item(Icons.Outlined.FolderOpen, stringResource(R.string.files)) { controls.files.value = true }
            }
            item(Icons.Outlined.Tune, stringResource(R.string.assistant_options)) { controls.options.value = true }
            if (palette != null) item(Icons.Outlined.Search, stringResource(R.string.palette), palette)
        }
    }
}

/** A split pane has no navigation strip of its own. */
@Composable
internal fun PaneChatToolbar(controls: ChatControls) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(controls.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        ChatActions(controls)
    }
}
