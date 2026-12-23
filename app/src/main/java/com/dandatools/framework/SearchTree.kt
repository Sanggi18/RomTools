package com.dandatools.framework

sealed interface SearchRow {
    val key: String

    class Folder(val path: String, val expanded: Boolean) : SearchRow {
        override val key = "d:$path"
        val label: String get() = path.replace('/', '.').ifEmpty { "/" }
    }

    class Item(val ref: ClassRef) : SearchRow {
        override val key = "c:${ref.dex}:${ref.type}"
    }

    class Match(val hit: SearchHit, val index: Int, val count: Int) : SearchRow {
        override val key = "h:${hit.ref.dex}:${hit.ref.type}:$index"
    }
}

object SearchTree {
    fun rows(hits: List<SearchHit>, collapsed: Set<String>): List<SearchRow> {
        val out = ArrayList<SearchRow>()
        hits.groupBy { it.ref.path.substringBeforeLast('/', "") }.toSortedMap().forEach { (folder, inFolder) ->
            val open = folder !in collapsed
            out.add(SearchRow.Folder(folder, open))
            if (!open) return@forEach
            inFolder.groupBy { it.ref }.forEach { (ref, matches) ->
                out.add(SearchRow.Item(ref))
                matches.forEachIndexed { index, hit -> out.add(SearchRow.Match(hit, index, matches.size)) }
            }
        }
        return out
    }
}
