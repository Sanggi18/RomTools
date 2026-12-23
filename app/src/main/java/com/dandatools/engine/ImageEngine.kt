package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile

class RepackRequest(
    val source: File,
    val method: String,
    val writable: Boolean,
    val sizeMode: String,
    val customBytes: Long,
    val sparse: Boolean,
    val container: String,
    val brotliLevel: Int,
    val erofsLevel: Int,
    val erofsCompression: String,
    val shrinkExt4: Boolean,
    val stripAvb: Boolean,
    val stripEncryption: Boolean
)

class ImageEngine(private val tools: NativeTools, private val datBr: DatBrEngine) {
    fun partitionName(image: File): String =
        image.name.removeSuffix(".img").replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifEmpty { "partition" }

    fun unpack(image: File, workRoot: File, configDir: File, ctx: OpContext): File {
        val type = ImageType.detect(image)
        ctx.info("${image.name}: ${type.label}")
        if (!type.isFilesystem) error("${image.name} is ${type.label}, not a filesystem image")
        val partition = partitionName(image)
        val target = File(workRoot, partition)
        if (!tools.deleteTree(target, ctx)) error("Cannot clear the old $partition folder")
        target.mkdirs()
        if (!SymlinkFile.supported(workRoot)) File(workRoot, ".nomedia").createNewFile()
        try {
            loadMeta(partition, configDir) { tools.romfs(ctx, "unpack", image.path, it.path, target.path) }
        } catch (t: Throwable) {
            runCatching { FileOps.deleteTree(target) }
            throw t
        }
        ctx.info("Extracted to ${target.path}")
        return target
    }

    fun readMeta(image: File, partition: String, configDir: File, ctx: OpContext) =
        loadMeta(partition, configDir) { tools.romfs(ctx, "meta", image.path, it.path) }

    private inline fun loadMeta(partition: String, configDir: File, read: (File) -> Unit) {
        configDir.mkdirs()
        val raw = File(configDir, ".$partition.meta")
        try {
            read(raw)
            raw.bufferedReader().use { reader ->
                val head = reader.readLine().split(' ')
                PartitionInfo(head[0], head[1].toLong(), head[3], head[2] == "1").save(configDir, partition)
                FsMeta.parse(partition, reader.lineSequence()).save(configDir)
            }
        } finally {
            raw.delete()
        }
    }

    fun repack(request: RepackRequest, configDir: File, outDir: File, tempDir: File?, ctx: OpContext): List<File> {
        val source = request.source
        if (!source.isDirectory) error("${source.name} is not an unpacked partition")
        if (request.method == "erofs" && request.writable) error("EROFS is always read-only, choose read only access")
        val required = when (request.method) {
            "ext4" -> listOf(NativeTool.MKE2FS, NativeTool.E2FSDROID)
            "f2fs" -> listOf(NativeTool.MKFS_F2FS, NativeTool.SLOAD_F2FS)
            else -> listOf(NativeTool.MKFS_EROFS)
        }
        required.firstOrNull { !tools.has(it) }?.let { error("${it.label} is not bundled in this build (${it.fileName})") }
        val populate = when (request.method) {
            "ext4" -> NativeTool.E2FSDROID
            "f2fs" -> NativeTool.SLOAD_F2FS
            else -> NativeTool.MKFS_EROFS
        }
        val all = FileOps.list(source)
        val (backups, nodes) = all.partition { it.attrs.isRegularFile && it.file.name.endsWith(".jar.bak") }
        if (nodes.any { ' ' in it.file.name } || !SymlinkFile.supported(source.parentFile ?: source)) tools.requireLinks(populate)
        val partition = source.name
        val info = PartitionInfo.load(configDir, partition)
        outDir.mkdirs()
        if (request.stripAvb || request.stripEncryption) {
            val changed = FstabEditor.strip(nodes.filter { FstabEditor.isFstab(it.file, it.attrs) }.map { it.file }, request.stripAvb, request.stripEncryption, ctx)
            ctx.info("Updated $changed fstab files")
        }
        val size = estimate(nodes)
        val scratch = tempDir?.takeIf {
            FileOps.deleteTree(it)
            it.mkdirs()
            it.usableSpace > size.first * 4096 * 5 / 2 + 512L * 1024 * 1024
        } ?: outDir
        val fsConfig = File(scratch, ".${partition}_fs_config")
        val contexts = File(scratch, ".${partition}_file_contexts")
        val raw = File(scratch, ".$partition.raw")
        val stash = File(configDir, "jar_backup/$partition")
        try {
            stashBackups(backups, source, stash, ctx)
            val meta = FsMeta.load(partition, configDir)
            if (meta.entries.isEmpty()) ctx.warn("No saved owner and label data for $partition, using defaults")
            meta.writeFor(source, nodes, fsConfig, contexts, ctx)
            val fixedSize = when (request.sizeMode) {
                "original" -> info?.sizeBytes ?: error("Original size of $partition is unknown")
                "custom" -> request.customBytes / 4096 * 4096
                else -> 0L
            }
            raw.delete()
            when (request.method) {
                "ext4" -> buildExt4(request, size, partition, fsConfig, contexts, raw, fixedSize, info, ctx)
                "erofs" -> buildErofs(request, partition, fsConfig, contexts, raw, fixedSize, info, ctx)
                "f2fs" -> buildF2fs(partition, source, size, fsConfig, contexts, raw, fixedSize, ctx)
                else -> error("Unknown packing method ${request.method}")
            }
            if (request.container != "img") {
                return datBr.pack(raw, partition, request.container == "br", request.brotliLevel, outDir, ctx)
            }
            val target = File(outDir, "$partition.img")
            if (request.sparse) {
                SparseEngine.toSparse(raw, target, ctx)
            } else {
                target.delete()
                if (scratch != outDir) FileOps.atomic(target) { FileOps.copy(raw, it, ctx) }
                else if (!raw.renameTo(target)) error("Cannot write ${target.name}")
            }
            return listOf(target)
        } finally {
            fsConfig.delete()
            contexts.delete()
            raw.delete()
            restoreBackups(source, stash, ctx)
        }
    }

    private fun stashBackups(backups: List<FileOps.Node>, source: File, stash: File, ctx: OpContext) {
        for (file in backups.map { it.file }) {
            val target = File(stash, file.path.removePrefix(source.path).trim('/'))
            target.parentFile?.mkdirs()
            FileOps.copy(file, target, ctx)
            file.delete()
        }
    }

    private fun restoreBackups(source: File, stash: File, ctx: OpContext) {
        if (!stash.isDirectory) return
        for (file in FileOps.find(stash) { _, attrs -> attrs.isRegularFile }) {
            val target = File(source, file.path.removePrefix(stash.path).trim('/'))
            runCatching { file.copyTo(target, overwrite = true) }.onFailure { ctx.warn("Backup kept at ${file.path}") }
        }
        FileOps.deleteTree(stash)
    }

    private fun estimate(nodes: List<FileOps.Node>): Pair<Long, Int> =
        nodes.sumOf { if (it.attrs.isRegularFile) (it.attrs.size() + 4095) / 4096 else 1L } to nodes.size

    private inline fun autoSize(first: Long, fixed: Long, ctx: OpContext, build: (Long) -> Unit) {
        if (fixed > 0) {
            build(fixed)
            return
        }
        var size = first
        for (attempt in 1..6) {
            try {
                build(size)
                return
            } catch (e: IllegalStateException) {
                if (attempt == 6) throw e
                size += size / 6 + 16L * 1024 * 1024
                ctx.warn("Image was too small, retrying with ${size / 1024 / 1024} MiB")
            }
        }
    }

    private fun buildExt4(r: RepackRequest, tree: Pair<Long, Int>, partition: String, fsConfig: File, contexts: File, raw: File, fixed: Long, info: PartitionInfo?, ctx: OpContext) {
        val (blocks, count) = tree
        val inodes = count + count / 20 + 64
        val overhead = inodes / 16L + blocks / 100 + 2048
        val label = partition.removeSuffix("_a").removeSuffix("_b")
        autoSize((blocks + overhead) * 4096, fixed, ctx) { size ->
            raw.delete()
            tools.run(
                NativeTool.MKE2FS,
                uuidArgs(info, "ext4") + listOf(
                    "-F", "-O", EXT4_FEATURES, "-L", label.take(16), "-I", "256", "-N", inodes.toString(),
                    "-M", "/$label", "-m", "0", "-t", "ext4", "-b", "4096", raw.path, (size / 4096).toString()
                ),
                ctx, quiet = true
            )
            val args = mutableListOf("-e", "-T", TIMESTAMP, "-C", fsConfig.path, "-S", contexts.path, "-f", r.source.path, "-a", "/$partition")
            if (!r.writable) args.add(0, "-s")
            tools.run(NativeTool.E2FSDROID, args + raw.path, ctx)
        }
        if (r.shrinkExt4) shrink(raw, ctx)
    }

    private fun uuidArgs(info: PartitionInfo?, type: String): List<String> =
        info?.uuid?.takeIf { info.fsType == type && it.any { c -> c != '0' && c != '-' } }?.let { listOf("-U", it) }.orEmpty()

    private fun shrink(image: File, ctx: OpContext) {
        for (round in 1..5) {
            val before = image.length()
            tools.run(NativeTool.RESIZE2FS, listOf("-f", "-M", image.path), ctx, quiet = true)
            if (image.length() >= before) return
            ctx.info("Shrunk $before B -> ${image.length()} B")
        }
    }

    private fun buildErofs(r: RepackRequest, partition: String, fsConfig: File, contexts: File, raw: File, fixed: Long, info: PartitionInfo?, ctx: OpContext) {
        val legacy = info?.legacy == true && r.erofsCompression.startsWith("lz4")
        if (legacy) ctx.info("Using legacy LZ4 layout like the original image")
        val compression = if (r.erofsCompression == "lz4") "lz4" else "${r.erofsCompression},${r.erofsLevel.coerceIn(0, 9)}"
        tools.run(
            NativeTool.MKFS_EROFS,
            uuidArgs(info, "erofs") + (if (legacy) listOf("-Elegacy-compress") else emptyList()) + listOf(
                "-z$compression", "-T", TIMESTAMP, "--mount-point=/$partition",
                "--fs-config-file=${fsConfig.path}", "--file-contexts=${contexts.path}", raw.path, r.source.path
            ),
            ctx
        )
        if (fixed > 0) {
            if (raw.length() > fixed) error("Image needs ${raw.length()} B, larger than the requested $fixed B")
            RandomAccessFile(raw, "rw").use { it.setLength(fixed) }
        }
    }

    private fun buildF2fs(partition: String, source: File, tree: Pair<Long, Int>, fsConfig: File, contexts: File, raw: File, fixed: Long, ctx: OpContext) {
        val (blocks, count) = tree
        val label = partition.removeSuffix("_a").removeSuffix("_b")
        val first = ((blocks + count) * 4096 * 11 / 10 + 80L * 1024 * 1024) / (2 * 1024 * 1024) * (2 * 1024 * 1024)
        autoSize(first, fixed, ctx) { size ->
            raw.delete()
            RandomAccessFile(raw, "rw").use { it.setLength(size) }
            tools.run(NativeTool.MKFS_F2FS, listOf("-f", "-l", label, raw.path), ctx, quiet = true)
            tools.run(
                NativeTool.SLOAD_F2FS,
                listOf("-C", fsConfig.path, "-s", contexts.path, "-T", TIMESTAMP, "-t", "/$partition", "-f", source.path, raw.path),
                ctx, quiet = true
            )
        }
    }

    fun resize(image: File, target: File, addBytes: Long, ctx: OpContext): File {
        if (ImageType.detect(image) != ImageType.EXT4) error("Only ext4 images can be resized")
        val before = SparseEngine.expandedSize(image)
        return FileOps.atomic(target) { tmp ->
            if (SparseEngine.isSparse(image)) SparseEngine.toRaw(image, tmp, ctx) else FileOps.copy(image, tmp, ctx)
            val full = Ext4Info.read(tmp).sizeBytes
            if (tmp.length() < full) RandomAccessFile(tmp, "rw").use { it.setLength(full) }
            if (tools.has(NativeTool.E2FSCK)) tools.run(NativeTool.E2FSCK, listOf("-f", "-y", tmp.path), ctx, quiet = true, okCodes = setOf(0, 1))
            if (addBytes <= 0) {
                shrink(tmp, ctx)
            } else {
                RandomAccessFile(tmp, "rw").use { it.setLength((maxOf(before, full) + addBytes + 4095) / 4096 * 4096) }
                tools.run(NativeTool.RESIZE2FS, listOf("-f", tmp.path), ctx)
            }
            ctx.info("Size: $before B -> ${tmp.length()} B")
        }
    }

    companion object {
        private const val EXT4_FEATURES = "^has_journal,^metadata_csum,^64bit,^flex_bg,uninit_bg"
        private const val TIMESTAMP = "1230768000"
    }
}
