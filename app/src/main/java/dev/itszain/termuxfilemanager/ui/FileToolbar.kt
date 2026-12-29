package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.features.FilesModel
import dev.itszain.termuxfilemanager.features.FilesState
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileToolbar(
    model: FilesModel, state: FilesState, wide: Boolean, grid: Boolean,
    editPath: () -> Unit, search: () -> Unit, sort: () -> Unit, history: () -> Unit,
    navigated: () -> Unit, openTerminal: (String, String) -> Unit
) {
    val places by model.places.collectAsStateWithLifecycle()
    val tabs by model.tabs.collectAsStateWithLifecycle()
    val active by model.activeTabIndex.collectAsStateWithLifecycle()
    var folders by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val filters = listOf("all" to R.string.filter_all, "dirs" to R.string.filter_folders,
        "code" to R.string.filter_code, "docs" to R.string.filter_docs, "media" to R.string.filter_media,
        "archives" to R.string.filter_archives)
    val folderTitle = tr("Folder tabs", "تبويبات المجلدات")
    Row(Modifier.fillMaxWidth().height(48.dp).testTag("folder-bar"), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ navigated(); model.parent() }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.up), Modifier.size(20.dp))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // Show the current folder first when a long absolute path overflows.
            val scroll = rememberScrollState()
            LaunchedEffect(state.path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                val parts = state.path.split('/').filter(String::isNotEmpty)
                val absolute = state.path.startsWith("/")
                @Composable fun crumb(text: String, path: String, current: Boolean) {
                    Box(Modifier.height(48.dp).widthIn(min = 36.dp).clickable {
                        navigated()
                        model.load(path)
                    }.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                            color = if (current) cs.primary else cs.onSurfaceVariant)
                    }
                }
                crumb("/", "/", parts.isEmpty())
                parts.forEachIndexed { index, part ->
                    if (index > 0) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(14.dp), tint=cs.outline)
                    val path = parts.take(index+1).joinToString("/", prefix = if (absolute) "/" else "")
                    crumb(part, path, index == parts.lastIndex)
                }
            }
        }
        IconButton({ folders = true }) {
            BadgedBox(badge = { if (tabs.size > 1) Badge { Text(tabs.size.toString()) } }) {
                Icon(Icons.Outlined.FolderOpen, folderTitle, Modifier.size(20.dp))
            }
        }
        IconButton(search) { Icon(Icons.Outlined.Search, stringResource(R.string.search_files), Modifier.size(20.dp)) }
        IconButton({ options = true }) {
            BadgedBox(badge = { if (state.filter != "all") Badge() }) {
                Icon(Icons.Outlined.MoreVert, tr("Folder options","خيارات المجلد"), Modifier.size(20.dp))
            }
        }
    }
    if (folders) ModalBottomSheet(onDismissRequest = { folders = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(folderTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (tabs.size < 6) TextButton({ folders = false; navigated(); model.addTab() }) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.new_tab))
                }
            }
            tabs.forEachIndexed { index, tab ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    NavigationDrawerItem(label = { Text(tab.path, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)) },
                        modifier = Modifier.weight(1f), selected = index == active,
                        onClick = { folders = false; navigated(); model.selectTab(index) })
                    if (tabs.size > 1) IconButton({ model.closeTab(index) }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.close), Modifier.size(18.dp))
                    }
                }
            }
            if (!wide) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                @Composable fun location(icon: ImageVector, title: String, path: String) {
                    DropdownMenuItem(text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(icon, null) },
                        onClick = { folders = false; navigated(); model.load(path) })
                }
                location(Icons.Outlined.Home, stringResource(R.string.home), "~/")
                if (!model.graph.remote) location(Icons.Outlined.SdStorage, stringResource(R.string.shared_storage), "~/storage/shared")
                else location(Icons.Outlined.Dns, "/", "/")
                for (place in places.filter { it.favorite }) {
                    location(Icons.Outlined.Star, File(place.path).name.ifBlank { "/" }, place.path)
                }
            }
        }
    }
    if (options) ModalBottomSheet(onDismissRequest = { options = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.item_count, state.total), Modifier.weight(1f),
                    style=MaterialTheme.typography.titleMedium)
                if (state.diskTotal > 0) {
                    LinearProgressIndicator(progress = { (state.diskUsed.toFloat() / state.diskTotal).coerceIn(0f, 1f) },
                        modifier = Modifier.width(52.dp).height(4.dp))
                    Text(stringResource(R.string.storage_free_short, humanSize(state.diskFree)),
                        modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((key, title) in filters) FilterChip(state.filter == key,
                    { options = false; model.setFilter(key) }, { Text(stringResource(title)) })
            }
            @Composable fun action(icon: ImageVector, title: String, select: () -> Unit) {
                DropdownMenuItem(text = { Text(title) }, leadingIcon = { Icon(icon,null) },
                    onClick = { options = false; select() })
            }
            action(Icons.Outlined.Edit, stringResource(R.string.path), editPath)
            action(Icons.Outlined.Refresh, stringResource(R.string.refresh), model::refresh)
            action(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.sort), sort)
            action(if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                stringResource(if (grid) R.string.list_view else R.string.grid_view)) {
                scope.launch { model.graph.settings.set("grid", !grid) }
            }
            val favorite = places.any { it.path == state.path && it.favorite }
            action(if (favorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                if (favorite) tr("Remove favorite","إزالة من المفضلة") else stringResource(R.string.add_favorite)) {
                model.favorite(state.path)
            }
            if (state.gitBranch.isNotBlank()) action(Icons.Outlined.AccountTree, "Git · " + state.gitBranch) {
                openTerminal(state.path, "git status --short --branch")
            }
            action(Icons.Outlined.PieChart, stringResource(R.string.disk_usage)) { model.loadDiskUsage(state.path) }
            action(Icons.Outlined.History, stringResource(R.string.recent_operations), history)
        }
    }
}
