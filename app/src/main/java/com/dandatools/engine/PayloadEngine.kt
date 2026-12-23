package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile
import java.io.Writer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object PayloadEngine {
    class Partition internal constructor(val name: String, val size: Long, val hash: ByteArray?, internal val operations: List<Operation>)
    internal class Operation(val type: Int, val offset: Long, val length: Long, val target: List<LongArray>, val hash: ByteArray?)
    private class Payload(val blockSize: Int, val dataStart: Long, val partitions: List<Partition>)

    fun list(file: File): List<Partition> = parse(file).partitions

    fun unpack(tools: NativeTools, file: File, selected: Set<String>, outDir: File, ctx: OpContext): List<File> {
        outDir.mkdirs()
        val payload = parse(file)
        val targets = payload.partitions.filter { selected.isEmpty() || it.name in selected }
        if (targets.isEmpty()) error("No partition selected")
        val incremental = targets.filter { p -> p.operations.any { it.type !in FULL_TYPES } }
        if (incremental.isNotEmpty()) {
            error("Incremental OTA needs the old ROM and is not supported (${incremental.joinToString { it.name }})")
        }
        val files = targets.map { File(outDir, "${it.name}.img") }
        val temps = files.map { File(outDir, ".${it.name}.tmp") }
        val job = File(outDir, ".payload.job")
        try {
            job.bufferedWriter().use { writeJob(it, file, payload, targets, temps) }
            ctx.info("Extracting ${targets.joinToString { it.name }}")
            tools.romfs(ctx, "payload", job.path)
            for ((temp, target) in temps.zip(files)) {
                if (target.exists() && !target.delete() || !temp.renameTo(target)) error("Cannot finalize ${target.name}")
            }
            return files
        } finally {
            job.delete()
            temps.forEach { it.delete() }
        }
    }

    private fun writeJob(out: Writer, file: File, payload: Payload, targets: List<Partition>, temps: List<File>) {
        fun hex(hash: ByteArray?) = if (hash == null || hash.size != 32) "-" else hash.joinToString("") { "%02x".format(it) }
        out.write("${file.path}\n")
        for ((part, temp) in targets.zip(temps).sortedByDescending { it.first.size }) {
            out.write("P ${part.size} ${hex(part.hash)} ${temp.path}\n")
            for (op in part.operations) {
                val ranges = op.target.joinToString(" ") { "${it[0] * payload.blockSize} ${it[1] * payload.blockSize}" }
                out.write("O ${op.type} ${payload.dataStart + op.offset} ${op.length} ${hex(op.hash)} ${op.target.size} $ranges\n")
            }
        }
    }

    private fun payloadOffset(file: File): Long {
        if (!file.name.endsWith(".zip", ignoreCase = true)) return 0L
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("payload.bin") ?: error("payload.bin not found in ${file.name}")
            if (entry.method != ZipEntry.STORED) error("payload.bin is compressed inside the zip, extract it first")
        }
        RandomAccessFile(file, "r").use { raf ->
            var position = 0L
            val header = ByteArray(30)
            while (true) {
                raf.seek(position)
                raf.readFully(header)
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                if (bb.getInt(0) != 0x04034B50) error("Unsupported zip layout, extract payload.bin first")
                val nameLength = bb.getShort(26).toInt() and 0xFFFF
                val extraLength = bb.getShort(28).toInt() and 0xFFFF
                val name = ByteArray(nameLength)
                raf.readFully(name)
                val dataStart = position + 30 + nameLength + extraLength
                if (String(name, Charsets.UTF_8) == "payload.bin") return dataStart
                val size = bb.getInt(18).toLong() and 0xFFFFFFFFL
                if (bb.getShort(6).toInt() and 8 != 0 || size == 0xFFFFFFFFL) error("Unsupported zip layout, extract payload.bin first")
                position = dataStart + size
            }
        }
    }

    private fun parse(file: File): Payload {
        val base = payloadOffset(file)
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(24)
            raf.seek(base)
            raf.readFully(header)
            val bb = ByteBuffer.wrap(header)
            if (String(header, 0, 4, Charsets.ISO_8859_1) != "CrAU") error("Not a payload.bin file")
            if (bb.getLong(4) != 2L) error("Unsupported payload version ${bb.getLong(4)}")
            val manifestSize = bb.getLong(12)
            if (manifestSize !in 1..(256L * 1024 * 1024)) error("Invalid payload manifest")
            val manifest = ByteArray(manifestSize.toInt())
            raf.readFully(manifest)
            var blockSize = 4096
            val partitions = ArrayList<Partition>()
            Proto(manifest).fields { field, value, bytes ->
                when (field) {
                    3 -> blockSize = value.toInt()
                    13 -> partitions.add(partition(bytes!!))
                }
            }
            if (partitions.isEmpty()) error("Payload has no partitions")
            return Payload(blockSize, base + 24 + manifestSize + (bb.getInt(20).toLong() and 0xFFFFFFFFL), partitions)
        }
    }

    private fun partition(data: Proto): Partition {
        var name = ""
        var size = 0L
        var hash: ByteArray? = null
        val operations = ArrayList<Operation>()
        data.fields { field, _, bytes ->
            when (field) {
                1 -> name = bytes!!.text()
                7 -> bytes!!.fields { f, v, b ->
                    if (f == 1) size = v
                    if (f == 2) hash = b!!.copy()
                }
                8 -> operations.add(operation(bytes!!))
            }
        }
        if (!Regex("[A-Za-z0-9_\\-]+").matches(name)) error("Invalid partition name in payload")
        return Partition(name, size, hash, operations)
    }

    private fun operation(data: Proto): Operation {
        var type = 0
        var offset = 0L
        var length = 0L
        var hash: ByteArray? = null
        val target = ArrayList<LongArray>()
        data.fields { field, value, bytes ->
            when (field) {
                1 -> type = value.toInt()
                2 -> offset = value
                3 -> length = value
                6 -> {
                    val extent = LongArray(2)
                    bytes!!.fields { f, v, _ -> if (f == 1 || f == 2) extent[f - 1] = v }
                    target.add(extent)
                }
                8 -> hash = bytes!!.copy()
            }
        }
        return Operation(type, offset, length, target, hash)
    }

    private class Proto(private val data: ByteArray, private val start: Int = 0, private val end: Int = data.size) {
        fun text() = String(data, start, end - start, Charsets.UTF_8)
        fun copy(): ByteArray = data.copyOfRange(start, end)

        inline fun fields(visit: (Int, Long, Proto?) -> Unit) {
            val cursor = intArrayOf(start)
            while (cursor[0] < end) {
                val tag = varint(cursor)
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> visit(field, varint(cursor), null)
                    1 -> cursor[0] += 8
                    2 -> {
                        val length = varint(cursor).toInt()
                        if (length < 0 || cursor[0] + length > end) error("Corrupt payload manifest")
                        visit(field, 0L, Proto(data, cursor[0], cursor[0] + length))
                        cursor[0] += length
                    }
                    5 -> cursor[0] += 4
                    else -> error("Corrupt payload manifest")
                }
            }
        }

        fun varint(cursor: IntArray): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                if (cursor[0] >= end) error("Corrupt payload manifest")
                val b = data[cursor[0]++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            error("Corrupt payload manifest")
        }
    }

    private const val REPLACE = 0
    private const val REPLACE_BZ = 1
    private const val ZERO = 6
    private const val DISCARD = 7
    private const val REPLACE_XZ = 8
    private const val REPLACE_ZSTD = 14
    private val FULL_TYPES = setOf(REPLACE, REPLACE_BZ, ZERO, DISCARD, REPLACE_XZ, REPLACE_ZSTD)
}
