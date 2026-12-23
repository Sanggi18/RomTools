package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class ImageType(val label: String) {
    EXT4("ext4"),
    EROFS("erofs"),
    F2FS("f2fs"),
    SUPER("super"),
    BOOT("boot"),
    VENDOR_BOOT("vendor_boot"),
    VBMETA("vbmeta"),
    DTBO("dtbo"),
    PAYLOAD("payload"),
    ZSTD("zstd"),
    UNKNOWN("unknown");

    val isFilesystem: Boolean get() = this == EXT4 || this == EROFS || this == F2FS

    companion object {
        fun detect(file: File): ImageType = runCatching {
            if (!file.isFile || file.length() < 4) return UNKNOWN
            val head = ByteArray(8)
            RandomAccessFile(file, "r").use { it.read(head) }
            when {
                head.startsWith("CrAU") -> return PAYLOAD
                head.startsWith("AVB0") -> return VBMETA
                head.startsWith("ANDROID!") -> return BOOT
                head.startsWith("VNDRBOOT") -> return VENDOR_BOOT
            }
            val be = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN).getInt(0)
            if (be == 0xD7B7AB1E.toInt()) return DTBO
            if (be == 0x28B52FFD) return ZSTD
            BlockSource.open(file).use { src ->
                if (src.length >= 4100 && src.u32(4096) == 0x616C4467) return SUPER
                if (src.length < 2048) return UNKNOWN
                val magic = src.u32(1024)
                if (magic == 0xE0F5E1E2.toInt()) return EROFS
                if (magic == 0xF2F52010.toInt()) return F2FS
                if (src.u32(1080) and 0xFFFF == 0xEF53) return EXT4
            }
            UNKNOWN
        }.getOrDefault(UNKNOWN)

        private fun ByteArray.startsWith(text: String): Boolean =
            size >= text.length && String(this, 0, text.length, Charsets.ISO_8859_1) == text

        private fun BlockSource.u32(position: Long): Int =
            ByteBuffer.wrap(bytes(position, 4)).order(ByteOrder.LITTLE_ENDIAN).getInt(0)
    }
}
