package com.dandatools.engine

import java.io.File

class RomEngine(libDir: File, private val rootMode: Boolean) {
    private val tools = NativeTools(libDir)
    private val datBr = DatBrEngine(tools)
    private val images = ImageEngine(tools, datBr)
    private val supers = SuperEngine(tools)
    private val boots = BootEngine(tools)
    private val patches = PatchEngine()
    private val mounts = RootMount(tools, images)

    private fun frameworkFolders(root: File, depth: Int): List<File> {
        val folders = root.listFiles()?.filter { it.isDirectory && !FileOps.isLink(it) }.orEmpty()
        return folders.filter { it.name == "framework" } + if (depth == 0) emptyList() else folders.filter { it.name != "framework" }.flatMap { frameworkFolders(it, depth - 1) }
    }

    fun execute(op: String, p: Map<String, String>, ctx: OpContext): List<String> {
        fun file(key: String) = File(p[key] ?: error("Missing $key"))
        fun flag(key: String) = p[key] == "true"
        fun int(key: String) = p[key]?.toIntOrNull() ?: error("Missing $key")
        fun list(key: String) = p[key].orEmpty().split("\n").filter { it.isNotEmpty() }
        val out = p["out"]?.let { File(it) }
        val work = p["work"]?.let { File(it).apply { mkdirs() } }
        val config = p["config"]?.let { File(it) }

        fun paths(files: List<File>): List<String> {
            files.forEach { ctx.info("Output: ${it.path}") }
            return files.map { it.path }
        }

        fun unpackImage(image: File): File {
            val mounted = if (rootMode) mounts.mount(image, work!!, config!!, ctx) else null
            if (rootMode && mounted == null) ctx.warn("Falling back to full extraction")
            return mounted ?: images.unpack(image, work!!, config!!, ctx)
        }

        fun unpackAll(files: List<File>): List<File> {
            if (!flag("auto")) return files
            files.filter { ImageType.detect(it).isFilesystem }.forEach {
                try {
                    unpackImage(it)
                } catch (e: OpCancelledException) {
                    throw e
                } catch (e: Exception) {
                    ctx.warn("${it.name} was not unpacked: ${e.message}")
                }
            }
            return files
        }

        return when (op) {
            "payload_list" -> {
                val source = file("source")
                val zipped = if (ZipRom.isZip(source)) ZipRom.list(source) else null
                (zipped ?: PayloadEngine.list(source).map { it.name to it.size }).map { (name, size) -> "$name\t$size" }
            }
            "payload" -> {
                val source = file("source")
                val selected = list("selected").toSet()
                val files = if (ZipRom.isZip(source) && ZipRom.list(source) != null) ZipRom.unpack(datBr, source, selected, out!!, ctx)
                else PayloadEngine.unpack(tools, source, selected, out!!, ctx)
                paths(unpackAll(files))
            }
            "dat" -> paths(unpackAll(list("sources").map {
                val source = File(it)
                datBr.unpack(source, File(out!!, "${DatBrEngine.baseName(source)}.img"), ctx)
            }))
            "img" -> paths(list("sources").map { unpackImage(File(it)) })
            "zstd" -> paths(list("sources").map {
                val source = File(it)
                val name = source.name.removeSuffix(".zst").removeSuffix(".zstd").let { n -> if (n == source.name) "$n.out" else n }
                ZstdEngine.decompress(source, File(out!!, name), ctx)
            })
            "super_list" -> supers.inspect(file("source")).partitions.filter { it.size > 0 }.map { "${it.name}\t${it.size}" }
            "super" -> paths(unpackAll(supers.unpack(file("source"), list("selected").toSet(), out!!, config!!, ctx)))
            "repack" -> paths(
                images.repack(
                    RepackRequest(
                        source = file("source"),
                        method = p["method"].orEmpty(),
                        writable = flag("rw"),
                        sizeMode = p["size_mode"].orEmpty(),
                        customBytes = p["custom_size"]?.toLongOrNull() ?: 0L,
                        sparse = flag("sparse"),
                        container = p["container"].orEmpty(),
                        brotliLevel = int("br_level"),
                        erofsLevel = int("erofs_level"),
                        erofsCompression = p["erofs_comp"].orEmpty(),
                        shrinkExt4 = flag("shrink"),
                        stripAvb = flag("strip_avb"),
                        stripEncryption = flag("strip_encryption")
                    ),
                    config!!, out!!, p["temp"]?.let { File(it) }, ctx
                )
            )
            "repack_zstd" -> paths(list("sources").map {
                val source = File(it)
                ZstdEngine.compress(source, File(out!!, "${source.name}.zst"), int("level"), ctx)
            })
            "repack_super" -> paths(
                listOf(
                    supers.repack(
                        SuperRequest(
                            images = list("sources").map { File(it) },
                            type = p["type"].orEmpty(),
                            sparse = flag("sparse"),
                            deviceSize = p["size"]?.toLongOrNull() ?: error("Missing size"),
                            group = p["group"].orEmpty().ifBlank { SuperEngine.DEFAULT_GROUP },
                            output = File(out!!, "super.img")
                        ),
                        ctx
                    )
                )
            )
            "resize" -> {
                val source = file("source")
                paths(listOf(images.resize(source, File(out!!, "${source.nameWithoutExtension}_resized.img"), p["add"]?.toLongOrNull() ?: 0L, ctx)))
            }
            "sparse" -> paths(list("sources").map {
                val source = File(it)
                if (SparseEngine.isSparse(source)) SparseEngine.toRaw(source, File(out!!, "${source.nameWithoutExtension}_raw.img"), ctx)
                else SparseEngine.toSparse(source, File(out!!, "${source.nameWithoutExtension}_sparse.img"), ctx)
            })
            "img_to_dat" -> paths(list("sources").flatMap {
                val source = File(it)
                val temp = File(out!!, ".${source.name}.raw")
                try {
                    val raw = if (SparseEngine.isSparse(source)) SparseEngine.toRaw(source, temp, ctx) else source
                    datBr.pack(raw, source.nameWithoutExtension, flag("br"), int("level"), out, ctx)
                } finally {
                    temp.delete()
                }
            })
            "merge_super" -> paths(listOf(SparseEngine.merge(list("sources").map { File(it) }, File(out!!, "super.img"), ctx)))
            "split_super" -> paths(SparseEngine.split(file("source"), out!!, p["chunk"]!!.toLong(), flag("sparse"), ctx))
            "vbmeta" -> {
                val source = file("source")
                paths(listOf(VbmetaEngine.patch(source, File(out!!, "${source.nameWithoutExtension}_patched.img"), flag("verity"), flag("verification"), ctx)))
            }
            "boot_unpack" -> paths(list("sources").map { boots.unpack(File(it), File(p["boot"]!!), ctx) })
            "boot_repack" -> paths(list("sources").map { boots.repack(File(it), out!!, flag("avb"), ctx) })
            "device_list" -> DeviceEngine.list().map { "${it.name}\t${it.size}" }
            "device_dump" -> paths(unpackAll(DeviceEngine.dump(list("selected").toSet(), out!!, ctx)))
            "partitions" -> work!!.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "config" }
                ?.sortedBy { it.name }
                ?.map { "${it.name}\t${PartitionInfo.load(config!!, it.name)?.fsType.orEmpty()}" }
                .orEmpty()
            "patch_scan" -> patches.scan(PatchKind.valueOf(p["kind"]!!), work!!, config!!, ctx).let { scan -> listOf(scan.status.name) + scan.items.map { "${it.path}\t${it.detail}" } }
            "patch_apply" -> {
                val count = patches.apply(PatchKind.valueOf(p["kind"]!!), work!!, config!!, list("selected").toSet(), ctx)
                ctx.info("Changed $count items")
                listOf(count.toString())
            }
            "work_size" -> {
                val dir = file("dir")
                val mounted = File("/proc/mounts").readLines().mapNotNullTo(HashSet()) { it.split(' ').getOrNull(1) }
                listOf(setOf(File(dir, "work"), work!!).sumOf { FileOps.diskSize(it, mounted) }.toString())
            }
            "find_jars" -> work!!.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.flatMap { root -> frameworkFolders(root, 2).flatMap { it.listFiles()?.toList().orEmpty() } }
                ?.filter { it.isFile && it.extension == "jar" && SymlinkFile.target(it) == null }
                ?.sortedBy { it.path }
                ?.map { "${it.path}\t${it.length()}:${it.lastModified()}" }
                .orEmpty()
            "rom_sdk" -> work!!.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("system") }
                ?.flatMap { listOf(File(it, "system/build.prop"), File(it, "build.prop")) }
                ?.filter { it.isFile }
                ?.flatMap { it.readLines(Charsets.ISO_8859_1) }
                ?.mapNotNull { line -> Regex("^ro\\.(?:system\\.)?build\\.version\\.sdk=(\\d+)").find(line.trim())?.groupValues?.get(1) }
                ?.take(1)
                .orEmpty()
            "copy" -> {
                val target = file("target")
                val parent = target.parentFile
                if (flag("backup") && target.exists()) {
                    val backup = File(parent, "${target.name}.bak")
                    if (!backup.exists()) FileOps.copy(target, backup, ctx)
                }
                file("source").inputStream().use { input -> target.outputStream().use { input.copyTo(it, FileOps.BUFFER) } }
                if (flag("backup") && parent != null && File(parent, "oat").isDirectory) ctx.warn("Old oat folder found in ${parent.path}, use Remove OAT before repacking")
                listOf(target.path, "${target.length()}:${target.lastModified()}")
            }
            "clean" -> {
                if (rootMode) mounts.unmountAll(work!!, ctx)
                if (!tools.deleteTree(work!!, ctx)) error("Some files in ${work.path} could not be deleted")
                p["old"]?.let { tools.deleteTree(File(it), ctx) }
                emptyList()
            }
            "move" -> {
                val target = file("target")
                if (rootMode && mounts.hasMounts(work!!)) error("Project has mounted partitions, repack them and clear the workspace before renaming")
                if (work!!.exists() && !work.renameTo(target)) error("Cannot rename ${work.path}")
                emptyList()
            }
            else -> error("Unknown operation $op")
        }
    }
}
