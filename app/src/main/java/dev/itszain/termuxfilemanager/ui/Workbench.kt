package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.FileEntry
import org.json.JSONArray
import org.json.JSONObject

internal val destinationsMap = linkedMapOf("files" to R.string.files, "terminal" to R.string.terminal,
    "assistant" to R.string.assistant, "opencode" to R.string.opencode, "tools" to R.string.tools,
    "codex" to R.string.codex, "antigravity" to R.string.antigravity,
    "project" to R.string.studio, "preview" to R.string.artifact, "mission" to R.string.mission,
    "settings" to R.string.settings, "setup" to R.string.connect_termux)
internal val toolTabs = listOf("codex", "opencode", "antigravity")
internal val defaultDock = destinationsMap.keys.take(5) + toolTabs.filter { it != "opencode" }

internal data class DeskLayout(
    val tabs: List<String> = listOf("files"), val pinned: Set<String> = setOf("files"),
    val dock: List<String> = defaultDock, val split: String = "", val ratio: Float = .55f,
    val closed: List<String> = emptyList()
) {
    fun open(tab: String) = if (tab in tabs) this else copy(tabs = tabs + tab, closed = closed - tab)
    fun close(tab: String) = if (tab in pinned || tab !in tabs) this else copy(
        tabs = tabs - tab, closed = ((closed - tab) + tab).takeLast(20))
    fun closeOthers(keep: String? = null, dirty: Set<String> = emptySet()) =
        tabs.filter { it != keep && it !in dirty }.fold(this) { state, tab -> state.close(tab) }
    fun move(tab: String, by: Int): DeskLayout {
        val i = tabs.indexOf(tab)
        if (i < 0 || i + by !in tabs.indices) return this
        return copy(tabs = tabs.toMutableList().apply { removeAt(i); add(i + by, tab) })
    }
    fun json() = JSONObject().put("tabs", JSONArray(tabs)).put("pins", JSONArray(pinned.toList()))
        .put("dock", JSONArray(dock)).put("split", split).put("ratio", ratio.toDouble()).put("closed", JSONArray(closed))
    companion object {
        fun read(obj: JSONObject?): DeskLayout {
            if (obj == null) return DeskLayout()
            fun list(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { arr.optString(it) }.distinct()
            }
            val tabs = list("tabs").filter { it in destinationsMap || it.startsWith("/") || it.startsWith("~/") }
            return DeskLayout(if ("files" in tabs) tabs else listOf("files") + tabs,
                list("pins").filter { it in tabs }.toSet() + "files",
                list("dock").filter { it in defaultDock }.ifEmpty { defaultDock },
                obj.optString("split").takeIf { it in listOf("terminal","assistant","preview","files") }.orEmpty(),
                obj.optDouble("ratio", .55).toFloat().coerceIn(.25f,.75f), list("closed").filter { it !in tabs })
        }
    }
}

internal fun tabIcon(tab: String) = when (tab) {
    "assistant" -> Icons.Outlined.AutoAwesome
    "terminal" -> Icons.Outlined.Terminal
    "files" -> Icons.Outlined.FolderOpen
    "tools" -> Icons.Outlined.Widgets
    "mission" -> Icons.Outlined.Groups
    "project" -> Icons.Outlined.AccountTree
    "opencode" -> Icons.Outlined.Extension
    "codex" -> Icons.Outlined.Code
    "antigravity" -> Icons.Outlined.RocketLaunch
    "preview" -> Icons.Outlined.Visibility
    else -> Icons.Outlined.Description
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun DeskStrip(glass: Boolean, layout: DeskLayout, current: String, change: (DeskLayout) -> Unit,
                       select: (String) -> Unit, close: (String) -> Unit, menu: () -> Unit, focus: () -> Unit,
                       dirty: Set<String>, running: Boolean, chat: ChatControls?, host: String?, online: Boolean,
                       servers: () -> Unit, palette: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var sheet by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf("") }
    @Composable fun label(tab: String, modifier: Modifier) {
        val name = destinationsMap[tab]?.let { stringResource(it) } ?: tab.substringAfterLast('/')
        val mark = if (tab in dirty || tab=="assistant" && running) " ●" else ""
        Text(name+mark, modifier, style=MaterialTheme.typography.labelLarge, maxLines=1, overflow=TextOverflow.Ellipsis)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp).testTag("desk-header")
        .background(if (glass) cs.primary.copy(alpha=.06f) else cs.surface)) {
        val compactServer = host != null && maxWidth < 480.dp
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(menu) { Icon(Icons.Outlined.Menu,tr("Navigation","التنقل"), Modifier.size(22.dp)) }
            val tabSize = if (compactServer) Modifier.width(52.dp) else Modifier.weight(1f)
            Row(tabSize.fillMaxHeight().combinedClickable(onClick={sheet=true},
                onLongClick={actions=current;sheet=true}), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(if (compactServer) 2.dp else 6.dp)) {
                Icon(tabIcon(current), if (compactServer) destinationsMap[current]?.let { stringResource(it) }
                    ?: current.substringAfterLast('/') else null, Modifier.size(20.dp), tint=cs.primary)
                if (!compactServer) {
                    val panel = chat?.section?.intValue ?: 0
                    if (panel == 0) label(current,Modifier.weight(1f,fill=false))
                    else Text(stringResource(if (panel==1) R.string.assistant_agents else R.string.assistant_changes),
                        Modifier.weight(1f,fill=false), style=MaterialTheme.typography.labelLarge, maxLines=1,
                        overflow=TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.ExpandMore,tr("Open tabs","التبويبات المفتوحة"),Modifier.size(18.dp))
            }
            if (host != null) {
                val size = if (compactServer) Modifier.weight(1f) else Modifier.widthIn(max = 196.dp)
                Row(size.fillMaxHeight().clickable(onClick=servers).padding(horizontal=6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (online) Icons.Filled.Circle else Icons.Outlined.RadioButtonUnchecked,
                        if (online) tr("Connected","متصل") else tr("Offline","غير متصل"),
                        Modifier.size(10.dp), tint = if (online) LocalTfmColors.current.success else cs.error)
                    Text(host, style=MaterialTheme.typography.labelMedium.copy(
                        textDirection=androidx.compose.ui.text.style.TextDirection.Ltr),
                        color=cs.onSurfaceVariant, maxLines=1, overflow=TextOverflow.Ellipsis)
                }
            }
            if (chat != null) ChatActions(chat, focus, palette)
            else IconButton(palette) { Icon(Icons.Outlined.Search,stringResource(R.string.palette),Modifier.size(22.dp)) }
        }
    }
    if (sheet) ModalBottomSheet(onDismissRequest={sheet=false;actions=""}) {
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton({
                    val next = layout.closeOthers(dirty=dirty)
                    change(next)
                    if (current !in next.tabs) select("files")
                    sheet=false
                }) { Text(tr("Close all","إغلاق الكل")) }
                TextButton({ change(layout.closeOthers(current,dirty)); sheet=false }) { Text(tr("Close others","إغلاق البقية")) }
                layout.closed.lastOrNull()?.let { tab ->
                    TextButton({change(layout.open(tab));select(tab);sheet=false}) { Text(tr("Reopen tab","إعادة فتح")) }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tab in toolTabs) {
                    val open = tab in layout.tabs
                    FilterChip(open, {
                        if (open) close(tab) else change(layout.open(tab))
                    }, enabled = tab !in layout.pinned, label = { Text(stringResource(destinationsMap.getValue(tab))) },
                        leadingIcon = { Icon(if (open) Icons.Outlined.Close else Icons.Outlined.Add, null, Modifier.size(16.dp)) })
                }
            }
            LazyColumn(Modifier.weight(1f,fill=false)) {
                items(layout.tabs,key={it}) { tab ->
                    val pinned = tab in layout.pinned
                    val live by rememberUpdatedState(layout)
                    Row(Modifier.fillMaxWidth().animateItem().background(if (tab==current) cs.primaryContainer else cs.surfaceContainerLow,
                        MaterialTheme.shapes.small).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Outlined.DragHandle,tr("Reorder","تغيير الترتيب"),Modifier.size(36.dp).pointerInput(tab) {
                            var shift=0f
                            detectVerticalDragGestures(onDragStart={shift=0f}) { event, dy ->
                                event.consume()
                                shift+=dy
                                if (kotlin.math.abs(shift)>42.dp.toPx()) {
                                    change(live.move(tab,if (shift>0) 1 else -1))
                                    shift=0f
                                }
                            }
                        })
                        Icon(tabIcon(tab),null,Modifier.size(18.dp))
                        label(tab,Modifier.weight(1f).combinedClickable(onClick={select(tab);sheet=false;actions=""},
                            onLongClick={actions=tab}).padding(12.dp))
                        if (tab!="files") IconButton({change(layout.copy(pinned=if (pinned) layout.pinned-tab else layout.pinned+tab))}) {
                            Icon(Icons.Outlined.PushPin,stringResource(R.string.pin_tab),tint=if (pinned) cs.primary else cs.outline)
                        }
                        if (!pinned) IconButton({close(tab);sheet=false}) { Icon(Icons.Outlined.Close,stringResource(R.string.close)) }
                    }
                    if (actions==tab) TextButton({ change(layout.closeOthers(tab,dirty)); select(tab); sheet=false; actions="" }) {
                        Text(tr("Keep this tab","الإبقاء على هذا التبويب"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeskPanes(layout: DeskLayout, change: (DeskLayout) -> Unit, primary: @Composable () -> Unit, secondary: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // IME insets change maxHeight. Replacing the Row/Column would dispose the
        // editor and chat fields, dropping focus while the keyboard is opening.
        val horizontal = maxWidth >= 680.dp ||
            androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val split = layout.split.isNotBlank()
        val ratio by rememberUpdatedState(layout.ratio)
        val total = if (horizontal) constraints.maxWidth else constraints.maxHeight
        val grip = rememberDraggableState { delta -> change(layout.copy(ratio = (ratio + delta / total.coerceAtLeast(1)).coerceIn(.25f,.75f))) }
        val handle = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .draggable(grip, if (horizontal) Orientation.Horizontal else Orientation.Vertical,
                reverseDirection = horizontal && LocalLayoutDirection.current == LayoutDirection.Rtl)
        if (horizontal) Row(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().weight(if (split) ratio else 1f)) { primary() }
            if (split) {
                Box(Modifier.fillMaxHeight().width(14.dp).then(handle), contentAlignment = Alignment.Center) {
                    VerticalDivider(Modifier.height(48.dp), thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                }
                Box(Modifier.fillMaxHeight().weight(1f - ratio)) { secondary() }
            }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(if (split) ratio else 1f)) { primary() }
            if (split) {
                Box(Modifier.fillMaxWidth().height(16.dp).then(handle), contentAlignment = Alignment.Center) {
                    HorizontalDivider(Modifier.width(48.dp), thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                }
                Box(Modifier.fillMaxWidth().weight(1f - ratio)) { secondary() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommandPalette(layout: DeskLayout, files: List<FileEntry>, change: (DeskLayout) -> Unit,
                            select: (String) -> Unit, dismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.palette)) }, trailingIcon = { Text("Ctrl ⇧ P  ") })
            val choices = destinationsMap.map { (k,v) -> k to stringResource(v) } +
                files.filterNot { it.directory }.map { it.path to it.name }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                item {
                    Text(stringResource(R.string.split_view), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("terminal","assistant","preview","files").forEach { key ->
                            FilterChip(layout.split == key, {
                                change(layout.copy(split = if (key == layout.split) "" else key)); dismiss()
                            }, { Text(stringResource(destinationsMap.getValue(key))) })
                        }
                    }
                    Text(stringResource(R.string.dock_hint), style = MaterialTheme.typography.labelMedium)
                }
                items(choices.filter { it.second.contains(query,true) || it.first.contains(query,true) }) { (id,label) ->
                    ListItem(modifier = Modifier.clickable { dismiss(); select(id) },
                        headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(if (id in destinationsMap) Icons.Outlined.GridView else Icons.Outlined.Description, null) },
                        trailingContent = {
                            if (id in defaultDock) FilterChip(id in layout.dock, {
                                val next = if (id in layout.dock) layout.dock - id else layout.dock + id
                                if (next.isNotEmpty()) change(layout.copy(dock = next))
                            }, { Text((layout.dock.indexOf(id)+1).takeIf { it > 0 }?.toString() ?: "+") })
                        })
                }
            }
        }
    }
}
