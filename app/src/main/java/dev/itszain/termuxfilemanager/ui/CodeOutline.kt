package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.R

/** Indentation-based folds never rewrite or hide text inside the editable buffer. */
internal fun foldEnds(lines: List<String>): Map<Int, Int> {
    val open = mutableListOf<Pair<Int, Int>>()
    val ends = mutableMapOf<Int, Int>()
    lines.forEachIndexed { i, line ->
        if (line.isBlank()) return@forEachIndexed
        val depth = line.indexOfFirst { !it.isWhitespace() }
        while (open.isNotEmpty() && open.last().second >= depth) {
            val start = open.removeAt(open.lastIndex).first
            if (i > start + 1) ends[start] = i
        }
        open.add(i to depth)
    }
    for ((start, _) in open) if (lines.size > start + 1) ends[start] = lines.size
    return ends
}

internal fun replaceLocations(text: String, locations: Set<Int>, pattern: String, value: String) = buildString {
    require(pattern.isNotEmpty())
    var pos = 0
    for (start in locations.sorted()) {
        require(start >= pos && text.startsWith(pattern, start))
        append(text, pos, start)
        append(value)
        pos = start + pattern.length
    }
    append(text, pos, text.length)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CodeOutline(text: String, initial: String, jump: (Int) -> Unit, edit: (String) -> Unit, close: () -> Unit) {
    val lines = remember(text) { text.split('\n') }
    val ends = remember(lines) { foldEnds(lines) }
    val starts = remember(lines) { lines.runningFold(0) { offset, line -> offset + line.length + 1 } }
    var query by remember { mutableStateOf(initial.takeIf { '\n' !in it }.orEmpty()) }
    var value by remember { mutableStateOf("") }
    var folded by remember { mutableStateOf(emptySet<Int>()) }
    var selected by remember(query) { mutableStateOf(emptySet<Int>()) }
    val visible = remember(query, folded, lines) {
        buildList {
            var i = 0
            while (i < lines.size) {
                if (query.isEmpty()) {
                    add(i to starts[i])
                    i = if (i in folded) ends.getValue(i) else i + 1
                } else {
                    var col = lines[i].indexOf(query)
                    while (col >= 0) {
                        add(i to starts[i] + col)
                        col = lines[i].indexOf(query, col + query.length)
                    }
                    i++
                }
            }
        }
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.outline_search)) })
            if (selected.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value, { value = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.replace)) })
                Button({ edit(replaceLocations(text, selected, query, value)) },
                    enabled = text.length.toLong() + selected.size.toLong() * (value.length - query.length) <= 1048576) {
                    Text("✓ × " + selected.size)
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(visible) { (line, pos) ->
                    Row(Modifier.fillMaxWidth().clickable { jump(pos) }.heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) Checkbox(pos in selected, {
                            selected = if (it) selected + pos else selected - pos
                        }) else if (line in ends) IconButton({
                            folded = if (line in folded) folded - line else folded + line
                        }) { Icon(if (line in folded) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                            stringResource(R.string.outline_search)) }
                        else Spacer(Modifier.width(48.dp))
                        Text(if (query.isEmpty()) "${line+1} " else "${line+1}:${pos-starts[line]+1} ",
                            color = MaterialTheme.colorScheme.primary)
                        Text(lines[line], fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
