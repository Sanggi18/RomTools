package com.dandatools.framework

import com.dandatools.engine.OpCancelledException
import com.dandatools.engine.OpContext
import java.io.File

class PatchMarks(configDir: File) {
    private class Mark(val patch: String, val path: String, val stamp: String)

    private val file = File(configDir, "framework_patches.txt")

    private fun read(): List<Mark> = if (!file.isFile) emptyList() else file.readLines().map { it.split('\t') }.filter { it.size == 3 }.map { Mark(it[0], it[1], it[2]) }

    private fun write(marks: List<Mark>) {
        file.parentFile?.mkdirs()
        file.writeText(marks.joinToString("\n") { "${it.patch}\t${it.path}\t${it.stamp}" })
    }

    fun enabled(patch: FrameworkPatch, jars: Map<String, String>): Boolean {
        val wanted = jars.filterKeys { File(it).name in patch.jars }
        val marks = read().filter { it.patch == patch.name }.associate { it.path to it.stamp }
        return wanted.isNotEmpty() && wanted.all { (path, stamp) -> marks[path] == stamp }
    }

    fun moved(path: String, stamp: String) = write(read().map { if (it.path == path) Mark(it.patch, path, stamp) else it })

    fun set(patch: FrameworkPatch, path: String, stamp: String?) {
        val rest = read().filterNot { it.patch == patch.name && it.path == path }
        write(if (stamp == null) rest else rest + Mark(patch.name, path, stamp))
    }
}

class FrameworkTask(
    private val patch: FrameworkPatch,
    private val sdk: Int?,
    private val cache: File,
    private val marks: PatchMarks,
    private val execute: (String, Map<String, String>) -> List<String>
) {
    fun run(jars: Map<String, String>, enable: Boolean, ctx: OpContext) {
        val targets = jars.filterKeys { File(it).name in patch.jars }.toList().sortedBy { (path, _) -> patch.jars.indexOf(File(path).name) }
        if (targets.isEmpty()) error("${patch.jars.joinToString()} not found, unpack system first")
        cache.deleteRecursively()
        cache.mkdirs()
        try {
            for ((path, stamp) in targets) {
                ctx.check()
                ctx.info(path)
                val project = fetch(path, "stock_${File(path).name}")
                val patcher = FrameworkPatcher(patch, File(path).name, sdk)
                val changed = if (enable) enable(patcher, project, ctx) else restore(patcher, project, path, ctx)
                var current = stamp
                if (changed > 0) {
                    val output = File(cache, "patched_${File(path).name}")
                    project.build(output, ctx)
                    current = execute("copy", mapOf("source" to output.path, "target" to path, "backup" to "true")).last()
                    marks.moved(path, current)
                    output.delete()
                }
                marks.set(patch, path, if (enable) current else null)
                project.local.delete()
            }
        } finally {
            cache.deleteRecursively()
        }
    }

    private fun enable(patcher: FrameworkPatcher, project: DexProject, ctx: OpContext): Int {
        val report = patcher.apply(project, ctx)
        report.missing.forEach { ctx.warn("Not found in this ROM: $it") }
        ctx.info("${report.changed} methods patched, ${report.already} were already patched")
        return report.changed
    }

    private fun restore(patcher: FrameworkPatcher, project: DexProject, path: String, ctx: OpContext): Int {
        val backup = try {
            fetch("$path.bak", "backup_${File(path).name}")
        } catch (e: OpCancelledException) {
            throw e
        } catch (e: Exception) {
            ctx.warn("No backup of ${File(path).name}, nothing restored")
            return 0
        }
        val restored = patcher.revert(project, backup, ctx)
        backup.local.delete()
        ctx.info("$restored methods restored")
        return restored
    }

    private fun fetch(path: String, name: String): DexProject {
        val local = File(cache, name).apply { createNewFile() }
        execute("copy", mapOf("source" to path, "target" to local.path))
        return DexProject(File(path), local)
    }
}
