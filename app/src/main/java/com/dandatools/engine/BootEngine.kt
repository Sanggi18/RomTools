package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BootEngine(private val tools: NativeTools) {
    fun unpack(image: File, root: File, ctx: OpContext): File {
        val type = ImageType.detect(image)
        if (type != ImageType.BOOT && type != ImageType.VENDOR_BOOT) error("${image.name} is ${type.label}, not a boot image")
        val dir = File(root, image.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_\\-]"), "_"))
        if (!FileOps.deleteTree(dir) || !dir.mkdirs()) error("Cannot clear ${dir.path}")
        try {
            val original = File(dir, ORIGINAL)
            FileOps.copy(image, original, ctx)
            tools.run(NativeTool.MAGISKBOOT, listOf("unpack", "-h", original.path), ctx, dir = dir)
        } catch (t: Throwable) {
            FileOps.deleteTree(dir)
            throw t
        }
        parts(dir).forEach { ctx.info("${it.toRelativeString(dir)}  ${it.length()} B") }
        return dir
    }

    fun repack(dir: File, out: File, disableAvb: Boolean, ctx: OpContext): File {
        val original = File(dir, ORIGINAL)
        if (!original.isFile) error("${dir.name} has no original image, unpack it again")
        val env = if (disableAvb) mapOf("PATCHVBMETAFLAG" to "true") else emptyMap()
        return FileOps.atomic(File(out, "${dir.name}.img")) { tmp ->
            tools.run(NativeTool.MAGISKBOOT, listOf("repack", original.path, tmp.path), ctx, dir = dir, env = env)
            if (tmp.length() == 0L) error("magiskboot produced an empty image")
            syncRamdiskTable(original, tmp, ctx)
            if (tmp.length() > original.length()) ctx.warn("New image is ${tmp.length() - original.length()} B larger than the original")
        }
    }

    private fun syncRamdiskTable(original: File, image: File, ctx: OpContext) {
        if (ImageType.detect(image) != ImageType.VENDOR_BOOT) return
        val old = VendorBoot.read(original)
        val new = VendorBoot.read(image)
        if (new.version < 4 || new.entries == 0 || old.ramdisk.contentEquals(new.ramdisk)) return
        if (new.entries > 1) error("This vendor_boot has ${new.entries} ramdisks, a changed ramdisk cannot be repacked safely")
        RandomAccessFile(image, "rw").use {
            it.seek(new.table)
            it.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(new.ramdisk.size).array())
        }
        ctx.info("Updated the vendor ramdisk table")
    }

    private class VendorBoot(val version: Int, val ramdisk: ByteArray, val table: Long, val entries: Int) {
        companion object {
            fun read(file: File): VendorBoot = RandomAccessFile(file, "r").use { input ->
                val head = ByteArray(2128).also { input.readFully(it) }
                val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
                val page = bb.getInt(12).toLong()
                val size = bb.getInt(24)
                if (page < 2048 || size < 0 || size > input.length()) error("Corrupt vendor_boot header")
                fun aligned(value: Int) = (value + page - 1) / page * page
                val start = aligned(bb.getInt(2096))
                val ramdisk = ByteArray(size)
                input.seek(start)
                input.readFully(ramdisk)
                VendorBoot(bb.getInt(8), ramdisk, start + aligned(size) + aligned(bb.getInt(2100)), bb.getInt(2116))
            }
        }
    }

    private fun parts(dir: File): List<File> =
        FileOps.find(dir) { file, attrs -> attrs.isRegularFile && file.name != ORIGINAL }.sortedBy { it.path }

    companion object {
        const val ORIGINAL = ".original.img"
    }
}
