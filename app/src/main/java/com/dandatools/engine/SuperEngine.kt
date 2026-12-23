package com.dandatools.engine

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SuperInfo(
    val deviceSize: Long,
    val type: String,
    val group: String,
    val partitions: List<SuperPartition>
)

class SuperPartition internal constructor(val name: String, val size: Long, internal val extents: List<LongArray>)

class SuperRequest(
    val images: List<File>,
    val type: String,
    val sparse: Boolean,
    val deviceSize: Long,
    val group: String,
    val output: File
)

class SuperEngine(private val tools: NativeTools) {
    fun inspect(file: File): SuperInfo = BlockSource.open(file).use { parse(it) }

    fun unpack(file: File, selected: Set<String>, outDir: File, configDir: File, ctx: OpContext): List<File> {
        outDir.mkdirs()
        BlockSource.open(file).use { src ->
            val info = parse(src)
            save(configDir, info)
            val targets = info.partitions.filter { it.size > 0 && (selected.isEmpty() || it.name in selected) }
            if (targets.isEmpty()) error("No partition selected")
            val total = targets.sumOf { it.size }
            var done = 0L
            val buf = ByteArray(FileOps.BUFFER)
            return targets.map { part ->
                ctx.info("Extracting ${part.name} (${part.size} B)")
                FileOps.atomic(File(outDir, "${part.name}.img")) { tmp ->
                    FileOutputStream(tmp).use { out ->
                        for ((type, start, size) in part.extents.map { Triple(it[0], it[1], it[2]) }) {
                            if (type != 0L) {
                                FileOps.writeZeros(out, size)
                                done += size
                                continue
                            }
                            var pos = start
                            var left = size
                            while (left > 0) {
                                ctx.check()
                                val n = minOf(left, buf.size.toLong()).toInt()
                                src.read(pos, buf, 0, n)
                                out.write(buf, 0, n)
                                pos += n
                                left -= n
                                done += n
                                ctx.progress(done, total)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun parse(src: BlockSource): SuperInfo {
        val geometry = listOf(4096L, 8192L).map { le(src.bytes(it, 52)) }.firstOrNull { it.getInt(0) == 0x616C4467 }
            ?: error("Not a super image")
        val maxSize = geometry.getInt(40)
        val slots = geometry.getInt(44)
        val offsets = (0 until slots * 2).map { 12288L + it.toLong() * maxSize }
        val copies = offsets
            .filter { it + 256 <= src.length && le(src.bytes(it, 4)).getInt(0) == 0x414C5030 }
            .mapNotNull { runCatching { readMetadata(src, it, slots) }.getOrNull() }
        return copies.maxByOrNull { info -> info.partitions.count { it.size > 0 } } ?: error("Super metadata is missing")
    }

    private fun readMetadata(src: BlockSource, base: Long, slots: Int): SuperInfo {
        val header = le(src.bytes(base, 256))
        val headerSize = header.getInt(8)
        val tables = src.bytes(base + headerSize, header.getInt(44))
        val bb = le(tables)
        fun <T> table(at: Int, read: (Int) -> T): List<T> {
            val offset = header.getInt(at)
            val count = header.getInt(at + 4)
            val size = header.getInt(at + 8)
            return (0 until count).map { read(offset + it * size) }
        }
        fun name(at: Int) = String(tables, at, 36, Charsets.UTF_8).substringBefore('\u0000')
        val extents = table(92) { longArrayOf(bb.getInt(it + 8).toLong(), bb.getLong(it + 12) * 512, bb.getLong(it) * 512) }
        val groups = table(104) { name(it) }
        val partitions = table(80) {
            val first = bb.getInt(it + 40)
            val own = extents.subList(first, first + bb.getInt(it + 44))
            SuperPartition(name(it), own.sumOf { e -> e[2] }, own)
        }
        val device = table(116) { bb.getLong(it + 16) }.firstOrNull() ?: src.length
        val flags = if (headerSize >= 132) header.getInt(128) else 0
        val suffixed = partitions.any { it.name.endsWith("_a") || it.name.endsWith("_b") }
        return SuperInfo(
            deviceSize = device,
            type = if (flags and 1 != 0) "virtual_ab" else if (suffixed) "ab" else "a_only",
            group = groups.firstOrNull { it != "default" }?.removeSuffix("_a")?.removeSuffix("_b") ?: DEFAULT_GROUP,
            partitions = partitions
        )
    }

    private fun le(data: ByteArray): ByteBuffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

    private fun save(configDir: File, info: SuperInfo) {
        configDir.mkdirs()
        File(configDir, CONFIG).writeText("${info.deviceSize}\n${info.type}\n${info.group}\n")
    }

    fun repack(request: SuperRequest, ctx: OpContext): File {
        if (request.images.isEmpty()) error("No image selected")
        val suffix = request.type != "a_only"
        val tempDir = File(request.output.parentFile, ".super_tmp")
        FileOps.deleteTree(tempDir)
        try {
            val parts = request.images.map { image ->
                val base = image.name.removeSuffix(".img").lowercase()
                val slot = if (base.endsWith("_b")) "_b" else "_a"
                val clean = base.removeSuffix("_a").removeSuffix("_b")
                if (!Regex("[a-z0-9_]+").matches(clean)) error("Invalid partition name: ${image.name}")
                val raw = if (SparseEngine.isSparse(image)) {
                    tempDir.mkdirs()
                    ctx.info("Converting ${image.name} to raw")
                    SparseEngine.toRaw(image, File(tempDir, image.name), ctx)
                } else {
                    image
                }
                if (raw.length() % 4096 != 0L) error("${image.name} is not aligned to 4096 bytes")
                Triple(if (suffix) clean + slot else clean, slot, raw)
            }
            parts.groupBy { it.first }.values.firstOrNull { it.size > 1 }?.let { error("Duplicate partition ${it[0].first}") }
            val usable = request.deviceSize - 4L * 1024 * 1024
            val used = parts.sumOf { (it.third.length() + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT }
            if (used > usable) error("Images need ${mb(used)} MiB but super only has ${mb(usable)} MiB, free at least ${mb(used - usable)} MiB")
            val args = mutableListOf(
                "--metadata-size", "65536",
                "--super-name", "super",
                "--metadata-slots", if (suffix) "3" else "2",
                "--device", "super:${request.deviceSize}"
            )
            if (suffix) {
                val need = parts.groupBy { it.second }.mapValues { e -> e.value.sumOf { it.third.length() } }
                val half = usable / 2 / 4096 * 4096
                val full = request.type == "virtual_ab" || need.values.any { it > half }
                if (full && request.type == "ab") ctx.warn("One slot is larger than half of super, using the full size for both groups")
                val groupSize = if (full) usable else half
                args += listOf("--group", "${request.group}_a:$groupSize", "--group", "${request.group}_b:$groupSize")
                if (request.type == "virtual_ab") args += "--virtual-ab"
            } else {
                args += listOf("--group", "${request.group}:$usable")
            }
            for ((name, slot, raw) in parts) {
                val group = if (suffix) request.group + slot else request.group
                args += listOf("--partition", "$name:readonly:${raw.length()}:$group", "--image", "$name=${raw.path}")
                val other = if (slot == "_a") "_b" else "_a"
                val twin = name.dropLast(2) + other
                if (suffix && parts.none { it.first == twin }) args += listOf("--partition", "$twin:readonly:0:${request.group}$other")
            }
            if (request.sparse) args += "--sparse"
            return FileOps.atomic(request.output) { tmp -> tools.run(NativeTool.LPMAKE, args + listOf("--output", tmp.path), ctx) }
        } finally {
            FileOps.deleteTree(tempDir)
        }
    }

    private fun mb(value: Long) = value / 1024 / 1024

    companion object {
        private const val ALIGNMENT = 1024L * 1024
        const val DEFAULT_GROUP = "qti_dynamic_partitions"
        private const val CONFIG = "super_config.txt"

        fun loadConfig(configDir: File): Triple<Long, String, String>? = runCatching {
            val lines = File(configDir, CONFIG).readLines()
            Triple(lines[0].toLong(), lines[1], lines[2])
        }.getOrNull()
    }
}
