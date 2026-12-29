package dev.itszain.termuxfilemanager.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

internal object ToolMetadataRegistry {
    fun icon(name: String): ImageVector = when {
        name in setOf("list_files","project_inspect") -> Icons.Outlined.FolderOpen
        name in setOf("write_file","create_file","edit_file") -> Icons.Outlined.EditNote
        name == "read_file" -> Icons.Outlined.Description
        name == "run_shell" -> Icons.Outlined.Terminal
        name.startsWith("git") -> Icons.Outlined.AccountTree
        name.startsWith("team_") || name.startsWith("spawn_") -> Icons.Outlined.Groups
        name.contains("search") || name == "grep_files" -> Icons.Outlined.Search
        name == "generate_image" -> Icons.Outlined.Image
        name == "browser" -> Icons.Outlined.Language
        name == "update_plan" -> Icons.Outlined.Checklist
        name.contains("skill") || name.contains("memory") -> Icons.Outlined.Bookmarks
        else -> Icons.Outlined.Extension
    }
    fun spec(name: String) = AgentTools.find(if (name == "spawn_agent") "spawn_agents" else name)
}

@Composable
internal fun stateName(state: String) = when (state) {
    "pending","queued" -> tr("Pending","بانتظار التنفيذ")
    "awaiting_approval","waiting" -> stringResource(R.string.at_waiting)
    "running","streaming" -> stringResource(R.string.at_running)
    "retrying" -> tr("Retrying","إعادة المحاولة")
    "failed" -> stringResource(R.string.at_failed)
    "declined" -> tr("Declined","مرفوض")
    "cancelled","interrupted","stopped" -> tr("Stopped","متوقف")
    "blocked" -> tr("Blocked","متعثر")
    "complete","done" -> stringResource(R.string.at_complete)
    else -> state
}

@Composable
private fun StateMark(state: String) {
    val colors = MaterialTheme.colorScheme
    val (icon, color) = when (state) {
        "failed","blocked" -> Icons.Outlined.ErrorOutline to colors.error
        "complete","done" -> Icons.Outlined.CheckCircle to colors.primary
        "running","streaming" -> Icons.Outlined.RadioButtonChecked to colors.primary
        "retrying" -> Icons.Outlined.Refresh to colors.secondary
        "awaiting_approval","waiting" -> Icons.Outlined.LockClock to LocalTfmColors.current.warning
        "pending","queued" -> Icons.Outlined.RadioButtonUnchecked to colors.outline
        else -> Icons.Outlined.Block to colors.outline
    }
    Icon(icon, stateName(state), Modifier.size(17.dp), tint = color)
}

@Composable
internal fun Elapsed(start: Long) {
    if (start <= 0) return
    var seconds by remember(start) { mutableLongStateOf(0) }
    LaunchedEffect(start) {
        while (true) {
            seconds = ((System.currentTimeMillis() - start) / 1000).coerceAtLeast(0)
            delay(1000)
        }
    }
    Text(String.format(Locale.ROOT,"%d:%02d", seconds / 60, seconds % 60), style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun PlanView(item: TranscriptItem, active: Boolean) {
    val steps = item.meta.optJSONArray("steps") ?: return
    val rows = List(steps.length().coerceAtMost(24)) { steps.optJSONObject(it) ?: JSONObject() }
    var open by rememberSaveable { mutableStateOf(active) }
    val done = rows.count { it.optString("status") == "complete" }
    Column(Modifier.fillMaxWidth().animateContentSize().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text(item.meta.optString("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("$done / " + rows.size, color = MaterialTheme.colorScheme.primary)
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, tr("Steps","الخطوات"))
        }
        for (step in rows) {
            val state = step.optString("status")
            if (open || state in setOf("running","blocked","failed")) Row(verticalAlignment = Alignment.CenterVertically) {
                StateMark(state)
                Text(step.optString("label"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = if (state == "running") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ActivityGroup(tools: List<Activity>, approve: ((String, Boolean) -> Unit)?, openFile: ((String) -> Unit)?) {
    val live = tools.any { it.running }
    var open by rememberSaveable { mutableStateOf(live) }
    LaunchedEffect(live) { open = live }
    val cs = MaterialTheme.colorScheme
    val head = tools.first()
    val spec = ToolMetadataRegistry.spec(head.name)
    val label = spec?.let { stringResource(it.title) } ?: head.name
    val failed = tools.count { it.failed }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (tools.size > 1) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StateMark(if (live) "running" else if (failed > 0) "failed" else head.state)
                Text("$label · " + tools.count { it.state == "complete" } + " / " + tools.size,
                    Modifier.weight(1f),style = MaterialTheme.typography.titleSmall)
                if (failed > 0) Text("$failed " + stateName("failed"), color = cs.error)
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, tr("Activity","النشاط"))
            }
        }
        for (tool in tools) key(tool.id) {
            val waiting = tool.state == "awaiting_approval"
            val output = remember(tool.output) { runCatching { JSONObject(tool.output) }.getOrNull() }
            if (tool.name == "generate_image") output?.optString("preview")?.takeIf { it.isNotBlank() }?.let { ChatImage(it, label, true) }
            if (tools.size == 1 || open || waiting) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                val title = tool.target.substringAfterLast('/').ifBlank { tool.target }
                val reason = tool.args.optString("reason").ifBlank { tool.args.optString("query") }
                val summary = when {
                    tool.failed -> Secrets.mask(output?.optString("error").orEmpty()).take(200)
                    output?.has("text") == true -> output.optString("text").length.toString()+" "+tr("characters","حرف")
                    output?.has("matches") == true -> (output.optJSONArray("matches")?.length() ?: 0).toString()+" "+tr("matches","تطابق")
                    output?.has("total") == true -> output.optInt("total").toString() + " " + tr("results","نتيجة")
                    output?.has("exit_code") == true -> tr("Exit","رمز الخروج") + " " + output.optInt("exit_code")
                    output?.has("exit") == true -> tr("Exit","رمز الخروج") + " " + output.optInt("exit")
                    else -> ""
                }
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(ToolMetadataRegistry.icon(tool.name), null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(listOf(label,title).filter { it.isNotBlank() }.joinToString("  "), maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        val description = reason.ifBlank {
                            tool.args.optString("command").ifBlank { spec?.let { stringResource(it.description) }.orEmpty() }
                        }
                        if (description.isNotBlank()) Text(description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Text(listOf(stateName(tool.state),summary).filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = if (tool.failed) cs.error else if (tool.state=="complete") cs.primary else cs.onSurfaceVariant)
                    }
                    if (tool.elapsed >= 0) Text(String.format(Locale.ROOT,"%.1f",tool.elapsed/1000f) + tr(" s"," ث"),style = MaterialTheme.typography.labelMedium.copy(textDirection=TextDirection.Ltr))
                    else if (tool.state == "running") Elapsed(tool.started)
                    StateMark(tool.state)
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, tr("Details","التفاصيل"), Modifier.size(18.dp))
                }
                if (expanded || waiting) {
                    val detail = remember(tool) {
                        listOf(tool.name,tool.args.toString(2),tool.preview,Secrets.redactJson(tool.output))
                            .filter(String::isNotBlank).distinct().joinToString("\n\n")
                    }
                    Box(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) { CodeText(detail,copy=true) }
                    val path = tool.args.optString("path")
                    if (!waiting && openFile != null && path.isNotBlank() &&
                        tool.name in setOf("read_file","write_file","create_file","edit_file")) {
                        TextButton({ openFile(path) }) { Text(tr("Open file","فتح الملف")) }
                    }
                }
                if (waiting && approve != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ approve(tool.id,true) }) { Text(stringResource(R.string.approve)) }
                    OutlinedButton({ approve(tool.id,false) }) { Text(stringResource(R.string.decline)) }
                }
            }
        }
    }
}

@Composable
internal fun ChatRow(item: TranscriptItem, active: Boolean,
                     approve: ((String,Boolean) -> Unit)? = null, openFile: ((String) -> Unit)? = null,
                     edit: ((String) -> Unit)? = null, regenerate: (() -> Unit)? = null,
                     run: ((String) -> Unit)? = null) {
    val row = item.row
    val cs = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val user = item.kind == MessageKind.UserMessage
    when (item.kind) {
        MessageKind.ToolCall -> ActivityGroup(item.tools,approve,openFile)
        MessageKind.TaskPlan -> PlanView(item,active)
        MessageKind.Error -> ErrorNotice(Secrets.mask(row.text))
        MessageKind.TaskStatus -> Text(errorText(row.text),color=cs.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
        MessageKind.ProgressUpdate -> SelectionContainer {
            Text(if (row.text == "retrying") stateName(row.text) else row.text, style=MaterialTheme.typography.bodyMedium,
                color=cs.onSurfaceVariant, modifier=Modifier.padding(vertical=4.dp))
        }
        MessageKind.ToolResult -> Unit
        else -> Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
            val image = item.meta.optString("image")
            if (user && image.isNotBlank()) image.lines().forEach { ChatImage(it,tr("Attachment","مرفق"),true) }
            if (user) {
                Box(Modifier.fillMaxWidth(.91f),contentAlignment = Alignment.CenterEnd) {
                    SelectionContainer {
                        Text(row.text, Modifier.background(cs.primaryContainer.copy(alpha=.72f), RoundedCornerShape(16.dp,16.dp,4.dp,16.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                            style=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content))
                    }
                }
            } else if (row.role == "summary") {
                var show by rememberSaveable { mutableStateOf(false) }
                TextButton({ show = !show }) { Text(tr("Conversation summary","ملخص المحادثة")) }
                if (show) TfmMarkdownView(row.text)
            } else {
                if (row.text.isNotBlank()) TfmMarkdownView(row.text, run)
                if (row.status == "streaming") LinearProgressIndicator(Modifier.width(48.dp).padding(vertical=8.dp))
                if (row.status in setOf("interrupted","failed")) Text(stateName(row.status),color=cs.error)
            }
            if (row.status == "complete" && row.text.isNotBlank()) Row {
                IconButton({ clipboard.setText(AnnotatedString(row.text)) }, Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.ContentCopy,stringResource(R.string.copy),Modifier.size(17.dp),cs.onSurfaceVariant)
                }
                if (user && edit != null) IconButton({ edit(row.text) },Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Edit,tr("Edit and resend","تعديل وإعادة إرسال"),Modifier.size(17.dp),cs.onSurfaceVariant)
                }
                if (!user && !active && regenerate != null) IconButton(regenerate,Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Refresh,stringResource(R.string.regenerate),Modifier.size(18.dp),cs.onSurfaceVariant)
                }
            }
        }
    }
}
