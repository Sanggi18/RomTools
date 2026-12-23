package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile

class RootMount(private val tools: NativeTools, private val images: ImageEngine) {
    fun isMounted(path: File): Boolean =
        File("/proc/mounts").readLines().any { it.split(' ').getOrNull(1) == path.path }

    fun hasMounts(workRoot: File): Boolean =
        File("/proc/mounts").readLines().any { it.split(' ').getOrNull(1).orEmpty().startsWith(workRoot.path + "/") }

    fun unmount(workRoot: File, partition: String, ctx: OpContext) {
        val points = listOf(File(workRoot, partition), File(workRoot, ".upper/$partition"), File(workRoot, ".lower/$partition"))
        for (point in points) {
            while (isMounted(point)) {
                val result = runCatching { tools.exec("umount", listOf("umount", point.path), ctx, quiet = true) }
                if (result.isFailure) {
                    tools.exec("umount", listOf("umount", "-l", point.path), ctx, quiet = true)
                    if (isMounted(point)) error("Cannot unmount ${point.path}")
                }
            }
        }
        for (path in listOf(".upper/$partition", ".lower/$partition", ".images/$partition.img", ".images/$partition.upper.img")) {
            FileOps.deleteTree(File(workRoot, path))
        }
    }

    fun unmountAll(workRoot: File, ctx: OpContext) {
        val names = LinkedHashSet<String>()
        workRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.forEach { names.add(it.name) }
        listOf(".upper", ".lower").forEach { dir -> File(workRoot, dir).list()?.let { names.addAll(it) } }
        names.forEach { unmount(workRoot, it, ctx) }
    }

    fun mount(image: File, workRoot: File, configDir: File, ctx: OpContext): File? {
        val type = ImageType.detect(image)
        if (!type.isFilesystem) error("${image.name} is ${type.label}, not a filesystem image")
        val partition = images.partitionName(image)
        val target = File(workRoot, partition)
        unmount(workRoot, partition, ctx)
        if (!FileOps.deleteTree(target)) error("Cannot clear the old $partition folder")
        target.mkdirs()
        val copy = File(workRoot, ".images/$partition.img")
        copy.parentFile?.mkdirs()
        return try {
            if (type == ImageType.EXT4) mountExt4(image, copy, target, ctx) else mountOverlay(image, copy, type, target, workRoot, partition, ctx)
            images.readMeta(image, partition, configDir, ctx)
            ctx.info("Mounted read-write at ${target.path}")
            target
        } catch (e: OpCancelledException) {
            unmount(workRoot, partition, ctx)
            throw e
        } catch (e: Exception) {
            ctx.warn("Mount failed: ${e.message}")
            unmount(workRoot, partition, ctx)
            null
        }
    }

    private fun mountExt4(image: File, copy: File, target: File, ctx: OpContext) {
        val shared = Ext4Info.read(image).hasSharedBlocks
        if (shared && !tools.has(NativeTool.E2FSCK)) error("e2fsck is needed for deduplicated ext4 images")
        ctx.info("Copying ${image.name}")
        if (SparseEngine.isSparse(image)) SparseEngine.toRaw(image, copy, ctx) else FileOps.copy(image, copy, ctx)
        val extra = maxOf(copy.length() / 4, 128L * 1024 * 1024)
        if (shared) tools.run(NativeTool.E2FSCK, listOf("-f", "-y", copy.path), ctx, quiet = true, okCodes = setOf(0, 1))
        RandomAccessFile(copy, "rw").use { it.setLength((copy.length() + extra) / 4096 * 4096) }
        tools.run(NativeTool.RESIZE2FS, listOf("-f", copy.path), ctx, quiet = true)
        if (shared) tools.run(NativeTool.E2FSCK, listOf("-f", "-y", "-E", "unshare_blocks", copy.path), ctx, quiet = true, okCodes = setOf(0, 1))
        tools.exec("mount", listOf("mount", "-t", "ext4", "-o", "loop,rw,noatime", copy.path, target.path), ctx)
    }

    private fun mountOverlay(image: File, copy: File, type: ImageType, target: File, workRoot: File, partition: String, ctx: OpContext) {
        val lower = File(workRoot, ".lower/$partition").apply { mkdirs() }
        val upper = File(workRoot, ".upper/$partition").apply { mkdirs() }
        val source = if (SparseEngine.isSparse(image)) SparseEngine.toRaw(image, copy, ctx) else image
        tools.exec("mount", listOf("mount", "-t", type.label, "-o", "loop,ro", source.path, lower.path), ctx)
        val backing = File(workRoot, ".images/$partition.upper.img")
        val size = minOf(8L shl 30, workRoot.usableSpace / 2) / 4096 * 4096
        tools.run(NativeTool.MKE2FS, listOf("-F", "-O", "^has_journal", "-m", "0", "-t", "ext4", "-b", "4096", backing.path, (size / 4096).toString()), ctx, quiet = true)
        tools.exec("mount", listOf("mount", "-t", "ext4", "-o", "loop,rw,noatime", backing.path, upper.path), ctx, quiet = true)
        val data = File(upper, "data").apply { mkdirs() }
        val work = File(upper, "work").apply { mkdirs() }
        tools.exec(
            "mount",
            listOf("mount", "-t", "overlay", "-o", "lowerdir=${lower.path},upperdir=${data.path},workdir=${work.path}", "overlay", target.path),
            ctx
        )
    }
}
