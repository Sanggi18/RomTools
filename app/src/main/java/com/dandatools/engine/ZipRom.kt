package com.dandatools.engine

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object ZipRom {
    private val suffixes = listOf(".new.dat.br", ".new.dat", ".img")

    fun isZip(file: File): Boolean = file.name.endsWith(".zip", ignoreCase = true)

    private fun nameOf(entry: ZipEntry): String? {
        val base = entry.name.substringAfterLast('/')
        val suffix = suffixes.firstOrNull { base.endsWith(it, ignoreCase = true) } ?: return null
        return base.dropLast(suffix.length).takeIf { it.isNotEmpty() && !entry.isDirectory }
    }

    fun list(file: File): List<Pair<String, Long>>? = ZipFile(file).use { zip ->
        if (zip.getEntry("payload.bin") != null) return null
        zip.entries().asSequence().mapNotNull { entry -> nameOf(entry)?.let { it to entry.size } }.distinctBy { it.first }.sortedBy { it.first }.toList()
            .ifEmpty { error("No payload.bin, dat or img inside ${file.name}") }
    }

    fun unpack(datBr: DatBrEngine, file: File, selected: Set<String>, outDir: File, ctx: OpContext): List<File> {
        val temp = File(outDir, ".zip_import")
        FileOps.deleteTree(temp)
        temp.mkdirs()
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().toList()
                return entries.filter { nameOf(it) in selected }.distinctBy { nameOf(it) }.map { entry ->
                    val name = nameOf(entry)!!
                    val target = File(outDir, "$name.img")
                    ctx.info("Extracting ${entry.name}")
                    if (entry.name.endsWith(".img", ignoreCase = true)) {
                        FileOps.atomic(target) { extract(zip, entry, it, ctx) }
                    } else {
                        val folder = entry.name.substringBeforeLast('/', "")
                        val path = if (folder.isEmpty()) "$name.transfer.list" else "$folder/$name.transfer.list"
                        val transfer = zip.getEntry(path) ?: error("$path is missing in ${file.name}")
                        extract(zip, transfer, File(temp, "$name.transfer.list"), ctx)
                        val data = File(temp, entry.name.substringAfterLast('/'))
                        extract(zip, entry, data, ctx)
                        datBr.unpack(data, target, ctx).also { data.delete() }
                    }
                }
            }
        } finally {
            FileOps.deleteTree(temp)
        }
    }

    private fun extract(zip: ZipFile, entry: ZipEntry, target: File, ctx: OpContext) {
        val total = entry.size.coerceAtLeast(1)
        var done = 0L
        zip.getInputStream(entry).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(FileOps.BUFFER)
                while (true) {
                    ctx.check()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    done += count
                    ctx.progress(done, total)
                }
            }
        }
    }
}
