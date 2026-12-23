package com.dandatools.ui.framework

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.R
import com.dandatools.core.TaskStatus
import com.dandatools.data.FileTypes
import com.dandatools.engine.OpContext
import com.dandatools.framework.DexEntryInfo
import com.dandatools.framework.DexProject
import com.dandatools.framework.SessionStore
import com.dandatools.ui.AppState
import com.dandatools.ui.components.ActionRow
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.FilePicker
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.formatSize
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PREFERRED = listOf("framework.jar", "services.jar", "miui-framework.jar", "miui-services.jar")

@Composable
fun FrameworkPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val project = state.project
    val settings by state.settings.settings.collectAsStateWithLifecycle()
    val task by state.runner.state.collectAsStateWithLifecycle()
    val running = task?.status == TaskStatus.RUNNING
    var expanded by rememberSaveable { mutableStateOf(false) }
    var recentOpen by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var found by remember(project?.name) { mutableStateOf<Map<String, String>?>(null) }
    var sdk by remember(project?.name) { mutableStateOf<Int?>(null) }
    var picker by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<Pair<DexProject, List<DexEntryInfo>>?>(null) }

    val jars = remember(found) {
        found?.keys?.map { File(it) }?.sortedWith(compareBy({ PREFERRED.indexOf(it.name).let { i -> if (i < 0) PREFERRED.size else i } }, { it.name }))
    }
    LaunchedEffect(project?.name, running, settings.rootEnabled) {
        if (project == null || running) return@LaunchedEffect
        found = runCatching { state.query("find_jars").associate { it.substringBefore('\t') to it.substringAfter('\t') } }.getOrDefault(emptyMap())
        sdk = runCatching { state.query("rom_sdk").firstOrNull()?.toIntOrNull() }.getOrNull()
    }

    fun keepRecent(target: File, keep: Boolean) {
        val rest = state.settings.settings.value.recentFiles - target.path
        state.settings.setRecentFiles((if (keep) listOf(target.path) + rest else rest).take(8))
    }

    fun open(target: File, manual: Boolean = false) {
        if (opening) return
        opening = true
        scope.launch {
            try {
                candidate = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "jar").apply {
                        deleteRecursively()
                        mkdirs()
                    }
                    val local = File(dir, target.name).apply { createNewFile() }
                    state.runner.query("copy", mapOf("source" to target.path, "target" to local.path))
                    val list = DexProject.list(local)
                    if (list.isEmpty()) error(context.getString(R.string.no_dex))
                    DexProject(target, local) to list
                }
                if (manual) keepRecent(target, true)
            } catch (e: Exception) {
                if (manual) keepRecent(target, false)
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
            }
            opening = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        val list = jars.orEmpty().let { all -> if (showAll) all else all.filter { it.name in PREFERRED }.ifEmpty { all } }
        val hasMore = !showAll && list.size < jars.orEmpty().size
        val rows = if (!expanded) 0 else maxOf(list.size, 1) + if (hasMore) 1 else 0
        CardGroup {
            ActionRow(
                position = positionOf(0, rows + 1),
                icon = Icons.Rounded.DataObject,
                title = stringResource(R.string.project_framework),
                subtitle = project?.name ?: stringResource(R.string.no_project),
                plain = true,
                onClick = { if (project != null) expanded = !expanded }
            ) { ExpandMark(expanded) }
            if (expanded) {
                if (list.isEmpty()) {
                    SelectRow(
                        position = ItemPosition.BOTTOM,
                        label = stringResource(if (jars == null) R.string.scanning else R.string.no_framework),
                        selected = false,
                        onClick = {}
                    )
                }
                list.forEachIndexed { index, jar ->
                    SelectRow(
                        position = positionOf(index + 1, rows + 1),
                        label = jar.name,
                        detail = jar.parent?.removePrefix(state.projects.workDir(project?.name.orEmpty(), state.rootMode).path),
                        icon = Icons.Rounded.Description,
                        plain = true,
                        selected = false,
                        onClick = { open(jar) }
                    )
                }
                if (hasMore) {
                    SelectRow(position = ItemPosition.BOTTOM, label = stringResource(R.string.show_all), selected = false, onClick = { showAll = true })
                }
            }
        }
        PatchCard(state, found, sdk)
        CardGroup {
            val recent = if (recentOpen) settings.recentFiles else emptyList()
            val count = if (recentOpen) recent.size + 2 else 1
            ActionRow(
                position = positionOf(0, count),
                icon = Icons.Rounded.FolderOpen,
                title = stringResource(R.string.pick_jar),
                subtitle = stringResource(R.string.pick_jar_detail),
                plain = true,
                onClick = { recentOpen = !recentOpen }
            ) { ExpandMark(recentOpen) }
            if (recentOpen) {
                SelectRow(
                    position = positionOf(1, count),
                    label = stringResource(R.string.browse),
                    icon = Icons.Rounded.Search,
                    plain = true,
                    selected = false,
                    onClick = { picker = true }
                )
                recent.forEachIndexed { index, path ->
                    SelectRow(
                        position = positionOf(index + 2, count),
                        label = File(path).name,
                        detail = File(path).parent,
                        icon = Icons.Rounded.History,
                        plain = true,
                        selected = false,
                        onClick = { open(File(path), true) }
                    )
                }
            }
        }
        if (opening) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    if (picker) {
        FilePicker(state.projects.root, FileTypes.JAR + "apk", false, onDismiss = { picker = false }) {
            picker = false
            open(it.first(), true)
        }
    }
    candidate?.let { (dex, entries) ->
        DexSelectDialog(dex.target.name, entries, onDismiss = { candidate = null }) { names ->
            candidate = null
            opening = true
            scope.launch {
                try {
                    val (session, skipped) = withContext(Dispatchers.IO) {
                        dex.load(names, OpContext({ _, _ -> }))
                        val created = DexSession(dex, SessionStore(File(context.filesDir, "sessions"), dex.target))
                        created to created.restore()
                    }
                    state.openDex(session)
                    if (skipped > 0) {
                        Toast.makeText(context, context.getString(R.string.session_skipped, skipped), Toast.LENGTH_LONG).show()
                    } else if (session.edits > 0) {
                        Toast.makeText(context, context.getString(R.string.session_restored, session.edits), Toast.LENGTH_SHORT).show()
                    }
                } catch (e: OutOfMemoryError) {
                    Toast.makeText(context, context.getString(R.string.out_of_memory), Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
                }
                opening = false
            }
        }
    }
}

@Composable
private fun ExpandMark(expanded: Boolean) {
    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun DexSelectDialog(title: String, entries: List<DexEntryInfo>, onDismiss: () -> Unit, onOpen: (List<String>) -> Unit) {
    var selected by remember { mutableStateOf(entries.firstOrNull()?.let { setOf(it.name) }.orEmpty()) }
    val all = selected.size == entries.size
    AppDialog(
        title = title,
        onDismiss = onDismiss,
        confirm = stringResource(R.string.open),
        confirmEnabled = selected.isNotEmpty(),
        onConfirm = { onOpen(entries.map { it.name }.filter { it in selected }) }
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
            item { CheckRow(stringResource(R.string.select_all), null, all) { selected = if (all) emptySet() else entries.mapTo(HashSet()) { it.name } } }
            items(entries, key = { it.name }) { entry ->
                val active = entry.name in selected
                CheckRow(entry.name, formatSize(entry.size), active) { selected = if (active) selected - entry.name else selected + entry.name }
            }
        }
    }
}

@Composable
fun CheckRow(label: String, detail: String?, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.small))
            .clickable(onClick = onToggle)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (detail != null) Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
