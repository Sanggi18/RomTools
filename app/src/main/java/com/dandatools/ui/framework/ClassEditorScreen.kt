package com.dandatools.ui.framework

import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dandatools.R
import com.dandatools.framework.SelectMode
import com.dandatools.framework.SmaliText
import com.dandatools.framework.TextSpan
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.InputBox
import com.dandatools.ui.components.Segments
import com.dandatools.ui.theme.Dimens
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.HandleStateChangeEvent
import io.github.rosemoe.sora.event.LongPressEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.DirectAccessProps
import io.github.rosemoe.sora.widget.EditorSearcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ClassEditorScreen(state: AppState, session: DexSession, screen: Screen.ClassEditor) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val host = LocalView.current.context
    var original by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<CodeEditor?>(null) }
    var finding by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var leaveDialog by remember { mutableStateOf(false) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var dirty by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(SelectMode.TEXT) }

    LaunchedEffect(screen) {
        original = withContext(Dispatchers.Default) { runCatching { session.dex.smali(screen.ref) }.getOrElse { "# ${it.message}" } }
    }

    fun refresh() {
        val current = editor ?: return
        canUndo = current.canUndo()
        canRedo = current.canRedo()
        dirty = original.let { it != null && (it.length != current.text.length || it != current.text.toString()) }
    }

    fun leave() {
        refresh()
        if (dirty) leaveDialog = true else state.back()
    }

    fun apply() {
        val text = editor?.text?.toString() ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.Default) { session.dex.edit(screen.ref, text) }
                original = text
                refresh()
                session.edited()
                Toast.makeText(context, context.getString(R.string.class_applied), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            busy = false
        }
    }

    BackHandler(onBack = ::leave)
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
            Text(
                text = screen.ref.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = {
                finding = !finding
                if (!finding) editor?.searcher?.stopSearch()
            }) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search)) }
            IconButton(onClick = { editor?.undo() }, enabled = canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.undo)) }
            IconButton(onClick = { editor?.redo() }, enabled = canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.redo)) }
            IconButton(onClick = ::apply, enabled = dirty && !busy) { Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.apply)) }
        }
        if (finding) {
            Row(modifier = Modifier.padding(start = Dimens.screen, end = Dimens.item, bottom = Dimens.item), verticalAlignment = Alignment.CenterVertically) {
                InputBox(
                    value = findText,
                    onChange = {
                        findText = it
                        val searcher = editor?.searcher
                        if (it.isEmpty()) searcher?.stopSearch() else searcher?.search(it, EditorSearcher.SearchOptions(true, false))
                    },
                    hint = stringResource(R.string.text_to_find),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { editor?.searcher?.let { if (it.hasQuery()) it.gotoPrevious() } }) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null) }
                IconButton(onClick = { editor?.searcher?.let { if (it.hasQuery()) it.gotoNext() } }) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null) }
            }
        }
        val text = original
        if (text == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val scheme = remember(colors) { SmaliLanguage.scheme(colors) }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = {
                    CodeEditor(host).apply {
                        setTypefaceText(Typeface.MONOSPACE)
                        setTypefaceLineNumber(Typeface.MONOSPACE)
                        setTextSize(12f)
                        setEditorLanguage(SmaliLanguage())
                        setText(text)
                        setSelectionHandleStyle(EditorHandles(host))
                        props.actionWhenLineNumberClicked = DirectAccessProps.LN_ACTION_SELECT_LINE
                        subscribeAlways(ContentChangeEvent::class.java) { post { refresh() } }
                        subscribeAlways(SelectionChangeEvent::class.java) { selecting = it.isSelected }
                        subscribeAlways(LongPressEvent::class.java) { if (selectToken(it.line, it.column)) it.intercept() }
                        subscribeAlways(HandleStateChangeEvent::class.java) {
                            if (!it.isHeld && it.handleType != HandleStateChangeEvent.HANDLE_TYPE_INSERT) post { snapSelection(mode) }
                        }
                        screen.hit?.let { screen.query?.locate(text, it) }?.let { (line, start, end) ->
                            post {
                                setSelectionRegion(line, start, line, end)
                                ensurePositionVisible((line + 8).coerceAtMost(this.text.lineCount - 1), 0, true)
                                ensurePositionVisible(line, end, true)
                            }
                        }
                        editor = this
                    }
                },
                update = { if (it.colorScheme !== scheme) it.colorScheme = scheme },
                onRelease = {
                    editor = null
                    it.release()
                }
            )
            if (selecting) {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screen, vertical = Dimens.item)) {
                    Segments(
                        listOf(
                            SelectMode.TEXT to stringResource(R.string.select_text),
                            SelectMode.LINE to stringResource(R.string.select_line),
                            SelectMode.METHOD to stringResource(R.string.select_method),
                            SelectMode.FREE to stringResource(R.string.select_free)
                        ),
                        mode
                    ) {
                        mode = it
                        editor?.snapSelection(it)
                    }
                }
            }
        }
    }

    error?.let { message ->
        AppDialog(title = stringResource(R.string.failed), onDismiss = { error = null }, dismissText = stringResource(R.string.close)) {
            Text(text = message, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (leaveDialog) {
        AppDialog(
            title = stringResource(R.string.unsaved),
            onDismiss = { leaveDialog = false },
            confirm = stringResource(R.string.discard),
            onConfirm = {
                leaveDialog = false
                state.back()
            }
        ) { Text(stringResource(R.string.unsaved_class)) }
    }
}

private fun CodeEditor.select(span: TextSpan) =
    setSelectionRegion(span.startLine, span.startColumn, span.endLine, span.endColumn, false, SelectionChangeEvent.CAUSE_LONG_PRESS)

private fun CodeEditor.selectToken(line: Int, column: Int): Boolean {
    val content = text.getLineString(line)
    val word = SmaliText.word(content, line, column) ?: return false
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    val same = cursor.isSelected && word.matches(cursor.leftLine, cursor.leftColumn, cursor.rightLine, cursor.rightColumn)
    select(if (same) SmaliText.lines(content, line, content, line) else word)
    return true
}

private fun CodeEditor.snapSelection(mode: SelectMode) {
    if (!cursor.isSelected) return
    val current = TextSpan(cursor.leftLine, cursor.leftColumn, cursor.rightLine, cursor.rightColumn)
    val next = SmaliText.snap(mode, current, text.lineCount) { text.getLineString(it) }
    if (!next.matches(current.startLine, current.startColumn, current.endLine, current.endColumn)) select(next)
}
