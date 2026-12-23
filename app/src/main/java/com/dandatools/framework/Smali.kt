package com.dandatools.framework

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.smali.smaliFlexLexer
import com.android.tools.smali.smali.smaliParser
import com.android.tools.smali.smali.smaliTreeWalker
import java.io.StringReader
import java.io.StringWriter
import org.antlr.runtime.CommonTokenStream
import org.antlr.runtime.RecognitionException
import org.antlr.runtime.tree.CommonTreeNodeStream

object Smali {
    fun disassemble(item: ClassDef, opcodes: Opcodes): String {
        val options = BaksmaliOptions().apply { apiLevel = opcodes.api }
        val text = StringWriter()
        BaksmaliWriter(text, null).use { ClassDefinition(options, item).writeTo(it) }
        return text.toString()
    }

    fun assemble(text: String, opcodes: Opcodes): ClassDef {
        val errors = ArrayList<String>()
        val lexer = object : smaliFlexLexer(StringReader(text), opcodes.api) {}
        lexer.setSuppressErrors(true)
        val tokens = CommonTokenStream(lexer)
        val parser = object : smaliParser(tokens) {
            override fun displayRecognitionError(names: Array<out String>?, e: RecognitionException) {
                errors.add("Line ${e.line}: ${getErrorMessage(e, names)}")
            }
        }
        parser.setApiLevel(opcodes.api)
        val tree = parser.smali_file()
        if (parser.numberOfSyntaxErrors > 0 || lexer.numberOfSyntaxErrors > 0) error(errors.ifEmpty { listOf("Invalid smali") }.take(5).joinToString("\n"))
        val builder = DexBuilder(opcodes)
        val walker = object : smaliTreeWalker(CommonTreeNodeStream(tree.tree).apply { tokenStream = tokens }) {
            override fun displayRecognitionError(names: Array<out String>?, e: RecognitionException) {
                errors.add("Line ${e.line}: ${getErrorMessage(e, names)}")
            }
        }
        walker.setApiLevel(opcodes.api)
        walker.setDexBuilder(builder)
        walker.smali_file()
        if (walker.numberOfSyntaxErrors > 0) error(errors.ifEmpty { listOf("Invalid smali") }.take(5).joinToString("\n"))
        val store = MemoryDataStore()
        builder.writeTo(store)
        return DexBackedDexFile(opcodes, store.data.copyOf(store.size)).classes.first()
    }

    fun quote(value: String): String {
        val out = StringWriter()
        BaksmaliWriter(out, null).use { it.writeQuotedString(value) }
        return out.toString()
    }
}
