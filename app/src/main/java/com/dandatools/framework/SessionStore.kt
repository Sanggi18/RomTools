package com.dandatools.framework

import com.dandatools.engine.FileOps
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

class SavedEdit(val dex: String, val crc: Long, val type: String, val text: String)

class SessionStore(root: File, target: File) {
    private val dir = File(root, UUID.nameUUIDFromBytes(target.path.toByteArray()).toString())
    private val editFile = File(dir, "edits.bin")
    private val historyFile = File(dir, "history.txt")

    fun load(): List<SavedEdit> {
        if (!editFile.isFile) return emptyList()
        return DataInputStream(editFile.inputStream().buffered()).use { input ->
            List(input.readInt()) {
                val dex = input.readUTF()
                val crc = input.readLong()
                val type = input.readUTF()
                val text = ByteArray(input.readInt()).also(input::readFully)
                SavedEdit(dex, crc, type, String(text, Charsets.UTF_8))
            }
        }
    }

    fun save(edits: List<SavedEdit>) {
        if (edits.isEmpty()) {
            editFile.delete()
            return
        }
        FileOps.atomic(editFile) { tmp ->
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                out.writeInt(edits.size)
                for (edit in edits) {
                    out.writeUTF(edit.dex)
                    out.writeLong(edit.crc)
                    out.writeUTF(edit.type)
                    val text = edit.text.toByteArray()
                    out.writeInt(text.size)
                    out.write(text)
                }
            }
        }
    }

    fun history(): List<ClassRef> =
        if (!historyFile.isFile) emptyList()
        else historyFile.readLines().filter { '\t' in it }.map { ClassRef(it.substringBefore('\t'), it.substringAfter('\t')) }

    @Synchronized
    fun saveHistory(items: List<ClassRef>) {
        dir.mkdirs()
        historyFile.writeText(items.joinToString("\n") { "${it.dex}\t${it.type}" })
    }
}
