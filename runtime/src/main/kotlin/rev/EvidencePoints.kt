package rev

import kotlinx.serialization.json.*

/** Coordinates are deliberately absent. Replay resolves each original quote in the live view. */
enum class EvidenceView(val provider: String) {
    CODE("Decompiler"), LISTING("Listing"), STRINGS("Defined Strings"), FUNCTIONS("Functions Window")
}

data class EvidencePoint(
    val note: String,
    val quote: String,
    val line: String,
    val address: String,
    val view: EvidenceView = if (address.isEmpty()) EvidenceView.CODE else EvidenceView.LISTING,
    val source: Int = 0,
    val function: String = "",
    val priority: Int = 0,
)

/** Priorities apply to views, never to the number of citations or analysis steps. */
fun List<EvidencePoint>.primaryViews(): List<EvidenceView> =
    sortedBy { if (it.priority in 1..2) it.priority else 3 }
        .map { it.view }.distinct().take(2)

private val rowAddress = Regex("""(?:[\w.]+:)?(?:0x)?[a-fA-F0-9]{4,16}""")
private val mentioned = Regex("""`([^`\n]+)`|0x[\da-fA-F]+\b|\b[A-Za-z_]\w{3,}\b|(?<![\w\d])-\d+\b""")

fun Lesson.evidencePoints(previous: (Int) -> Step? = { null }): List<EvidencePoint> {
    if (step.failure || step.result.isBlank()) return emptyList()
    val finish = step.d.op == "finish"
    val reviewArgs = if (finish) step.d.args else review?.args
    val cited = (if (finish) step else review?.let { Step(it, "") })?.evidenceIds.orEmpty().toSet()
    val points = mutableListOf<EvidencePoint>()
    val rows = mutableMapOf<Int, List<String>>()
    fun add(raw: String, note: String = "", source: Int = number, priority: Int = 0) {
        val origin = when {
            source == number && !finish -> step
            source in 1 until number && source in cited -> previous(source) ?: return
            else -> return
        }
        if (origin.failure || origin.result.isBlank()) return
        val op = origin.d.op
        val view = when (op) {
            "strings" -> EvidenceView.STRINGS
            "functions" -> EvidenceView.FUNCTIONS
            "decompile" -> EvidenceView.CODE
            "listing", "navigate", "calls", "references", "data" -> EvidenceView.LISTING
            else -> return
        }
        val lines = rows.getOrPut(source) {
            origin.result.lineSequence().map { it.trim() }.filter {
                it.isNotBlank() && !it.startsWith("ASCII (program byte order):")
            }.toList()
        }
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
                val base = origin.d.at.substringAfterLast(':').removePrefix("0x").toULongOrNull(16) ?: return
                val offset = base + (start / 3).toULong()
                if (offset < base) return
                origin.d.at.substringBeforeLast(':', "").let { if (it.isBlank()) "" else "$it:" } +
                    offset.toString(16).padStart(8, '0')
            }
            else -> line.substringBefore(' ').takeIf { rowAddress.matches(it) } ?: return
        }
        if (address.isNotEmpty() && points.any { it.view == view && it.address == address }) return
        if (points.any { it.source == source && it.line == line && (quote in it.quote || it.quote in quote) }) return
        points += EvidencePoint(note.trim(), quote, line, address, view, source,
            if (view == EvidenceView.CODE) origin.d.at else "", priority)
    }

    if (reviewArgs != null && (finish || reviewArgs.str("reviewOf").toIntOrNull() == number)) {
        for (raw in (reviewArgs["points"] as? JsonArray).orEmpty()) {
            val p = raw as? JsonObject ?: continue
            val note = (p["note"] as? JsonPrimitive)?.contentOrNull ?: continue
            val source = if ("source" in p) p["source"].plain()?.toIntOrNull() ?: continue
                else if (finish) reviewArgs.str("reviewOf").toIntOrNull() ?: continue else number
            if (note.isBlank() || (finish && note !in conclusion)) continue
            add(p["quote"].plain().orEmpty(), note, source, p["priority"].plain()?.toIntOrNull() ?: 0)
        }
    }
    if (points.isNotEmpty() || finish) return points
    val op = step.d.op
    // Recordings predating structured notes may still cite multiple literal expressions.
    val primary = reviewArgs?.str("quote").orEmpty()
    if (primary.length >= 3) add(primary)
    for (match in mentioned.findAll(conclusion)) {
        val term = match.value.removeSurrounding("`")
        if (term.length < 2) continue
        if (!match.value.startsWith('`') && !term.startsWith("0x") && !term.startsWith("-") &&
            '_' !in term && !term.any(Char::isDigit)) continue
        if (term.startsWith("0x") && op != "decompile") add(term.drop(2))
        else if (term.startsWith("-") && "return $term;" in step.result) add("return $term;")
        else add(term)
    }
    if (points.none { it.line == excerpt.trim() } && excerpt.isNotBlank()) add(excerpt)
    return points
}
