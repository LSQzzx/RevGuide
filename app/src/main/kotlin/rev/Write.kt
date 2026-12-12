package rev

import ghidra.app.decompiler.DecompInterface
import ghidra.program.model.data.*
import ghidra.program.model.listing.*
import ghidra.program.model.listing.Function
import ghidra.program.model.pcode.HighFunctionDBUtil
import ghidra.program.model.symbol.SourceType
import kotlinx.serialization.json.*

private val source = SourceType.ANALYSIS
private val path = CategoryPath("/RevGuide")

private fun name(x: String) =
    x.also {
        require(it.matches(Regex("[A-Za-z_][A-Za-z_0-9]{0,127}"))) { "Invalid identifier: $it" }
    }

private fun Program.type(raw: String): DataType {
    val s = raw.trim()
    if (s.endsWith("*")) return PointerDataType(type(s.dropLast(1)), dataTypeManager)
    if (s.endsWith("]")) {
        val base = type(s.substringBeforeLast("["))
        val n = s.substringAfterLast("[").dropLast(1).toInt()
        require(n in 1..65536 && base.length > 0 && n.toLong() * base.length <= 1048576)
        return ArrayDataType(base, n, base.length)
    }
    return when (s) {
        "char" -> CharDataType.dataType
        "byte",
        "u8" -> ByteDataType.dataType
        "u16" -> UnsignedShortDataType.dataType
        "u32" -> UnsignedIntegerDataType.dataType
        "u64" -> UnsignedLongLongDataType.dataType
        "int",
        "i32" -> IntegerDataType.dataType
        "i64" -> LongLongDataType.dataType
        "void" -> VoidDataType.dataType
        "float" -> FloatDataType.dataType
        "double" -> DoubleDataType.dataType
        else -> requireNotNull(dataTypeManager.getDataType(path, name(s))) { "Unknown type $s" }
    }
}

private fun Program.structure(o: JsonObject): String {
    val n = name(o.str("name"))
    val size = o.str("size").toInt()
    require(size in 1..1048576)
    val fields = o.getValue("fields").jsonArray
    require(fields.size in 1..1024)
    val struct = StructureDataType(path, n, size, dataTypeManager)
    val used = mutableSetOf<String>()
    var next = 0
    for (field in fields) {
        val item = field.jsonObject
        val offset = item.str("offset").toInt()
        val dt = type(item.str("type"))
        val label = name(item.str("name"))
        require(used.add(label) && offset >= next && dt.length > 0 && offset <= size - dt.length) {
            "Invalid or overlapping field $label"
        }
        struct.replaceAtOffset(offset, dt, dt.length, label, null)
        next = offset + dt.length
    }
    check(dataTypeManager.getDataType(path, n) == null) { "Type already exists" }
    val saved =
        dataTypeManager.addDataType(struct, DataTypeConflictHandler.KEEP_HANDLER) as Structure
    check(saved.length == size && saved.numDefinedComponents == fields.size)
    return saved.toString()
}

fun Bridge.write(d: Decision, expected: Long): String {
    val program = p
    val at = address(d.at)
    val f = function(d.at)
    val o = obj(d.args.str("payload"))
    val tx = program.startTransaction("RevGuide " + d.op)
    var success = false
    try {
        check(program.modificationNumber == expected && program === p && program.canSave()) {
            "Program changed, refresh evidence"
        }
        val before = host.decompile(f)
        val detail =
            when (d.op) {
                "rename" -> {
                    check(f.symbol.source != SourceType.USER_DEFINED) { "Manual name protected" }
                    val old = f.name
                    f.setName(name(o.str("name")), source)
                    "$old → ${f.name}"
                }
                "comment" -> {
                    val body = o.str("text")
                    require(body.isNotBlank() && body.length < 4096)
                    if (o.str("scope") == "function") {
                        check(f.comment.isNullOrBlank()) { "Existing comment protected" }
                        f.comment = body
                    } else {
                        check(program.listing.getComment(CommentType.EOL, at).isNullOrBlank()) {
                            "Existing comment protected"
                        }
                        program.listing.setComment(at, CommentType.EOL, body)
                    }
                    "∅ → $body"
                }
                "structure" -> program.structure(o)
                "signature" -> {
                    check(
                        f.signatureSource != SourceType.USER_DEFINED &&
                            f.parameters.none { it.source == SourceType.USER_DEFINED } &&
                            !f.hasCustomVariableStorage()
                    ) {
                        "Manual signature protected"
                    }
                    val old = f.getPrototypeString(false, false)
                    val params =
                        o.getValue("params")
                            .jsonArray
                            .map { it.jsonObject }
                            .map {
                                ParameterImpl(
                                    name(it.str("name")),
                                    program.type(it.str("type")),
                                    program,
                                    source,
                                )
                            }
                    require(params.size <= 64)
                    f.replaceParameters(
                        params,
                        Function.FunctionUpdateType.DYNAMIC_STORAGE_ALL_PARAMS,
                        false,
                        source,
                    )
                    f.setReturnType(program.type(o.str("returns")), source)
                    "$old → ${f.getPrototypeString(false,false)}"
                }
                "variable" -> {
                    val dec = DecompInterface()
                    try {
                        check(dec.openProgram(program))
                        val high = dec.decompileFunction(f, 30, Host.MON).highFunction
                        val old = o.str("old")
                        val sym = high.localSymbolMap.symbols.asSequence().single { it.name == old }
                        check(
                            HighFunctionDBUtil.getFunctionVariable(sym)?.source !=
                                SourceType.USER_DEFINED &&
                                !(sym.isParameter && f.signatureSource == SourceType.USER_DEFINED)
                        ) {
                            "Manual variable protected"
                        }
                        val newName = name(o.str("name").ifBlank { old })
                        HighFunctionDBUtil.updateDBVariable(
                            sym,
                            newName,
                            o.str("type").takeIf { it.isNotBlank() }?.let { program.type(it) },
                            source,
                        )
                        "$old → $newName"
                    } finally {
                        dec.dispose()
                    }
                }
                else -> error("Unknown mutation")
            }
        val after = host.decompile(f)
        check(after.isNotBlank())
        success = true
        return "$detail\n− $before\n+ $after"
    } finally {
        program.endTransaction(tx, success)
    }
}
