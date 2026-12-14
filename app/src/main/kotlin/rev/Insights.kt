package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import javax.swing.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.jgrapht.graph.*

val Step.hyp
    get() = d.args.str("hypothesis")
val Step.phase
    get() = d.args.str("state").ifBlank { "pending" }
val Step.refs
    get() = (d.args["evidence"] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.intOrNull }

fun Shell.phaseColor(phase: String) =
    when (phase) {
        "supported" -> positive
        "rejected" -> Color(0xffee9188)
        "revised" -> accent
        else -> warn
    }

fun List<Step>.hypotheses(visible: Set<Int>? = null) =
    withIndex()
        .filter { it.value.hyp.isNotBlank() && (visible == null || it.index in visible) }
        .associateBy { it.value.hyp }

fun Shell.jump(i: Int) {
    desk.work {
        desk.history.seek(i)
        Host.edt { goto("browser") }
    }
}

fun Shell.markdown(
    steps: List<Step>,
    visible: Set<Int> = desk.ctrl.visibleIndices.toSet(),
): String = buildString {
    fun label(id: String) = labels.getValue(id)[if (aiZh) 2 else 1]
    appendLine("# RevGuide · $sample\n\n${desk.current?.name}\n")
    appendLine("## " + label("overview") + "\n\n" + desk.info + "\n")
    appendLine("## " + label("hyp") + "\n")
    for ((title, indexed) in steps.hypotheses(visible)) {
        appendLine("- [$title](#step-${indexed.index+1}) · " + indexed.value.phase)
    }
    for ((i, s) in steps.withIndex()) {
        if (i !in visible) continue
        appendLine(
            "\n<a id=\"step-${i+1}\"></a>\n\n## ${i+1} · ${s.openCheck?.let{label(it.kind)}?:s.d.op} ${s.d.at}\n"
        )
        val lesson = steps.lesson(i)!!
        toolDetails(s, sample, zh = aiZh)?.let { tool ->
            appendLine("**${label("toolLabel")}**  ${tool.name}\n")
            appendLine("**${label("toolAction")}**  ${tool.action}\n")
            if (tool.summary.isNotEmpty())
                appendLine("**${label("toolSummary")}**  ${tool.summary}\n")
        }
        val sources = s.refs.filter { it in 1..i && it - 1 in visible }.toSet()
        val fields = listOf(
                "aim" to s.d.objective,
                "why" to lesson.why,
                "basedOn" to lesson.prior,
                "lookFor" to lesson.expect,
                "actual" to lesson.excerpt,
                "finding" to lesson.conclusion,
                "nextAim" to lesson.next,
            )
        val present = fields.filter { it.first != "actual" }.flatMap { citedSteps(it.second, sources) }
        val remaining = sources - present.toSet()
        val citeAt = listOf("finding", "why", "aim", "basedOn", "nextAim", "lookFor")
            .firstOrNull { key -> fields.any { it.first == key && it.second.isNotBlank() } }
        for ((k, text) in fields) {
            if (text.isBlank()) continue
            val content = if (k == "actual") text else markdownSteps(text, sources)
            val tail = if (k == citeAt) remaining.joinToString("") { " [#$it](#step-$it)" } else ""
            appendLine("**${label(k)}**  $content$tail\n")
        }
        appendLine(s.result.lineSequence().joinToString("\n") { "    $it" })
    }
}
