package com.dandatools.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.data.FileTypes
import com.dandatools.data.Project
import com.dandatools.ui.AppState
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.FilePicker
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.LevelSlider
import com.dandatools.ui.components.OptionCard
import com.dandatools.ui.components.Segments
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.SwitchRow
import com.dandatools.ui.components.formatSize
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File

@Composable
fun ToolDialogHost(state: AppState, dialog: ToolDialog, onClose: () -> Unit) {
    val project = state.project ?: return onClose()
    val images = "out" to project.images.path
    val output = "out" to project.output.path
    fun join(files: List<File>) = "sources" to files.joinToString("\n") { it.path }

    @Composable
    fun simple(title: Int, extensions: Set<String>, op: String, out: Pair<String, String>, multiple: Boolean = true) {
        val text = stringResource(title)
        SourceDialog(text, project, extensions, multiple, onClose) { files ->
            state.run(text, op, join(files), "source" to files.first().path, out)
        }
    }

    when (dialog) {
        ToolDialog.UNPACK_BIN -> PartitionDialog(state, stringResource(R.string.unpack_bin), FileTypes.PAYLOAD, "payload_list", "payload", onClose)
        ToolDialog.UNPACK_SUPER -> PartitionDialog(state, stringResource(R.string.unpack_super), FileTypes.IMAGE, "super_list", "super", onClose)
        ToolDialog.DEVICE -> PartitionChooser(state, stringResource(R.string.device_dump), "device_list", "device_dump", null, onClose)
        ToolDialog.UNPACK_BOOT -> {
            val title = stringResource(R.string.unpack_boot)
            SourceDialog(title, project, FileTypes.IMAGE, true, onClose) {
                state.run(title, "boot_unpack", join(it), "boot" to project.boot.path)
            }
        }
        ToolDialog.REPACK_BOOT -> RepackBoot(state, project, stringResource(R.string.repack_boot), onClose)
        ToolDialog.UNPACK_BR -> UnpackDat(state, stringResource(R.string.unpack_br), FileTypes.BROTLI, onClose)
        ToolDialog.UNPACK_DAT -> UnpackDat(state, stringResource(R.string.unpack_dat), FileTypes.DAT, onClose)
        ToolDialog.UNPACK_IMG -> simple(R.string.unpack_img, FileTypes.IMAGE, "img", images)
        ToolDialog.UNPACK_ZSTD -> simple(R.string.unpack_zstd, FileTypes.ZSTD, "zstd", images)
        ToolDialog.SPARSE -> simple(R.string.convert_sparse, FileTypes.IMAGE, "sparse", output)
        ToolDialog.MERGE_SUPER -> simple(R.string.merge_super, FileTypes.PARTS, "merge_super", images)
        ToolDialog.REPACK_ZSTD -> {
            val title = stringResource(R.string.repack_zstd)
            var level by rememberSaveable { mutableIntStateOf(3) }
            SourceDialog(title, project, FileTypes.IMAGE, true, onClose, options = {
                OptionCard(ItemPosition.SINGLE, stringResource(R.string.compression_level), true, "$level") { LevelSlider(level, 1..19) { level = it } }
            }) { state.run(title, "repack_zstd", join(it), output, "level" to "$level") }
        }
        ToolDialog.RESIZE -> {
            val title = stringResource(R.string.resize_image)
            var shrink by rememberSaveable { mutableStateOf(false) }
            var extra by rememberSaveable { mutableStateOf("512") }
            val bytes = (extra.toLongOrNull() ?: 0L) * 1024 * 1024
            SourceDialog(title, project, FileTypes.IMAGE, false, onClose, ready = shrink || bytes > 0, options = {
                OptionCard(ItemPosition.SINGLE, stringResource(R.string.packing_size), true) {
                    Segments(listOf(false to stringResource(R.string.add_space), true to stringResource(R.string.shrink)), shrink) { shrink = it }
                    if (!shrink) InputBox(extra, { extra = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), number = true, suffix = "MiB")
                }
            }) { state.run(title, "resize", "source" to it.first().path, output, "add" to if (shrink) "0" else "$bytes") }
        }
        ToolDialog.IMG_DAT -> {
            val title = stringResource(R.string.convert_dat)
            var mode by rememberSaveable { mutableStateOf("br") }
            var level by rememberSaveable { mutableIntStateOf(5) }
            val reverse = mode == "img"
            key(reverse) {
                SourceDialog(title, project, if (reverse) FileTypes.BROTLI + FileTypes.DAT else FileTypes.IMAGE, true, onClose, options = {
                    CardGroup {
                        OptionCard(if (mode == "br") ItemPosition.TOP else ItemPosition.SINGLE, stringResource(R.string.convert_to), true) {
                            Segments(listOf("dat" to "dat", "br" to "dat.br", "img" to "img"), mode) { mode = it }
                        }
                        if (mode == "br") {
                            OptionCard(ItemPosition.BOTTOM, stringResource(R.string.br_level), true, "$level") { LevelSlider(level, 1..7) { level = it } }
                        }
                    }
                }) {
                    if (reverse) state.run(title, "dat", join(it), images) else state.run(title, "img_to_dat", join(it), output, "br" to "${mode == "br"}", "level" to "$level")
                }
            }
        }
        ToolDialog.SPLIT_SUPER -> {
            val title = stringResource(R.string.split_super)
            var chunk by rememberSaveable { mutableStateOf("1024") }
            var sparse by rememberSaveable { mutableStateOf(true) }
            val size = chunk.toLongOrNull() ?: 0L
            SourceDialog(title, project, FileTypes.IMAGE, false, onClose, ready = size >= 16, options = {
                CardGroup {
                    OptionCard(ItemPosition.TOP, stringResource(R.string.part_size), true) {
                        InputBox(chunk, { chunk = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), number = true, suffix = "MiB")
                    }
                    SwitchRow(ItemPosition.BOTTOM, stringResource(R.string.sparse_parts), sparse, { sparse = it }, true)
                }
            }) { state.run(title, "split_super", "source" to it.first().path, output, "chunk" to "${size * 1024 * 1024}", "sparse" to "$sparse") }
        }
        ToolDialog.VBMETA -> {
            val title = stringResource(R.string.patch_vbmeta)
            var verity by rememberSaveable { mutableStateOf(true) }
            var verification by rememberSaveable { mutableStateOf(true) }
            SourceDialog(title, project, FileTypes.IMAGE, false, onClose, options = {
                CardGroup {
                    SwitchRow(ItemPosition.TOP, stringResource(R.string.disable_verity), verity, { verity = it }, true)
                    SwitchRow(ItemPosition.BOTTOM, stringResource(R.string.disable_verification), verification, { verification = it }, true)
                }
            }) { state.run(title, "vbmeta", "source" to it.first().path, output, "verity" to "$verity", "verification" to "$verification") }
        }
        ToolDialog.CLEAN -> Unit
    }
}

@Composable
private fun RepackBoot(state: AppState, project: Project, title: String, onClose: () -> Unit) {
    val folders = remember { project.boot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty() }
    var selected by remember { mutableStateOf(emptyList<File>()) }
    var avb by rememberSaveable { mutableStateOf(false) }
    AppDialog(
        title = title,
        onDismiss = onClose,
        confirm = stringResource(R.string.start),
        confirmEnabled = selected.isNotEmpty(),
        onConfirm = {
            onClose()
            state.run(title, "boot_repack", "sources" to selected.joinToString("\n") { it.path }, "out" to project.output.path, "avb" to "$avb")
        }
    ) {
        if (folders.isEmpty()) {
            Text(stringResource(R.string.unpack_boot_first))
            return@AppDialog
        }
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            CardGroup {
                folders.forEachIndexed { index, folder ->
                    val active = folder in selected
                    SelectRow(
                        position = positionOf(index, folders.size),
                        label = folder.name,
                        selected = active,
                        cornerRadius = Dimens.dialogCard,
                        inDialog = true,
                        onClick = { selected = if (active) selected - folder else selected + folder }
                    )
                }
            }
            SwitchRow(ItemPosition.SINGLE, stringResource(R.string.disable_boot_avb), avb, { avb = it }, true)
        }
    }
}

@Composable
private fun UnpackDat(state: AppState, title: String, extensions: Set<String>, onClose: () -> Unit) {
    val project = state.project ?: return
    var auto by rememberSaveable { mutableStateOf(false) }
    SourceDialog(title, project, extensions, true, onClose, options = {
        SwitchRow(ItemPosition.SINGLE, stringResource(R.string.auto_unpack), auto, { auto = it }, true)
    }) { files -> state.run(title, "dat", "sources" to files.joinToString("\n") { it.path }, "out" to project.images.path, "auto" to "$auto") }
}

@Composable
fun SourceDialog(
    title: String,
    project: Project,
    extensions: Set<String>,
    multiple: Boolean,
    onClose: () -> Unit,
    ready: Boolean = true,
    closeOnStart: Boolean = true,
    options: (@Composable () -> Unit)? = null,
    onStart: (List<File>) -> Unit
) {
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var picker by remember { mutableStateOf(true) }
    fun start(value: List<File>) {
        if (closeOnStart) onClose()
        onStart(value)
    }
    if (picker) {
        FilePicker(
            start = project.dir,
            extensions = extensions,
            multiple = multiple,
            title = title,
            confirm = stringResource(if (options == null) R.string.start else R.string.choose),
            onDismiss = { if (files.isEmpty()) onClose() else picker = false }
        ) { picked ->
            files = if (multiple) (files + picked).distinctBy { it.path } else picked
            picker = false
            if (options == null) start(files)
        }
        return
    }
    AppDialog(
        title = title,
        onDismiss = onClose,
        confirm = stringResource(R.string.start),
        confirmEnabled = ready && files.isNotEmpty(),
        onConfirm = { start(files) }
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            CardGroup {
                files.forEachIndexed { index, file ->
                    PickedFile(positionOf(index, files.size + 1), file, true) { files = files - file }
                }
                SelectRow(
                    position = positionOf(files.size, files.size + 1),
                    label = stringResource(R.string.browse),
                    icon = Icons.Rounded.FolderOpen,
                    selected = false,
                    cornerRadius = Dimens.dialogCard,
                    inDialog = true,
                    onClick = { picker = true }
                )
            }
            options?.invoke()
        }
    }
}

@Composable
fun PickedFile(position: ItemPosition, file: File, inDialog: Boolean, onRemove: () -> Unit) {
    FlatCard(position = position, cornerRadius = if (inDialog) Dimens.dialogCard else Dimens.card) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.row).padding(start = Dimens.inner, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).padding(vertical = Dimens.item)) {
                Text(text = file.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${file.parentFile?.name}  ·  ${formatSize(file.length())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(Dimens.mark)) }
        }
    }
}

@Composable
private fun PartitionDialog(state: AppState, title: String, extensions: Set<String>, listOp: String, op: String, onClose: () -> Unit) {
    val project = state.project ?: return
    var source by remember { mutableStateOf<File?>(null) }
    val file = source
    if (file == null) {
        SourceDialog(title, project, extensions, false, onClose, closeOnStart = false) { source = it.first() }
    } else {
        PartitionChooser(state, title, listOp, op, file, onClose)
    }
}

@Composable
private fun PartitionChooser(state: AppState, title: String, listOp: String, op: String, file: File?, onClose: () -> Unit) {
    val project = state.project ?: return
    val from = "source" to file?.path.orEmpty()
    var parts by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var auto by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(file) {
        try {
            val list = state.query(listOp, from).map { it.substringBefore('\t') to (it.substringAfter('\t').toLongOrNull() ?: 0L) }
            parts = list
            if (file != null) selected = list.mapTo(LinkedHashSet()) { it.first }
        } catch (e: Exception) {
            error = e.message
        }
    }
    val list = parts
    AppDialog(
        title = title,
        onDismiss = onClose,
        confirm = stringResource(R.string.start),
        confirmEnabled = selected.isNotEmpty(),
        onConfirm = {
            onClose()
            state.run(title, op, from, "selected" to selected.joinToString("\n"), "out" to project.images.path, "auto" to "$auto")
        }
    ) {
        when {
            error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                val all = selected.size == list.size
                CardGroup {
                    SwitchRow(ItemPosition.TOP, stringResource(R.string.select_all), all, { selected = if (all) emptySet() else list.mapTo(LinkedHashSet()) { it.first } }, true)
                    SwitchRow(ItemPosition.BOTTOM, stringResource(R.string.auto_unpack), auto, { auto = it }, true)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(Dimens.group)) {
                    itemsIndexed(list, key = { _, item -> item.first }) { index, (name, size) ->
                        SelectRow(
                            position = positionOf(index, list.size),
                            label = name,
                            detail = formatSize(size),
                            selected = name in selected,
                            cornerRadius = Dimens.dialogCard,
                            inDialog = true,
                            onClick = { selected = if (name in selected) selected - name else selected + name }
                        )
                    }
                }
            }
        }
    }
}
