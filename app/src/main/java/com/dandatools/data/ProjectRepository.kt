package com.dandatools.data

import android.os.Environment
import com.dandatools.engine.FileOps
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Project(val dir: File) {
    val name: String get() = dir.name
    val input: File get() = File(dir, "input")
    val images: File get() = File(dir, "images")
    val output: File get() = File(dir, "output")
    val config: File get() = File(dir, "config")
    val work: File get() = File(dir, "work")
    val boot: File get() = File(dir, "boot")

    fun ensure(): Project {
        listOf(input, images, output, config, work).forEach { it.mkdirs() }
        return this
    }
}

object FileTypes {
    val PAYLOAD = setOf("bin", "zip")
    val BROTLI = setOf("br")
    val DAT = setOf("dat")
    val IMAGE = setOf("img")
    val ZSTD = setOf("zst", "zstd")
    val JAR = setOf("jar")
    val PARTS = setOf("img", "part")

    private val sparsePart = Regex(".*(_sparsechunk|\\.img|\\.part|\\.dat)\\.?\\d+$", RegexOption.IGNORE_CASE)

    fun matches(name: String, extensions: Set<String>): Boolean {
        val lower = name.lowercase()
        if (extensions == DAT) return lower.endsWith(".new.dat") || Regex(".*\\.new\\.dat\\.\\d+$").matches(lower)
        if (extensions == PARTS && sparsePart.matches(name)) return true
        return lower.substringAfterLast('.', "") in extensions
    }
}

class ProjectRepository(private val filesDir: File) {
    val root: File = File(Environment.getExternalStorageDirectory(), "RomTools")
    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    fun hasAccess(): Boolean = Environment.isExternalStorageManager()

    fun refresh() {
        if (!hasAccess()) return
        root.mkdirs()
        _projects.value = root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            ?.map { Project(it) }
            .orEmpty()
    }

    fun isValidName(name: String): Boolean = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}").matches(name)

    fun create(name: String): Project? {
        val dir = File(root, name)
        if (dir.exists() || !dir.mkdirs()) return null
        val project = Project(dir).ensure()
        refresh()
        return project
    }

    fun rename(project: Project, name: String): Project? {
        val target = File(root, name)
        if (target.exists() || !project.dir.renameTo(target)) return null
        refresh()
        return Project(target)
    }

    fun delete(project: Project): Boolean {
        val ok = FileOps.deleteTree(project.dir)
        refresh()
        return ok
    }

    fun workDir(name: String, rootMode: Boolean): File =
        if (rootMode) File(ROOT_WORK, name) else Project(File(root, name)).work

    fun tempDir(rootMode: Boolean): File = if (rootMode) File(ROOT_WORK, ".temp") else File(filesDir, "temp")

    fun legacyWork(name: String): File = File(filesDir, "work/$name")

    companion object {
        const val ROOT_WORK = "/data/RomTools"
    }
}
