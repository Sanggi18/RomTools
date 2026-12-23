package com.dandatools.framework

import java.util.TreeMap

class TreeRow(val key: String, val label: String, val depth: Int, val expanded: Boolean, val ref: ClassRef?, val dex: String? = null)

class PackageTree(classes: List<ClassRef>) {
    private class Node(val path: String) {
        val folders = TreeMap<String, Node>()
        val classes = ArrayList<ClassRef>()
    }

    private val root = Node("")
    private val single = classes.mapTo(HashSet()) { it.dex }.size <= 1

    init {
        for (ref in classes) {
            var node = root
            val parts = ref.path.split('/')
            for (i in 0 until parts.size - 1) {
                val path = if (node.path.isEmpty()) parts[i] else "${node.path}/${parts[i]}"
                node = node.folders.getOrPut(parts[i]) { Node(path) }
            }
            node.classes.add(ref)
        }
    }

    fun dexLabel(ref: ClassRef): String? = if (single) null else ref.dex.removeSuffix(".dex")

    fun rows(expanded: Set<String>): List<TreeRow> {
        val out = ArrayList<TreeRow>()
        fun visit(node: Node, depth: Int) {
            for ((name, child) in node.folders) {
                var last = child
                var label = name
                while (last.classes.isEmpty() && last.folders.size == 1) {
                    val (nextName, next) = last.folders.entries.first()
                    label += ".$nextName"
                    last = next
                }
                val open = last.path in expanded
                out.add(TreeRow("d:${last.path}", label, depth, open, null))
                if (open) visit(last, depth + 1)
            }
            node.classes.sortedWith(compareBy({ it.name }, { it.dex })).forEach {
                out.add(TreeRow("c:${it.dex}:${it.type}", it.name, depth, false, it, dexLabel(it)))
            }
        }
        visit(root, 0)
        return out
    }
}
