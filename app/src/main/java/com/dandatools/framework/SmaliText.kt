package com.dandatools.framework

enum class SelectMode { FREE, TEXT, LINE, METHOD }

class TextSpan(val startLine: Int, val startColumn: Int, val endLine: Int, val endColumn: Int) {
    fun matches(line: Int, column: Int, lastLine: Int, lastColumn: Int) =
        startLine == line && startColumn == column && endLine == lastLine && endColumn == lastColumn
}

object SmaliText {
    private val token = Regex(
        "\"(?:\\\\.|[^\"\\\\])*\"|#.*|\\[*L[\\w$/-]+;|(?<=[(\\[ZBSCIJFD;])\\[*[ZBSCIJFD](?=[ZBSCIJFDL\\[)])|[.:][A-Za-z_][\\w-]*|-?\\d\\w*|<?[A-Za-z_$][\\w$]*(?:-(?!>)[\\w$]+)*(?:/[\\w$-]+)*>?"
    )

    fun token(line: String, column: Int): IntRange? {
        val all = token.findAll(line).map { it.range }.toList()
        return all.firstOrNull { column in it } ?: all.minByOrNull { minOf(kotlin.math.abs(it.first - column), kotlin.math.abs(it.last + 1 - column)) }
    }

    fun word(line: String, row: Int, column: Int): TextSpan? = token(line, column)?.let { TextSpan(row, it.first, row, it.last + 1) }

    fun lines(first: String, startLine: Int, last: String, endLine: Int): TextSpan =
        TextSpan(startLine, first.length - first.trimStart().length, endLine, last.trimEnd().length.coerceAtLeast(if (startLine == endLine) first.length - first.trimStart().length else 0))

    fun method(row: Int, count: Int, line: (Int) -> String): TextSpan? {
        var start = row
        while (start >= 0 && !line(start).startsWith(".method")) {
            if (start != row && line(start).startsWith(".end method")) return null
            start--
        }
        if (start < 0) return null
        var end = row
        while (end < count && !line(end).startsWith(".end method")) end++
        if (end >= count) return null
        return TextSpan(start, 0, end, line(end).length)
    }

    fun snap(mode: SelectMode, span: TextSpan, count: Int, line: (Int) -> String): TextSpan = when (mode) {
        SelectMode.FREE -> span
        SelectMode.LINE -> lines(line(span.startLine), span.startLine, line(span.endLine), span.endLine)
        SelectMode.METHOD -> method(span.startLine, count, line) ?: lines(line(span.startLine), span.startLine, line(span.endLine), span.endLine)
        SelectMode.TEXT -> {
            val first = token.findAll(line(span.startLine)).map { it.range }.firstOrNull { span.startColumn > it.first && span.startColumn <= it.last }
            val last = token.findAll(line(span.endLine)).map { it.range }.firstOrNull { span.endColumn > it.first && span.endColumn <= it.last }
            TextSpan(span.startLine, first?.first ?: span.startColumn, span.endLine, last?.let { it.last + 1 } ?: span.endColumn)
        }
    }
}
