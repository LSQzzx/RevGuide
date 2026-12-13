package rev

import androidx.compose.ui.geometry.Offset
import ghidra.program.model.listing.Function
import org.jgrapht.graph.DefaultDirectedGraph
import org.jgrapht.graph.DefaultEdge

data class Vertex(
    val key: String,
    val title: String,
    val at: String = "",
    val phase: String = "",
    val index: Int = -1,
    val kind: String = "function",
    val summary: String = "",
    val rank: Int = 1,
)

class Links : DefaultDirectedGraph<Vertex, DefaultEdge>(DefaultEdge::class.java) {
    val relations = mutableMapOf<DefaultEdge, String>()

    fun link(a: Vertex, b: Vertex, relation: String = "calls") {
        addVertex(a)
        addVertex(b)
        if (a != b) addEdge(a, b)?.let { relations[it] = relation }
    }
}

fun evidenceGraph(
    steps: List<Step>,
    filter: String,
    visible: Set<Int> = steps.indices.toSet(),
): Links {
    val graph = Links()
    val facts = mutableMapOf<Int, Vertex>()
    fun fact(i: Int): Vertex =
        facts.getOrPut(i) {
            val s = steps[i]
            val lesson = steps.lesson(i)!!
            Vertex(
                "e$i",
                s.d.objective.ifBlank { s.d.op },
                s.offsetAddress,
                if (s.failure) "error" else if (s.result.isBlank()) "pending" else "recorded",
                i,
                "evidenceLabel",
                lesson.excerpt.ifBlank { s.result.take(150) },
                0,
            )
        }
    val latest = steps.hypotheses(visible)
    val priorByName =
        steps
            .withIndex()
            .filter { it.index in visible && it.value.hyp.isNotBlank() }
            .groupBy { it.value.hyp }
    val concepts = mutableMapOf<Int, Vertex>()
    for ((title, indexed) in latest) {
        val i = indexed.index
        val s = indexed.value
        if (filter != "all" && s.phase != filter) continue
        val node =
            Vertex(
                "h$i",
                title,
                s.offsetAddress,
                s.phase,
                i,
                "hyp",
                s.d.assessment.ifBlank { s.d.observation },
            )
        concepts[i] = node
        graph.addVertex(node)
        for ((eventIndex, event) in priorByName[title].orEmpty().asReversed()) for (ref in
            event.refs) {
            val j = ref - 1
            if (j !in visible || j !in 0 until eventIndex) continue
            val e = fact(j)
            graph.link(
                e,
                node,
                when {
                    e.phase != "recorded" -> "cites"
                    event.phase == "rejected" -> "contradicts"
                    event.phase == "supported" -> "supports"
                    else -> "cites"
                },
            )
        }
    }
    if (filter == "all") {
        for (i in steps.indices) {
            if (i !in visible) continue
            val s = steps[i]
            if (s.d.op in writes || s.d.op == "finish") {
                val out =
                    Vertex(
                        "o$i",
                        s.d.objective.ifBlank { s.d.op },
                        s.offsetAddress,
                        if (s.failure) "error"
                        else if (s.openCheck != null) "pending" else "finish",
                        i,
                        if (s.d.op == "finish") "report" else "annotation",
                        s.d.assessment.ifBlank { s.result.take(160) },
                        2,
                    )
                graph.addVertex(out)
                for (ref in s.refs) {
                    val j = ref - 1
                    if (j !in visible || j !in 0 until i) continue
                    val prior = concepts[j] ?: fact(j)
                    graph.link(prior, out, if (prior.kind == "hyp") "informs" else "cites")
                }
            }
        }
        // Keep steps without a hypothesis reachable even when other steps already have one.
        for (i in steps.indices) {
            if (
                i !in visible ||
                    steps[i].d.op == "finish" ||
                    steps[i].d.op in writes ||
                    i in facts ||
                    i in concepts
            )
                continue
            val s = steps[i]
            val target =
                Vertex(
                    "a$i",
                    s.d.objective.ifBlank { s.d.op },
                    s.offsetAddress,
                    if (s.failure) "error" else "recorded",
                    i,
                    "action",
                    s.d.args.str("why").ifBlank { s.d.assessment },
                    1,
                )
            graph.addVertex(target)
            for (n in s.refs) if (n - 1 in visible && n - 1 in 0 until i)
                graph.link(fact(n - 1), target, "cites")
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
    fun vertex(f: Function, rank: Int) =
        Vertex(
            f.entryPoint.toString(true),
            f.name,
            f.entryPoint.toString(true),
            if (f.isExternal) "external" else if (rank == 1) "current" else "function",
            kind = listOf("caller", "function", "callee")[rank],
            summary = f.getPrototypeString(false, false),
            rank = rank,
        )
    val center = vertex(target, 1)
    graph.addVertex(center)
    val seen = mutableMapOf(target.id to center)
    target
        .getCalledFunctions(Host.MON)
        .sortedBy { it.entryPoint }
        .forEach { graph.link(center, seen.getOrPut(it.id) { vertex(it, 2) }) }
    target
        .getCallingFunctions(Host.MON)
        .sortedBy { it.entryPoint }
        .forEach { graph.link(seen.getOrPut(it.id) { vertex(it, 0) }, center) }
    return graph
}

const val CARD_W = 280f
const val CARD_H = 160f

/** Left-to-right ranks, with connected neighbors grouped to reduce edge crossings. */
fun Links.positions(vertices: List<Vertex>): Map<String, Offset> {
    val map = mutableMapOf<String, Offset>()
    val cols = vertices.groupBy { it.rank }.toSortedMap()
    for ((column, group) in cols.values.withIndex()) {
        val ordered =
            group.sortedBy { v ->
                incomingEdgesOf(v)
                    .mapNotNull { map[getEdgeSource(it).key]?.y?.toDouble() }
                    .average()
                    .takeIf { it.isFinite() } ?: 0.0
            }
        ordered.forEachIndexed { i, v ->
            map[v.key] =
                Offset(column * (CARD_W + 116), (i - (ordered.size - 1) * .5f) * (CARD_H + 44))
        }
    }
    return map
}
