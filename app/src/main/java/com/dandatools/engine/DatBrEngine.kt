package com.dandatools.engine

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

class DatBrEngine(private val tools: NativeTools) {
    fun transferListFor(data: File): File? {
        val base = baseName(data)
        val names = listOf("$base.transfer.list", "$base.new.transfer.list")
        return names.map { File(data.parentFile, it) }.firstOrNull { it.isFile }
    }

    fun unpack(data: File, target: File, ctx: OpContext): File {
        val list = transferListFor(data) ?: error("${baseName(data)}.transfer.list was not found next to ${data.name}")
        val lines = list.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val version = lines.getOrNull(0)?.toIntOrNull() ?: error("Invalid transfer list")
        val commands = lines.drop(if (version >= 2) 4 else 2).map { it.split(' ', limit = 2) }
        val unsupported = commands.map { it[0] }.firstOrNull { it !in setOf("new", "zero", "erase") }
        if (unsupported != null) error("Incremental OTA is not supported (command $unsupported)")
        val totalBlocks = commands.flatMap { ranges(it.getOrElse(1) { "0" }) }.maxOfOrNull { it.second } ?: error("Empty transfer list")
        ctx.info("Transfer list v$version, $totalBlocks blocks")
        val job = File(target.parentFile, ".${target.name}.job")
        try {
            return FileOps.atomic(target) { tmp ->
                job.bufferedWriter().use { out ->
                    out.write("${data.path}\n${tmp.path}\n${totalBlocks * BLOCK}\n")
                    commands.filter { it[0] == "new" }.flatMap { ranges(it[1]) }.forEach { (start, end) -> out.write("${start * BLOCK} ${(end - start) * BLOCK}\n") }
                }
                tools.romfs(ctx, "dat", job.path)
            }
        } finally {
            job.delete()
        }
    }

    fun pack(raw: File, base: String, compress: Boolean, level: Int, outDir: File, ctx: OpContext): List<File> {
        outDir.mkdirs()
        val total = (raw.length() + BLOCK - 1) / BLOCK
        val data = ArrayList<Long>()
        val zero = ArrayList<Long>()
        val dat = FileOps.atomic(File(outDir, "$base.new.dat")) { tmp ->
            RawSource(raw).use { src ->
                BufferedOutputStream(FileOutputStream(tmp), FileOps.BUFFER).use { out ->
                    val block = ByteArray(BLOCK)
                    for (index in 0 until total) {
                        if (index and 1023L == 0L) {
                            ctx.check()
                            ctx.progress(index, total)
                        }
                        val n = minOf(BLOCK.toLong(), src.length - index * BLOCK).toInt()
                        src.read(index * BLOCK, block, 0, n)
                        block.fill(0, n, BLOCK)
                        val ranges = if (FileOps.isZero(block, 0, BLOCK)) zero else data
                        if (ranges.isNotEmpty() && ranges.last() == index) {
                            ranges[ranges.size - 1] = index + 1
                        } else {
                            ranges.add(index)
                            ranges.add(index + 1)
                        }
                        if (ranges === data) out.write(block)
                    }
                }
            }
        }
        val list = File(outDir, "$base.transfer.list")
        list.writeText(buildString {
            append("4\n").append(total).append("\n0\n0\n")
            if (zero.isNotEmpty()) append("erase ").append(rangeText(zero)).append('\n')
            chunked(data).forEach { append("new ").append(rangeText(it)).append('\n') }
            if (zero.isNotEmpty()) append("zero ").append(rangeText(zero)).append('\n')
        })
        val patch = File(outDir, "$base.patch.dat")
        patch.writeBytes(ByteArray(0))
        ctx.info("Created ${dat.name} and ${list.name}")
        if (!compress) return listOf(dat, list, patch)
        val br = FileOps.atomic(File(outDir, "$base.new.dat.br")) { tmp ->
            ctx.info("Compressing with brotli level $level, this can take a while")
            tools.run(NativeTool.BROTLI, listOf("-q", level.coerceIn(1, 7).toString(), "-w", "24", "-f", "-o", tmp.path, dat.path), ctx, quiet = true)
        }
        dat.delete()
        return listOf(br, list, patch)
    }

    private fun chunked(ranges: List<Long>): List<List<Long>> {
        val out = ArrayList<List<Long>>()
        var current = ArrayList<Long>()
        var used = 0L
        var i = 0
        while (i < ranges.size) {
            var start = ranges[i]
            val end = ranges[i + 1]
            while (start < end) {
                val n = minOf(end - start, 1024 - used)
                current.add(start)
                current.add(start + n)
                start += n
                used += n
                if (used == 1024L) {
                    out.add(current)
                    current = ArrayList()
                    used = 0
                }
            }
            i += 2
        }
        if (current.isNotEmpty()) out.add(current)
        return out
    }

    private fun rangeText(ranges: List<Long>): String = "${ranges.size},${ranges.joinToString(",")}"

    private fun ranges(spec: String): List<Pair<Long, Long>> {
        val numbers = spec.split(',').map { it.trim().toLongOrNull() ?: error("Invalid transfer range") }
        if (numbers.isEmpty() || numbers[0] != numbers.size - 1L || numbers[0] % 2 != 0L) error("Invalid transfer range")
        return numbers.drop(1).chunked(2).map { it[0] to it[1] }
    }

    companion object {
        private const val BLOCK = 4096

        fun baseName(data: File): String = data.name.removeSuffix(".br").removeSuffix(".dat").removeSuffix(".new")
    }
}
