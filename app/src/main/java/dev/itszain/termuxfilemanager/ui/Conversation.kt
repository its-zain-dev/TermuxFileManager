package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.Conversation(chat: String, rows: List<MessageRecord>, active: Boolean,
                                     edit: (String) -> Unit, openFile: ((String) -> Unit)?,
                                     approve: ((String,Boolean) -> Unit)? = null,
                                     regenerate: (() -> Unit)? = null, run: ((String) -> Unit)? = null,
                                     find: String? = null, found: () -> Unit = {}) {
    val projection = remember(chat) { Transcript() }
    val items = remember(chat,rows) { projection.project(rows.filter { it.chatId == chat }) }
    val list = key(chat) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    val dragging by list.interactionSource.collectIsDraggedAsState()
    var follow by rememberSaveable(chat) { mutableStateOf(true) }
    val atBottom by remember(list) { derivedStateOf { !list.canScrollForward } }
    LaunchedEffect(dragging, atBottom) {
        if (dragging) follow = false
        else if (atBottom) follow = true
    }
    val viewport by remember(list) { derivedStateOf { list.layoutInfo.viewportEndOffset } }
    suspend fun bottom() {
        if (items.isNotEmpty()) {
            list.scrollToItem(items.lastIndex)
            list.scrollBy(Float.MAX_VALUE)
        }
    }
    LaunchedEffect(items.lastOrNull(),items.size,find,viewport,follow) {
        if (find != null) {
            val index = items.indexOfFirst { it.id == find }
            if (index >= 0) { follow = false; list.scrollToItem(index); found() }
        } else if (follow && !dragging) bottom()
    }
    val tail = items.lastOrNull { it.kind == MessageKind.FinalResponse }?.id
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (items.isEmpty() && !active) {
            Column(Modifier.align(Alignment.Center).widthIn(max=360.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(36.dp), tint=MaterialTheme.colorScheme.primary)
                Text(tr("What will you build?","ماذا سنبني اليوم؟"),style=MaterialTheme.typography.headlineSmall)
                listOf(tr("Explore this project","استكشف هذا المشروع"),tr("Review my changes","راجع التغييرات"),
                    tr("Check the development tools","افحص أدوات التطوير")).forEach { prompt ->
                    OutlinedButton({ edit(prompt) }, Modifier.fillMaxWidth()) { Text(prompt) }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            items(items, key={it.id}, contentType={it.kind}) { item ->
                ChatRow(item,active,approve,openFile,edit,if (item.id == tail) regenerate else null,run)
            }
        }
        if (!atBottom && !follow) FilledTonalIconButton({ follow=true; scope.launch { bottom() } },
            Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)) {
            Icon(Icons.Outlined.ArrowDownward,tr("Jump to latest","آخر رسالة"))
        }
    }
    if (active) {
        val tool = items.asReversed().firstNotNullOfOrNull { item -> item.tools.firstOrNull { it.running } }
        val title = ToolMetadataRegistry.spec(tool?.name.orEmpty())?.let { stringResource(it.title) }
        val retry = items.lastOrNull()?.meta?.has("retry_attempt") == true
        val label = when {
            retry -> stateName("retrying")
            tool?.state == "awaiting_approval" -> stateName(tool.state)
            else -> title ?: tr("Working","جارٍ العمل")
        }
        Row(Modifier.fillMaxWidth().clickable { follow=true; scope.launch { bottom() } }.padding(4.dp),
            verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=2.dp)
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            Elapsed(rows.lastOrNull { it.role == "agent_run" }?.time ?: items.lastOrNull { it.row.role=="user" }?.let { it.meta.optLong("timestamp",it.row.time) } ?: 0L)
        }
    }
}
