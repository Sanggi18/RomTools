package com.dandatools.ui.home

import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.R
import com.dandatools.data.Project
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.PillButton
import com.dandatools.ui.components.RowMark
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.SquareButton
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import java.io.File
import kotlinx.coroutines.launch

private enum class HomeDialog { SELECT, RENAME, DELETE }

@Composable
fun HomePage(state: AppState) {
    val context = LocalContext.current
    val projects by state.projects.projects.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val current = state.project
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var newName by rememberSaveable { mutableStateOf("") }
    fun toast(id: Int) = Toast.makeText(context, context.getString(id), Toast.LENGTH_SHORT).show()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = projectOf(uri)
        state.refresh()
        val picked = state.projects.projects.value.firstOrNull { it.name == name }
        when {
            picked == null -> toast(R.string.folder_outside)
            !state.projects.isValidName(picked.name) -> toast(R.string.invalid_name)
            else -> state.select(picked.ensure())
        }
    }

    FlatCard(position = ItemPosition.SINGLE) {
        Column(modifier = Modifier.padding(Dimens.inner)) {
            Text(
                text = stringResource(R.string.choose_project),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium
            )
            FieldLabel(stringResource(R.string.projects))
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.item)) {
                Surface(
                    onClick = { dialog = HomeDialog.SELECT },
                    enabled = projects.isNotEmpty(),
                    shape = RoundedCornerShape(Dimens.button),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f).height(Dimens.control)
                ) {
                    Row(modifier = Modifier.padding(start = Dimens.inner, end = Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = current?.name ?: stringResource(R.string.no_project),
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        RowMark(false)
                    }
                }
                SquareButton(Icons.Rounded.Edit, stringResource(R.string.rename), { dialog = HomeDialog.RENAME }, enabled = current != null)
                SquareButton(Icons.Rounded.Delete, stringResource(R.string.delete), { dialog = HomeDialog.DELETE }, enabled = current != null)
            }
            Spacer(Modifier.height(Dimens.inner))
            FieldLabel(stringResource(R.string.new_projects))
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.item)) {
                InputBox(value = newName, onChange = { newName = it }, hint = stringResource(R.string.project_name), modifier = Modifier.weight(1f))
                PillButton(
                    text = stringResource(R.string.create),
                    onClick = {
                        val name = newName.trim()
                        if (!state.projects.isValidName(name)) {
                            toast(R.string.invalid_name)
                        } else {
                            val created = state.projects.create(name)
                            if (created == null) {
                                toast(R.string.name_exists)
                            } else {
                                state.select(created)
                                newName = ""
                                focus.clearFocus()
                            }
                        }
                    },
                    enabled = newName.isNotBlank()
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PillButton(text = stringResource(R.string.open_folder), onClick = { runCatching { folderPicker.launch(folderUri(current?.name)) }.onFailure { toast(R.string.no_file_manager) } })
                PillButton(text = stringResource(R.string.get_started), primary = true, enabled = current != null, onClick = { state.open(Screen.Tools) })
            }
        }
    }
    FolderMonitor(state)

    when (dialog) {
        HomeDialog.SELECT -> AppDialog(title = stringResource(R.string.projects), onDismiss = { dialog = null }) {
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(Dimens.group)) {
                itemsIndexed(projects, key = { _, item -> item.name }) { index, item ->
                    SelectRow(
                        position = positionOf(index, projects.size),
                        label = item.name,
                        selected = item.name == current?.name,
                        cornerRadius = Dimens.dialogCard,
                        inDialog = true,
                        onClick = {
                            state.select(item)
                            dialog = null
                        }
                    )
                }
            }
        }
        HomeDialog.RENAME -> if (current != null) {
            var name by remember { mutableStateOf(current.name) }
            AppDialog(
                title = stringResource(R.string.rename),
                onDismiss = { dialog = null },
                confirm = stringResource(R.string.save),
                confirmEnabled = name.isNotBlank() && name != current.name,
                onConfirm = {
                    val value = name.trim()
                    when {
                        !state.projects.isValidName(value) -> toast(R.string.invalid_name)
                        File(state.projects.root, value).exists() -> toast(R.string.name_exists)
                        else -> {
                            dialog = null
                            scope.launch { renameProject(state, current, value)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
                        }
                    }
                }
            ) { InputBox(value = name, onChange = { name = it }, modifier = Modifier.fillMaxWidth()) }
        }
        HomeDialog.DELETE -> if (current != null) {
            AppDialog(
                title = stringResource(R.string.delete),
                onDismiss = { dialog = null },
                confirm = stringResource(R.string.delete),
                onConfirm = {
                    dialog = null
                    state.run(context.getString(R.string.delete), "clean", "old" to state.projects.legacyWork(current.name).path) {
                        state.projects.delete(current)
                        state.select(state.projects.projects.value.firstOrNull())
                    }
                }
            ) { Text(stringResource(R.string.delete_message, current.name)) }
        }
        null -> Unit
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = Dimens.inner, bottom = Dimens.item),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private suspend fun renameProject(state: AppState, project: Project, name: String): String? = try {
    if (state.rootMode) state.query("move", "target" to state.projects.workDir(name, state.rootMode).path)
    val renamed = state.projects.rename(project, name)
    if (renamed == null) {
        if (state.rootMode) {
            state.runner.query(
                "move",
                mapOf("work" to state.projects.workDir(name, true).path, "target" to state.projects.workDir(project.name, true).path)
            )
        }
        "Rename failed"
    } else {
        state.select(renamed)
        null
    }
} catch (e: Exception) {
    e.message
}

private const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"
private const val ROOT_ID = "primary:RomTools"

private fun folderUri(project: String?): Uri =
    DocumentsContract.buildDocumentUri(STORAGE_AUTHORITY, if (project == null) ROOT_ID else "$ROOT_ID/$project")

private fun projectOf(uri: Uri): String? {
    if (uri.authority != STORAGE_AUTHORITY) return null
    val id = DocumentsContract.getTreeDocumentId(uri)
    return if (id.startsWith("$ROOT_ID/")) id.removePrefix("$ROOT_ID/").substringBefore('/') else null
}
