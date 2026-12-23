package com.dandatools.engine

import java.io.File

class DevicePartition(val name: String, val block: File, val size: Long)

object DeviceEngine {
    private val blockRoots = listOf("/dev/block/by-name", "/dev/block/bootdevice/by-name", "/dev/block/mapper")
    private val skipped = Regex("userdata.*|.*-(cow|cow-img|base|verity|src|user-cow.*)|com\\..*|by-uuid|control")

    fun list(): List<DevicePartition> {
        val slot = slotSuffix()
        val other = if (slot == "_a") "_b" else "_a"
        val found = LinkedHashMap<String, DevicePartition>()
        for (link in blockRoots.flatMap { File(it).listFiles()?.toList().orEmpty() }) {
            if (skipped.matches(link.name) || link.isDirectory || slot.isNotEmpty() && link.name.endsWith(other)) continue
            val name = if (slot.isEmpty()) link.name else link.name.removeSuffix(slot)
            val block = link.canonicalFile
            val size = runCatching { File("/sys/class/block/${block.name}/size").readText().trim().toLong() * 512 }.getOrDefault(0L)
            if (size > 0) found.putIfAbsent(name, DevicePartition(name, block, size))
        }
        return found.values.sortedBy { it.name }
    }

    fun dump(names: Set<String>, out: File, ctx: OpContext): List<File> {
        val parts = list().filter { it.name in names }
        val total = parts.sumOf { it.size }
        out.mkdirs()
        if (parts.isEmpty()) error("No partition selected")
        if (out.usableSpace < total) error("Not enough storage: ${total shr 20} MiB needed, ${out.usableSpace shr 20} MiB free")
        var done = 0L
        return parts.map { part ->
            ctx.info("Reading ${part.name} from ${part.block.path}")
            FileOps.atomic(File(out, "${part.name}.img")) { tmp ->
                part.block.inputStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(FileOps.BUFFER)
                        var left = part.size
                        while (left > 0) {
                            ctx.check()
                            val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            if (count <= 0) error("${part.name} ended early")
                            output.write(buffer, 0, count)
                            left -= count
                            done += count
                            ctx.progress(done, total)
                        }
                    }
                }
            }
        }
    }

    private fun slotSuffix(): String = runCatching {
        ProcessBuilder("getprop", "ro.boot.slot_suffix").start().inputStream.bufferedReader().use { it.readText().trim() }
    }.getOrDefault("").takeIf { it == "_a" || it == "_b" }.orEmpty()
}
