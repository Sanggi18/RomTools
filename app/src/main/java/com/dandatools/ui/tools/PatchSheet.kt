package com.dandatools.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.engine.PatchKind
import com.dandatools.engine.PatchStatus
import com.dandatools.ui.AppState
import com.dandatools.ui.components.AppSheet
import com.dandatools.ui.components.PillButton
import com.dandatools.ui.components.TerminalBox
import com.dandatools.ui.components.TerminalLine
import com.dandatools.ui.components.warningColor
import com.dandatools.ui.theme.Dimens

private fun titleOf(kind: PatchKind): Int = when (kind) {
    PatchKind.DECRYPT -> R.string.rom_decrypt
    PatchKind.FULL_RW -> R.string.rom_rw
    PatchKind.REMOVE_OAT -> R.string.rom_oat
    PatchKind.PRIV_APP -> R.string.rom_priv_app
    PatchKind.DISABLE_OTA -> R.string.rom_ota
    PatchKind.DISABLE_XIAOMI -> R.string.rom_xiaomi
}

private fun messageOf(kind: PatchKind, status: PatchStatus): Int = when (status) {
    PatchStatus.NO_PARTITION -> R.string.patch_no_partition
    PatchStatus.READ_ONLY -> R.string.patch_rw_erofs
    PatchStatus.NO_TARGET -> when (kind) {
        PatchKind.DECRYPT, PatchKind.FULL_RW -> R.string.patch_no_fstab
        PatchKind.PRIV_APP -> R.string.patch_no_prop
        PatchKind.DISABLE_OTA -> R.string.patch_no_ota
        else -> R.string.patch_no_app
    }
    else -> when (kind) {
        PatchKind.DECRYPT -> R.string.patch_clean_decrypt
        PatchKind.FULL_RW -> R.string.patch_clean_rw
        PatchKind.REMOVE_OAT -> R.string.patch_clean_oat
        PatchKind.PRIV_APP -> R.string.patch_clean_priv_app
        PatchKind.DISABLE_OTA -> R.string.patch_clean_ota
        PatchKind.DISABLE_XIAOMI -> R.string.patch_clean_xiaomi
    }
}

@Composable
fun PatchSheet(state: AppState, kind: PatchKind, onClose: () -> Unit) {
    val title = stringResource(titleOf(kind))
    var items by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var status by remember { mutableStateOf(PatchStatus.FOUND) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(kind) {
        try {
            val found = state.query("patch_scan", "kind" to kind.name).also { status = PatchStatus.valueOf(it.first()) }.drop(1).map { it.substringBefore('\t') to it.substringAfter('\t', "") }
            selected = found.mapTo(LinkedHashSet()) { it.first }
            items = found
        } catch (e: Exception) {
            error = e.message
        }
    }
    AppSheet(onDismiss = onClose) {
        PatchContent(title, items, stringResource(messageOf(kind, status)), selected, error, onToggle = { selected = if (it in selected) selected - it else selected + it }) {
            onClose()
            state.run(title, "patch_apply", "kind" to kind.name, "selected" to selected.joinToString("\n"))
        }
    }
}

@Composable
fun PatchContent(
    title: String,
    items: List<Pair<String, String>>?,
    message: String,
    selected: Set<String>,
    error: String?,
    onToggle: (String) -> Unit,
    onRun: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = Dimens.screen, end = Dimens.screen, bottom = Dimens.screen),
        verticalArrangement = Arrangement.spacedBy(Dimens.gap)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        TerminalBox {
            when {
                error != null -> item { TerminalLine(error, colors.error) }
                items == null -> item { TerminalLine("$ " + stringResource(R.string.scanning), colors.primary) }
                items.isEmpty() -> item { TerminalLine(message, warningColor()) }
                else -> items(items, key = { it.first }) { (path, detail) ->
                    val active = path in selected
                    Column(modifier = Modifier.fillMaxWidth().clickable { onToggle(path) }.padding(vertical = 5.dp)) {
                        TerminalLine((if (active) "[x] " else "[ ] ") + path, if (active) colors.primary else colors.onSurface, active)
                        if (detail.isNotEmpty()) TerminalLine("    $detail", colors.onSurfaceVariant)
                    }
                }
            }
        }
        PillButton(
            text = stringResource(R.string.start),
            onClick = onRun,
            primary = true,
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
