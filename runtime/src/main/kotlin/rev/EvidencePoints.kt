package rev

import kotlinx.serialization.json.*

/** Coordinates are deliberately absent. Replay resolves each original quote in the live view. */
data class EvidencePoint(val note: String, val quote: String, val line: String, val address: String)

private val rowAddress = Regex("""(?:[\w.]+:)?(?:0x)?[a-fA-F0-9]{4,16}""")
private val mentioned = Regex("""`([^`\n]+)`|0x[\da-fA-F]+\b|\b[A-Za-z_]\w{3,}\b|(?<![\w\d])-\d+\b""")

fun Lesson.evidencePoints(): List<EvidencePoint> {
    val op = step.d.op
    if (step.failure || step.result.isBlank() ||
        op !in setOf("decompile", "listing", "navigate", "strings", "functions", "calls", "references", "data")
    ) return emptyList()
    val lines = step.result.lineSequence().map { it.trim() }.filter {
        it.isNotBlank() && !it.startsWith("ASCII (program byte order):")
    }.toList()
    val points = mutableListOf<EvidencePoint>()
    fun add(raw: String, note: String = "") {
        val quote = raw.trim()
        if (quote.isEmpty() || quote.length > 512 || '\n' in quote || '\r' in quote) return
        val line = lines.singleOrNull { quote in it } ?: return
        val start = line.indexOf(quote)
        if (start != line.lastIndexOf(quote)) return
        val address = when (op) {
            "decompile" -> ""
            "data" -> {
                val bytes = line.split(' ')
                if (line != lines.getOrNull(1) || start % 3 != 0 || quote.length % 3 != 2 ||
                    !bytes.all { it.matches(Regex("[a-fA-F0-9]{2}")) }) return
                val base = step.d.at.substringAfterLast(':').removePrefix("0x").toULongOrNull(16) ?: return
                val offset = base + (start / 3).toULong()
                if (offset < base) return
                step.d.at.substringBeforeLast(':', "").let { if (it.isBlank()) "" else "$it:" } +
                    offset.toString(16).padStart(8, '0')
            }
            else -> line.substringBefore(' ').takeIf { rowAddress.matches(it) } ?: return
        }
        if (address.isNotEmpty() && points.any { it.address == address }) return
        if (points.any { it.line == line && (quote in it.quote || it.quote in quote) }) return
        points += EvidencePoint(note.trim(), quote, line, address)
    }

    val reviewArgs = review?.args
    if (reviewArgs?.str("reviewOf")?.toIntOrNull() == number) {
        for (raw in (reviewArgs["points"] as? JsonArray).orEmpty()) {
            val p = raw as? JsonObject ?: continue
            val note = (p["note"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (note.isNotBlank()) add((p["quote"] as? JsonPrimitive)?.contentOrNull.orEmpty(), note)
        }
    }
    if (points.isNotEmpty()) return points
    // Recordings predating structured notes may still cite multiple literal expressions.
    val primary = reviewArgs?.str("quote").orEmpty()
    if (primary.length >= 3) add(primary)
    for (match in mentioned.findAll(conclusion)) {
        val term = match.value.removeSurrounding("`")
        if (term.length < 2) continue
        if (!match.value.startsWith('`') && !term.startsWith("0x") && !term.startsWith("-") &&
            '_' !in term && !term.any(Char::isDigit)) continue
        if (term.startsWith("0x") && op != "decompile") add(term.drop(2))
        else if (term.startsWith("-") && lines.any { "return $term;" in it }) add("return $term;")
        else add(term)
    }
    if (points.none { it.line == excerpt.trim() } && excerpt.isNotBlank()) add(excerpt)
    return points
}
