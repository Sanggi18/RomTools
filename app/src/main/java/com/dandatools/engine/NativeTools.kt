package com.dandatools.engine

import java.io.File
import java.util.concurrent.TimeUnit

enum class NativeTool(val fileName: String, val label: String) {
    MKFS_EROFS("libmkfs_erofs.so", "mkfs.erofs"),
    ROMFS("libromfs.so", "romfs"),
    MKE2FS("libmke2fs.so", "mke2fs"),
    E2FSDROID("libe2fsdroid.so", "e2fsdroid"),
    RESIZE2FS("libresize2fs.so", "resize2fs"),
    E2FSCK("libe2fsck.so", "e2fsck"),
    MKFS_F2FS("libmkfs_f2fs.so", "mkfs.f2fs"),
    SLOAD_F2FS("libsload_f2fs.so", "sload.f2fs"),
    LPMAKE("liblpmake.so", "lpmake"),
    BROTLI("libbrotli.so", "brotli"),
    MAGISKBOOT("libmagiskboot.so", "magiskboot")
}

class NativeTools(private val libDir: File) {
    private val ansi = Regex("\u001B\\[[0-9;]*[A-Za-z]")

    fun file(tool: NativeTool): File? = File(libDir, tool.fileName).takeIf { it.isFile && it.canExecute() }

    fun has(tool: NativeTool): Boolean = file(tool) != null

    fun requireLinks(tool: NativeTool) {
        val bin = file(tool) ?: error("${tool.label} is not bundled in this build (${tool.fileName})")
        val process = ProcessBuilder(bin.absolutePath).redirectErrorStream(true).apply { environment()["ROMTOOLS_PROBE"] = "1" }.start()
        process.outputStream.close()
        val reply = process.inputStream.bufferedReader().readLine().orEmpty()
        process.destroy()
        if (reply != "romtools-links-1") error("${tool.fileName} is an old version that cannot read symlinks from the work folder, update it first")
    }

    fun run(
        tool: NativeTool,
        args: List<String>,
        ctx: OpContext,
        quiet: Boolean = false,
        okCodes: Set<Int> = setOf(0),
        dir: File? = null,
        env: Map<String, String> = emptyMap()
    ): String {
        val bin = file(tool) ?: error("${tool.label} is not bundled in this build (${tool.fileName})")
        return exec(tool.label, listOf(bin.absolutePath) + args, ctx, quiet, okCodes, dir, env)
    }

    fun romfs(ctx: OpContext, vararg args: String) {
        val bin = file(NativeTool.ROMFS) ?: error("romfs is not bundled in this build (libromfs.so)")
        var failure: String? = null
        val output = start(listOf(bin.absolutePath) + args, ctx) { line ->
            val text = line.drop(2)
            when {
                line.startsWith("P ") -> text.toLongOrNull()?.let { ctx.progress(it, 100) }
                line.startsWith("I ") -> ctx.info(text)
                line.startsWith("W ") -> ctx.warn(text)
                line.startsWith("E ") -> failure = failure ?: text
            }
        }
        failure?.let { error(it) }
        if (output.second != 0) error("romfs failed (${output.second}): ${output.first.lines().lastOrNull().orEmpty()}")
    }

    fun deleteTree(root: File, ctx: OpContext): Boolean {
        if (root.isDirectory && has(NativeTool.ROMFS)) {
            try {
                romfs(ctx, "remove", root.path)
            } catch (e: IllegalStateException) {
                if (e.message.orEmpty().endsWith("still mounted")) throw e
            }
        }
        return FileOps.deleteTree(root)
    }

    fun exec(
        label: String,
        command: List<String>,
        ctx: OpContext,
        quiet: Boolean = false,
        okCodes: Set<Int> = setOf(0),
        dir: File? = null,
        env: Map<String, String> = emptyMap()
    ): String {
        if (!quiet) ctx.info("$label ${command.drop(1).joinToString(" ")}")
        val (text, code) = start(command, ctx, dir, env) { if (!quiet && !it.startsWith("Processing ")) ctx.info(it) }
        if (code !in okCodes) {
            error("$label failed ($code): ${text.lines().takeLast(3).joinToString(" | ").ifBlank { "no output" }}")
        }
        return text
    }

    private fun start(command: List<String>, ctx: OpContext, dir: File? = null, env: Map<String, String> = emptyMap(), onLine: (String) -> Unit): Pair<String, Int> {
        ctx.check()
        val process = ProcessBuilder(command).directory(dir).redirectErrorStream(true).apply {
            environment()["ROMTOOLS_LINKS"] = "1"
            environment().putAll(env)
        }.start()
        process.outputStream.close()
        val output = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { raw ->
                    val line = raw.replace(ansi, "").substringAfterLast('\r').trim()
                    if (line.isEmpty() || line.startsWith("__bionic_open_tzdata")) return@forEachLine
                    synchronized(output) {
                        output.appendLine(line)
                        if (output.length > 200_000) output.delete(0, 100_000)
                    }
                    onLine(line)
                }
            }
        }
        reader.start()
        try {
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) ctx.check()
        } catch (t: Throwable) {
            process.destroyForcibly()
            process.waitFor()
            throw t
        } finally {
            reader.join(3000)
        }
        return synchronized(output) { output.toString().trim() } to process.exitValue()
    }
}
