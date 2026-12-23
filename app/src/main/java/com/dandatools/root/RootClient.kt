package com.dandatools.root

import android.content.Context
import android.os.Environment
import com.dandatools.engine.OpCancelledException
import com.dandatools.engine.OpContext
import java.io.File
import java.util.Properties
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class RootClient(context: Context) {
    private val app = context.applicationContext
    private val storage = Environment.getExternalStorageDirectory().path
    private val mediaRoot = "/data/media/" + storage.substringAfterLast('/')

    fun request(): Boolean = runCatching {
        val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor() == 0 && "uid=0" in text
    }.getOrDefault(false)

    private fun toRoot(value: String): String = value.split("\n").joinToString("\n") { line ->
        when {
            line == storage || line.startsWith("$storage/") -> mediaRoot + line.removePrefix(storage)
            line.startsWith("/storage/") && !line.startsWith("/storage/emulated") -> "/mnt/media_rw/" + line.removePrefix("/storage/")
            else -> line
        }
    }

    private fun fromRoot(value: String): String = value.replace("$mediaRoot/", "$storage/").replace("/mnt/media_rw/", "/storage/")

    fun execute(op: String, params: Map<String, String>, share: File?, ctx: OpContext): List<String> {
        val dir = File(app.cacheDir, "ipc").apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val request = File(dir, "$id.req")
        val stop = File(dir, "$id.stop")
        val libDir = app.applicationInfo.nativeLibraryDir
        val properties = Properties()
        params.forEach { (key, value) -> properties.setProperty(key, toRoot(value)) }
        properties.setProperty(RootMain.OP, op)
        properties.setProperty(RootMain.LIB_DIR, libDir)
        if (share != null) properties.setProperty(RootMain.SHARE, toRoot(share.path))
        request.outputStream().use { properties.store(it, null) }

        val command = "export CLASSPATH='${app.applicationInfo.sourceDir}'; " +
            "N=''; nsenter -t 1 -m true >/dev/null 2>&1 && N='nsenter -t 1 -m'; " +
            "exec \$N /system/bin/app_process -Djava.library.path='$libDir' /system/bin " +
            "--nice-name=romtools_root ${RootMain::class.java.name} '${request.path}' '${stop.path}'"
        val process = try {
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            request.delete()
            error("su is not available")
        }
        val done = AtomicBoolean(false)
        val watcher = thread(isDaemon = true) {
            while (!done.get()) {
                try {
                    ctx.check()
                } catch (e: OpCancelledException) {
                    stop.createNewFile()
                    return@thread
                }
                Thread.sleep(300)
            }
        }
        val result = ArrayList<String>()
        val noise = ArrayDeque<String>()
        var ok = false
        var cancelled = false
        var failure: String? = null
        try {
            process.outputStream.close()
            process.inputStream.bufferedReader().forEachLine { line ->
                val parts = line.split("\t", limit = 3)
                when {
                    line == "OK" -> ok = true
                    line == "C" -> cancelled = true
                    parts[0] == "L" && parts.size == 3 -> {
                        val text = fromRoot(parts[2])
                        when (parts[1]) {
                            "WARN" -> ctx.warn(text)
                            "ERROR" -> ctx.error(text)
                            else -> ctx.info(text)
                        }
                    }
                    parts[0] == "P" && parts.size == 2 -> ctx.progress(parts[1].toLongOrNull() ?: 0L, 100L)
                    line.startsWith("R\t") -> result.add(fromRoot(line.substring(2)))
                    line.startsWith("E\t") -> failure = fromRoot(line.substring(2))
                    line.isNotBlank() -> {
                        noise.addLast(line)
                        if (noise.size > 5) noise.removeFirst()
                    }
                }
            }
            val code = process.waitFor()
            if (cancelled) throw OpCancelledException()
            if (!ok) error(failure ?: "Root process stopped ($code): ${noise.joinToString(" | ").ifBlank { "root access denied" }}")
            return result
        } finally {
            done.set(true)
            watcher.join(1000)
            request.delete()
            stop.delete()
            process.destroy()
        }
    }
}
