package com.dandatools.ui.framework

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

class SmaliLanguage : EmptyLanguage() {
    private val manager = SmaliAnalyzer()

    override fun getAnalyzeManager(): AnalyzeManager = manager

    override fun destroy() {
        manager.destroy()
    }

    companion object {
        fun scheme(colors: ColorScheme): EditorColorScheme = EditorColorScheme().apply {
            fun put(id: Int, color: Color) = setColor(id, color.toArgb())
            put(EditorColorScheme.WHOLE_BACKGROUND, colors.background)
            put(EditorColorScheme.LINE_NUMBER_BACKGROUND, colors.background)
            put(EditorColorScheme.LINE_DIVIDER, colors.background)
            put(EditorColorScheme.LINE_NUMBER, colors.onSurfaceVariant.copy(alpha = 0.6f))
            put(EditorColorScheme.LINE_NUMBER_CURRENT, colors.primary)
            put(EditorColorScheme.CURRENT_LINE, colors.surfaceContainerHigh)
            put(EditorColorScheme.TEXT_NORMAL, colors.onSurface)
            put(EditorColorScheme.SELECTION_INSERT, colors.primary)
            put(EditorColorScheme.SELECTION_HANDLE, colors.primary)
            put(EditorColorScheme.SELECTED_TEXT_BACKGROUND, colors.primary.copy(alpha = 0.3f))
            put(EditorColorScheme.MATCHED_TEXT_BACKGROUND, colors.tertiary.copy(alpha = 0.35f))
            val dark = colors.background.luminance() < 0.5f
            put(EditorColorScheme.KEYWORD, if (dark) Color(0xFFC792EA) else Color(0xFF7B30C4))
            put(EditorColorScheme.FUNCTION_NAME, if (dark) Color(0xFF82AAFF) else Color(0xFF1F5FBF))
            put(EditorColorScheme.IDENTIFIER_NAME, if (dark) Color(0xFF7FDBCA) else Color(0xFF00796B))
            put(EditorColorScheme.IDENTIFIER_VAR, if (dark) Color(0xFFFFCB6B) else Color(0xFF9A6700))
            put(EditorColorScheme.LITERAL, if (dark) Color(0xFFC3E88D) else Color(0xFF3B7D23))
            put(EditorColorScheme.COMMENT, if (dark) Color(0xFF7F8C96) else Color(0xFF7A828A))
        }
    }
}

private class SmaliAnalyzer : SimpleAnalyzeManager<Unit>() {
    private val token = Regex(
        "(\"(?:\\\\.|[^\"\\\\])*\")|(#.*)|((?<![\\w/;])\\.[a-z][\\w-]*)|(L[\\w$/-]+;)|((?<![\\w$/])[vp]\\d+(?![\\w$/]))|((?<![\\w$/])-?(?:0x[0-9a-fA-F]+|\\d+)[LstfF]?(?![\\w$/]))|([\\w$<>-]+(?=\\())"
    )
    private val opcode = Regex("^\\s*([a-z][a-z0-9-]*(?:/[a-z0-9-]+)*)(?=\\s|$)")
    private val colors = intArrayOf(
        EditorColorScheme.LITERAL, EditorColorScheme.COMMENT, EditorColorScheme.KEYWORD, EditorColorScheme.IDENTIFIER_NAME,
        EditorColorScheme.IDENTIFIER_VAR, EditorColorScheme.LITERAL, EditorColorScheme.FUNCTION_NAME
    )

    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val builder = MappedSpans.Builder()
        val normal = TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
        var line = 0
        var start = 0
        while (start <= text.length && !delegate.isCancelled) {
            val end = text.indexOf("\n", start).let { if (it < 0) text.length else it }
            val content = text.substring(start, end)
            builder.addIfNeeded(line, 0, normal)
            var column = 0
            opcode.find(content)?.groups?.get(1)?.let { group ->
                builder.addIfNeeded(line, group.range.first, TextStyle.makeStyle(EditorColorScheme.KEYWORD))
                column = group.range.last + 1
                if (column < content.length) builder.addIfNeeded(line, column, normal)
            }
            for (match in token.findAll(content, column)) {
                val index = (1..colors.size).first { match.groups[it] != null }
                builder.addIfNeeded(line, match.range.first, TextStyle.makeStyle(colors[index - 1]))
                if (match.range.last + 1 < content.length) builder.addIfNeeded(line, match.range.last + 1, normal)
            }
            line++
            start = end + 1
        }
        builder.determine((line - 1).coerceAtLeast(0))
        return Styles(builder.build())
    }
}
