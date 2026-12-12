package rev

import ghidra.app.decompiler.DecompilerHighlightService
import ghidra.app.events.ProgramLocationPluginEvent
import ghidra.app.services.*
import ghidra.program.model.address.Address
import ghidra.program.model.listing.*
import ghidra.program.model.listing.Function
import java.awt.Color

class Bridge(val host: Host, onLocation: (String) -> Unit) {
    val p: Program
        get() =
            requireNotNull(host.active).also {
                check(!it.isClosed && Host.edt { host.manager.currentProgram === it }) {
                    "Select the managed program"
                }
            }

    init {
        host.tool.addEventListener(ProgramLocationPluginEvent::class.java) { event ->
            val loc = event as ProgramLocationPluginEvent
            if (loc.program === host.active) onLocation(loc.location.address.toString(true))
        }
    }

    fun address(s: String): Address {
        val current = p
        return requireNotNull(current.addressFactory.getAddress(s.trim().removePrefix("0x"))) {
                "Invalid address: $s"
            }
            .also { require(current.memory.contains(it)) { "Outside program: $s" } }
    }

    fun focus(s: String) {
        val target = address(s)
        val program = p
        Host.edt {
            val tool = host.tool
            check(tool.getService(GoToService::class.java).goTo(target))
            val color = Color(250, 224, 154)
            tool.getService(MarkerService::class.java)?.let { m ->
                val marker =
                    m.getMarkerSet("RevGuide", program)
                        ?: m.createAreaMarker(
                            "RevGuide",
                            "Evidence",
                            program,
                            101,
                            true,
                            true,
                            true,
                            color,
                        )
                marker.clearAll()
                marker.add(target)
            }
            tool
                .getService(DecompilerHighlightService::class.java)
                ?.createHighlighter("RevGuide") { if (it.minAddress == target) color else null }
                ?.applyHighlights()
        }
    }

    fun describe(): String {
        val q = p
        return listOf(
                q.name,
                q.executableFormat,
                q.languageID,
                q.compilerSpec.compilerSpecID,
                "Base  " + q.imageBase,
                "SHA-256  " + q.executableSHA256,
                "Functions  " + q.functionManager.functionCount,
                "Entries  " +
                    q.symbolTable.externalEntryPointIterator
                        .iterator()
                        .asSequence()
                        .take(12)
                        .joinToString(),
            )
            .joinToString("\n")
    }

    fun function(s: String) =
        requireNotNull(p.functionManager.getFunctionContaining(address(s))) { "No function at $s" }

    fun row(f: Function) = "${f.entryPoint.toString(true)}  ${f.name}"

    fun functions(query: String = "", offset: Int = 0): List<String> =
        p.functionManager
            .getFunctions(true)
            .iterator()
            .asSequence()
            .map(::row)
            .filter { it.contains(query, true) }
            .drop(offset)
            .take(80)
            .toList()

    fun read(op: String, at: String, query: String = "", offset: Int = 0): String {
        require(at.isNotBlank() || op in listOf("functions", "program", "strings")) {
            "Address required"
        }
        val q = p
        return when (op) {
            "program" -> describe()
            "functions" -> functions(query, offset).joinToString("\n")
            "decompile" -> {
                val code = host.decompile(function(at))
                val literals =
                    Regex("0x[0-9a-fA-F]{8}\\b")
                        .findAll(code)
                        .map { it.value }
                        .distinct()
                        .mapNotNull { hex ->
                            val bytes = hex.drop(2).chunked(2).map { it.toInt(16) }
                            if (bytes.all { it in 32..126 })
                                hex +
                                    " = " +
                                    (if (q.language.isBigEndian) bytes else bytes.reversed())
                                        .map { it.toChar() }
                                        .joinToString("")
                            else null
                        }
                        .toList()
                code +
                    if (literals.isEmpty()) ""
                    else "\nASCII (program byte order): " + literals.joinToString()
            }
            "calls" ->
                function(at).let { f ->
                    "Callers\n" +
                        f.getCallingFunctions(Host.MON).joinToString("\n", transform = ::row) +
                        "\nCallees\n" +
                        f.getCalledFunctions(Host.MON).joinToString("\n", transform = ::row)
                }
            "references" ->
                q.referenceManager
                    .getReferencesTo(address(at))
                    .iterator()
                    .asSequence()
                    .drop(offset)
                    .take(80)
                    .joinToString("\n") { "${it.fromAddress}  ${it.referenceType}" }
            "listing" ->
                q.listing
                    .getInstructions(address(at), true)
                    .iterator()
                    .asSequence()
                    .drop(offset)
                    .take(50)
                    .joinToString("\n") { "${it.address}  $it" }
            "strings" ->
                q.listing
                    .getDefinedData(true)
                    .iterator()
                    .asSequence()
                    .filter { it.hasStringValue() }
                    .map { "${it.address}  ${it.value}" }
                    .filter { it.contains(query, true) }
                    .drop(offset)
                    .take(80)
                    .joinToString("\n")
            "data" ->
                q.listing
                    .getDefinedDataContaining(address(at))
                    ?.let { "${it.address}  ${it.dataType}  ${it.value}" }
                    .orEmpty()
            else -> error("Unknown operation $op")
        }
    }
}
