package com.dandatools.framework

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object JarWriter {
    private class Counter(private val out: OutputStream) : OutputStream() {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len
        }

        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    fun rewrite(source: File, target: File, replacements: Map<String, ByteArray>) {
        ZipFile(source).use { zip ->
            Counter(BufferedOutputStream(FileOutputStream(target), 1 shl 16)).use { counter ->
                ZipOutputStream(counter).use { out ->
                    for (entry in zip.entries()) {
                        val replacement = replacements[entry.name]
                        if (replacement == null && entry.method == ZipEntry.DEFLATED) {
                            out.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
                            zip.getInputStream(entry).use { it.copyTo(out) }
                            out.closeEntry()
                        } else {
                            stored(out, counter, entry, replacement ?: zip.getInputStream(entry).use { it.readBytes() })
                        }
                    }
                }
            }
        }
    }

    private fun stored(out: ZipOutputStream, counter: Counter, entry: ZipEntry, data: ByteArray) {
        out.flush()
        val header = counter.count + 30 + entry.name.toByteArray().size
        val alignment = if (entry.name.endsWith(".so")) 4096 else 4
        val padding = ((alignment - (header + 6) % alignment) % alignment).toInt()
        val extra = ByteBuffer.allocate(6 + padding).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0xD935.toShort())
            .putShort((2 + padding).toShort())
            .putShort(alignment.toShort())
        out.putNextEntry(
            ZipEntry(entry.name).apply {
                method = ZipEntry.STORED
                size = data.size.toLong()
                compressedSize = data.size.toLong()
                crc = CRC32().apply { update(data) }.value
                time = STORED_TIME
                this.extra = extra.array()
            }
        )
        out.write(data)
        out.closeEntry()
    }

    private const val STORED_TIME = 1230768000000L
}
