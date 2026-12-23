package com.dandatools.engine

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SparseEngine {
    const val MAGIC = 0xED26FF3A.toInt()
    const val CHUNK_RAW = 0xCAC1
    const val CHUNK_FILL = 0xCAC2
    const val CHUNK_DONT_CARE = 0xCAC3
    const val CHUNK_CRC32 = 0xCAC4
    private const val BLOCK = 4096
    private const val MAX_RAW_BLOCKS = 16384L

    private class Chunk(val type: Int, val start: Long, var blocks: Long)

    fun isSparse(file: File): Boolean {
        if (!file.isFile || file.length() < 28) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val raw = ByteArray(4)
                raf.readFully(raw)
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt(0) == MAGIC
            }
        }.getOrDefault(false)
    }

    fun expandedSize(file: File): Long =
        if (isSparse(file)) SparseSource(file).use { it.length } else file.length()

    fun toRaw(source: File, target: File, ctx: OpContext): File = FileOps.atomic(target) { tmp ->
        RandomAccessFile(tmp, "rw").use { out -> applySparse(source, out, ctx) }
    }

    private fun applySparse(source: File, out: RandomAccessFile, ctx: OpContext) {
        RandomAccessFile(source, "r").use { raf ->
            val header = SparseHeader.read(raf)
            val size = header.totalBlocks * header.blockSize
            if (out.length() < size) out.setLength(size)
            val buf = ByteArray(FileOps.BUFFER)
            val raw = ByteArray(12)
            var filePos = header.fileHeaderSize.toLong()
            var outPos = 0L
            repeat(header.totalChunks) {
                ctx.check()
                raf.seek(filePos)
                raf.readFully(raw)
                val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                val type = bb.getShort(0).toInt() and 0xFFFF
                val bytes = (bb.getInt(4).toLong() and 0xFFFFFFFFL) * header.blockSize
                val total = bb.getInt(8).toLong() and 0xFFFFFFFFL
                raf.seek(filePos + header.chunkHeaderSize)
                when (type) {
                    CHUNK_RAW -> {
                        if (total - header.chunkHeaderSize != bytes) error("Corrupt sparse RAW chunk")
                        out.seek(outPos)
                        var left = bytes
                        while (left > 0) {
                            ctx.check()
                            val n = minOf(left, buf.size.toLong()).toInt()
                            raf.readFully(buf, 0, n)
                            out.write(buf, 0, n)
                            left -= n
                            ctx.progress(outPos + bytes - left, size)
                        }
                    }
                    CHUNK_FILL -> {
                        val fill = ByteArray(4)
                        raf.readFully(fill)
                        if (!FileOps.isZero(fill, 0, 4)) {
                            for (i in buf.indices) buf[i] = fill[i and 3]
                            out.seek(outPos)
                            var left = bytes
                            while (left > 0) {
                                val n = minOf(left, buf.size.toLong()).toInt()
                                out.write(buf, 0, n)
                                left -= n
                            }
                        }
                    }
                    CHUNK_DONT_CARE, CHUNK_CRC32 -> Unit
                    else -> error("Unknown sparse chunk 0x${type.toString(16)}")
                }
                if (type != CHUNK_CRC32) outPos += bytes
                filePos += total
            }
            if (outPos != size) error("Sparse image is truncated: $outPos of $size bytes")
        }
    }

    fun toSparse(source: File, target: File, ctx: OpContext): File = FileOps.atomic(target) { tmp ->
        RawSource(source).use { raw ->
            val total = (raw.length + BLOCK - 1) / BLOCK
            val chunks = scan(raw, 0, total, ctx)
            BufferedOutputStream(FileOutputStream(tmp), FileOps.BUFFER).use { writeSparse(it, raw, chunks, total, ctx) }
        }
    }

    private fun scan(raw: RawSource, from: Long, to: Long, ctx: OpContext): List<Chunk> {
        val chunks = ArrayList<Chunk>()
        val buf = ByteArray(FileOps.BUFFER)
        var block = from
        while (block < to) {
            ctx.check()
            val count = minOf((buf.size / BLOCK).toLong(), to - block).toInt()
            val bytes = minOf(count.toLong() * BLOCK, raw.length - block * BLOCK).toInt()
            raw.read(block * BLOCK, buf, 0, bytes)
            buf.fill(0, bytes, count * BLOCK)
            for (i in 0 until count) {
                val type = if (FileOps.isZero(buf, i * BLOCK, BLOCK)) CHUNK_DONT_CARE else CHUNK_RAW
                val last = chunks.lastOrNull()
                if (last != null && last.type == type && (type != CHUNK_RAW || last.blocks < MAX_RAW_BLOCKS)) {
                    last.blocks++
                } else {
                    chunks.add(Chunk(type, block + i, 1))
                }
            }
            block += count
        }
        return chunks
    }

    private fun writeSparse(out: OutputStream, raw: RawSource, chunks: List<Chunk>, totalBlocks: Long, ctx: OpContext) {
        val header = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(MAGIC).putShort(1).putShort(0).putShort(28).putShort(12)
        header.putInt(BLOCK).putInt(totalBlocks.toInt()).putInt(chunks.size).putInt(0)
        out.write(header.array())
        val buf = ByteArray(FileOps.BUFFER)
        for (chunk in chunks) {
            ctx.check()
            val payload = if (chunk.type == CHUNK_RAW) chunk.blocks * BLOCK else 0L
            val ch = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            ch.putShort(chunk.type.toShort()).putShort(0).putInt(chunk.blocks.toInt()).putInt((12 + payload).toInt())
            out.write(ch.array())
            var pos = chunk.start * BLOCK
            var left = payload
            while (left > 0) {
                val n = minOf(left, buf.size.toLong()).toInt()
                val available = (raw.length - pos).coerceIn(0, n.toLong()).toInt()
                raw.read(pos, buf, 0, available)
                buf.fill(0, available, n)
                out.write(buf, 0, n)
                pos += n
                left -= n
            }
            ctx.progress(chunk.start + chunk.blocks, totalBlocks)
        }
    }

    fun merge(parts: List<File>, target: File, ctx: OpContext): File {
        if (parts.size < 2) error("Select at least 2 parts")
        val sorted = parts.sortedWith(compareBy({ partNumber(it.name) }, { it.name }))
        val sparse = sorted.map { isSparse(it) }
        return FileOps.atomic(target) { tmp ->
            if (sparse.all { it }) {
                RandomAccessFile(tmp, "rw").use { out ->
                    sorted.forEach {
                        ctx.info("Merge sparse ${it.name}")
                        applySparse(it, out, ctx)
                    }
                }
            } else {
                if (sparse.drop(1).any { it }) error("Parts mix sparse and raw data")
                val total = sorted.sumOf { it.length() }
                var done = 0L
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(FileOps.BUFFER)
                    sorted.forEach { part ->
                        ctx.info("Append ${part.name} (${part.length()} B)")
                        part.inputStream().use { input ->
                            while (true) {
                                ctx.check()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                ctx.progress(done, total)
                            }
                        }
                    }
                }
            }
        }
    }

    fun partNumber(name: String): Int =
        Regex("(\\d+)(?!.*\\d)").find(name)?.value?.toIntOrNull() ?: Int.MAX_VALUE

    fun split(source: File, outDir: File, chunkBytes: Long, asSparse: Boolean, ctx: OpContext): List<File> {
        if (chunkBytes < 16L * 1024 * 1024) error("Minimum part size is 16 MiB")
        outDir.mkdirs()
        return if (asSparse) splitSparse(source, outDir, chunkBytes, ctx) else splitBytes(source, outDir, chunkBytes, ctx)
    }

    private fun splitBytes(source: File, outDir: File, chunkBytes: Long, ctx: OpContext): List<File> {
        val outputs = ArrayList<File>()
        val total = source.length()
        val buf = ByteArray(FileOps.BUFFER)
        source.inputStream().use { input ->
            var done = 0L
            while (done < total) {
                val part = FileOps.atomic(File(outDir, "${source.name}.${outputs.size}")) { tmp ->
                    FileOutputStream(tmp).use { out ->
                        var left = minOf(chunkBytes, total - done)
                        while (left > 0) {
                            ctx.check()
                            val n = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                            if (n < 0) error("Unexpected end of ${source.name}")
                            out.write(buf, 0, n)
                            left -= n
                            done += n
                            ctx.progress(done, total)
                        }
                    }
                }
                ctx.info("Created ${part.name} (${part.length()} B)")
                outputs.add(part)
            }
        }
        return outputs
    }

    private fun splitSparse(source: File, outDir: File, chunkBytes: Long, ctx: OpContext): List<File> {
        val temp = File(outDir, ".${source.name}.raw")
        val rawFile = if (isSparse(source)) toRaw(source, temp, ctx) else source
        try {
            RawSource(rawFile).use { raw ->
                val total = (raw.length + BLOCK - 1) / BLOCK
                val limit = chunkBytes / BLOCK
                val groups = ArrayList<List<Chunk>>()
                var current = ArrayList<Chunk>()
                var used = 0L
                for (chunk in scan(raw, 0, total, ctx)) {
                    if (chunk.type != CHUNK_RAW) continue
                    var start = chunk.start
                    var left = chunk.blocks
                    while (left > 0) {
                        if (used >= limit) {
                            groups.add(current)
                            current = ArrayList()
                            used = 0
                        }
                        val n = minOf(left, limit - used)
                        current.add(Chunk(CHUNK_RAW, start, n))
                        start += n
                        left -= n
                        used += n
                    }
                }
                if (current.isNotEmpty() || groups.isEmpty()) groups.add(current)
                return groups.mapIndexed { index, data ->
                    val chunks = ArrayList<Chunk>()
                    var pos = 0L
                    for (chunk in data) {
                        if (chunk.start > pos) chunks.add(Chunk(CHUNK_DONT_CARE, pos, chunk.start - pos))
                        chunks.add(chunk)
                        pos = chunk.start + chunk.blocks
                    }
                    if (pos < total) chunks.add(Chunk(CHUNK_DONT_CARE, pos, total - pos))
                    val part = FileOps.atomic(File(outDir, "${source.name}_sparsechunk.$index")) { tmp ->
                        BufferedOutputStream(FileOutputStream(tmp), FileOps.BUFFER).use { writeSparse(it, raw, chunks, total, ctx) }
                    }
                    ctx.info("Created ${part.name} (${part.length()} B)")
                    part
                }
            }
        } finally {
            temp.delete()
        }
    }
}
