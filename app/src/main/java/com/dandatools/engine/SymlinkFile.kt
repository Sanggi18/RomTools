package com.dandatools.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Paths

object SymlinkFile {
    private const val PREFIX = "!<symlink>"
    private const val MAX_TARGET = 4095

    fun supported(dir: File): Boolean {
        dir.mkdirs()
        val probe = File(dir, ".link_probe").toPath()
        return try {
            Files.deleteIfExists(probe)
            Files.createSymbolicLink(probe, Paths.get("probe"))
            Files.deleteIfExists(probe)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun target(file: File): String? {
        val path = file.toPath()
        if (Files.isSymbolicLink(path)) return Files.readSymbolicLink(path).toString()
        val size = file.length()
        if (!file.isFile || size <= PREFIX.length || size > PREFIX.length + MAX_TARGET) return null
        val head = ByteArray(PREFIX.length)
        RandomAccessFile(file, "r").use { it.readFully(head) }
        if (String(head, Charsets.ISO_8859_1) != PREFIX) return null
        return file.readText().removePrefix(PREFIX).trimEnd('\r', '\n').ifEmpty { null }
    }
}
