package com.dandatools.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.R
import com.dandatools.core.TaskRunner
import com.dandatools.core.TaskState
import com.dandatools.core.TaskStatus
import com.dandatools.engine.LogLevel
import com.dandatools.ui.theme.Dimens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TerminalSheet(runner: TaskRunner, logDir: File?) {
    val task by runner.state.collectAsStateWithLifecycle()
    val state = task ?: return
    val running = state.status == TaskStatus.RUNNING
    var hidden by remember(state.title) { mutableStateOf(false) }
    if (hidden && running) {
        RunningChip(state.percent) { hidden = false }
        return
    }
    AppSheet(onDismiss = { if (runner.isRunning) hidden = true else runner.dismiss() }) {
        TerminalContent(state, runner, logDir) { runner.dismiss() }
    }
}

@Composable
fun TerminalContent(state: TaskState, runner: TaskRunner, logDir: File?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val logs by runner.logs.collectAsStateWithLifecycle()
    val running = state.status == TaskStatus.RUNNING
    val list = rememberLazyListState()
    LaunchedEffect(logs.lastOrNull()?.id) {
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (logs.isNotEmpty() && !list.isScrollInProgress && last >= list.layoutInfo.totalItemsCount - 4) list.scrollToItem(logs.lastIndex)
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun copy() {
        val text = logs.joinToString("\n") { it.text }.takeLast(200_000)
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("RomTools", text))
        toast(context.getString(R.string.log_copied))
    }

    fun save(dir: File) {
        val text = logs.joinToString("\n", postfix = "\n") { it.text }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    File(dir, "log_$stamp.txt").apply { writeText(text) }
                }
            }
            toast(result.fold({ context.getString(R.string.log_saved, it.name) }, { it.message.orEmpty() }))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = Dimens.screen, end = Dimens.screen, bottom = Dimens.screen),
        verticalArrangement = Arrangement.spacedBy(Dimens.gap)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when (state.status) {
                    TaskStatus.RUNNING -> if (state.percent > 0) "${state.percent}%" else stringResource(R.string.running)
                    TaskStatus.DONE -> stringResource(R.string.done)
                    TaskStatus.FAILED -> stringResource(R.string.failed)
                    TaskStatus.CANCELLED -> stringResource(R.string.cancelled)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (state.status == TaskStatus.FAILED) colors.error else colors.primary
            )
            Spacer(Modifier.width(6.dp))
            AppMenu(
                listOfNotNull(
                    MenuEntry(Icons.Rounded.ContentCopy, stringResource(R.string.copy), ::copy),
                    logDir?.let { dir -> MenuEntry(Icons.Rounded.SaveAlt, stringResource(R.string.save)) { save(dir) } }
                )
            )
        }
        when {
            running && state.percent == 0 -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            else -> LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        TerminalBox(list) {
            items(logs, key = { it.id }) { entry ->
                val result = entry.level == LogLevel.INFO && (entry.text.startsWith("Output: ") || entry.text == "Finished")
                TerminalLine(
                    text = entry.text,
                    color = when (entry.level) {
                        LogLevel.INFO -> if (result) colors.primary else colors.onSurface
                        LogLevel.WARN -> warningColor()
                        LogLevel.ERROR -> colors.error
                    },
                    bold = result || entry.level == LogLevel.ERROR
                )
            }
        }
        if (running) {
            PillButton(text = stringResource(R.string.stop), onClick = runner::cancel, modifier = Modifier.fillMaxWidth())
        } else {
            PillButton(text = stringResource(R.string.close), onClick = onClose, primary = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun warningColor(): Color = if (MaterialTheme.colorScheme.background.luminance() <= 0.5f) Color(0xFFFFC766) else Color(0xFF9A6700)

@Composable
fun TerminalBox(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(Dimens.button),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().height(340.dp)
    ) {
        LazyColumn(state = state, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}

@Composable
fun TerminalLine(text: String, color: Color, bold: Boolean = false) {
    Text(
        text = text,
        color = color,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp
    )
}

@Composable
private fun RunningChip(percent: Int, onClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.TopCenter) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Row(modifier = Modifier.padding(horizontal = Dimens.inner, vertical = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Dimens.item))
                Text(if (percent > 0) "$percent%" else stringResource(R.string.running), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
