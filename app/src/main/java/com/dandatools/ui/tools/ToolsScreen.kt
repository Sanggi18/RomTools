package com.dandatools.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.UpdateDisabled
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.dandatools.R
import com.dandatools.engine.PatchKind
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ChildScreen
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.ToolTile
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens

enum class ToolDialog {
    UNPACK_BIN, UNPACK_BR, UNPACK_DAT, UNPACK_IMG, UNPACK_ZSTD, UNPACK_SUPER,
    UNPACK_BOOT, REPACK_BOOT, DEVICE, REPACK_ZSTD, RESIZE, SPARSE, IMG_DAT, MERGE_SUPER, SPLIT_SUPER, VBMETA, CLEAN
}

private class ToolItem(val icon: ImageVector, val title: Int, val opensScreen: Boolean = false, val onClick: () -> Unit)

@Composable
fun ToolsScreen(state: AppState) {
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<ToolDialog?>(null) }
    var patch by rememberSaveable { mutableStateOf<PatchKind?>(null) }
    fun tool(icon: ImageVector, title: Int, value: ToolDialog) = ToolItem(icon, title) { dialog = value }
    fun rom(icon: ImageVector, title: Int, value: PatchKind) = ToolItem(icon, title) { patch = value }

    ChildScreen(
        title = stringResource(R.string.working_tools),
        subtitle = state.project?.name,
        onBack = state::back,
        actions = {
            IconButton(onClick = { dialog = ToolDialog.CLEAN }) {
                Icon(Icons.Rounded.CleaningServices, contentDescription = stringResource(R.string.clean_workspace))
            }
        }
    ) {
        SplitRow(
            left = {
                ToolGroup(
                    Modifier.weight(1f),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_bin, ToolDialog.UNPACK_BIN),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_br, ToolDialog.UNPACK_BR),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_dat, ToolDialog.UNPACK_DAT),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_img, ToolDialog.UNPACK_IMG),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_zstd, ToolDialog.UNPACK_ZSTD),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_super, ToolDialog.UNPACK_SUPER),
                    tool(Icons.Rounded.Unarchive, R.string.unpack_boot, ToolDialog.UNPACK_BOOT)
                )
            },
            right = {
                ToolGroup(
                    Modifier.weight(1f),
                    ToolItem(Icons.Rounded.Archive, R.string.repack_image, true) { state.open(Screen.RepackImage) },
                    ToolItem(Icons.Rounded.Inventory2, R.string.repack_super, true) { state.open(Screen.RepackSuper) },
                    tool(Icons.Rounded.Compress, R.string.repack_zstd, ToolDialog.REPACK_ZSTD),
                    tool(Icons.Rounded.Archive, R.string.repack_boot, ToolDialog.REPACK_BOOT)
                )
                ToolSingle(tool(Icons.Rounded.AspectRatio, R.string.resize_image, ToolDialog.RESIZE))
            }
        )
        CardGroup {
            val items = listOf(
                tool(Icons.Rounded.SwapHoriz, R.string.convert_sparse, ToolDialog.SPARSE),
                tool(Icons.Rounded.SwapHoriz, R.string.convert_dat, ToolDialog.IMG_DAT),
                tool(Icons.Rounded.Layers, R.string.merge_super, ToolDialog.MERGE_SUPER),
                tool(Icons.Rounded.ContentCut, R.string.split_super, ToolDialog.SPLIT_SUPER)
            )
            items.forEachIndexed { index, item -> ToolSingle(item, positionOf(index, items.size)) }
        }
        if (state.rootMode) ToolSingle(tool(Icons.Rounded.PhoneAndroid, R.string.device_dump, ToolDialog.DEVICE))
        SplitRow(
            left = {
                ToolGroup(
                    Modifier.weight(1f),
                    tool(Icons.Rounded.VerifiedUser, R.string.patch_vbmeta, ToolDialog.VBMETA),
                    rom(Icons.Rounded.Key, R.string.rom_priv_app, PatchKind.PRIV_APP),
                    rom(Icons.Rounded.Block, R.string.rom_xiaomi, PatchKind.DISABLE_XIAOMI),
                    rom(Icons.Rounded.DeleteSweep, R.string.rom_oat, PatchKind.REMOVE_OAT)
                )
            },
            right = {
                ToolGroup(
                    Modifier.weight(1f),
                    rom(Icons.Rounded.LockOpen, R.string.rom_decrypt, PatchKind.DECRYPT),
                    rom(Icons.Rounded.EditNote, R.string.rom_rw, PatchKind.FULL_RW),
                    rom(Icons.Rounded.UpdateDisabled, R.string.rom_ota, PatchKind.DISABLE_OTA)
                )
            }
        )
    }

    when (val value = dialog) {
        null -> Unit
        ToolDialog.CLEAN -> AppDialog(
            title = stringResource(R.string.clean_workspace),
            onDismiss = { dialog = null },
            confirm = stringResource(R.string.delete),
            onConfirm = {
                dialog = null
                state.project?.let { state.run(context.getString(R.string.clean_workspace), "clean", "old" to state.projects.legacyWork(it.name).path) }
            }
        ) { Text(stringResource(R.string.clean_message)) }
        else -> ToolDialogHost(state, value) { dialog = null }
    }
    patch?.let { PatchSheet(state, it) { patch = null } }
}

@Composable
private fun SplitRow(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Dimens.gap), content = left)
        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Dimens.gap), content = right)
    }
}

@Composable
private fun ToolGroup(modifier: Modifier, vararg items: ToolItem) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Dimens.group)) {
        items.forEachIndexed { index, item ->
            ToolTile(positionOf(index, items.size), item.icon, stringResource(item.title), Modifier.weight(1f), item.opensScreen, true, item.onClick)
        }
    }
}

@Composable
private fun ToolSingle(item: ToolItem, position: ItemPosition = ItemPosition.SINGLE) {
    ToolTile(position, item.icon, stringResource(item.title), opensScreen = item.opensScreen, onClick = item.onClick)
}
