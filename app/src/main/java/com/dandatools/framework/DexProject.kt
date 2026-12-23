package com.dandatools.framework

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.value.IntEncodedValue
import com.android.tools.smali.dexlib2.iface.value.LongEncodedValue
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import com.android.tools.smali.dexlib2.util.DexUtil
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.dandatools.engine.OpContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile
import kotlin.concurrent.thread

class ClassRef(val dex: String, val type: String) {
    val path: String get() = type.substring(1, type.length - 1)
    val name: String get() = path.substringAfterLast('/')
    override fun equals(other: Any?): Boolean = other is ClassRef && other.dex == dex && other.type == type
    override fun hashCode(): Int = type.hashCode() * 31 + dex.hashCode()
}

class DexEntryInfo(val name: String, val size: Long)

class DexProject(val target: File, val local: File) {
    private class Loaded(val dex: DexBackedDexFile, val classes: Map<String, DexBackedClassDef>)

    private val loaded = LinkedHashMap<String, Loaded>()
    private val checksums = HashMap<String, Long>()
    private var parked: List<SavedEdit> = emptyList()
    private val edits = ConcurrentHashMap<ClassRef, Pair<String, ClassDef>>()

    val editCount: Int get() = edits.size
    val dexNames: List<String> get() = loaded.keys.toList()

    fun isEdited(ref: ClassRef): Boolean = edits.containsKey(ref)

    fun load(names: List<String>, ctx: OpContext) {
        ZipFile(local).use { zip ->
            names.forEach { name ->
                ctx.check()
                val entry = zip.getEntry(name) ?: error("$name is missing")
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val version = DexUtil.verifyDexHeader(bytes, 0)
                if (version >= 41) error("$name uses the DEX v$version container format, which is not supported yet")
                val dex = DexBackedDexFile(Opcodes.forDexVersion(version), bytes)
                checksums[name] = entry.crc
                loaded[name] = Loaded(dex, dex.classes.associateBy { it.type })
            }
        }
    }

    fun loadMatching(ctx: OpContext, wanted: (String) -> Boolean) {
        for (entry in list(local)) {
            load(listOf(entry.name), ctx)
            if (loaded.getValue(entry.name).classes.keys.none(wanted)) {
                loaded.remove(entry.name)
                checksums.remove(entry.name)
            }
        }
    }

    fun classes(): List<ClassRef> = loaded.flatMap { (name, value) -> value.classes.keys.map { ClassRef(name, it) } }

    fun definition(ref: ClassRef): ClassDef =
        edits[ref]?.second ?: loaded.getValue(ref.dex).classes.getValue(ref.type)

    private fun opcodes(ref: ClassRef): Opcodes = loaded.getValue(ref.dex).dex.opcodes

    fun smali(ref: ClassRef): String = edits[ref]?.first ?: Smali.disassemble(definition(ref), opcodes(ref))

    fun edit(ref: ClassRef, text: String) {
        val compiled = Smali.assemble(text, opcodes(ref))
        if (compiled.type != ref.type) error("Class name must stay ${ref.type}")
        edits[ref] = text to compiled
    }

    fun replace(ref: ClassRef, value: ClassDef) {
        edits[ref] = Smali.disassemble(value, opcodes(ref)) to value
    }

    fun contains(ref: ClassRef): Boolean = loaded[ref.dex]?.classes?.containsKey(ref.type) == true

    fun snapshot(): List<SavedEdit> =
        parked + edits.map { (ref, value) -> SavedEdit(ref.dex, checksums.getValue(ref.dex), ref.type, value.first) }

    fun restore(saved: List<SavedEdit>): Int {
        val (active, other) = saved.partition { it.dex in loaded }
        parked = other
        var skipped = 0
        for (item in active) {
            val ref = ClassRef(item.dex, item.type)
            val valid = item.crc == checksums[item.dex] && contains(ref)
            if (!valid || runCatching { edit(ref, item.text) }.isFailure) skipped++
        }
        return skipped
    }

    fun build(output: File, ctx: OpContext) {
        val replacements = HashMap<String, ByteArray>()
        val changed = edits.keys.groupBy { it.dex }
        changed.keys.forEachIndexed { index, name ->
            ctx.check()
            ctx.info("Building $name (${changed.getValue(name).size} edited classes)")
            val source = loaded.getValue(name)
            val pool = DexPool(source.dex.opcodes)
            var done = 0L
            val total = source.classes.size.toLong() * changed.size
            for (item in source.dex.classes) {
                if (done % 500 == 0L) ctx.check()
                pool.internClass(edits[ClassRef(name, item.type)]?.second ?: item)
                done++
                ctx.progress(index * source.classes.size + done, total * 100 / 80 + 1)
            }
            if (pool.hasOverflowed()) error("$name has too many methods or fields after editing")
            val store = MemoryDataStore(source.dex.fileSize + 1024 * 1024)
            pool.writeTo(store)
            replacements[name] = store.data.copyOf(store.size)
        }
        ctx.info("Writing ${output.name}")
        JarWriter.rewrite(local, output, replacements)
        ZipFile(output).use { zip -> replacements.keys.forEach { name -> zip.getInputStream(zip.getEntry(name)).use { DexUtil.verifyDexHeader(it.readBytes(), 0) } } }
    }

    fun commit(output: File, ctx: OpContext) {
        val names = dexNames
        if (local.exists()) local.delete()
        if (!output.renameTo(local)) output.copyTo(local, overwrite = true)
        loaded.clear()
        load(names, ctx)
        edits.clear()
    }

    fun search(query: SearchQuery, onFound: (SearchHit) -> Unit, isActive: () -> Boolean, onProgress: (Int) -> Unit) {
        val matcher = query.matcher()
        val refs = classes().filter { query.accepts(it) }.sortedBy { it.type }
        val done = AtomicInteger()
        val found = AtomicInteger()
        val next = AtomicInteger()
        val workers = List(Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) {
            thread {
                while (isActive() && found.get() < MAX_HITS) {
                    val index = next.getAndIncrement()
                    if (index >= refs.size) break
                    val ref = refs[index]
                    runCatching { scan(ref, query.type, matcher) { if (found.incrementAndGet() <= MAX_HITS) onFound(it) } }
                    val count = done.incrementAndGet()
                    if (count % 200 == 0) onProgress((count * 100L / refs.size).toInt())
                }
            }
        }
        workers.forEach { it.join() }
    }

    private fun scan(ref: ClassRef, type: SearchType, matches: (String) -> Boolean, hit: (SearchHit) -> Unit) {
        val item = definition(ref)
        when (type) {
            SearchType.CLASS_NAME -> if (matches(ref.path) || matches(ref.type)) hit(SearchHit(ref, ref.type, ".class"))
            SearchType.FIELD_NAME -> item.fields.forEach { if (matches(it.name)) hit(SearchHit(ref, "${it.name}:${it.type}", " ${it.name}:${it.type}")) }
            SearchType.METHOD_NAME -> item.methods.forEach {
                if (matches(it.name)) {
                    val signature = "${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}"
                    hit(SearchHit(ref, signature, " $signature"))
                }
            }
            SearchType.SMALI -> {
                val lines = smali(ref).lineSequence()
                lines.forEachIndexed { index, line -> if (matches(line)) hit(SearchHit(ref, line.trim(), null, index)) }
            }
            SearchType.STRING -> {
                item.fields.forEach { field ->
                    val value = (field.initialValue as? StringEncodedValue)?.value
                    if (value != null && matches(value)) hit(SearchHit(ref, "${field.name} = \"$value\"", " ${field.name}:${field.type}"))
                }
                instructions(item) { method, instruction ->
                    val value = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                    if (value != null && matches(value)) hit(SearchHit(ref, "${method.name}: \"$value\"", Smali.quote(value)))
                }
            }
            SearchType.INTEGER -> {
                item.fields.forEach { field ->
                    val value = when (val v = field.initialValue) {
                        is IntEncodedValue -> v.value.toLong()
                        is LongEncodedValue -> v.value
                        else -> null
                    }
                    if (value != null && matches(value.toString())) hit(SearchHit(ref, "${field.name} = $value", " ${field.name}:${field.type}"))
                }
                instructions(item) { method, instruction ->
                    val value = (instruction as? WideLiteralInstruction)?.wideLiteral
                    if (value != null && matches(value.toString())) {
                        val hex = if (value < 0) "-0x" + (-value).toString(16) else "0x" + value.toString(16)
                        hit(SearchHit(ref, "${method.name}: $value ($hex)", hex))
                    }
                }
            }
        }
    }

    private inline fun instructions(item: ClassDef, visit: (Method, Instruction) -> Unit) {
        for (method in item.methods) method.implementation?.instructions?.forEach { visit(method, it) }
    }

    companion object {
        const val MAX_HITS = 2000

        fun list(jar: File): List<DexEntryInfo> = ZipFile(jar).use { zip ->
            zip.entries().asSequence()
                .filter { Regex("classes\\d*\\.dex").matches(it.name) }
                .map { DexEntryInfo(it.name, it.size) }
                .sortedBy { it.name.filter(Char::isDigit).toIntOrNull() ?: 1 }
                .toList()
        }
    }
}
