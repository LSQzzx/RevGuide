package rev

/** A verified quote as it appears in the current decompiler, with its field index. */
internal data class CodeCitation(val index: Int, val fragment: String)

private val temporary = Regex("""\b([a-z]*Var)([0-9]+)\b""")

// Two decompiler runs can number their temporaries differently. Only substitute entire
// identifiers, with a one-to-one mapping, and preserve constants, operators and casts.
private fun translatedQuote(point: EvidencePoint, displayed: String): String? {
    val line = point.line
    if (line == displayed) return point.quote
    if ('"' in line || '\'' in line || "/*" in line || "//" in line) return null
    val from = line.indexOf(point.quote)
    if (from < 0 || from != line.lastIndexOf(point.quote)) return null
    val limit = from + point.quote.length
    val replacements = mutableMapOf<String, String>()
    val used = mutableSetOf<String>()
    val live = temporary.findAll(displayed).iterator()
    val result = StringBuilder()
    var last = 0
    for (token in temporary.findAll(line)) {
        if (!live.hasNext()) return null
        val next = live.next()
        if (token.groupValues[1] != next.groupValues[1]) return null
        val previous = replacements.put(token.value, next.value)
        if (previous == null && !used.add(next.value) || previous != null && previous != next.value)
            return null
        val start = token.range.first
        val end = token.range.last + 1
        if (from in (start + 1) until end || limit in (start + 1) until end) return null
        result.append(line, last, start).append(next.value)
        last = end
    }
    if (live.hasNext() || result.append(line, last, line.length).toString() != displayed) return null
    val fragment = temporary.replace(point.quote) { replacements[it.value] ?: it.value }
    return fragment.takeIf { it in displayed && displayed.indexOf(it) == displayed.lastIndexOf(it) }
}

internal fun resolveCitation(
    point: EvidencePoint,
    exact: Int?,
    anchored: List<Int>,
    text: (Int) -> String,
): CodeCitation? {
    if (anchored.isEmpty()) return exact?.takeIf { it >= 0 }?.let { CodeCitation(it, point.quote) }
    // Reject a coincidental exact text hit elsewhere when the native address is known.
    return anchored.mapNotNull { index ->
        translatedQuote(point, text(index))?.let { CodeCitation(index, it) }
    }.singleOrNull()
}
