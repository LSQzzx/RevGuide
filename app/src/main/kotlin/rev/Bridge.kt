package rev

import generic.theme.GColor
import ghidra.app.decompiler.DecompilerHighlightService
import ghidra.app.events.ProgramLocationPluginEvent
import ghidra.app.services.*
import ghidra.program.model.address.Address
import ghidra.program.model.listing.*
import ghidra.program.model.listing.Function
import kotlinx.serialization.json.*

class Bridge(val host: Host, private val onLocation: (String) -> Unit) {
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

    // GColor stays bound to the active native palette for already installed markers.
    val evidenceColor = GColor("color.bg.highlight.listing.diff")

    private var highlighter: ghidra.app.decompiler.DecompilerHighlighter? = null
    private var lineMap: Map<String, String> = emptyMap()
    private var mappedProgram: Program? = null
    private var mappedAddress = ""
    private var mappedVersion = -1L

    fun resolveLine(at: String, excerpt: String): String? {
        if (at.isBlank() || excerpt.isBlank()) return null
        val program = p
        if (
            mappedProgram !== program ||
                mappedVersion != program.modificationNumber ||
                at != mappedAddress
        ) {
            if (runCatching { decompileMapped(at) }.isFailure) return null
        }
        return lineAddress(at, excerpt)
    }

    private fun decompileMapped(at: String): String {
        val program = p
        val map = linkedMapOf<String, String>()
        val result = host.decompile(function(at), map)
        mappedProgram = program
        mappedAddress = at
        mappedVersion = program.modificationNumber
        lineMap = map
        return result
    }

    fun lineAddress(at: String, excerpt: String): String? {
        if (mappedProgram !== host.active || at != mappedAddress ||
            mappedVersion != mappedProgram?.modificationNumber) return null
        return lineMap[excerpt.trim()]?.takeIf { it.isNotBlank() }
    }

    fun nameAt(at: String): String {
        if (at.isBlank()) return ""
        return runCatching {
                val program = p
                val a = address(at)
                program.functionManager.getFunctionContaining(a)?.name
                    ?: program.symbolTable.getPrimarySymbol(a)?.name.orEmpty()
            }
            .getOrDefault("")
    }

    fun annotate(d: Decision, result: String): Decision {
        val s = Step(d, result)
        if (s.failure) return d
        val excerpt = excerptFor(s)
        val spot =
            when (d.op) {
                "decompile" -> lineAddress(d.at, excerpt) ?: d.at
                "functions",
                "strings",
                "references",
                "listing" ->
                    excerpt.substringBefore(' ').takeIf { candidate ->
                        candidate.isNotBlank() && runCatching { address(candidate) }.isSuccess
                    } ?: d.at
                "program",
                "recall",
                "finish" -> ""
                else -> d.at
            }
        val span =
            if (d.op == "data")
                result
                    .lineSequence()
                    .firstOrNull()
                    ?.substringAfter("· ")
                    ?.substringBefore(' ')
                    ?.toIntOrNull() ?: 1
            else 1
        return d.copy(
            args =
                JsonObject(
                    d.args +
                        mapOf(
                            "spot" to JsonPrimitive(spot),
                            "symbol" to JsonPrimitive(nameAt(spot)),
                            "span" to JsonPrimitive(span),
                        )
                )
        )
    }

    fun focus(s: String, width: Int = 1, excerpt: String = "", view: String = "") {
        val target = address(s)
        val program = p
        val last =
            runCatching { target.add((width.coerceIn(1, 64) - 1).toLong()) }.getOrDefault(target)
        Host.edt {
            if (host.frame.extendedState and java.awt.Frame.ICONIFIED != 0) return@edt
            val tool = host.tool
            if (view.isNotBlank())
                tool.getComponentProvider(view)?.let { provider ->
                    if (!provider.isVisible) tool.showComponentProvider(provider, true)
                }
            val current = tool.getService(CodeViewerService::class.java)?.currentLocation
            if (current?.program !== program || current.address != target)
                check(tool.getService(GoToService::class.java).goTo(target))
            // A program switch can restore the same address without a location event.
            onLocation(target.toString(true))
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
                            evidenceColor,
                        )
                marker.clearAll()
                marker.add(target, last)
            }
            highlighter?.dispose()
            val f = program.functionManager.getFunctionContaining(target)
            highlighter =
                if (f == null) null
                else
                    tool
                        .getService(DecompilerHighlightService::class.java)
                        ?.createHighlighter("RevGuide", f) { token ->
                            val line = token.lineParent
                            val matching =
                                excerpt.isNotBlank() &&
                                    line != null &&
                                    line.allTokens.joinToString("") { it.text }.trim() ==
                                        excerpt.trim()
                            val min = token.minAddress
                            if (
                                matching ||
                                    min != null &&
                                        min <= last &&
                                        (token.maxAddress ?: min) >= target
                            )
                                evidenceColor
                            else null
                        }
                        ?.also { it.applyHighlights() }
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
                "Functions (including external)  " + q.functionManager.functionCount,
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

    /** Read only initialized bytes in this block. A data type is an optional annotation. */
    fun data(at: String, length: Int = 16): String {
        require(length in 1..64) { "Data length must be 1..64 bytes" }
        val program = p
        val start = address(at)
        val block = requireNotNull(program.memory.getBlock(start)) { "Unmapped address $at" }
        require(block.isInitialized) { "Uninitialized memory at $at" }
        val size = minOf(length.toLong(), block.end.subtract(start) + 1).toInt()
        val bytes = ByteArray(size)
        val count = program.memory.getBytes(start, bytes)
        check(count > 0) { "No readable bytes at $at" }
        val data = program.listing.getDefinedDataContaining(start)
        return buildString {
                appendLine("${start.toString(true)} · $count bytes")
                appendLine(java.util.HexFormat.ofDelimiter(" ").formatHex(bytes, 0, count))
                if (data != null)
                    appendLine(
                        "Defined at ${data.address}: ${data.dataType.displayName} = ${data.value}"
                    )
                else appendLine("No defined data type")
                if (count < length) appendLine("Partial read: requested $length bytes")
            }
            .trimEnd()
    }

    fun read(op: String, at: String, query: String = "", offset: Int = 0): String {
        require(at.isNotBlank() || op in listOf("functions", "program", "strings")) {
            "Address required"
        }
        val q = p
        return when (op) {
            "program" -> describe()
            "functions" -> functions(query, offset).joinToString("\n")
            "decompile" -> {
                val code = decompileMapped(at)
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
            "data" -> data(at)
            else -> error("Unknown operation $op")
        }
    }
}
