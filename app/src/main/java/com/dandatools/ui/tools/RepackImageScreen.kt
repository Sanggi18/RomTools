package com.dandatools.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.ui.AppState
import com.dandatools.ui.components.ActionRow
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.AppSlider
import com.dandatools.ui.components.BottomAction
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ChildScreen
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.LevelSlider
import com.dandatools.ui.components.OptionCard
import com.dandatools.ui.components.Segments
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.SwitchRow
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File
import kotlin.math.roundToInt

@Composable
fun RepackImageScreen(state: AppState) {
    val project = state.project ?: return
    val title = stringResource(R.string.repack_image)
    var partitions by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var partition by rememberSaveable { mutableStateOf<String?>(null) }
    var method by rememberSaveable { mutableStateOf("erofs") }
    var writable by rememberSaveable { mutableStateOf(false) }
    var sizeMode by rememberSaveable { mutableStateOf("auto") }
    var custom by rememberSaveable { mutableStateOf("1024") }
    var sparse by rememberSaveable { mutableStateOf(false) }
    var container by rememberSaveable { mutableStateOf("img") }
    var brLevel by rememberSaveable { mutableIntStateOf(5) }
    var erofsLevel by rememberSaveable { mutableIntStateOf(9) }
    var erofsComp by rememberSaveable { mutableStateOf("lz4hc") }
    var shrink by rememberSaveable { mutableStateOf(false) }
    var avb by rememberSaveable { mutableStateOf(false) }
    var encryption by rememberSaveable { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }

    fun choose(item: Pair<String, String>) {
        partition = item.first
        if (item.second in listOf("ext4", "erofs", "f2fs")) method = item.second
    }

    LaunchedEffect(project.name) {
        val list = runCatching { state.query("partitions").map { it.substringBefore('\t') to it.substringAfter('\t', "") } }.getOrDefault(emptyList())
        partitions = list
        if (list.none { it.first == partition }) {
            partition = null
            list.firstOrNull()?.let(::choose)
        }
    }
    val customSize = custom.toLongOrNull() ?: 0L
    val canWrite = method != "erofs"

    ChildScreen(
        title = title,
        onBack = state::back,
        bottom = {
            BottomAction(stringResource(R.string.repack), partition != null && (sizeMode != "custom" || customSize > 0)) {
                val name = partition ?: return@BottomAction
                state.run(
                    title, "repack",
                    "source" to File(state.projects.workDir(project.name, state.rootMode), name).path,
                    "out" to project.output.path,
                    "method" to method,
                    "rw" to "${writable && canWrite}",
                    "size_mode" to sizeMode,
                    "custom_size" to "${customSize * 1024 * 1024}",
                    "sparse" to "$sparse",
                    "container" to container,
                    "br_level" to "$brLevel",
                    "erofs_level" to "$erofsLevel",
                    "erofs_comp" to erofsComp,
                    "shrink" to "$shrink",
                    "strip_avb" to "$avb",
                    "strip_encryption" to "$encryption"
                )
            }
        }
    ) {
        ActionRow(
            position = ItemPosition.SINGLE,
            icon = Icons.Rounded.Folder,
            title = partition ?: stringResource(R.string.no_partition),
            subtitle = if (partitions?.isEmpty() == true) stringResource(R.string.unpack_first) else stringResource(R.string.partition_source),
            onClick = { if (!partitions.isNullOrEmpty()) picker = true }
        )
        CardGroup {
            OptionCard(ItemPosition.TOP, stringResource(R.string.packing_method)) {
                Segments(listOf("ext4" to "ext4", "erofs" to "erofs", "f2fs" to "f2fs"), method) { method = it }
            }
            OptionCard(ItemPosition.MIDDLE, stringResource(R.string.partition_access)) {
                Segments(
                    if (canWrite) listOf(false to stringResource(R.string.read_only), true to stringResource(R.string.read_write)) else listOf(false to stringResource(R.string.read_only)),
                    writable && canWrite
                ) { writable = it }
            }
            OptionCard(ItemPosition.MIDDLE, stringResource(R.string.packing_size)) {
                Segments(
                    listOf("auto" to stringResource(R.string.size_auto), "original" to stringResource(R.string.size_original), "custom" to stringResource(R.string.size_custom)),
                    sizeMode
                ) { sizeMode = it }
                if (sizeMode == "custom") {
                    InputBox(custom, { custom = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), number = true, suffix = "MiB")
                    AppSlider(customSize.toFloat(), 64f..8192f) { custom = ((it / 64).roundToInt() * 64).toString() }
                }
            }
            OptionCard(if (container == "img") ItemPosition.MIDDLE else ItemPosition.BOTTOM, stringResource(R.string.repack_to)) {
                Segments(listOf("img" to "img", "dat" to "dat", "br" to "br"), container) { container = it }
            }
            if (container == "img") {
                OptionCard(ItemPosition.BOTTOM, stringResource(R.string.packing_format)) {
                    Segments(listOf(false to "raw", true to "sparse"), sparse) { sparse = it }
                }
            }
        }
        if (container == "br") {
            OptionCard(ItemPosition.SINGLE, stringResource(R.string.br_level), value = "$brLevel") { LevelSlider(brLevel, 1..7) { brLevel = it } }
        }
        if (method == "erofs") {
            CardGroup {
                OptionCard(if (erofsComp == "lz4") ItemPosition.SINGLE else ItemPosition.TOP, stringResource(R.string.erofs_compression)) {
                    Segments(listOf("lz4hc" to "lz4hc", "lz4" to "lz4", "lzma" to "lzma"), erofsComp) { erofsComp = it }
                }
                if (erofsComp != "lz4") {
                    OptionCard(ItemPosition.BOTTOM, stringResource(R.string.erofs_level), value = "$erofsLevel") { LevelSlider(erofsLevel, 0..9) { erofsLevel = it } }
                }
            }
        }
        CardGroup {
            if (method == "ext4") SwitchRow(ItemPosition.TOP, stringResource(R.string.compress_ext4), shrink, { shrink = it })
            SwitchRow(if (method == "ext4") ItemPosition.MIDDLE else ItemPosition.TOP, stringResource(R.string.remove_avb), avb, { avb = it })
            SwitchRow(ItemPosition.BOTTOM, stringResource(R.string.remove_encryption), encryption, { encryption = it })
        }
    }

    if (picker) {
        val list = partitions.orEmpty()
        AppDialog(title = stringResource(R.string.partition_source), onDismiss = { picker = false }) {
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(Dimens.group)) {
                itemsIndexed(list, key = { _, item -> item.first }) { index, item ->
                    SelectRow(
                        position = positionOf(index, list.size),
                        label = item.first,
                        detail = item.second.ifEmpty { null },
                        selected = item.first == partition,
                        cornerRadius = Dimens.dialogCard,
                        inDialog = true,
                        onClick = {
                            choose(item)
                            picker = false
                        }
                    )
                }
            }
        }
    }
}
