package com.dandatools.engine

import java.io.File
import java.nio.file.attribute.BasicFileAttributes
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

enum class PatchKind { DECRYPT, FULL_RW, REMOVE_OAT, PRIV_APP, DISABLE_OTA, DISABLE_XIAOMI }

enum class PatchStatus { NO_PARTITION, NO_TARGET, CLEAN, READ_ONLY, FOUND }

class PatchItem(val path: String, val detail: String)

class PatchScan(val status: PatchStatus, val items: List<PatchItem>)

object VbmetaEngine {
    fun flags(file: File): Int = RandomAccessFile(file, "r").use { raf ->
        if (raf.length() < 256) error("Invalid vbmeta image")
        val header = ByteArray(256)
        raf.readFully(header)
        if (String(header, 0, 4, Charsets.ISO_8859_1) != "AVB0") error("${file.name} has no AVB header")
        ByteBuffer.wrap(header).getInt(120)
    }

    fun patch(file: File, target: File, disableVerity: Boolean, disableVerification: Boolean, ctx: OpContext): File {
        val old = flags(file)
        val new = (old and 3.inv()) or (if (disableVerity) 1 else 0) or (if (disableVerification) 2 else 0)
        return FileOps.atomic(target) { tmp ->
            file.copyTo(tmp, overwrite = true)
            RandomAccessFile(tmp, "rw").use { raf ->
                raf.seek(120)
                raf.writeInt(new)
            }
            ctx.info("vbmeta flags: $old -> $new")
        }
    }
}

object FstabEditor {
    fun find(root: File): List<File> = FileOps.find(root, ::isFstab)

    fun isFstab(file: File, attrs: BasicFileAttributes): Boolean =
        attrs.isRegularFile && file.name.startsWith("fstab") && SymlinkFile.target(file) == null

    private val avbFlags = setOf("avb", "avb_keys", "avb_hashtree_digest", "verify")
    private val encryptionFlags = setOf("fileencryption", "metadata_encryption", "keydirectory", "forceencrypt", "forcefdeorfbe", "encryptable", "forcecrypt", "inlinecrypt", "wrappedkey")

    fun strip(files: List<File>, avb: Boolean, encryption: Boolean, ctx: OpContext): Int {
        val drop = (if (avb) avbFlags else emptySet()) + (if (encryption) encryptionFlags else emptySet())
        return files.count { file ->
            ctx.check()
            editFlags(file) { it.substringBefore('=') !in drop }
        }
    }

    fun editFlags(file: File, keep: (String) -> Boolean): Boolean {
        val pattern = Regex("^(\\s*\\S+\\s+\\S+\\s+\\S+\\s+\\S+\\s+)(\\S+)(.*)$")
        return rewrite(file) { line ->
            val match = if (line.trimStart().startsWith("#")) null else pattern.find(line)
            if (match == null) {
                line
            } else {
                val flags = match.groupValues[2].split(',')
                val kept = flags.filter(keep)
                if (kept.size == flags.size) line else match.groupValues[1] + kept.ifEmpty { listOf("defaults") }.joinToString(",") + match.groupValues[3]
            }
        }
    }

    fun rewrite(file: File, transform: (String) -> String?): Boolean {
        val old = file.readText(Charsets.ISO_8859_1)
        val new = old.split("\n").mapNotNull(transform).joinToString("\n")
        if (new == old) return false
        file.writeText(new, Charsets.ISO_8859_1)
        return true
    }
}

class PatchEngine {
    private val xiaomiPackages = setOf(
        "com.miui.analytics",
        "com.miui.msa.global",
        "com.miui.systemAdSolution",
        "com.miui.daemon",
        "com.miui.bugreport",
        "com.miui.hybrid",
        "com.miui.hybrid.accessory",
        "com.xiaomi.joyose",
        "com.xiaomi.mipicks",
        "com.xiaomi.payment",
        "com.xiaomi.glgm",
        "com.xiaomi.discover",
        "com.miui.miservice",
        "com.miui.yellowpage",
        "com.miui.phrase",
        "com.xiaomi.xmsfkeeper",
        "com.miui.userguide",
        "com.miui.translationservice",
        "com.miui.translation.kingsoft",
        "com.miui.translation.youdao"
    )
    private val otaRegex = Regex("(<bool\\s+name\\s*=\\s*[\"']support_ota_validate[\"'][^>]*>)\\s*true\\s*(</bool>)", RegexOption.IGNORE_CASE)

    private fun partitions(workRoot: File): List<File> =
        workRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "config" }?.sortedBy { it.name }.orEmpty()

    private fun relative(workRoot: File, file: File) = file.path.removePrefix(workRoot.path).trim('/')

    fun scan(kind: PatchKind, workRoot: File, configDir: File, ctx: OpContext): PatchScan {
        val roots = partitions(workRoot)
        if (roots.isEmpty()) return PatchScan(PatchStatus.NO_PARTITION, emptyList())
        val out = ArrayList<PatchItem>()
        var targets = 0
        fun seen(files: List<File>): List<File> = files.also { targets += it.size }
        fun add(file: File, detail: String) = out.add(PatchItem(relative(workRoot, file), detail))
        for (root in roots) {
            ctx.check()
            when (kind) {
                PatchKind.DECRYPT -> seen(FstabEditor.find(root))
                    .filter { f -> f.readLines(Charsets.ISO_8859_1).any { decryptLine(it) != it } }
                    .forEach { add(it, "fileencryption -> fileencryptable") }
                PatchKind.FULL_RW -> seen(FileOps.find(root) { f, a -> FstabEditor.isFstab(f, a) || a.isRegularFile && f.name == "init.miui.mi_ext.rc" })
                    .forEach { file ->
                        if (file.name == "init.miui.mi_ext.rc") add(file, "delete") else if (file.readLines(Charsets.ISO_8859_1).any(::isOverlay)) add(file, "remove overlay entries")
                    }
                PatchKind.REMOVE_OAT -> FileOps.find(root) { f, a -> a.isDirectory && f.name == "oat" }.also { targets++ }
                    .forEach { add(it, "${FileOps.size(it) / 1024} KiB") }
                PatchKind.PRIV_APP -> seen(FileOps.find(root) { f, a -> a.isRegularFile && f.name == "build.prop" && SymlinkFile.target(f) == null })
                    .filter { f -> f.readLines().any(::isPrivApp) }
                    .forEach { add(it, "remove ro.control_privapp_permissions") }
                PatchKind.DISABLE_OTA -> seen(FileOps.find(root) { f, a -> a.isRegularFile && f.extension == "xml" && f.parentFile?.name == "device_features" })
                    .filter { otaRegex.containsMatchIn(it.readText()) }
                    .forEach { add(it, "support_ota_validate -> false") }
                PatchKind.DISABLE_XIAOMI -> seen(FileOps.find(root) { f, a -> a.isRegularFile && f.extension == "apk" && inAppFolder(f) })
                    .forEach { apk ->
                        val name = ApkPackage.read(apk)
                        if (name != null && name in xiaomiPackages) add(apk.parentFile!!, "$name, ${FileOps.size(apk.parentFile!!) / 1024} KiB")
                    }
            }
        }
        val status = when {
            out.isNotEmpty() -> PatchStatus.FOUND
            targets == 0 -> PatchStatus.NO_TARGET
            kind == PatchKind.FULL_RW && roots.any { PartitionInfo.load(configDir, it.name)?.fsType == "erofs" } -> PatchStatus.READ_ONLY
            else -> PatchStatus.CLEAN
        }
        return PatchScan(status, out.distinctBy { it.path })
    }

    private fun decryptLine(line: String): String =
        if (line.trimStart().startsWith("#")) line
        else line.replace("fileencryption=", "fileencryptable=")
            .replace("forceencrypt=", "encryptable=")
            .replace(Regex(",(metadata_encryption|keydirectory)=[^,\\s]+"), "")
            .replace(Regex("(metadata_encryption|keydirectory)=[^,\\s]+,"), "")
            .replace(Regex("(metadata_encryption|keydirectory)=[^,\\s]+"), "defaults")

    private fun inAppFolder(apk: File): Boolean {
        val container = apk.parentFile?.parentFile?.name ?: return false
        return container == "app" || container == "priv-app" || container == "data-app"
    }

    private fun isOverlay(line: String): Boolean {
        val text = line.trim()
        return !text.startsWith("#") && text.split(Regex("\\s+")).let { it.firstOrNull() == "overlay" || it.getOrNull(2) == "overlay" }
    }

    private fun isPrivApp(line: String) = line.trim().startsWith("ro.control_privapp_permissions")

    fun apply(kind: PatchKind, workRoot: File, configDir: File, selected: Set<String>, ctx: OpContext): Int {
        val backup = File(configDir, "backup/${kind.name.lowercase()}")
        val rootPath = workRoot.canonicalPath + File.separator
        var changed = 0
        for (path in selected) {
            ctx.check()
            val file = File(workRoot, path)
            if (!file.canonicalPath.startsWith(rootPath) || !file.exists()) continue
            if (file.isFile) {
                val copy = File(backup, path)
                if (!copy.exists()) {
                    copy.parentFile?.mkdirs()
                    file.copyTo(copy)
                }
            }
            val ok = when (kind) {
                PatchKind.DECRYPT -> FstabEditor.rewrite(file, ::decryptLine)
                PatchKind.FULL_RW -> if (file.name == "init.miui.mi_ext.rc") file.delete() else FstabEditor.rewrite(file) { if (isOverlay(it)) null else it }
                PatchKind.PRIV_APP -> FstabEditor.rewrite(file) { if (isPrivApp(it)) null else it }
                PatchKind.DISABLE_OTA -> {
                    val old = file.readText()
                    val new = otaRegex.replace(old) { it.groupValues[1] + "false" + it.groupValues[2] }
                    if (new != old) file.writeText(new)
                    new != old
                }
                PatchKind.REMOVE_OAT, PatchKind.DISABLE_XIAOMI -> FileOps.deleteTree(file)
            }
            if (ok) {
                changed++
                ctx.info("Done: $path")
            } else {
                ctx.warn("Skipped: $path")
            }
        }
        return changed
    }
}

object ApkPackage {
    fun read(apk: File): String? = runCatching {
        ZipFile(apk).use { zip ->
            val entry = zip.getEntry("AndroidManifest.xml") ?: return null
            parse(zip.getInputStream(entry).use { it.readBytes() })
        }
    }.getOrNull()

    private fun parse(data: ByteArray): String? {
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var strings: List<String> = emptyList()
        var p = 8
        while (p + 8 <= data.size) {
            val type = bb.getShort(p).toInt() and 0xFFFF
            val size = bb.getInt(p + 4)
            if (size < 8) return null
            if (type == 0x0001) strings = pool(data, bb, p)
            if (type == 0x0102) {
                val attributes = p + 16 + (bb.getShort(p + 24).toInt() and 0xFFFF)
                val stride = bb.getShort(p + 26).toInt() and 0xFFFF
                repeat(bb.getShort(p + 28).toInt() and 0xFFFF) { i ->
                    val at = attributes + i * stride
                    if (strings.getOrNull(bb.getInt(at + 4)) == "package") return strings.getOrNull(bb.getInt(at + 8))
                }
                return null
            }
            p += size
        }
        return null
    }

    private fun pool(data: ByteArray, bb: ByteBuffer, start: Int): List<String> {
        val count = bb.getInt(start + 8)
        val utf8 = bb.getInt(start + 16) and 0x100 != 0
        val base = start + bb.getInt(start + 20)
        val offsets = start + (bb.getShort(start + 2).toInt() and 0xFFFF)
        return List(count) { i ->
            var p = base + bb.getInt(offsets + i * 4)
            if (utf8) {
                p += if (data[p].toInt() and 0x80 != 0) 2 else 1
                var length = data[p++].toInt() and 0xFF
                if (length and 0x80 != 0) length = ((length and 0x7F) shl 8) or (data[p++].toInt() and 0xFF)
                String(data, p, length, Charsets.UTF_8)
            } else {
                var length = bb.getShort(p).toInt() and 0xFFFF
                p += 2
                if (length and 0x8000 != 0) {
                    length = ((length and 0x7FFF) shl 16) or (bb.getShort(p).toInt() and 0xFFFF)
                    p += 2
                }
                String(data, p, length * 2, Charsets.UTF_16LE)
            }
        }
    }
}
