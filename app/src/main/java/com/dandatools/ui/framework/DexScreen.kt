package com.dandatools.ui.framework

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hardware
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.framework.ClassRef
import com.dandatools.framework.PatchMarks
import com.dandatools.framework.SearchHit
import com.dandatools.framework.SearchQuery
import com.dandatools.framework.SearchRow
import com.dandatools.framework.SearchTree
import com.dandatools.framework.SearchType
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.Segments
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DexScreen(state: AppState, session: DexSession) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var options by remember { mutableStateOf(false) }
    var leaveDialog by remember { mutableStateOf(false) }
    val explorer = session.explorerList
    val results = session.resultList

    fun leave() {
        if (session.dirty) leaveDialog = true else {
            session.stop()
            state.closeDex()
        }
    }

    fun open(ref: ClassRef, hit: SearchHit? = null) {
        session.opened(ref)
        scope.launch(Dispatchers.IO) { runCatching { session.saveHistory() } }
        state.open(Screen.ClassEditor(ref, hit, if (hit == null) null else session.query))
    }

    fun save() {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { session.saveEdits() } }
            if (result.isSuccess) session.saved()
            Toast.makeText(context, result.exceptionOrNull()?.message ?: context.getString(R.string.session_saved), Toast.LENGTH_SHORT).show()
        }
    }

    fun build() {
        val dex = session.dex
        state.runner.startBlock("${context.getString(R.string.build)} ${dex.target.name}", onDone = { session.saved() }) { ctx ->
            val output = File(dex.local.parentFile, "out_${dex.target.name}")
            try {
                dex.build(output, ctx)
                ctx.info("Backup: ${dex.target.name}.bak")
                val share = dex.target.parentFile?.takeIf { it.path.startsWith(state.projects.root.path + "/") }
                val stamp = state.runner.execute("copy", mapOf("source" to output.path, "target" to dex.target.path, "backup" to "true"), share, ctx).last()
                state.project?.let { PatchMarks(it.config).moved(dex.target.path, stamp) }
                dex.commit(output, ctx)
                session.saveEdits()
                ctx.info("Built ${dex.target.path}")
            } finally {
                output.delete()
            }
            emptyList()
        }
    }

    BackHandler(onBack = ::leave)
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
            Text(
                text = session.dex.target.name,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = ::build, enabled = session.edits > 0) { Icon(Icons.Rounded.Hardware, contentDescription = stringResource(R.string.build)) }
            IconButton(onClick = ::save, enabled = session.dirty) { Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.save)) }
        }
        Box(modifier = Modifier.padding(start = Dimens.screen, end = Dimens.screen, bottom = Dimens.item)) {
            Segments(
                listOf(0 to stringResource(R.string.explorer), 1 to stringResource(R.string.search), 2 to stringResource(R.string.history)),
                session.tab
            ) { session.tab = it }
        }
        when (session.tab) {
            0 -> Explorer(session, explorer) { open(it) }
            1 -> SearchPane(session, results, onSearch = { session.search(scope, session.query.copy(text = it)) }, onOptions = { options = true }, onOpen = ::open)
            else -> HistoryPane(session) { open(it) }
        }
    }

    if (options) {
        SearchOptions(session.query, onDismiss = { options = false }) {
            options = false
            if (it.text.isEmpty()) session.query = it else session.search(scope, it)
        }
    }
    if (leaveDialog) {
        AppDialog(
            title = stringResource(R.string.unsaved),
            onDismiss = { leaveDialog = false },
            confirm = stringResource(R.string.discard),
            onConfirm = {
                leaveDialog = false
                session.stop()
                state.closeDex()
            }
        ) { Text(stringResource(R.string.unsaved_message, session.edits)) }
    }
}

@Composable
fun Explorer(session: DexSession, list: LazyListState, onOpen: (ClassRef) -> Unit) {
    val rows = remember(session.expanded) { session.tree.rows(session.expanded) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.key }) { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { if (row.ref != null) onOpen(row.ref) else session.toggle(row.key.substring(2)) }
                    .padding(start = Dimens.screen + 18.dp * row.depth, end = Dimens.screen)
                    .height(Dimens.listRow),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (row.ref == null) {
                    FolderIcon(row.expanded)
                } else {
                    Spacer(Modifier.width(26.dp))
                    ClassIcon(session.edits > 0 && session.dex.isEdited(row.ref))
                }
                Spacer(Modifier.width(Dimens.iconGap))
                RowLabel(row.label)
                DexChip(row.dex)
            }
        }
    }
}

@Composable
private fun RowScope.RowLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun FolderIcon(expanded: Boolean) {
    val colors = MaterialTheme.colorScheme
    Icon(
        if (expanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(20.dp)
    )
    Spacer(Modifier.width(6.dp))
    Icon(Icons.Rounded.Folder, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
}

@Composable
private fun DexChip(label: String?) {
    if (label == null) return
    val colors = MaterialTheme.colorScheme
    Spacer(Modifier.width(Dimens.item))
    Surface(shape = RoundedCornerShape(8.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
        Text(text = label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun ClassIcon(edited: Boolean) {
    val colors = MaterialTheme.colorScheme
    Icon(
        if (edited) Icons.Rounded.EditNote else Icons.Rounded.DataObject,
        contentDescription = null,
        tint = if (edited) colors.tertiary else colors.onSurfaceVariant,
        modifier = Modifier.size(22.dp)
    )
}

@Composable
private fun SearchBar(session: DexSession, onSearch: (String) -> Unit, onOptions: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf(session.query.text) }
    fun submit() {
        if (text.isEmpty()) return
        focus.clearFocus()
        onSearch(text)
    }
    Surface(shape = CircleShape, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().height(54.dp)) {
        Row(modifier = Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::submit) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search), tint = colors.primary) }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(text = stringResource(R.string.text_to_find), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (text.isNotEmpty()) {
                IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.delete), tint = colors.onSurfaceVariant) }
            }
            IconButton(onClick = onOptions) { Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.options), tint = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SearchPane(session: DexSession, list: LazyListState, onSearch: (String) -> Unit, onOptions: () -> Unit, onOpen: (ClassRef, SearchHit?) -> Unit) {
    val rows = remember(session.hits, session.collapsed) { SearchTree.rows(session.hits, session.collapsed) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "search") {
            Column(modifier = Modifier.padding(start = Dimens.screen, end = Dimens.screen, bottom = Dimens.item), verticalArrangement = Arrangement.spacedBy(Dimens.item)) {
                SearchBar(session, onSearch, onOptions)
                Row(modifier = Modifier.padding(horizontal = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = typeName(session.query.type) + session.query.path.trim('/').let { if (it.isEmpty()) "" else "  ·  $it" },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val error = session.error
                    if (error != null) {
                        Text(text = error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else if (session.query.text.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.search_results, session.hits.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (session.searching) LinearProgressIndicator(progress = { session.progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
        items(rows, key = { it.key }) { row ->
            when (row) {
                is SearchRow.Folder -> Row(
                    modifier = Modifier.fillMaxWidth().clickable { session.toggleResult(row.path) }.padding(horizontal = Dimens.screen).height(Dimens.listRow),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FolderIcon(row.expanded)
                    Spacer(Modifier.width(Dimens.iconGap))
                    RowLabel(row.label)
                }
                is SearchRow.Item -> Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(row.ref, null) }.padding(start = 42.dp, end = Dimens.screen).height(Dimens.listRow),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClassIcon(session.edits > 0 && session.dex.isEdited(row.ref))
                    Spacer(Modifier.width(Dimens.iconGap))
                    RowLabel(row.ref.name)
                    DexChip(session.tree.dexLabel(row.ref))
                }
                is SearchRow.Match -> MatchRow(row, session.query) { onOpen(row.hit.ref, row.hit) }
            }
        }
    }
}

@Composable
private fun MatchRow(row: SearchRow.Match, query: SearchQuery, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val text = remember(row.hit, query, colors) {
        val style = SpanStyle(background = colors.primary, color = colors.onPrimary)
        buildAnnotatedString {
            append(row.hit.text)
            query.ranges(row.hit.text).forEach { addStyle(style, it.first, it.last + 1) }
        }
    }
    Box(modifier = Modifier.padding(start = 86.dp, end = Dimens.screen, bottom = if (row.index == row.count - 1) Dimens.item else Dimens.group)) {
        FlatCard(position = positionOf(row.index, row.count), cornerRadius = 14.dp, onClick = onClick) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = Dimens.gap, vertical = Dimens.item),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HistoryPane(session: DexSession, onOpen: (ClassRef) -> Unit) {
    if (session.history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = stringResource(R.string.history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(session.history, key = { "${it.dex}:${it.type}" }) { ref ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(ref) }.padding(horizontal = Dimens.inner).height(Dimens.row),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ClassIcon(session.edits > 0 && session.dex.isEdited(ref))
                Spacer(Modifier.width(Dimens.iconGap))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = ref.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = ref.path.substringBeforeLast('/', "").replace('/', '.'),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DexChip(session.tree.dexLabel(ref))
            }
        }
    }
}

@Composable
private fun typeName(type: SearchType): String = stringResource(
    when (type) {
        SearchType.SMALI -> R.string.type_smali
        SearchType.CLASS_NAME -> R.string.type_class
        SearchType.FIELD_NAME -> R.string.type_field
        SearchType.METHOD_NAME -> R.string.type_method
        SearchType.STRING -> R.string.type_string
        SearchType.INTEGER -> R.string.type_integer
    }
)

@Composable
fun SearchOptions(initial: SearchQuery, onDismiss: () -> Unit, onApply: (SearchQuery) -> Unit) {
    var query by remember { mutableStateOf(initial) }
    AppDialog(
        title = stringResource(R.string.search_type),
        onDismiss = onDismiss,
        confirm = stringResource(R.string.apply),
        onConfirm = { onApply(query) }
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.item)) {
                SearchType.entries.chunked(2).forEach { row -> Segments(row.map { it to typeName(it) }, query.type) { query = query.copy(type = it) } }
            }
            InputBox(query.path, { query = query.copy(path = it) }, Modifier.fillMaxWidth(), hint = stringResource(R.string.path))
            Column {
                CheckRow(stringResource(R.string.search_subdirectories), null, query.subdirectories) { query = query.copy(subdirectories = !query.subdirectories) }
                CheckRow(stringResource(R.string.match_case), null, query.matchCase) { query = query.copy(matchCase = !query.matchCase) }
                CheckRow(stringResource(R.string.regex), null, query.regex) { query = query.copy(regex = !query.regex) }
            }
        }
    }
}
