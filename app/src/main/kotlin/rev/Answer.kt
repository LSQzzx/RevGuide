package rev

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

/** Ranges refer to the visible, formatted text, not Markdown source offsets. */
internal data class Mention(
    val range: IntRange,
    val point: Int? = null,
    val step: Int? = null,
    val cell: Int = 0,
)

internal data class AnswerPart(val part: ReportPart, val mentions: List<Mention>)

private val stepLabel = Regex(
    """(?i)(?:\[[^\]\n]+\]\(#step-([1-9]\d*)\)|第\s*([1-9]\d*)\s*步|(?:步骤|\bstep)\s*#?\s*([1-9]\d*)(?![0-9a-z_])|(?<![\w#])#([1-9]\d*)(?![0-9a-z_]))"""
)

internal fun stepMentions(text: String, allowed: Set<Int>): List<Mention> =
    stepLabel.findAll(text).mapNotNull { match ->
        val id = match.groupValues.drop(1).firstNotNullOfOrNull { it.toIntOrNull() }
        if (id != null && id in allowed) Mention(match.range, step = id) else null
    }.toList()

private fun ReportPart.prose(): List<String> = when (this) {
    is ReportPart.Paragraph -> listOf(value)
    is ReportPart.Grid -> rows.flatten()
    is ReportPart.Snippet -> emptyList()
}

private fun plain(s: String) = readingText(s, Color.Unspecified).text

internal fun citedSteps(text: String, allowed: Set<Int>): Set<Int> =
    reportParts(text).flatMap { it.prose() }.flatMap { stepMentions(plain(it), allowed) }
        .mapNotNull { it.step }.toSet()

/** Keep old citations in the relevant paragraph when the old model only supplied metadata. */
internal fun answerParts(
    text: String,
    allowed: Set<Int> = emptySet(),
    points: List<EvidencePoint> = emptyList(),
    includeMissing: Set<Int> = emptySet(),
    preserveNotes: Boolean = true,
): List<AnswerPart> {
    val parts = reportParts(text).toMutableList()
    val links = parts.map { mutableListOf<Mention>() }.toMutableList()
    val cells = parts.map { part -> part.prose().map(::plain) }
    cells.forEachIndexed { i, values ->
        values.forEachIndexed { cell, value ->
            links[i] += stepMentions(value, allowed).map { it.copy(cell = cell) }
        }
    }

    fun bind(index: Int, phrase: String, literal: Boolean = false): Boolean {
        if (phrase.isBlank()) return false
        val pattern = if (literal)
            Regex("""(?<![\w.-])${Regex.escape(phrase)}(?![\w]|\.\d)""")
        else Regex(Regex.escape(phrase))
        var match: Pair<Int, Mention>? = null
        for ((i, values) in cells.withIndex()) {
            for ((cell, value) in values.withIndex()) {
                for (hit in pattern.findAll(value)) {
                    if (links[i].any { it.cell == cell && it.range.first <= hit.range.last &&
                            it.range.last >= hit.range.first }) continue
                    val span = Mention(hit.range, point = index, cell = cell)
                    if (!literal) {
                        links[i] += span
                        return true
                    }
                    if (match != null) return false
                    match = i to span
                }
            }
        }
        val (i, span) = match ?: return false
        links[i] += span
        return true
    }

    fun appendInline(suffix: String, mention: (IntRange) -> Mention, label: String) {
        var i = parts.indexOfLast { it is ReportPart.Paragraph && !it.heading }
        if (i < 0) {
            i = parts.size
            parts.add(ReportPart.Paragraph(""))
            links.add(mutableListOf())
        }
        val paragraph = parts[i] as ReportPart.Paragraph
        val value = (paragraph.value + " " + suffix).trimStart()
        val start = plain(value).lastIndexOf(label)
        if (start < 0) return
        parts[i] = paragraph.copy(value = value)
        links[i] += mention(start until start + label.length)
    }

    points.forEachIndexed { i, point ->
        val note = plain(point.note).trim()
        val returned = Regex("""return\s+(-?\d+);?""").matchEntire(point.quote)?.groupValues?.get(1)
        if (bind(i, note) || bind(i, point.quote)) return@forEachIndexed
        if (!preserveNotes || (returned != null && bind(i, returned, literal = true))) return@forEachIndexed
        // Older notes were separate sentences. Preserve them once as flowing prose.
        val label = note.ifBlank { point.quote }
        val suffix = if (note.isNotBlank()) point.note else "`${point.quote}`"
        appendInline(suffix, { Mention(it, point = i) }, label)
    }
    val linked = links.flatten().mapNotNull { it.step }.toSet()
    for (id in includeMissing.intersect(allowed) - linked) {
        appendInline("#$id", { Mention(it, step = id) }, "#$id")
    }
    return parts.mapIndexed { i, part -> AnswerPart(part, links[i]) }
}

// Add the jump affordance after Markdown styling, then move subsequent glyph ranges with it.
internal fun decorateSteps(
    base: AnnotatedString,
    spans: List<Mention>,
    icons: Map<Int, String> = emptyMap(),
): Pair<AnnotatedString, List<Mention>> {
    if (icons.isEmpty() && spans.none { it.step != null }) return base to spans
    val shifted = mutableListOf<Mention>()
    val decorated = buildAnnotatedString {
        var last = 0
        for (m in spans.sortedBy { it.range.first }) {
            append(base.subSequence(last, m.range.first))
            val start = length
            m.point?.let { icons[it] }?.let { append(it + "\u202f") }
            last = m.range.last + 1
            val citation = base.subSequence(m.range.first, last)
            if (m.step != null && citation.text.startsWith("[")) {
                append(citation.subSequence(1, citation.text.lastIndexOf("](")))
            } else append(citation)
            if (m.step != null) append("\u202f↗")
            shifted.add(m.copy(range = start until length))
        }
        append(base.subSequence(last, base.length))
    }
    return decorated to shifted
}

/** Markdown export keeps internal destinations, without duplicating a row of citation links. */
internal fun markdownSteps(text: String, allowed: Set<Int>): String {
    var fenced = false
    return text.lines().joinToString("\n") { line ->
        if (line.trimStart().startsWith("```")) {
            fenced = !fenced
            line
        } else if (fenced) line
        else buildString {
            var start = 0
            for (mention in stepMentions(line, allowed)) {
                val label = line.substring(mention.range)
                if (label.startsWith('[')) continue
                append(line.substring(start, mention.range.first))
                append("[$label](#step-${mention.step})")
                start = mention.range.last + 1
            }
            append(line.substring(start))
        }
    }
}
