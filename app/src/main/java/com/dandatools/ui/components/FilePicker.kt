package com.dandatools.ui.components

import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dandatools.R
import com.dandatools.data.FileTypes
import com.dandatools.ui.theme.Dimens
import java.io.File

private val lastFolders = HashMap<String, File>()

@Composable
fun FilePicker(
    start: File,
    extensions: Set<String>,
    multiple: Boolean,
    title: String = stringResource(R.string.choose_file),
    confirm: String = stringResource(R.string.choose),
    onDismiss: () -> Unit,
    onPick: (List<File>) -> Unit
) {
    val top = remember { Environment.getExternalStorageDirectory() }
    var folder by remember { mutableStateOf(lastFolders[start.path]?.takeIf { it.isDirectory } ?: if (start.isDirectory) start else top) }
    var selected by remember { mutableStateOf<List<File>>(emptyList()) }
    fun enter(value: File) {
        folder = value
        lastFolders[start.path] = value
    }

    val entries = remember(folder) {
        folder.listFiles()
            ?.filter { !it.name.startsWith(".") && (it.isDirectory || FileTypes.matches(it.name, extensions)) }
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            .orEmpty()
    }
    val atTop = folder.path == top.path || folder.parentFile?.canRead() != true

    AppDialog(
        title = title,
        onDismiss = onDismiss,
        confirm = if (multiple) confirm else null,
        confirmEnabled = selected.isNotEmpty(),
        onConfirm = { onPick(selected) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.item)) {
            Text(
                text = folder.path.removePrefix(top.path).ifEmpty { "/" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            LazyColumn(modifier = Modifier.fillMaxWidth().height(380.dp)) {
                if (!atTop) {
                    item(key = "..") { FileRow(Icons.Rounded.Folder, "..", null, false) { folder.parentFile?.let(::enter) } }
                }
                items(entries, key = { it.path }) { file ->
                    FileRow(
                        icon = if (file.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                        name = file.name,
                        detail = if (file.isDirectory) null else formatSize(file.length()),
                        selected = file in selected
                    ) {
                        when {
                            file.isDirectory -> enter(file)
                            !multiple -> onPick(listOf(file))
                            file in selected -> selected = selected - file
                            else -> selected = selected + file
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FileRow(icon: ImageVector, name: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(Dimens.small))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(Dimens.item),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = RoundedCornerShape(Dimens.small), color = colors.primary.copy(alpha = 0.12f), modifier = Modifier.size(Dimens.badge)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(Dimens.icon)) }
        }
        Spacer(Modifier.width(Dimens.iconGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (detail != null) Text(text = detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
