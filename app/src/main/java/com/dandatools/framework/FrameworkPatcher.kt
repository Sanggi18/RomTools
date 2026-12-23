package com.dandatools.framework

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderInstruction
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction30t
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.MethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.util.MethodUtil
import com.dandatools.engine.OpContext

enum class FrameworkPatch(val jars: Set<String>) {
    CORE(setOf("framework.jar", "services.jar", "miui-services.jar")),
    SECURE(setOf("services.jar", "miui-services.jar"))
}

class PatchReport(val changed: Int, val already: Int, val missing: List<String>)

class FrameworkPatcher(private val patch: FrameworkPatch, private val jar: String, private val sdk: Int?) {
    private enum class Result { CHANGED, ALREADY, NONE }

    private class Rule(
        val label: String,
        val type: (String) -> Boolean,
        val method: (Method) -> Boolean,
        val optional: Boolean = false,
        val edit: (Method) -> Pair<Result, Method>
    )

    private val rules: List<Rule> = when (patch) {
        FrameworkPatch.CORE -> when (jar) {
            "framework.jar" -> frameworkRules()
            "services.jar" -> servicesRules()
            else -> miuiRules()
        }
        FrameworkPatch.SECURE -> secureRules()
    }

    fun apply(project: DexProject, ctx: OpContext): PatchReport {
        project.loadMatching(ctx) { type -> rules.any { it.type(type) } }
        var changed = 0
        var already = 0
        val found = HashSet<Rule>()
        for (ref in project.classes()) {
            val active = rules.filter { it.type(ref.type) }
            if (active.isEmpty()) continue
            ctx.check()
            val source = project.definition(ref)
            var dirty = false
            val methods = source.methods.map { original ->
                var current: Method = original
                for (rule in active) {
                    if (current.implementation == null || !rule.method(current)) continue
                    val (result, next) = rule.edit(current)
                    if (result == Result.NONE) continue
                    found.add(rule)
                    if (result == Result.ALREADY) {
                        already++
                    } else {
                        changed++
                        dirty = true
                        current = next
                        ctx.info("${ref.name}.${original.name}")
                    }
                }
                current
            }
            if (dirty) project.replace(ref, rebuild(source, methods))
        }
        return PatchReport(changed, already, rules.filter { it !in found && !it.optional }.map { it.label })
    }

    fun revert(project: DexProject, original: DexProject, ctx: OpContext): Int {
        val wanted = { type: String -> rules.any { it.type(type) } }
        project.loadMatching(ctx, wanted)
        original.loadMatching(ctx, wanted)
        val sources = original.classes().filter { wanted(it.type) }.associate { it.type to original.definition(it) }
        var restored = 0
        for (ref in project.classes()) {
            val active = rules.filter { it.type(ref.type) }
            val backup = if (active.isEmpty()) null else sources[ref.type]
            if (backup == null) continue
            ctx.check()
            val source = project.definition(ref)
            val before = backup.methods.associateBy(::signature)
            var dirty = false
            val methods = source.methods.map { method ->
                val old = before[signature(method)]
                val patched = active.any { method.implementation != null && it.method(method) && it.edit(method).first == Result.ALREADY }
                val stock = old != null && active.any { old.implementation != null && it.method(old) && it.edit(old).first == Result.CHANGED }
                if (old != null && patched && stock) {
                    dirty = true
                    restored++
                    ctx.info("${ref.name}.${method.name}")
                    old
                } else {
                    method
                }
            }
            if (dirty) project.replace(ref, rebuild(source, methods))
        }
        return restored
    }

    private fun signature(method: Method) = "${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"

    private fun rebuild(source: ClassDef, methods: List<Method>): ClassDef = ImmutableClassDef(
        source.type, source.accessFlags, source.superclass, source.interfaces, source.sourceFile, source.annotations, source.fields, methods
    )

    private fun named(name: String): (String) -> Boolean = { it.endsWith("/$name;") }

    private fun constant(owner: String, value: Int?, returns: String, optional: Boolean = false, name: (String) -> Boolean) =
        Rule(owner, named(owner.substringBefore('.')), { it.returnType == returns && name(it.name) }, optional) { constantBody(it, value) }

    private fun constantBody(method: Method, value: Int?): Pair<Result, Method> {
        val current = method.implementation!!.instructions.take(3).toList()
        val done = if (value == null) {
            current.size == 1 && current[0].opcode == Opcode.RETURN_VOID
        } else {
            current.size == 2 && current[1].opcode == Opcode.RETURN && isConstant(current[0], (current[1] as OneRegisterInstruction).registerA, value)
        }
        if (done) return Result.ALREADY to method
        val body = if (value == null) {
            listOf(ImmutableInstruction10x(Opcode.RETURN_VOID))
        } else {
            listOf(ImmutableInstruction11n(Opcode.CONST_4, 0, value), ImmutableInstruction11x(Opcode.RETURN, 0))
        }
        val registers = MethodUtil.getParameterRegisterCount(method) + if (value == null) 0 else 1
        return Result.CHANGED to withBody(method, ImmutableMethodImplementation(registers, body, null, null))
    }

    private fun withBody(method: Method, body: MethodImplementation): Method = ImmutableMethod(
        method.definingClass, method.name, method.parameters, method.returnType, method.accessFlags, method.annotations, method.hiddenApiRestrictions, body
    )

    private fun isConstant(item: Instruction, register: Int, value: Int): Boolean =
        item.opcode.name.startsWith("const") && item is OneRegisterInstruction && item.registerA == register && item is NarrowLiteralInstruction && item.narrowLiteral == value

    private fun constantOf(register: Int, value: Int): BuilderInstruction =
        if (register < 16) BuilderInstruction11n(Opcode.CONST_4, register, value) else BuilderInstruction21s(Opcode.CONST_16, register, value)

    private fun code(
        label: String,
        owner: String,
        method: (Method) -> Boolean = { true },
        optional: Boolean = false,
        edit: (MutableMethodImplementation) -> Result
    ) = Rule(label, named(owner), method, optional) { source ->
        val body = MutableMethodImplementation(source.implementation!!)
        val result = edit(body)
        result to if (result == Result.CHANGED) withBody(source, body) else source
    }

    private fun MutableMethodImplementation.insertBefore(index: Int, added: BuilderInstruction) {
        addInstruction(index + 1, added)
        swapInstructions(index, index + 1)
    }

    private fun scan(body: MutableMethodImplementation, visit: (Int, BuilderInstruction) -> Result): Result {
        var result = Result.NONE
        var index = 0
        while (index < body.instructions.size) {
            val size = body.instructions.size
            when (visit(index, body.instructions[index])) {
                Result.CHANGED -> result = Result.CHANGED
                Result.ALREADY -> if (result == Result.NONE) result = Result.ALREADY
                Result.NONE -> Unit
            }
            index += 1 + (body.instructions.size - size)
        }
        return result
    }

    private fun force(body: MutableMethodImplementation, index: Int, register: Int, value: Int): Result {
        val direct = body.instructions[index].location.labels.isEmpty()
        if (index > 0 && direct && isConstant(body.instructions[index - 1], register, value)) return Result.ALREADY
        body.insertBefore(index, constantOf(register, value))
        return Result.CHANGED
    }

    private fun call(item: Instruction, owner: String, name: String): MethodReference? =
        ((item as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { it.name == name && it.definingClass.endsWith("/$owner;") }

    private fun lastArgument(item: Instruction): Int? = when (item) {
        is FiveRegisterInstruction -> listOf(item.registerC, item.registerD, item.registerE, item.registerF, item.registerG).getOrNull(item.registerCount - 1)
        is RegisterRangeInstruction -> item.startRegister + item.registerCount - 1
        else -> null
    }

    private fun forceArgument(owner: String, name: String, value: Int): (MutableMethodImplementation) -> Result = { body ->
        scan(body) { index, item ->
            val reference = call(item, owner, name)
            val register = if (reference == null || reference.parameterTypes.lastOrNull()?.toString() !in setOf("I", "Z")) null else lastArgument(item)
            if (register == null || register > 255) Result.NONE else force(body, index, register, value)
        }
    }

    private fun forceResult(owner: String, name: String, value: Int): (MutableMethodImplementation) -> Result = { body ->
        scan(body) { index, item ->
            val next = body.instructions.getOrNull(index + 1)
            when {
                call(item, owner, name)?.returnType != "Z" || next == null -> Result.NONE
                next.opcode == Opcode.MOVE_RESULT -> {
                    body.replaceInstruction(index + 1, constantOf((next as OneRegisterInstruction).registerA, value))
                    Result.CHANGED
                }
                next is OneRegisterInstruction && isConstant(next, next.registerA, value) -> Result.ALREADY
                else -> Result.NONE
            }
        }
    }

    private fun sharedUserId(body: MutableMethodImplementation): Result {
        val text = body.instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string?.startsWith("<manifest> specifies bad sharedUserId name") == true
        }
        if (text < 0) return Result.NONE
        val branch = (text - 1 downTo maxOf(0, text - 12)).firstOrNull { body.instructions[it].opcode == Opcode.IF_NEZ || body.instructions[it].opcode == Opcode.IF_EQZ }
            ?: return Result.NONE
        val item = body.instructions[branch]
        val register = (item as OneRegisterInstruction).registerA
        val from = body.instructions.subList(maxOf(0, branch - 4), branch)
        val value = if (item.opcode == Opcode.IF_NEZ) 1 else 0
        if (from.none { it.opcode == Opcode.MOVE_RESULT && (it as OneRegisterInstruction).registerA == register }) return Result.NONE
        return force(body, branch, register, value)
    }

    private fun missingEntry(body: MutableMethodImplementation): Result = scan(body) { index, item ->
        val result = body.instructions.getOrNull(index + 1)
        val branch = body.instructions.getOrNull(index + 2)
        when {
            call(item, "StrictJarFile", "findEntry") == null || result?.opcode != Opcode.MOVE_RESULT_OBJECT || branch == null -> Result.NONE
            branch.opcode == Opcode.NOP || branch.opcode == Opcode.GOTO_32 -> Result.ALREADY
            branch.opcode == Opcode.IF_EQZ -> {
                body.replaceInstruction(index + 2, BuilderInstruction10x(Opcode.NOP))
                Result.CHANGED
            }
            branch is BuilderInstruction21t && branch.opcode == Opcode.IF_NEZ -> {
                body.replaceInstruction(index + 2, BuilderInstruction30t(Opcode.GOTO_32, branch.target))
                Result.CHANGED
            }
            else -> Result.NONE
        }
    }

    private fun Method.isConstructor() = name == "<init>"

    private fun hasText(method: Method, text: String) = method.implementation!!.instructions.any {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string?.contains(text) == true
    }

    private fun parsingRule(optional: Boolean) = code("ParsingPackageUtils sharedUserId", "ParsingPackageUtils", optional = optional, edit = ::sharedUserId)

    private fun frameworkRules(): List<Rule> = listOf(
        code("PackageParser certificates", "PackageParser", edit = forceArgument("ApkSignatureVerifier", "unsafeGetCertsWithoutVerification", 1)),
        code("PackageParser sharedUserId", "PackageParser", edit = ::sharedUserId),
        code("PackageParserException", "PackageParser\$PackageParserException", { it.isConstructor() }) { body ->
            scan(body) { index, item ->
                val field = (item as? ReferenceInstruction)?.reference as? FieldReference
                if (item.opcode == Opcode.IPUT && field?.name == "error") force(body, index, (item as TwoRegisterInstruction).registerA, 0) else Result.NONE
            }
        },
        constant("PackageParser\$SigningDetails.checkCapability", 1, "Z") { it.startsWith("checkCapability") },
        constant("SigningDetails.checkCapability", 1, "Z") { it.startsWith("checkCapability") },
        constant("SigningDetails.hasAncestorOrSelf", 1, "Z") { it == "hasAncestorOrSelf" },
        code("ApkSignatureSchemeV2Verifier", "ApkSignatureSchemeV2Verifier", edit = forceResult("MessageDigest", "isEqual", 1)),
        code("ApkSignatureSchemeV3Verifier", "ApkSignatureSchemeV3Verifier", edit = forceResult("MessageDigest", "isEqual", 1)),
        code("ApkSigningBlockUtils", "ApkSigningBlockUtils", edit = forceResult("MessageDigest", "isEqual", 1)),
        constant("ApkSignatureVerifier.getMinimumSignatureSchemeVersionForTargetSdk", 0, "I") { it == "getMinimumSignatureSchemeVersionForTargetSdk" },
        code("ApkSignatureVerifier.verifyV1Signature", "ApkSignatureVerifier", edit = forceArgument("ApkSignatureVerifier", "verifyV1Signature", 0)),
        constant("StrictJarVerifier.verifyMessageDigest", 1, "Z") { it == "verifyMessageDigest" },
        code("StrictJarFile.findEntry", "StrictJarFile", { it.isConstructor() && hasText(it, "in manifest does not exist") }, edit = ::missingEntry),
        parsingRule(sdk == null || sdk < 35)
    )

    private fun servicesRules(): List<Rule> = listOf(
        constant("PackageManagerServiceUtils.checkDowngrade", null, "V") { it == "checkDowngrade" },
        constant("PackageManagerServiceUtils.verifySignatures", 0, "Z") { it == "verifySignatures" },
        constant("PackageManagerServiceUtils.compareSignatures", 0, "I") { it == "compareSignatures" },
        constant("PackageManagerServiceUtils.matchSignaturesCompat", 1, "Z") { it == "matchSignaturesCompat" },
        constant("KeySetManagerService.shouldCheckUpgradeKeySetLocked", 0, "Z") { it == "shouldCheckUpgradeKeySetLocked" },
        code("InstallPackageHelper.isLeavingSharedUser", "InstallPackageHelper", edit = ::leavingSharedUser),
        code("ReconcilePackageUtils", "ReconcilePackageUtils", { it.name == "<clinit>" }) { body ->
            scan(body) { index, item -> if (item.opcode == Opcode.SPUT_BOOLEAN) force(body, index, (item as OneRegisterInstruction).registerA, 1) else Result.NONE }
        },
        parsingRule(true)
    )

    private fun leavingSharedUser(body: MutableMethodImplementation): Result = scan(body) { index, item ->
        val reference = (item as? ReferenceInstruction)?.reference as? MethodReference
        val next = body.instructions.getOrNull(index + 1)
        when {
            reference?.name != "isLeavingSharedUser" || reference.returnType != "Z" || next !is OneRegisterInstruction -> Result.NONE
            next.opcode == Opcode.MOVE_RESULT -> {
                body.replaceInstruction(index + 1, constantOf(next.registerA, 1))
                Result.CHANGED
            }
            isConstant(next, next.registerA, 1) -> Result.ALREADY
            else -> Result.NONE
        }
    }

    private fun packageManager(type: String) = type.startsWith("Lcom/android/server/pm/")

    private fun miuiRules(): List<Rule> = listOf("verifyIsolationViolation", "canBeUpdate").map { name ->
        Rule(name, ::packageManager, { it.name == name && it.returnType == "V" }) { constantBody(it, null) }
    }

    private fun secureRules(): List<Rule> = if (jar == "services.jar") {
        listOf(
            constant("DevicePolicyCacheImpl.isScreenCaptureAllowed", 1, "Z") { it == "isScreenCaptureAllowed" },
            Rule("isSecureLocked", ::windowState, { it.name == "isSecureLocked" && it.returnType == "Z" }) { constantBody(it, 0) },
            Rule("setSecureLocked", ::windowState, { it.name == "setSecureLocked" && it.returnType == "V" }) { constantBody(it, null) }
        )
    } else {
        listOf(Rule("notAllowCaptureDisplay", { it.startsWith("Lcom/android/server/wm/") }, { it.name == "notAllowCaptureDisplay" && it.returnType == "Z" }, true) { constantBody(it, 0) })
    }

    private fun windowState(type: String) = type == "Lcom/android/server/wm/WindowState;" || type == "Lcom/android/server/wm/WindowStateAnimator;"
}
