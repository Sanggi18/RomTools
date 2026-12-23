package com.dandatools.engine

import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream

object ZstdEngine {
    fun decompress(source: File, target: File, ctx: OpContext): File = FileOps.atomic(target) { tmp ->
        val counter = CountingInput(source.inputStream())
        ZstdInputStream(BufferedInputStream(counter, FileOps.BUFFER)).use { input ->
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(FileOps.BUFFER)
                while (true) {
                    ctx.check()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    ctx.progress(counter.count, source.length())
                }
            }
        }
    }

    fun compress(source: File, target: File, level: Int, ctx: OpContext): File = FileOps.atomic(target) { tmp ->
        val total = source.length()
        var done = 0L
        source.inputStream().use { input ->
            ZstdOutputStream(FileOutputStream(tmp), level.coerceIn(1, 19)).use { out ->
                val buf = ByteArray(FileOps.BUFFER)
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

private class CountingInput(input: java.io.InputStream) : java.io.FilterInputStream(input) {
    var count = 0L
        private set

    override fun read(): Int = super.read().also { if (it >= 0) count++ }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
}
