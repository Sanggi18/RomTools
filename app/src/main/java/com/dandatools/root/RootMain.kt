package com.dandatools.root

import com.dandatools.engine.OpCancelledException
import com.dandatools.engine.OpContext
import com.dandatools.engine.RomEngine
import java.io.File
import java.util.Properties

object RootMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val request = File(args[0])
        val stop = File(args[1])
        val out = System.out
        val params = Properties().also { p -> request.inputStream().use { p.load(it) } }
            .entries.associate { it.key.toString() to it.value.toString() }
        val libDir = File(params.getValue(LIB_DIR))
        libDir.listFiles()?.firstOrNull { it.name.startsWith("libzstd-jni") }?.let { System.setProperty("ZstdNativePath", it.path) }
        fun send(line: String) = synchronized(out) { out.println(line.replace('\n', ' ')) }
        val ctx = OpContext(
            onLog = { level, message -> send("L\t${level.name}\t$message") },
            onProgress = { send("P\t$it") },
            isCancelled = { stop.exists() || out.checkError() }
        )
        val code = try {
            RomEngine(libDir, true).execute(params.getValue(OP), params, ctx).forEach { send("R\t$it") }
            send("OK")
            0
        } catch (e: OpCancelledException) {
            send("C")
            1
        } catch (t: Throwable) {
            send("E\t${t.message ?: t.javaClass.simpleName}")
            1
        }
        params[SHARE]?.let { share ->
            runCatching {
                ProcessBuilder("chown", "-R", "1023:1023", share).start().waitFor()
                ProcessBuilder("chmod", "-R", "u+rwX,g+rwX", share).start().waitFor()
            }
        }
        out.flush()
        Runtime.getRuntime().halt(code)
    }

    const val LIB_DIR = "lib_dir"
    const val OP = "op"
    const val SHARE = "share"
}
