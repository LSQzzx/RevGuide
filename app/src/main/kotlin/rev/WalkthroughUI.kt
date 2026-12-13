package rev

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

private fun Shell.hint(d: Decision) =
    d.args.str("lookFor").ifBlank {
        t(
            when (d.op) {
                "decompile" -> "lineHint"
                "data",
                "strings" -> "dataHint"
                "listing",
                "navigate" -> "listingHint"
                "functions" -> "symbolsHint"
                "references" -> "refHint"
                "calls" -> "callsHint"
                "finish" -> "summaryHint"
                in writes -> "changeHint"
                else -> "viewResult"
            }
        )
    }

private fun Shell.guideFrame(): GuideFrame? {
    val h = desk.history
    val shown = desk.guide.frame
    if (
        h.preview < 0 &&
            shown != null &&
            (shown.phase != "inspecting" ||
                desk.ctrl.running ||
                shown.lesson.number <= desk.ctrl.steps.size)
    )
        return shown
    val lesson = desk.ctrl.steps.lesson(h.index) ?: return null
    val s = lesson.step
    return GuideFrame(lesson, "result", s.offsetAddress, s.d.args.str("symbol"), panelFor(s.d.op))
}

@Composable
fun Shell.guideBar() {
    val g = desk.guide
    val f = guideFrame()
    Row(
        Modifier.fillMaxSize().background(panel).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(3.dp).height(34.dp).background(accent, RoundedCornerShape(3.dp)))
        Crossfade(f, modifier = Modifier.weight(1f)) { current ->
            if (current == null) {
                Text(t("helper"), color = quiet)
                return@Crossfade
            }
            val l = current.lesson
            val d = l.step.d
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        (if (current.phase == "inspecting") "" else "#${l.number}  ") +
                            t(l.step.displayOp),
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    )
                    Text(
                        listOf(current.view, current.symbol, current.target)
                            .filter { it.isNotBlank() }
                            .joinToString("  ·  "),
                        color = quiet,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    when {
                        l.step.failure -> l.step.result
                        l.step.openCheck != null -> l.step.openCheck!!.next.ifBlank { t("partial") }
                        l.step.d.op == "finish" -> t("summaryHint")
                        current.phase == "reviewing" ->
                            l.conclusion.ifBlank { current.lesson.review?.observation.orEmpty() }
                        current.phase == "inspecting" -> d.objective.ifBlank { hint(d) }
                        else -> hint(d)
                    },
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (f != null && f.target.isNotBlank()) tool("search", t("recenter")) { g.show(f) }
        Row(
            hit(Modifier.height(30.dp), g.follow) { g.setFollowing(!g.follow) }
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph("expand", 14, if (g.follow) accent else quiet)
            Text(t(if (g.follow) "follow" else "detached"), fontSize = 12.sp)
        }
    }
}

@Composable
private fun Shell.note(id: String, text: String, emphasis: Boolean = false) {
    if (text.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            t(id),
            fontSize = 12.sp,
            color = if (emphasis) accent else quiet,
            fontWeight = FontWeight.Medium,
        )
        SelectionContainer {
            Text(
                text,
                fontSize = if (emphasis) 15.sp else 14.sp,
                lineHeight = 21.sp,
                fontWeight = if (emphasis) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@Composable
fun Shell.lessonPanel() {
    val ctrl = desk.ctrl
    val f = guideFrame() ?: return
    val l = f.lesson
    val s = l.step
    val d = s.d
    val pending = f.phase == "inspecting"
    var taskOpen by remember(ctrl.session) { mutableStateOf(false) }
    if (ctrl.goal.isNotEmpty()) {
        Column(
            hit(Modifier.fillMaxWidth(), false) { taskOpen = !taskOpen }
                .background(panel)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("origin"), Modifier.weight(1f), color = quiet, fontSize = 12.sp)
                Glyph(if (taskOpen) "down" else "expand", 13, quiet)
            }
            Text(
                ctrl.goal,
                maxLines = if (taskOpen) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
            )
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (!pending)
            Text(
                "#${l.number}",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = accent,
            )
        Text(t(s.displayOp), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        Text(
            t(if (s.failure) "failedOp" else f.phase),
            fontSize = 12.sp,
            color = if (s.failure) warn else quiet,
        )
    }
    if (ctrl.running) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = accent)
    note("aim", d.objective, true)
    toolCard(s, f.symbol, pending)
    if (d.op != "finish") {
        note("why", l.why.ifBlank { d.observation })
        if (d.observation.isNotBlank() && d.observation != l.why && l.why.isNotBlank())
            note("basedOn", d.observation)
    }
    if (f.target.isNotEmpty()) {
        Row(
            hit(Modifier.fillMaxWidth(), false) {
                    goto("browser")
                    desk.guide.show(f)
                }
                .background(accent.copy(.09f))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Glyph("code", 16, accent)
            Text(
                listOf(f.symbol, f.target).filter { it.isNotBlank() }.joinToString("  "),
                Modifier.weight(1f),
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Glyph("expand", 15, accent)
        }
    }
    if (pending) note("lookFor", hint(d))
    else if (s.failure) note("failedOp", s.result.removePrefix("Error: "))
    else if (d.op != "finish") {
        val excerpt = l.excerpt
        if (excerpt.isNotBlank()) {
            Column(
                Modifier.fillMaxWidth().background(panel, RoundedCornerShape(9.dp)).padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(t("actual"), color = quiet, fontSize = 12.sp)
                SelectionContainer {
                    Text(
                        excerpt,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        } else Text(t("emptyResult"), color = warn)
        l.review?.let { if (it.observation != l.conclusion) note("observation", it.observation) }
        if (l.conclusion.isBlank() && s.result.isNotBlank() && d.op !in listOf("import", "manual"))
            Text(
                t(if (ctrl.running) "awaitingReview" else "reviewLater"),
                color = quiet,
                fontSize = 12.sp,
            )
    }
    if (!pending) {
        note("finding", l.conclusion, true)
        if (s.openCheck == null || !desk.history.live || ctrl.review == null)
            note("nextAim", l.next)
    }
    if (s.refs.isNotEmpty()) {
        Text(t("sourceSteps"), color = quiet, fontSize = 12.sp)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (n in s.refs.filter { it - 1 in ctrl.visibleIndices }) {
                val evidence = ctrl.steps.getOrNull(n - 1) ?: continue
                Text(
                    "#$n  " + t(evidence.displayOp) + " ↗",
                    hit { jump(n - 1) }.background(panel).padding(8.dp),
                    fontSize = 12.sp,
                    color = accent,
                )
            }
        }
    }
    if (!pending && s.result.isNotBlank() && s.result != d.assessment) {
        var open by remember(s) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(10.dp))) {
            Row(
                hit(Modifier.fillMaxWidth()) { open = !open }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph("code", 16, quiet)
                Text(
                    t("toolRaw") + " · " + d.op,
                    Modifier.padding(start = 8.dp).weight(1f),
                    fontSize = 13.sp,
                )
                Glyph(if (open) "down" else "expand", 14, quiet)
            }
            if (open)
                SelectionContainer {
                    Text(
                        s.result,
                        Modifier.padding(10.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
        }
    }
    val previous = ctrl.visibleIndices.filter { it < l.number - 1 }.takeLast(5)
    if (previous.isNotEmpty()) {
        Text(t("previousSteps"), color = quiet, fontSize = 12.sp)
        for (i in previous.reversed()) {
            val step = ctrl.steps.getOrNull(i) ?: continue
            Row(
                hit(Modifier.fillMaxWidth()) { jump(i) }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("#${i+1}", color = if (step.failure) warn else quiet, fontSize = 12.sp)
                Text(
                    step.d.objective.ifBlank { t(step.d.op) },
                    Modifier.weight(1f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Glyph("expand", 14, quiet)
            }
        }
    }
}
