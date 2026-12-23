package com.dandatools.framework

enum class SearchType { SMALI, CLASS_NAME, FIELD_NAME, METHOD_NAME, STRING, INTEGER }

class SearchHit(val ref: ClassRef, val text: String, val anchor: String?, val line: Int = -1)

data class SearchQuery(
    val text: String,
    val path: String = "/",
    val type: SearchType = SearchType.SMALI,
    val subdirectories: Boolean = true,
    val matchCase: Boolean = false,
    val regex: Boolean = false
) {
    fun accepts(ref: ClassRef): Boolean {
        val folder = path.trim().trim('/').replace('.', '/')
        if (folder.isEmpty()) return subdirectories || '/' !in ref.path
        if (ref.path == folder || ref.path.startsWith("$folder$")) return true
        if (!ref.path.startsWith("$folder/")) return false
        return subdirectories || '/' !in ref.path.substring(folder.length + 1)
    }

    fun matcher(): (String) -> Boolean {
        if (type == SearchType.INTEGER && !regex) {
            val wanted = integerText() ?: throw IllegalArgumentException("Not a number: $text")
            return { it == wanted }
        }
        if (regex) {
            val pattern = Regex(text, if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
            return { pattern.containsMatchIn(it) }
        }
        return { it.contains(text, ignoreCase = !matchCase) }
    }

    private fun integerText(): String? {
        val clean = text.trim().lowercase()
        val digits = clean.removePrefix("-")
        val value = (if (digits.startsWith("0x")) digits.substring(2).toLongOrNull(16) else digits.toLongOrNull()) ?: return null
        return (if (clean.startsWith("-")) -value else value).toString()
    }

    fun ranges(line: String): List<IntRange> {
        if (regex) {
            val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return runCatching { Regex(text, options).findAll(line).map { it.range }.filterNot { it.isEmpty() }.toList() }.getOrDefault(emptyList())
        }
        val needle = (if (type == SearchType.INTEGER) integerText() else text).orEmpty()
        if (needle.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var index = line.indexOf(needle, ignoreCase = !matchCase)
        while (index >= 0) {
            out.add(index until index + needle.length)
            index = line.indexOf(needle, index + needle.length, ignoreCase = !matchCase)
        }
        return out
    }

    fun locate(source: String, hit: SearchHit): Triple<Int, Int, Int>? {
        val lines = source.split('\n')
        val anchor = hit.anchor
        if (anchor == null) {
            val line = if (ranges(lines.getOrElse(hit.line) { "" }).isNotEmpty()) hit.line else lines.indexOfFirst { ranges(it).isNotEmpty() }
            val range = ranges(lines.getOrElse(line) { "" }).firstOrNull() ?: return null
            return Triple(line, range.first, range.last + 1)
        }
        val line = lines.indexOfFirst { anchor in it }
        if (line < 0) return null
        val start = lines[line].indexOf(anchor)
        val range = ranges(lines[line]).firstOrNull { it.first >= start }
        if (range != null) return Triple(line, range.first, range.last + 1)
        return Triple(line, start + anchor.length - anchor.trimStart().length, start + anchor.length)
    }
}
