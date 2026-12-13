package rev

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*

/** Render the actual operation and arguments, independently of the model's prose. */
internal data class ToolDetails(val name: String, val action: String, val summary: String)

private val tools =
    mapOf(
        "import" to "Ghidra · ProgramLoader",
        "program" to "Ghidra · Program",
        "functions" to "Ghidra · FunctionManager",
        "decompile" to "Ghidra · Decompiler",
        "listing" to "Ghidra · Listing",
        "navigate" to "Ghidra · GoTo / Listing",
        "strings" to "Ghidra · Listing",
        "references" to "Ghidra · ReferenceManager",
        "calls" to "Ghidra · Function",
        "data" to "Ghidra · Memory",
        "rename" to "Ghidra · Function",
        "signature" to "Ghidra · Function",
        "comment" to "Ghidra · Listing / Function",
        "variable" to "Ghidra · HighFunctionDBUtil",
        "structure" to "Ghidra · DataTypeManager",
    )

internal fun toolDetails(
    s: Step,
    file: String,
    symbol: String = "",
    zh: Boolean = true,
): ToolDetails? {
    val d = s.d
    val op = d.op
    if (op == "finish") return null
    fun label(id: String) = labels[id]?.get(if (zh) 2 else 1) ?: id
    val name = tools[op] ?: label("tool.history")
    val payload = if (op in writes) runCatching { obj(d.args.str("payload")) }.getOrNull() else null
    val target =
        listOf(
                if (op == "references" && s.offsetAddress != d.at) ""
                else symbol.ifBlank { d.args.str("symbol") },
                d.at,
            )
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
            .ifEmpty { label("tool.noAddress") }
    val count =
        s.result.lineSequence().count {
            it.isNotBlank() &&
                it !in listOf("Callers", "Callees") &&
                !it.startsWith("ASCII (program byte order):")
        }
    val bytes =
        s.result
            .lineSequence()
            .firstOrNull()
            ?.substringAfter("· ", "")
            ?.substringBefore(' ')
            ?.toIntOrNull()
    val args =
        mapOf(
            "target" to target,
            "file" to file,
            "offset" to d.offset.toString(),
            "start" to (d.offset.toLong() + 1).toString(),
            "length" to d.args.str("length").ifBlank { "16" },
            "query" to
                d.query
                    .takeIf { it.isNotBlank() }
                    ?.let { label("tool.filter").replace("{term}", it) }
                    .orEmpty(),
            "source" to d.args.str("source").takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty(),
        )
    val action =
        Regex("""\{([a-z]+)}""")
            .replace(label("tool.$op")) { m ->
                val key = m.groupValues[1]
                args[key]
                    ?: (payload?.get(key) as? kotlinx.serialization.json.JsonPrimitive)
                        ?.content
                        .orEmpty()
            }
            .trim()
    val summary =
        when {
            s.noResult -> ""
            op in writes -> label("tool.changed")
            op == "manual" || op == "import" -> label("tool.saved")
            op == "data" && bytes != null ->
                label("tool.bytes").replace("{count}", bytes.toString())
            op == "program" || op == "data" || op == "recall" -> label("tool.read")
            else -> {
                val kind =
                    when (op) {
                        "functions" -> "tool.functionsCount"
                        "decompile" -> "tool.lines"
                        "listing",
                        "navigate" -> "tool.instructions"
                        else -> "tool.rows"
                    }
                val end =
                    when (op) {
                        "functions",
                        "strings",
                        "references" -> count < 80
                        "listing",
                        "navigate" -> count < 50
                        else -> false
                    }
                label(kind).replace("{count}", count.toString()) +
                    if (end) " · " + label("tool.end") else ""
            }
        }
    return ToolDetails("$name  /  $op", action, summary)
}

fun Shell.attemptNotice(attempt: Attempt): String {
    val s = attempt.step
    val details = toolDetails(s, sample, zh = zh)
    val reason =
        when {
            attempt.duplicateOf != null -> t("skippedSame") + " #" + attempt.duplicateOf
            s.failure -> t("skippedFail") + " · " + s.result.removePrefix("Error: ")
            else -> t("skippedEmpty")
        }
    return listOfNotNull(details?.name, details?.action, reason).joinToString("\n")
}

@Composable
internal fun Shell.toolCard(s: Step, symbol: String, pending: Boolean) {
    val details = remember(s, sample, symbol, zh) { toolDetails(s, sample, symbol, zh) } ?: return
    Column(
        Modifier.fillMaxWidth().background(panel, RoundedCornerShape(10.dp)).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            t("toolLabel") + " · " + details.name,
            fontSize = 12.sp,
            color = accent,
            fontWeight = FontWeight.Medium,
            lineHeight = 17.sp,
        )
        SelectionContainer { Text(details.action, fontSize = 13.sp, lineHeight = 19.sp) }
        if (!pending && details.summary.isNotBlank())
            Text(details.summary, fontSize = 12.sp, color = quiet, lineHeight = 17.sp)
    }
}
