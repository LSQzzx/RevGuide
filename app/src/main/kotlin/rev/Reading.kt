package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val readingGap = 18.dp
internal val readingHeadingStyle =
    TextStyle(fontSize = 19.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)

internal sealed interface ReportPart {
    data class Paragraph(val value: String, val heading: Boolean = false) : ReportPart

    data class Snippet(val language: String, val code: String) : ReportPart

    data class Grid(val rows: List<List<String>>) : ReportPart
}

internal fun reportParts(body: String): List<ReportPart> = buildList {
    val lines = body.lines()
    var i = 0
    fun cells(row: String) = row.trim().trim('|').split('|').map { it.trim() }
    fun separator(row: String) =
        row.contains('|') && cells(row).all { Regex(":?-{3,}:?").matches(it) }
    while (i < lines.size) {
        val original = lines[i++]
        val line = original.trim()
        when {
            line.isBlank() || line == "---" -> continue
            line.startsWith("```") -> {
                val start = i
                while (i < lines.size && !lines[i].trim().startsWith("```")) i++
                val code = lines.subList(start, i).joinToString("\n")
                if (code.isNotBlank()) add(ReportPart.Snippet(line.drop(3).trim(), code))
                i++
            }
            '|' in line && i < lines.size && separator(lines[i]) -> {
                i++
                val rows = mutableListOf(cells(line))
                while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) rows.add(
                    cells(lines[i++])
                )
                add(ReportPart.Grid(rows))
            }
            else -> {
                val md = Regex("^#{1,6}\\s+(.+)$").matchEntire(line)
                val heading =
                    md != null ||
                        (line.length <= 54 &&
                            (line.matches(Regex("^[一二三四五六七八九十]+、.*")) ||
                                (line.startsWith("**") && line.endsWith("**")) ||
                                line.matches(Regex("【.+】"))))
                val clean = (md?.groupValues?.get(1) ?: line).replace(Regex("^[-*] "), "• ")
                add(ReportPart.Paragraph(clean, heading))
            }
        }
    }
}

internal fun readingText(text: String, accent: Color): AnnotatedString =
    buildAnnotatedString {
        var start = 0
        for (m in Regex("\\*\\*([^*]+)\\*\\*|`([^`]+)`").findAll(text)) {
            append(text.substring(start, m.range.first))
            val bold = m.groupValues[1].isNotBlank()
            withStyle(
                if (bold) SpanStyle(fontWeight = FontWeight.SemiBold)
                else
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = accent,
                        fontSize = 14.sp,
                    )
            ) {
                append(m.groupValues[if (bold) 1 else 2])
            }
            start = m.range.last + 1
        }
        append(text.substring(start))
    }

@Composable
internal fun Shell.inlineText(text: String) = remember(text, accent) { readingText(text, accent) }

@Composable
internal fun Shell.reportHeading(text: String) {
    SelectionContainer {
        Text(
            inlineText(text),
            style = readingHeadingStyle,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
internal fun rememberAnswer(
    text: String,
    steps: Set<Int> = emptySet(),
    frame: GuideFrame? = null,
    includeMissing: Set<Int> = emptySet(),
    preserveNotes: Boolean = true,
) = remember(text, steps, frame, includeMissing, preserveNotes) {
    answerParts(text, steps, frame?.points.orEmpty(), includeMissing, preserveNotes)
}

@Composable
internal fun Shell.reportBody(
    text: String,
    steps: Set<Int> = emptySet(),
    frame: GuideFrame? = null,
    includeMissing: Set<Int> = emptySet(),
    preserveNotes: Boolean = true,
) {
    val parts = rememberAnswer(text, steps, frame, includeMissing, preserveNotes)
    if (parts.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(readingGap)) {
        parts.forEach { reportPart(it, frame) }
    }
}

@Composable
fun Shell.reportSnippet(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().background(panel, RoundedCornerShape(13.dp)).padding(16.dp, 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Glyph("code", 16, quiet)
            Text(
                title,
                color = quiet,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            copyButton(body)
        }
        SelectionContainer {
            Text(
                body,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 22.sp,
                modifier = Modifier.padding(bottom = 7.dp),
            )
        }
    }
}

@Composable
internal fun Shell.reportPart(answer: AnswerPart, frame: GuideFrame? = null) {
    when (val part = answer.part) {
        is ReportPart.Paragraph -> answerText(
            part.value, answer.mentions, frame,
            if (part.heading) readingHeadingStyle else TextStyle(fontSize = 15.sp, lineHeight = 27.sp),
            if (part.heading) Modifier.padding(top = 12.dp) else Modifier,
        )
        is ReportPart.Snippet -> reportSnippet(part.language.ifBlank { t("toolRaw") }, part.code)
        is ReportPart.Grid -> {
            val cols = part.rows.maxOf { it.size }.coerceAtLeast(1)
            val starts = remember(part) { part.rows.runningFold(0) { n, row -> n + row.size } }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = maxOf(maxWidth, cols * 105.dp)
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    part.rows.forEachIndexed { idx, values ->
                        Row(Modifier.width(width).padding(vertical = 11.dp)) {
                            for (n in 0 until cols) Box(Modifier.weight(1f).padding(end = 10.dp)) {
                                val cell = starts[idx] + n
                                answerText(
                                    values.getOrNull(n).orEmpty(),
                                    if (n in values.indices) answer.mentions.filter { it.cell == cell } else emptyList(),
                                    frame,
                                    TextStyle(
                                        color = if (idx == 0) quiet else fg,
                                        fontSize = 14.sp,
                                        lineHeight = 23.sp,
                                        fontWeight = if (idx == 0) FontWeight.Medium else FontWeight.Normal,
                                    ),
                                )
                            }
                        }
                        Divider(color = line)
                    }
                }
            }
        }
    }
}

@Composable
fun Shell.questionBubble(body: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        SelectionContainer(
            Modifier.widthIn(max = 520.dp)
                .background(panel, RoundedCornerShape(18.dp))
                .padding(16.dp, 11.dp)
        ) {
            Text(inlineText(body), fontSize = 15.sp, lineHeight = 24.sp)
        }
    }
}
