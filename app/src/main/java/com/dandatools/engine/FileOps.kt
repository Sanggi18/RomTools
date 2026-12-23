package com.dandatools.engine

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

object FileOps {
    const val BUFFER = 1024 * 1024
    private val ZERO = ByteArray(4096)

    fun isZero(data: ByteArray, offset: Int, count: Int): Boolean {
        for (i in offset until offset + count) if (data[i] != 0.toByte()) return false
        return true
    }

    fun writeZeros(out: OutputStream, count: Long) {
        var left = count
        while (left > 0) {
            val n = minOf(left, ZERO.size.toLong()).toInt()
            out.write(ZERO, 0, n)
            left -= n
        }
    }

    inline fun atomic(target: File, block: (File) -> Unit): File {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.delete()
        try {
            block(tmp)
            if (target.exists() && !target.delete()) error("Cannot replace ${target.name}")
            if (!tmp.renameTo(target)) error("Cannot finalize ${target.name}")
            return target
        } finally {
            tmp.delete()
        }
    }

    fun copy(source: File, target: File, ctx: OpContext) {
        val total = source.length()
        var done = 0L
        source.inputStream().use { input ->
            FileOutputStream(target).use { output ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    ctx.check()
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    ctx.progress(done, total)
                }
            }
        }
    }

    fun walk(root: File, visit: (File, BasicFileAttributes) -> Unit) {
        if (!root.exists()) return
        Files.walkFileTree(root.toPath(), object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                visit(dir.toFile(), attrs)
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                visit(file.toFile(), attrs)
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult =
                FileVisitResult.CONTINUE
        })
    }

    fun find(root: File, test: (File, BasicFileAttributes) -> Boolean): List<File> {
        val out = ArrayList<File>()
        walk(root) { file, attrs -> if (test(file, attrs)) out.add(file) }
        return out.sortedBy { it.path }
    }

    class Node(val file: File, val attrs: BasicFileAttributes)

    fun list(root: File): List<Node> {
        val out = ArrayList<Node>()
        walk(root) { file, attrs -> out.add(Node(file, attrs)) }
        return out
    }

    fun isLink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

    fun size(root: File): Long {
        var total = 0L
        walk(root) { _, attrs -> if (attrs.isRegularFile) total += attrs.size() }
        return total
    }

    fun diskSize(root: File, skip: Set<String>): Long {
        var total = 0L
        if (!root.exists()) return total
        Files.walkFileTree(root.toPath(), object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                if (dir.toString() in skip) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) total += attrs.size()
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult = FileVisitResult.CONTINUE
        })
        return total
    }

    fun deleteTree(root: File): Boolean {
        val path = root.toPath()
        fun gone() = !Files.exists(path, LinkOption.NOFOLLOW_LINKS)
        fun attempt() = list(root).asReversed().forEach { node -> runCatching { Files.deleteIfExists(node.file.toPath()) } }
        if (gone()) return true
        attempt()
        if (gone()) return true
        makeWritable(root)
        attempt()
        return gone()
    }

    private fun makeWritable(root: File) {
        if (!root.isDirectory || Files.isSymbolicLink(root.toPath())) return
        root.setReadable(true, true)
        root.setWritable(true, true)
        root.setExecutable(true, true)
        root.listFiles()?.forEach { child ->
            if (Files.isSymbolicLink(child.toPath())) return@forEach
            if (child.isDirectory) {
                makeWritable(child)
            } else {
                child.setReadable(true, true)
                child.setWritable(true, true)
            }
        }
    }
}
