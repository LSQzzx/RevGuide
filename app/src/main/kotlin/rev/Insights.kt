package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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

fun List<Step>.hypotheses() =
    withIndex().filter { it.value.hyp.isNotBlank() }.associateBy { it.value.hyp }

data class Vertex(
    val key: String,
    val title: String,
    val at: String = "",
    val phase: String = "",
    val index: Int = -1,
)

class Links : DefaultDirectedGraph<Vertex, DefaultEdge>(DefaultEdge::class.java) {
    fun link(a: Vertex, b: Vertex) {
        addVertex(a)
        addVertex(b)
        if (a != b) addEdge(a, b)
    }
}

fun evidenceGraph(steps: List<Step>, filter: String): Links {
    val graph = Links()
    steps
        .hypotheses()
        .values
        .filter { filter == "all" || it.value.phase == filter }
        .forEach { (i, s) ->
            val node = Vertex("h$i", s.hyp, s.d.at, s.phase, i)
            graph.addVertex(node)
            s.refs.forEach { n ->
                steps.getOrNull(n - 1)?.let { e ->
                    graph.link(Vertex("e$n", "#$n " + e.d.op, e.d.at, "", n - 1), node)
                }
            }
        }
    return graph
}

fun Bridge.neighbors(at: String): Links {
    val graph = Links()
    val target =
        runCatching { function(at) }.getOrNull()
            ?: p.functionManager.getFunctions(true).iterator().asSequence().firstOrNull()
            ?: return graph
    fun vertex(f: ghidra.program.model.listing.Function) =
        Vertex(f.entryPoint.toString(true), f.name, f.entryPoint.toString(true))
    val center = vertex(target)
    graph.addVertex(center)
    target.getCalledFunctions(Host.MON).forEach { graph.link(center, vertex(it)) }
    target.getCallingFunctions(Host.MON).forEach { graph.link(vertex(it), center) }
    return graph
}

fun Shell.jump(i: Int) {
    desk.work {
        desk.history.seek(i)
        Host.edt { goto("browser") }
    }
}

@Composable
fun Shell.analysisGraph() {
    val h = desk.history
    var calls by remember { mutableStateOf(true) }
    var focus by remember(h.cursor, desk.current) { mutableStateOf(location) }
    var filter by remember { mutableStateOf("all") }
    var graph by remember { mutableStateOf(Links()) }
    val n = h.index
    LaunchedEffect(focus, calls, filter, n, desk.current) {
        if (desk.current != null)
            graph =
                if (calls)
                    withContext(desk.dispatcher) {
                        runCatching { desk.bridge.neighbors(focus) }.getOrElse { Links() }
                    }
                else evidenceGraph(desk.ctrl.steps.take(n + 1), filter)
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selected by remember(graph) { mutableStateOf<Vertex?>(null) }
    Column(Modifier.fillMaxSize().background(bg).padding(14.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({
                calls = true
                focus = location
            }) {
                Text(t("calls"), color = if (calls) accent else quiet)
            }
            TextButton({ calls = false }) { Text(t("hyp"), color = if (!calls) accent else quiet) }
            if (!calls)
                listOf("all", "pending", "supported", "revised", "rejected").forEach {
                    TextButton({ filter = it }) {
                        Text(t(it), color = if (filter == it) accent else quiet)
                    }
                }
            TextButton({ scale = (scale * 1.2f).coerceAtMost(3f) }) { Text("＋") }
            TextButton({ scale = (scale / 1.2f).coerceAtLeast(.4f) }) { Text("−") }
            TextButton({
                pan = Offset.Zero
                scale = 1f
            }) {
                Text("100%")
            }
        }
        val rendered = graph
        val vertices = rendered.vertexSet().toList()
        if (vertices.isEmpty()) Text(t("noData"), color = quiet)
        val points = mutableMapOf<Vertex, Offset>()
        val counts = IntArray(3)
        vertices.forEach { v ->
            val col =
                if (calls && v == vertices.first()) 1 else if (rendered.inDegreeOf(v) > 0) 2 else 0
            points[v] = Offset(95f + col * 205f, 62f + counts[col]++ * 92f)
        }
        Box(
            Modifier.weight(1f)
                .fillMaxWidth()
                .background(panel, RoundedCornerShape(10.dp))
                .then(
                    Modifier.pointerInput(Unit) {
                        detectTransformGestures { _, delta, zoom, _ ->
                            pan += delta / density
                            scale = (scale * zoom).coerceIn(.4f, 3f)
                        }
                    }
                )
                .then(Modifier.clipToBounds())
        ) {
            Canvas(Modifier.fillMaxSize()) {
                for (e in rendered.edgeSet()) {
                    val a = (points.getValue(rendered.getEdgeSource(e)) * scale + pan) * density
                    val b = (points.getValue(rendered.getEdgeTarget(e)) * scale + pan) * density
                    drawLine(muted, a, b, 1.5.dp.toPx())
                    val mid = (a + b) * .5f
                    val vector = (b - a) / (b - a).getDistance()
                    for (k in listOf(-1, 1)) drawLine(
                        blue,
                        mid,
                        mid - vector * 10f * density +
                            Offset(vector.y, -vector.x) * k.toFloat() * 5f * density,
                        2.dp.toPx(),
                    )
                }
            }
            points.forEach { (v, point) ->
                val c = point * scale + pan
                Column(
                    Modifier.offset((c.x - 83 * scale).dp, (c.y - 33 * scale).dp)
                        .size((166 * scale).dp, (66 * scale).dp)
                        .background(bg, RoundedCornerShape(8.dp))
                        .border(
                            1.dp,
                            if (v == selected) blue
                            else if (v.phase == "") muted else phaseColor(v.phase),
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { selected = v }
                        .padding((9 * scale).dp)
                ) {
                    Text(
                        v.title,
                        fontSize = (13 * scale).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (v.phase != "") t(v.phase) else v.at,
                        color = accent,
                        fontSize = (11 * scale).sp,
                        maxLines = 1,
                    )
                }
            }
        }
        selected?.let { v ->
            Text(v.title, Modifier.padding(6.dp), maxLines = 2)
            Row {
                if (calls)
                    TextButton({
                        focus = v.at
                        pan = Offset.Zero
                    }) {
                        Text(t("expand"))
                    }
                TextButton({
                    if (v.index >= 0) jump(v.index)
                    else
                        desk.work {
                            desk.bridge.focus(v.at)
                            Host.edt { goto("browser") }
                        }
                }) {
                    Text(t("browser") + " ↗")
                }
            }
        }
    }
}

fun Shell.markdown(steps: List<Step>): String = buildString {
    fun label(id: String) = labels.getValue(id)[if (aiZh) 2 else 1]
    appendLine("# RevGuide · $sample\n\n${desk.current?.name}\n")
    appendLine("## " + label("overview") + "\n\n" + desk.info + "\n")
    appendLine("## " + label("hyp") + "\n")
    for ((title, indexed) in steps.hypotheses()) {
        appendLine("- [$title](#step-${indexed.index+1}) · " + indexed.value.phase)
    }
    for ((i, s) in steps.withIndex()) {
        appendLine("\n<a id=\"step-${i+1}\"></a>\n\n## ${i+1} · ${s.d.op} ${s.d.at}\n")
        for (k in listOf("objective", "observation", "assessment", "next")) {
            val text = s.d.args.str(k)
            if (text.isNotBlank()) appendLine("**${label(k)}**  $text\n")
        }
        if (s.refs.isNotEmpty())
            appendLine(s.refs.joinToString("  ") { "[#$it](#step-$it)" } + "\n")
        appendLine(s.result.lineSequence().joinToString("\n") { "    $it" })
    }
}

@Composable
fun Shell.report() {
    val steps = desk.ctrl.steps.take(desk.history.index + 1)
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
                                file.writeText(markdown(steps))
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
        itemsIndexed(steps) { i, s ->
            Column {
                TextButton({ jump(i) }) { Text("#${i+1}  ${s.d.op}  ${s.d.at} ↗") }
                if (s.d.assessment.isNotBlank()) Text(s.d.assessment)
                if (s.d.op in writes && i > 0 && !s.result.startsWith("Error:")) {
                    TextButton({
                        val name = JOptionPane.showInputDialog(frame, t("undo"), "restore-$i")
                        if (!name.isNullOrBlank())
                            desk.work {
                                desk.history.seek(i - 1)
                                desk.history.fork(name)
                            }
                    }) {
                        Text(t("undo"))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    s.refs.forEach { n -> TextButton({ jump(n - 1) }) { Text("#$n") } }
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
