package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.io.File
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
        for ((k, text) in
            listOf(
                "aim" to s.d.objective,
                "why" to lesson.why,
                "basedOn" to lesson.prior,
                "lookFor" to lesson.expect,
                "actual" to lesson.excerpt,
                "finding" to lesson.conclusion,
                "nextAim" to lesson.next,
            )) {
            if (text.isNotBlank()) appendLine("**${label(k)}**  $text\n")
        }
        if (s.refs.isNotEmpty())
            appendLine(
                s.refs.filter { it - 1 in visible }.joinToString("  ") { "[#$it](#step-$it)" } +
                    "\n"
            )
        appendLine(s.result.lineSequence().joinToString("\n") { "    $it" })
    }
}

@Composable
fun Shell.report() {
    val steps = desk.ctrl.steps.take(desk.history.index + 1)
    val ids = desk.ctrl.visibleIndices.filter { it in steps.indices }
    LazyColumn(
        Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Button(
                {
                    val chooser =
                        JFileChooser().apply {
                            selectedFile = File("${sample.substringAfterLast('/')}.md")
                        }
                    if (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
                        val file = chooser.selectedFile
                        if (
                            !file.exists() ||
                                JOptionPane.showConfirmDialog(
                                    frame,
                                    file.name + "?",
                                    t("replace"),
                                    JOptionPane.YES_NO_OPTION,
                                ) == 0
                        )
                            desk.work {
                                file.writeText(markdown(steps, ids.toSet()))
                                status = "✓ " + file.name
                            }
                    }
                },
                enabled = steps.isNotEmpty(),
            ) {
                Text(t("export"))
            }
        }
        item { card(sample, desk.info) }
        items(ids) { i ->
            val s = steps[i]
            val lesson = steps.lesson(i)!!
            Column {
                TextButton({ jump(i) }) { Text("#${i+1}  ${t(s.displayOp)}  ${s.offsetAddress} ↗") }
                if (s.d.objective.isNotBlank()) Text(s.d.objective)
                toolCard(s, "", false)
                if (lesson.why.isNotBlank()) Text(t("why") + " · " + lesson.why, color = quiet)
                if (s.openCheck != null && lesson.next.isNotBlank())
                    Text(t("nextAim") + " · " + lesson.next, color = warn)
                if (lesson.conclusion.isNotBlank()) Text(t("finding") + " · " + lesson.conclusion)
                if (s.d.op in writes && i > 0 && !s.result.startsWith("Error:")) {
                    TextButton({
                        val name = JOptionPane.showInputDialog(frame, t("undo"), "restore-$i")
                        if (!name.isNullOrBlank())
                            desk.work {
                                desk.history.seek(i - 1, allowBranchCheckpoint = true)
                                desk.history.fork(name)
                            }
                    }) {
                        Text(t("undo"))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    s.refs
                        .filter { it - 1 in ids }
                        .forEach { n -> TextButton({ jump(n - 1) }) { Text("#$n") } }
                }
                var open by remember(s) { mutableStateOf(false) }
                Text(
                    s.result,
                    Modifier.fillMaxWidth()
                        .background(panel)
                        .clickable { open = !open }
                        .padding(10.dp),
                    fontSize = 13.sp,
                    maxLines = if (open) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
