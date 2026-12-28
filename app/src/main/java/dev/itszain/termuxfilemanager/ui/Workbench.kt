package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.FileEntry
import org.json.JSONArray
import org.json.JSONObject

internal val destinationsMap = linkedMapOf("files" to R.string.files, "terminal" to R.string.terminal,
    "assistant" to R.string.assistant, "opencode" to R.string.opencode, "tools" to R.string.tools,
    "project" to R.string.studio, "preview" to R.string.artifact, "mission" to R.string.mission,
    "settings" to R.string.settings, "setup" to R.string.connect_termux)
internal val defaultDock = destinationsMap.keys.take(5)

internal data class DeskLayout(
    val tabs: List<String> = listOf("files"), val pinned: Set<String> = setOf("files"),
    val dock: List<String> = defaultDock, val split: String = "", val ratio: Float = .55f
) {
    fun open(tab: String) = if (tab in tabs) this else copy(tabs = tabs + tab)
    fun close(tab: String) = if (tab in pinned) this else copy(tabs = tabs - tab)
    fun move(tab: String, by: Int): DeskLayout {
        val i = tabs.indexOf(tab)
        if (i < 0 || i + by !in tabs.indices) return this
        return copy(tabs = tabs.toMutableList().apply { removeAt(i); add(i + by, tab) })
    }
    fun json() = JSONObject().put("tabs", JSONArray(tabs)).put("pins", JSONArray(pinned.toList()))
        .put("dock", JSONArray(dock)).put("split", split).put("ratio", ratio.toDouble())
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
                obj.optDouble("ratio", .55).toFloat().coerceIn(.25f,.75f))
        }
    }
}

@Composable
internal fun DeskStrip(glass: Boolean, layout: DeskLayout, current: String, change: (DeskLayout) -> Unit,
                       select: (String) -> Unit, close: (String) -> Unit, palette: () -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(current, current in layout.tabs) { layout.tabs.indexOf(current).takeIf { it >= 0 }?.let { state.animateScrollToItem(it) } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cs = MaterialTheme.colorScheme
    Box(Modifier.background(cs.surfaceContainerLow)) {
        if (glass) Box(Modifier.matchParentSize().blur(18.dp).background(Brush.horizontalGradient(
            listOf(cs.primary.copy(alpha=.28f), cs.surface.copy(alpha=.12f), cs.tertiary.copy(alpha=.25f)))))
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(palette, Modifier.size(40.dp)) { Icon(Icons.Outlined.Search, stringResource(R.string.palette)) }
            LazyRow(Modifier.weight(1f), state = state, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                items(layout.tabs, key = { it }) { tab ->
                    val name = destinationsMap[tab]?.let { stringResource(it) } ?: tab.substringAfterLast('/')
                    val active = current == tab
                    val pinned = tab in layout.pinned
                    val latest by rememberUpdatedState(layout)
                    Surface(onClick = { select(tab) }, shape = RoundedCornerShape(12.dp),
                        color = if (active) cs.primaryContainer else cs.surfaceContainer,
                        modifier = Modifier.animateItem().pointerInput(tab, rtl) {
                            var dx = 0f
                            detectDragGesturesAfterLongPress(onDragStart = { dx = 0f }) { event, amount ->
                                event.consume()
                                dx += if (rtl) -amount.x else amount.x
                                if (kotlin.math.abs(dx) > 60.dp.toPx()) {
                                    change(latest.move(tab, if (dx > 0) 1 else -1))
                                    dx = 0f
                                }
                            }
                        }) {
                        Row(Modifier.height(36.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.widthIn(max = 155.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge)
                            if (tab != "files") IconButton({
                                change(if (pinned) layout.copy(pinned = layout.pinned - tab) else layout.copy(pinned = layout.pinned + tab))
                            }, Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.PushPin, stringResource(R.string.pin_tab), Modifier.size(14.dp),
                                    tint = if (pinned) cs.primary else cs.onSurfaceVariant.copy(alpha = .55f))
                            }
                            if (!pinned) IconButton({ close(tab) }, Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.close), Modifier.size(16.dp))
                            } else Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
            IconButton({ select("settings") }, Modifier.size(38.dp)) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.settings), Modifier.size(20.dp))
            }
            IconButton({ if (layout.split.isBlank()) palette() else change(layout.copy(split = "")) }, Modifier.size(40.dp)) {
                Icon(if (layout.split.isBlank()) Icons.Outlined.VerticalSplit else Icons.Outlined.CloseFullscreen, stringResource(R.string.split_view))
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
