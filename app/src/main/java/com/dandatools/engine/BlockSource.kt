package com.dandatools.engine

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

interface BlockSource : Closeable {
    val length: Long
    fun read(position: Long, buffer: ByteArray, offset: Int, count: Int)

    fun bytes(position: Long, count: Int): ByteArray {
        val out = ByteArray(count)
        read(position, out, 0, count)
        return out
    }

    companion object {
        fun open(file: File): BlockSource =
            if (SparseEngine.isSparse(file)) SparseSource(file) else RawSource(file)
    }
}

class RawSource(file: File) : BlockSource {
    private val raf = RandomAccessFile(file, "r")
    override val length: Long = raf.length()

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int) {
        if (position < 0 || position + count > length) throw EOFException("Read past end of image")
        raf.seek(position)
        raf.readFully(buffer, offset, count)
    }

    override fun close() = raf.close()
}

class SparseSource(file: File) : BlockSource {
    private class Chunk(val start: Long, val end: Long, val type: Int, val dataOffset: Long, val fill: ByteArray)

    private val raf = RandomAccessFile(file, "r")
    private val chunks = ArrayList<Chunk>()
    override val length: Long
    private var last = 0

    init {
        val header = SparseHeader.read(raf)
        var filePos = header.fileHeaderSize.toLong()
        var outPos = 0L
        val raw = ByteArray(12)
        repeat(header.totalChunks) {
            raf.seek(filePos)
            raf.readFully(raw)
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val type = bb.getShort(0).toInt() and 0xFFFF
            val blocks = bb.getInt(4).toLong() and 0xFFFFFFFFL
            val total = bb.getInt(8).toLong() and 0xFFFFFFFFL
            val dataOffset = filePos + header.chunkHeaderSize
            if (type != SparseEngine.CHUNK_CRC32) {
                val size = blocks * header.blockSize
                val fill = ByteArray(4)
                if (type == SparseEngine.CHUNK_FILL) {
                    raf.seek(dataOffset)
                    raf.readFully(fill)
                }
                if (size > 0) chunks.add(Chunk(outPos, outPos + size, type, dataOffset, fill))
                outPos += size
            }
            filePos += total
        }
        length = maxOf(outPos, header.totalBlocks * header.blockSize)
    }

    private fun find(position: Long): Chunk? {
        val cached = chunks.getOrNull(last)
        if (cached != null && position >= cached.start && position < cached.end) return cached
        var lo = 0
        var hi = chunks.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = chunks[mid]
            when {
                position < c.start -> hi = mid - 1
                position >= c.end -> lo = mid + 1
                else -> {
                    last = mid
                    return c
                }
            }
        }
        return null
    }

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int) {
        if (position < 0 || position + count > length) throw EOFException("Read past end of image")
        var pos = position
        var out = offset
        var left = count
        while (left > 0) {
            val chunk = find(pos)
            val n = if (chunk == null) left else minOf(left.toLong(), chunk.end - pos).toInt()
            when (chunk?.type) {
                SparseEngine.CHUNK_RAW -> {
                    raf.seek(chunk.dataOffset + (pos - chunk.start))
                    raf.readFully(buffer, out, n)
                }
                SparseEngine.CHUNK_FILL -> for (i in 0 until n) {
                    buffer[out + i] = chunk.fill[((pos - chunk.start + i) and 3L).toInt()]
                }
                else -> buffer.fill(0, out, out + n)
            }
            pos += n
            out += n
            left -= n
        }
    }

    override fun close() = raf.close()
}

class SparseHeader(
    val fileHeaderSize: Int,
    val chunkHeaderSize: Int,
    val blockSize: Int,
    val totalBlocks: Long,
    val totalChunks: Int
) {
    companion object {
        fun read(raf: RandomAccessFile): SparseHeader {
            val raw = ByteArray(28)
            raf.seek(0)
            raf.readFully(raw)
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            if (bb.getInt(0) != SparseEngine.MAGIC) error("Not an Android sparse image")
            val major = bb.getShort(4).toInt() and 0xFFFF
            if (major != 1) error("Unsupported sparse version $major")
            val blockSize = bb.getInt(12)
            if (blockSize <= 0 || blockSize % 4 != 0) error("Invalid sparse block size $blockSize")
            return SparseHeader(
                fileHeaderSize = bb.getShort(8).toInt() and 0xFFFF,
                chunkHeaderSize = bb.getShort(10).toInt() and 0xFFFF,
                blockSize = blockSize,
                totalBlocks = bb.getInt(16).toLong() and 0xFFFFFFFFL,
                totalChunks = bb.getInt(20)
            )
        }
    }
}
