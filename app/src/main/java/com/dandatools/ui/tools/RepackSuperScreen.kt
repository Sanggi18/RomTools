package com.dandatools.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.data.FileTypes
import com.dandatools.engine.SparseEngine
import com.dandatools.engine.SuperEngine
import com.dandatools.ui.AppState
import com.dandatools.ui.components.BottomAction
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ChildScreen
import com.dandatools.ui.components.FilePicker
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.OptionCard
import com.dandatools.ui.components.Segments
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.SquareButton
import com.dandatools.ui.components.formatSize
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

private const val GIB = 1024.0 * 1024.0 * 1024.0

@Composable
fun RepackSuperScreen(state: AppState) {
    val project = state.project ?: return
    val title = stringResource(R.string.repack_super)
    val saved = remember(project.name) { SuperEngine.loadConfig(project.config) }
    var type by rememberSaveable { mutableStateOf(saved?.second ?: "virtual_ab") }
    var sparse by rememberSaveable { mutableStateOf(true) }
    var size by rememberSaveable { mutableStateOf(saved?.first?.let { sizeText(it / GIB) } ?: "8.5") }
    var group by rememberSaveable { mutableStateOf(saved?.third ?: SuperEngine.DEFAULT_GROUP) }
    var selected by remember { mutableStateOf<List<File>>(emptyList()) }
    var picker by remember { mutableStateOf(false) }
    val gib = size.toDoubleOrNull() ?: 0.0
    val bytes = if (saved != null && size == sizeText(saved.first / GIB)) saved.first else (gib * GIB).toLong() / 4096 * 4096
    val used = remember(selected) { selected.sumOf { SparseEngine.expandedSize(it) } }
    val validGroup = Regex("[A-Za-z0-9_]+").matches(group)

    ChildScreen(
        title = title,
        onBack = state::back,
        bottom = {
            BottomAction(stringResource(R.string.repack), selected.isNotEmpty() && gib > 0 && validGroup) {
                state.run(
                    title, "repack_super",
                    "sources" to selected.joinToString("\n") { it.path },
                    "out" to project.output.path,
                    "type" to type,
                    "sparse" to "$sparse",
                    "size" to "$bytes",
                    "group" to group
                )
            }
        }
    ) {
        CardGroup {
            OptionCard(ItemPosition.TOP, stringResource(R.string.packing_type)) {
                Segments(listOf("a_only" to "a_only", "ab" to "ab", "virtual_ab" to "virtual_ab"), type) { type = it }
            }
            OptionCard(ItemPosition.MIDDLE, stringResource(R.string.packing_format)) {
                Segments(listOf(false to "raw", true to "sparse"), sparse) { sparse = it }
            }
            OptionCard(ItemPosition.MIDDLE, stringResource(R.string.super_size)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.item)) {
                    SquareButton(Icons.Rounded.Remove, "-0.5", { size = sizeText((ceil(gib * 2) / 2 - 0.5).coerceAtLeast(0.5)) })
                    InputBox(size, { size = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(8) }, Modifier.weight(1f), number = true, suffix = "GiB")
                    SquareButton(Icons.Rounded.Add, "+0.5", { size = sizeText(floor(gib * 2) / 2 + 0.5) })
                }
            }
            OptionCard(ItemPosition.BOTTOM, stringResource(R.string.partition_group)) {
                InputBox(group, { group = it.trim() }, Modifier.fillMaxWidth())
            }
        }
        CardGroup {
            selected.forEachIndexed { index, file -> PickedFile(positionOf(index, selected.size + 1), file, false) { selected = selected - file } }
            SelectRow(
                position = positionOf(selected.size, selected.size + 1),
                label = stringResource(R.string.browse),
                icon = Icons.Rounded.FolderOpen,
                selected = false,
                onClick = { picker = true }
            )
        }
        if (selected.isNotEmpty()) {
            FlatCard(ItemPosition.SINGLE) {
                Text(
                    text = "${formatSize(used)} / ${formatSize(bytes)}",
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (used > bytes) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (picker) {
        FilePicker(project.dir, FileTypes.IMAGE, true, onDismiss = { picker = false }) { picked ->
            selected = (selected + picked).distinctBy { it.path }
            picker = false
        }
    }
}

private fun sizeText(gib: Double): String = String.format(Locale.US, "%.3f", gib).trimEnd('0').trimEnd('.')
