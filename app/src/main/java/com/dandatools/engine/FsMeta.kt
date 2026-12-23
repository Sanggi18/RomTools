package com.dandatools.engine

import java.io.File

class FsEntry(
    val uid: Int,
    val gid: Int,
    val mode: Int,
    val capabilities: Long = 0L,
    val context: String? = null
)

class FsMeta(val partition: String) {
    val entries = LinkedHashMap<String, FsEntry>()

    fun put(path: String, entry: FsEntry) {
        entries[path.trim('/')] = entry
    }

    fun save(configDir: File) {
        configDir.mkdirs()
        writeFsConfig(File(configDir, "${partition}_fs_config"), entries)
        writeContexts(File(configDir, "${partition}_file_contexts"), entries)
    }

    fun writeFor(tree: File, nodes: List<FileOps.Node>, fsConfig: File, contexts: File, ctx: OpContext) {
        val root = entries[""] ?: FsEntry(0, if (partition.startsWith("vendor") || partition.startsWith("odm")) 2000 else 0, 493, 0L, defaultContext())
        val out = LinkedHashMap<String, FsEntry>()
        out[""] = root
        val invalid = ArrayList<String>()
        var added = 0
        for (node in nodes) {
            val file = node.file
            val attrs = node.attrs
            if (file == tree) continue
            ctx.check()
            val rel = file.path.substring(tree.path.length).trim('/')
            if ('\n' in rel || '\r' in rel) {
                invalid.add(rel)
                continue
            }
            out[rel] = entries[rel] ?: run {
                added++
                val parentPath = rel.substringBeforeLast('/', "")
                val parent = out[parentPath] ?: root
                val inBin = parentPath.substringAfterLast('/').let { it == "bin" || it == "xbin" }
                val mode = when {
                    attrs.isDirectory -> 493
                    attrs.isSymbolicLink || SymlinkFile.target(file) != null -> 511
                    inBin || rel.endsWith(".sh") -> 493
                    else -> 420
                }
                FsEntry(parent.uid, parent.gid, mode, 0L, siblingContext(parentPath, rel) ?: parent.context)
            }
        }
        if (invalid.isNotEmpty()) {
            error("File names with line breaks cannot be repacked: ${invalid.take(5).joinToString()}")
        }
        if (added > 0) ctx.info("Generated owner and label for $added new entries")
        out.getOrPut("lost+found") { entries["lost+found"] ?: FsEntry(0, 0, 448, 0L, root.context) }
        writeFsConfig(fsConfig, out)
        writeContexts(contexts, out)
    }

    private val contextsByFolder: Map<String, Map<String, String>> by lazy {
        val map = HashMap<String, HashMap<String, String>>()
        for ((path, entry) in entries) {
            val context = entry.context ?: continue
            if (path.isEmpty() || (entry.mode and 0xF000) == 0x4000) continue
            map.getOrPut(path.substringBeforeLast('/', "")) { HashMap() }.putIfAbsent(path.substringAfterLast('.', ""), context)
        }
        map
    }

    private fun siblingContext(parent: String, rel: String): String? {
        val folder = parent.substringAfterLast('/')
        if (folder == "bin" || folder == "xbin" || folder == "hw") return null
        val extension = rel.substringAfterLast('/').substringAfterLast('.', "")
        if (extension.isEmpty()) return null
        return contextsByFolder[parent]?.get(extension)
    }

    private fun defaultContext(): String = when {
        partition.startsWith("vendor") || partition.startsWith("odm") -> "u:object_r:vendor_file:s0"
        else -> "u:object_r:system_file:s0"
    }

    private fun writeFsConfig(file: File, map: Map<String, FsEntry>) {
        file.bufferedWriter().use { out ->
            for ((path, e) in map) {
                val tail = "${e.uid} ${e.gid} ${(e.mode and 0xFFF).toString(8).padStart(4, '0')}" +
                    if (e.capabilities != 0L) " capabilities=0x${e.capabilities.toString(16)}" else ""
                if (path.isEmpty()) {
                    out.write("/ $tail\n$partition $tail\n$partition/ $tail\n")
                } else {
                    out.write("$partition/$path $tail\n")
                }
            }
        }
    }

    private fun writeContexts(file: File, map: Map<String, FsEntry>) {
        val fallback = map[""]?.context ?: defaultContext()
        file.bufferedWriter().use { out ->
            out.write("/ $fallback\n/$partition $fallback\n/$partition/ $fallback\n")
            for ((path, e) in map) {
                if (path.isNotEmpty()) out.write("/${escape("$partition/$path")} ${e.context ?: fallback}\n")
            }
        }
    }

    companion object {
        private val ENTRY = Regex("^(.+?) (\\d+) (\\d+) ([0-7]{3,5})( .*)?$")
        private const val SPECIAL = ".^$*+?()[]{}|\\"

        fun escape(path: String): String = buildString(path.length + 8) {
            for (c in path) {
                if (c in SPECIAL) append('\\')
                append(c)
            }
        }

        private fun unescape(path: String): String = buildString(path.length) {
            var i = 0
            while (i < path.length) {
                if (path[i] == '\\' && i + 1 < path.length) i++
                append(path[i++])
            }
        }

        fun parse(partition: String, lines: Sequence<String>): FsMeta {
            val meta = FsMeta(partition)
            for (line in lines) {
                val p = line.split(' ', limit = 6)
                if (p.size != 6) error("Unexpected metadata: $line")
                meta.put(p[5], FsEntry(p[1].toInt(), p[2].toInt(), p[0].toInt(8), java.lang.Long.parseUnsignedLong(p[3], 16), p[4].takeIf { it != "-" }))
            }
            return meta
        }

        fun load(partition: String, configDir: File): FsMeta {
            val meta = FsMeta(partition)
            val fsFile = File(configDir, "${partition}_fs_config")
            val contextFile = File(configDir, "${partition}_file_contexts")
            if (!fsFile.isFile || !contextFile.isFile) return meta
            val contexts = HashMap<String, String>()
            contextFile.forEachLine { line ->
                val split = line.trim().lastIndexOf(' ')
                if (split > 0 && line.startsWith("/")) contexts[unescape(line.substring(0, split).trim()).trim('/')] = line.substring(split + 1).trim()
            }
            fsFile.forEachLine { line ->
                val parts = ENTRY.find(line.trim())?.groupValues?.drop(1) ?: return@forEachLine
                val full = parts[0].trim('/')
                val rel = if (full == partition) "" else full.removePrefix("$partition/")
                val caps = parts[4].trim().split(' ').firstOrNull { it.startsWith("capabilities=") }?.substringAfter('=')
                val value = when {
                    caps == null -> 0L
                    caps.startsWith("0x") -> java.lang.Long.parseUnsignedLong(caps.substring(2), 16)
                    else -> caps.toLongOrNull() ?: 0L
                }
                val key = if (rel.isEmpty()) partition else "$partition/$rel"
                meta.entries[rel] = FsEntry(parts[1].toInt(), parts[2].toInt(), parts[3].toInt(8), value, contexts[key])
            }
            return meta
        }
    }
}

class PartitionInfo(val fsType: String, val sizeBytes: Long, val uuid: String? = null, val legacy: Boolean = false) {
    fun save(configDir: File, partition: String) {
        configDir.mkdirs()
        file(configDir, partition).writeText("$fsType\n$sizeBytes\n${uuid.orEmpty()}\n$legacy\n")
    }

    companion object {
        private fun file(configDir: File, partition: String) = File(configDir, "${partition}_info.txt")

        fun load(configDir: File, partition: String): PartitionInfo? = runCatching {
            val lines = file(configDir, partition).readLines()
            PartitionInfo(lines[0], lines[1].toLong(), lines.getOrNull(2)?.ifEmpty { null }, lines.getOrNull(3) == "true")
        }.getOrNull()
    }
}
