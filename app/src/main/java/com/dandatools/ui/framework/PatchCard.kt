package com.dandatools.ui.framework

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.dandatools.R
import com.dandatools.framework.FrameworkPatch
import com.dandatools.framework.FrameworkTask
import com.dandatools.framework.PatchMarks
import com.dandatools.ui.AppState
import com.dandatools.ui.components.ActionRow
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.AppSwitch
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.SwitchRow
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File

private const val ANDROID_15 = 35

@Composable
fun PatchCard(state: AppState, jars: Map<String, String>?, sdk: Int?) {
    val context = LocalContext.current
    val project = state.project
    val marks = remember(project?.name) { project?.let { PatchMarks(it.config) } }
    var asking by remember { mutableStateOf<FrameworkPatch?>(null) }
    val enabled = remember(marks, jars) { FrameworkPatch.entries.filter { marks != null && jars != null && marks.enabled(it, jars) } }

    fun run(patch: FrameworkPatch, enable: Boolean) {
        if (project == null || marks == null || jars == null) return
        val rootMode = state.rootMode
        val title = context.getString(titleOf(patch))
        val params = state.params(project.ensure())
        val share = if (rootMode) null else project.dir
        state.runner.startBlock(title) { ctx ->
            FrameworkTask(patch, sdk, File(context.cacheDir, "patch"), marks) { op, values -> state.runner.execute(op, params + values, share, ctx) }.run(jars, enable, ctx)
            emptyList()
        }
    }

    CardGroup {
        FrameworkPatch.entries.forEachIndexed { index, patch ->
            val active = patch in enabled
            val ready = jars != null && jars.keys.any { File(it).name in patch.jars }
            fun toggle() {
                if (!ready) {
                    Toast.makeText(context, context.getString(R.string.no_framework), Toast.LENGTH_SHORT).show()
                } else if (active) {
                    run(patch, false)
                } else {
                    asking = patch
                }
            }
            ActionRow(
                position = positionOf(index, FrameworkPatch.entries.size),
                icon = if (patch == FrameworkPatch.CORE) Icons.Rounded.VerifiedUser else Icons.Rounded.Screenshot,
                title = stringResource(titleOf(patch)),
                subtitle = stringResource(if (patch == FrameworkPatch.CORE) R.string.core_patch_detail else R.string.secure_flag_detail),
                plain = true,
                onClick = ::toggle
            ) { AppSwitch(active) { toggle() } }
        }
    }
    asking?.let { patch ->
        PatchDialog(patch, sdk, onDismiss = { asking = null }) {
            asking = null
            run(patch, true)
        }
    }
}

private fun titleOf(patch: FrameworkPatch): Int = if (patch == FrameworkPatch.CORE) R.string.core_patch else R.string.secure_flag

@Composable
fun PatchDialog(patch: FrameworkPatch, sdk: Int?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val risky = sdk == null || sdk >= ANDROID_15
    var accepted by remember { mutableStateOf(!risky) }
    AppDialog(
        title = stringResource(titleOf(patch)),
        onDismiss = onDismiss,
        confirm = stringResource(R.string.start),
        confirmEnabled = accepted,
        onConfirm = onConfirm
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            Text(stringResource(if (patch == FrameworkPatch.CORE) R.string.core_patch_message else R.string.secure_flag_message))
            if (risky) {
                Text(
                    text = if (sdk == null) stringResource(R.string.patch_warning_unknown) else stringResource(R.string.patch_warning_new, sdk - 20),
                    color = MaterialTheme.colorScheme.error
                )
                SwitchRow(ItemPosition.SINGLE, stringResource(R.string.patch_accept), accepted, { accepted = it }, true)
            }
        }
    }
}
