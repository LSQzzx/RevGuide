package rev

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

private data class GraphColors(
    val canvas: Color,
    val surface: Color,
    val border: Color,
    val grid: Color,
    val text: Color,
    val secondary: Color,
)

private fun Shell.graphColors() =
    if (dark)
        GraphColors(
            Color(0xff14171c),
            Color(0xff20252d),
            Color(0xff343c48),
            Color(0xff303844),
            Color(0xffd8dee8),
            Color(0xff98a6b8),
        )
    else
        GraphColors(
            Color(0xfff3f5f9),
            Color.White,
            Color(0xffe0e5ed),
            Color(0xffd5dce7),
            Color(0xff283344),
            Color(0xff657284),
        )

internal fun Shell.tint(kind: String) =
    when (kind) {
        "function",
        "hyp",
        "supports" -> if (dark) Color(0xff42d3a2) else Color(0xff098560)
        "caller",
        "action",
        "current" -> if (dark) Color(0xff73adff) else Color(0xff296cca)
        "evidenceLabel",
        "pending" -> if (dark) Color(0xffffc35b) else Color(0xffac6603)
        "callee",
        "annotation",
        "report",
        "informs" -> if (dark) Color(0xff46c9c1) else Color(0xff098577)
        "error",
        "rejected",
        "contradicts" -> Color(0xffde6177)
        "cites" -> Color(0xff4fa9bd)
        "calls",
        "revised" -> Color(0xff8b83ef)
        "supported",
        "finish",
        "recorded" -> positive
        else -> quiet
    }

private fun iconFor(kind: String) =
    when (kind) {
        "function",
        "action" -> "code"
        "caller",
        "callee" -> "branch"
        "evidenceLabel" -> "search"
        "hyp" -> "spark"
        "report",
        "annotation" -> "report"
        else -> "overview"
    }

private class Viewport(val shell: Shell, val id: String) {
    val prefs = shell.prefs

    fun read(k: String) = prefs.getProperty("$id.$k")?.toFloatOrNull()?.takeIf { it.isFinite() }

    var size by mutableStateOf(Offset.Zero)
    var scale by mutableFloatStateOf((read("z") ?: .84f).coerceIn(.2f, 2.5f))
    var pan by mutableStateOf(Offset(read("x") ?: 0f, read("y") ?: 0f))
    var selected by mutableStateOf(prefs.getProperty("$id.node", ""))
    var list by mutableStateOf(prefs.getProperty("$id.list") == "true")
    var placed by mutableStateOf(read("z") != null)
    val moves = mutableStateMapOf<String, Offset>()

    fun store() {
        prefs["$id.z"] = scale.toString()
        prefs["$id.x"] = pan.x.toString()
        prefs["$id.y"] = pan.y.toString()
        prefs["$id.node"] = selected
        prefs["$id.list"] = list.toString()
    }

    fun zoom(factor: Float, anchor: Offset = size / 2f) {
        val old = scale
        scale = (old * factor).coerceIn(.2f, 2.5f)
        pan = anchor - (anchor - pan) * (scale / old)
        placed = true
        store()
    }

    fun center(pt: Offset) {
        pan = size / 2f - pt * scale
        placed = true
        store()
    }

    fun fit(points: Collection<Offset>, initial: Boolean = false) {
        if (points.isEmpty() || size.x < 1 || size.y < 1) return
        val left = points.minOf { it.x }
        val right = points.maxOf { it.x }
        val top = points.minOf { it.y }
        val bottom = points.maxOf { it.y }
        scale =
            min((size.x - 56) / (right - left + CARD_W), (size.y - 52) / (bottom - top + CARD_H))
                .coerceIn(if (initial) .74f else .2f, 1.12f)
        center(Offset((left + right) / 2, (top + bottom) / 2))
    }

    fun move(node: String, pt: Offset) {
        moves[node] = pt
        prefs["$id.$node.x"] = pt.x.toString()
        prefs["$id.$node.y"] = pt.y.toString()
    }

    fun reset() {
        moves.clear()
        prefs
            .stringPropertyNames()
            .filter { it.startsWith("$id.") && (it.endsWith(".x") || it.endsWith(".y")) }
            .forEach { prefs.remove(it) }
    }
}

private data class Route(
    val a: Offset,
    val b: Offset,
    val c: Offset,
    val d: Offset,
    val label: String,
    val color: Color,
    val emphasized: Boolean,
) {
    fun point(t: Float): Offset {
        val u = 1f - t
        return a * (u * u * u) + b * (3f * u * u * t) + c * (3f * u * t * t) + d * (t * t * t)
    }
}

private fun curve(
    from: Offset,
    to: Offset,
    z: Float,
    label: String,
    color: Color,
    hot: Boolean,
): Route {
    val delta = to - from
    val horizontal = abs(delta.x) >= CARD_W * z
    val unit =
        if (horizontal) Offset(sign(delta.x), 0f) else Offset(0f, if (delta.y >= 0) 1f else -1f)
    val half = (if (horizontal) CARD_W else CARD_H) * z * .5f
    val bend =
        (((if (horizontal) abs(delta.x) else abs(delta.y)) * .5f) - half).coerceIn(0f, 120f * z)
    val a = from + unit * half
    val d = to - unit * half
    return Route(a, a + unit * bend, d - unit * bend, d, label, color, hot)
}

@Composable
private fun Shell.nodeCard(v: Vertex, z: Float, chosen: Boolean, modifier: Modifier) {
    val colors = graphColors()
    val accent = tint(v.kind)
    val state = tint(v.phase)
    val shape = RoundedCornerShape((11 * z).dp)
    Column(
        modifier
            .size((CARD_W * z).dp, (CARD_H * z).dp)
            .shadow((3 * z).dp, shape)
            .background(colors.surface, shape)
            .border(if (chosen) 2.dp else 1.dp, if (chosen) accent else colors.border, shape)
            .padding((12 * z).dp),
        verticalArrangement = Arrangement.spacedBy((6 * z).dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((7 * z).dp),
        ) {
            Box(
                Modifier.size((24 * z).dp)
                    .background(accent.copy(.15f), RoundedCornerShape((7 * z).dp)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(iconFor(v.kind), max(4, (15 * z).roundToInt()), accent)
            }
            Text(
                t(v.kind),
                Modifier.weight(1f),
                fontSize = (12 * z).sp,
                lineHeight = (15 * z).sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
            )
            Text(
                if (v.index >= 0) "#${v.index+1}" else v.at,
                fontSize = (10 * z).sp,
                lineHeight = (13 * z).sp,
                color = colors.secondary,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        Text(
            t(v.title),
            fontSize = (13 * z).sp,
            lineHeight = (17 * z).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium,
            color = colors.text,
        )
        Text(
            v.summary.ifBlank { v.at },
            Modifier.weight(1f),
            fontSize = (11.5 * z).sp,
            lineHeight = (15 * z).sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            color = colors.secondary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((5 * z).dp),
        ) {
            Box(Modifier.size((5 * z).dp).background(state, CircleShape))
            Text(
                t(v.phase),
                Modifier.background(state.copy(.11f), RoundedCornerShape(4.dp))
                    .padding(horizontal = (5 * z).dp),
                fontSize = (10.5 * z).sp,
                lineHeight = (15 * z).sp,
                color = state,
                maxLines = 1,
            )
            if (v.index >= 0)
                Text(
                    v.at,
                    Modifier.weight(1f),
                    fontSize = (10 * z).sp,
                    lineHeight = (13 * z).sp,
                    color = colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Shell.board(
    graph: Links,
    vertices: List<Vertex>,
    view: Viewport,
    base: Map<String, Offset>,
    keyFocus: FocusRequester,
) {
    val colors = graphColors()
    val z = view.scale
    val pan = view.pan
    val density = LocalDensity.current.density
    val points = base.mapValues { (id, pt) -> view.moves[id] ?: pt }
    val edges =
        graph.edgeSet().mapNotNull { edge ->
            val src = graph.getEdgeSource(edge)
            val dst = graph.getEdgeTarget(edge)
            val a = points[src.key] ?: return@mapNotNull null
            val b = points[dst.key] ?: return@mapNotNull null
            val link = graph.relations[edge] ?: "calls"
            curve(
                pan + a * z,
                pan + b * z,
                z,
                t(if (link == "calls") "callLink" else link),
                tint(link),
                view.selected == src.key || view.selected == dst.key,
            )
        }
    val flow =
        if (desk.ctrl.running || desk.history.replay)
            rememberInfiniteTransition()
                .animateFloat(0f, 1f, infiniteRepeatable(tween(2300, easing = LinearEasing)))
        else null
    LaunchedEffect(view.size, base) { if (!view.placed) view.fit(points.values, true) }
    Box(
        Modifier.fillMaxSize()
            .clipToBounds()
            .background(colors.canvas)
            .onSizeChanged { view.size = Offset(it.width / density, it.height / density) }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val p = event.changes.first()
                view.zoom(exp(-p.scrollDelta.y * .105f), p.position / density)
                p.consume()
            }
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(view) {
                detectTransformGestures { center, delta, scale, _ ->
                    keyFocus.requestFocus()
                    view.pan += delta / density
                    view.zoom(scale, center / density)
                }
            }
        ) {
            val spacing = (24 * z).coerceIn(14f, 32f)
            var y = ((pan.y % spacing) + spacing) % spacing
            while (y < size.height / density) {
                var x = ((pan.x % spacing) + spacing) % spacing
                while (x < size.width / density) {
                    drawCircle(colors.grid, .86f * density, Offset(x, y) * density)
                    x += spacing
                }
                y += spacing
            }
            for (route in edges) {
                val a = route.a * density
                val b = route.b * density
                val c = route.c * density
                val d = route.d * density
                val path =
                    Path().apply {
                        moveTo(a.x, a.y)
                        cubicTo(b.x, b.y, c.x, c.y, d.x, d.y)
                    }
                val weight = if (route.emphasized) 2.1f else 1.35f
                drawPath(
                    path,
                    route.color.copy(if (route.emphasized) .98f else .63f),
                    style = Stroke(weight * density * max(.7f, z)),
                )
                val vector = if ((d - c).getDistance() < .01f) d - a else d - c
                val dir = vector / vector.getDistance().coerceAtLeast(.1f)
                val side = Offset(-dir.y, dir.x)
                val s = 7 * density * max(.7f, z)
                val tail = d - dir * s
                drawPath(
                    Path().apply {
                        moveTo(d.x, d.y)
                        lineTo(tail.x + side.x * s * .55f, tail.y + side.y * s * .55f)
                        lineTo(tail.x - side.x * s * .55f, tail.y - side.y * s * .55f)
                        close()
                    },
                    route.color,
                )
                if (flow != null && route.emphasized)
                    drawCircle(route.color, 3.5f * density, route.point(flow.value) * density)
            }
        }
        val labels = mutableListOf<Offset>()
        if (z >= .45f)
            for (route in edges.sortedByDescending { it.emphasized }) {
                val p = route.point(.5f)
                if (labels.any { abs(p.x - it.x) < 67 && abs(p.y - it.y) < 21 }) continue
                labels.add(p)
                Box(
                    Modifier.offset((p.x - 45).dp, (p.y - 10).dp).width(90.dp).height(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        route.label,
                        Modifier.background(colors.surface, RoundedCornerShape(6.dp))
                            .border(1.dp, route.color.copy(.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp),
                        color = colors.text,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                    )
                }
            }
        for (v in vertices) {
            val point = points.getValue(v.key)
            val c = pan + point * z
            if (
                c.x + CARD_W * z / 2 < 0 ||
                    c.y + CARD_H * z / 2 < 0 ||
                    c.x - CARD_W * z / 2 > view.size.x ||
                    c.y - CARD_H * z / 2 > view.size.y
            )
                continue
            key(v.key) {
                nodeCard(
                    v,
                    z,
                    v.key == view.selected,
                    Modifier.offset((c.x - CARD_W * z / 2).dp, (c.y - CARD_H * z / 2).dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(v.key, view, base) {
                            detectDragGestures(
                                onDragStart = {
                                    view.selected = v.key
                                    keyFocus.requestFocus()
                                }
                            ) { change, delta ->
                                change.consume()
                                view.move(
                                    v.key,
                                    (view.moves[v.key] ?: base.getValue(v.key)) +
                                        delta / (density * view.scale),
                                )
                            }
                        }
                        .clickable {
                            view.selected = v.key
                            view.store()
                            keyFocus.requestFocus()
                        },
                )
            }
        }
    }
}

@Composable
fun Shell.analysisGraph() {
    val h = desk.history
    val ctrl = desk.ctrl
    val colors = graphColors()
    val group = "graph.${desk.current?.id}.${ctrl.session}"
    var calls by
        remember(group) { mutableStateOf(prefs.getProperty("$group.mode", "evidence") == "calls") }
    var focus by remember(group, h.cursor) { mutableStateOf(location) }
    var graph by remember(group, calls) { mutableStateOf(Links()) }
    val id = group + if (calls) ".calls" else ".proof"
    var filter by remember(id) { mutableStateOf("all") }
    var phase by remember(id) { mutableStateOf("all") }
    val view = remember(id) { Viewport(this, id) }
    val n = h.index
    LaunchedEffect(focus, calls, n, group, phase) {
        if (desk.current != null) {
            graph =
                if (calls)
                    withContext(desk.dispatcher) {
                        runCatching { desk.bridge.neighbors(focus) }.getOrElse { Links() }
                    }
                else evidenceGraph(ctrl.steps.take(n + 1), phase, ctrl.visibleIndices.toSet())
        }
    }
    val vertices =
        remember(graph, filter) {
            graph.vertexSet().filter { filter == "all" || it.kind == filter }
        }
    val base =
        remember(vertices, graph, view) {
            graph.positions(vertices).mapValues { (key, p) ->
                val x = view.read("$key.x")
                val y = view.read("$key.y")
                if (x != null && y != null) Offset(x, y) else p
            }
        }
    val selected = vertices.find { it.key == view.selected }
    LaunchedEffect(n, vertices) {
        if (!calls && (h.replay || ctrl.running)) {
            vertices
                .lastOrNull { it.index == n }
                ?.let { v ->
                    view.selected = v.key
                    view.center(view.moves[v.key] ?: base.getValue(v.key))
                }
        }
    }
    val keyFocus = remember { FocusRequester() }
    val scroll = rememberLazyListState()
    fun point(v: Vertex) = view.moves[v.key] ?: base.getValue(v.key)
    fun locate() {
        (selected ?: vertices.firstOrNull())?.let {
            view.selected = it.key
            view.center(point(it))
        }
    }
    LaunchedEffect(selected, view.list) {
        if (view.list && selected != null) scroll.animateScrollToItem(vertices.indexOf(selected))
    }
    Column(
        Modifier.fillMaxSize()
            .background(colors.canvas)
            .focusRequester(keyFocus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || vertices.isEmpty())
                    return@onPreviewKeyEvent false
                val delta =
                    when (e.key) {
                        Key.DirectionRight,
                        Key.DirectionDown -> 1
                        Key.DirectionUp,
                        Key.DirectionLeft -> -1
                        else -> return@onPreviewKeyEvent false
                    }
                val next =
                    vertices[
                        if (selected == null) 0
                        else (vertices.indexOf(selected) + delta).mod(vertices.size)]
                view.selected = next.key
                view.center(point(next))
                true
            }
            .focusable()
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(bg)
                .panelHorizontal(rememberScrollState())
                .padding(10.dp, 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(false, true).forEach { mode ->
                Text(
                    t(if (mode) "calls" else "trajectory"),
                    hit(active = calls == mode) {
                            calls = mode
                            focus = location
                            prefs["$group.mode"] = if (mode) "calls" else "evidence"
                        }
                        .padding(10.dp, 6.dp),
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
            }
            if (!calls) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    Text(
                        t(phase) + " ▾",
                        hit { menu = true }.padding(7.dp),
                        color = quiet,
                        fontSize = 12.sp,
                    )
                    DropdownMenu(menu, { menu = false }) {
                        for (p in listOf("all", "pending", "supported", "revised", "rejected")) {
                            DropdownMenuItem({
                                phase = p
                                filter = "all"
                                view.placed = false
                                menu = false
                            }) {
                                Text(t(p))
                            }
                        }
                    }
                }
            }
            if (!view.list) {
                Text("−", hit { view.zoom(1 / 1.2f) }.padding(7.dp, 4.dp), fontSize = 17.sp)
                Text(
                    "${(view.scale*100).roundToInt()}%",
                    Modifier.widthIn(min = 36.dp),
                    fontSize = 12.sp,
                )
                Text("+", hit { view.zoom(1.2f) }.padding(7.dp, 4.dp), fontSize = 17.sp)
                for (label in listOf("fit", "locate", "resetGraph")) {
                    Text(
                        t(label),
                        hit {
                                when (label) {
                                    "fit" -> view.fit(vertices.map(::point))
                                    "locate" -> locate()
                                    else -> {
                                        view.reset()
                                        val positions = graph.positions(vertices)
                                        view.moves.putAll(positions)
                                        view.fit(positions.values, true)
                                    }
                                }
                            }
                            .padding(6.dp),
                        fontSize = 12.sp,
                    )
                }
            }
            Text(
                t(if (view.list) "canvasView" else "listView"),
                hit {
                        view.list = !view.list
                        view.store()
                    }
                    .border(1.dp, line, RoundedCornerShape(7.dp))
                    .padding(9.dp, 5.dp),
                fontSize = 12.sp,
            )
        }
        Row(
            Modifier.fillMaxWidth()
                .background(bg)
                .panelHorizontal(rememberScrollState())
                .padding(10.dp, 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val kinds =
                if (calls) listOf("all", "caller", "function", "callee")
                else listOf("all", "action", "evidenceLabel", "hyp", "annotation", "report")
            for (kind in
                kinds.filter {
                    it == "all" || it == filter || graph.vertexSet().any { v -> v.kind == it }
                }) {
                val color = tint(kind)
                val active = filter == kind
                val badge = RoundedCornerShape(15.dp)
                Row(
                    hit(active = false, radius = 15) {
                            filter = kind
                            view.placed = false
                        }
                        .border(1.dp, if (active) color.copy(.45f) else line, badge)
                        .background(if (active) color.copy(.13f) else Color.Transparent, badge)
                        .padding(9.dp, 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Glyph(iconFor(kind), 13, color)
                    Text(t(kind), fontSize = 11.sp, color = if (active) fg else quiet)
                }
            }
        }
        Divider(color = colors.border)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vertices.isEmpty())
                Text(t("noLinks"), Modifier.align(Alignment.Center), color = quiet)
            else if (view.list) {
                LazyColumn(
                    Modifier.fillMaxSize().wheelPixels(scroll).padding(12.dp),
                    state = scroll,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    items(vertices, key = { it.key }) { v ->
                        val color = tint(v.kind)
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(
                                    1.dp,
                                    if (v == selected) color else colors.border,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable {
                                    view.selected = v.key
                                    view.store()
                                    keyFocus.requestFocus()
                                }
                                .padding(11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Glyph(iconFor(v.kind), 16, color)
                            Text(t(v.kind), color = color, fontSize = 12.sp)
                            Text(
                                t(v.title),
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(t(v.phase), color = tint(v.phase), fontSize = 12.sp)
                        }
                    }
                }
            } else board(graph, vertices, view, base, keyFocus)
        }
        Column(
            Modifier.fillMaxWidth().background(bg).padding(12.dp, 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (selected == null) {
                Text(
                    "${vertices.size} ${t("nodes")}   ·   " + t("graphHelp"),
                    color = quiet,
                    fontSize = 12.sp,
                    maxLines = 2,
                )
            } else {
                Text(
                    t(selected.title),
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected.summary.isNotBlank())
                    Text(
                        selected.summary,
                        color = quiet,
                        maxLines = 3,
                        fontSize = 12.sp,
                        overflow = TextOverflow.Ellipsis,
                    )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        selected.at,
                        Modifier.weight(1f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = quiet,
                        maxLines = 1,
                    )
                    if (calls && selected.phase != "external")
                        TextButton({
                            focus = selected.at
                            view.placed = false
                            view.selected = ""
                        }) {
                            Text(t("expand"))
                        }
                    TextButton(
                        {
                            if (selected.index >= 0) jump(selected.index)
                            else
                                desk.work {
                                    desk.bridge.focus(selected.at)
                                    Host.edt { goto("browser") }
                                }
                        },
                        enabled = !desk.busy && selected.phase != "external",
                    ) {
                        Text(t(if (calls) "browser" else "openStep") + " ↗")
                    }
                }
            }
        }
    }
}
