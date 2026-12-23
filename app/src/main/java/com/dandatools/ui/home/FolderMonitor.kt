package com.dandatools.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.engine.FileOps
import com.dandatools.ui.AppState
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.formatSize
import com.dandatools.ui.theme.Dimens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class FolderSizes(val folders: List<Pair<String, Long>>, val free: Long) {
    val total: Long get() = folders.sumOf { it.second }
}

@Composable
fun FolderMonitor(state: AppState) {
    val project = state.project
    val sizes = project?.let { state.folderSizes[it.name] }
    val rootMode = state.rootMode
    var work by remember(project?.name) { mutableStateOf(sizes?.folders?.firstOrNull { it.first == WORK }?.second ?: 0L) }
    LaunchedEffect(project?.name, rootMode) {
        while (project != null) {
            withFrameNanos {}
            val started = System.nanoTime()
            if (!rootMode || !state.runner.isRunning) {
                runCatching { state.query("work_size", "dir" to project.dir.path).first().toLong() }.onSuccess { work = it }
            }
            val spent = (System.nanoTime() - started) / 1_000_000
            delay(maxOf(if (rootMode) 10_000L else 1_500L, spent * 4))
        }
    }
    LaunchedEffect(project?.name) {
        if (project == null) return@LaunchedEffect
        while (true) {
            withFrameNanos {}
            val value = withContext(Dispatchers.IO) {
                FolderSizes(FOLDERS.map { it to if (it == WORK) work else FileOps.diskSize(File(project.dir, it), emptySet()) }, project.dir.usableSpace)
            }
            if (state.folderSizes[project.name] != value) state.folderSizes[project.name] = value
            delay(700)
        }
    }
    FolderCard(sizes)
}

@Composable
private fun FolderCard(sizes: FolderSizes?) {
    val colors = MaterialTheme.colorScheme
    val shades = listOf(
        colors.primary,
        colors.tertiary,
        lerp(colors.primary, colors.tertiary, 0.5f),
        colors.primary.copy(alpha = 0.45f),
        colors.tertiary.copy(alpha = 0.45f),
        colors.onSurfaceVariant
    )
    val folders = sizes?.folders ?: FOLDERS.map { it to 0L }
    FlatCard(position = ItemPosition.SINGLE) {
        Column(modifier = Modifier.padding(Dimens.inner), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text = if (sizes == null) "–" else formatSize(sizes.total), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (sizes != null) {
                    Text(
                        text = stringResource(R.string.free_space, formatSize(sizes.free)),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(colors.surfaceVariant)) {
                folders.forEachIndexed { index, (_, size) ->
                    if (size > 0) Box(Modifier.weight(size.toFloat()).fillMaxHeight().background(shades[index % shades.size]))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.item)) {
                folders.withIndex().chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.item)) {
                        pair.forEach { (index, folder) -> FolderCell(folder.first, folder.second, shades[index % shades.size], Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderCell(name: String, size: Long, color: Color, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(Dimens.small), color = colors.surfaceVariant, modifier = modifier) {
        Row(modifier = Modifier.padding(horizontal = Dimens.gap, vertical = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(Dimens.item))
            Column {
                Text(text = name, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
                Text(text = formatSize(size), style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1)
            }
        }
    }
}

private const val WORK = "work"
private val FOLDERS = listOf("input", "images", WORK, "boot", "output", "config")
