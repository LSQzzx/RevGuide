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
fun Shell.lessonPanel() {
    val ctrl = desk.ctrl
    val f = guideFrame() ?: return
    val l = f.lesson
    val s = l.step
    val d = s.d
    val i = l.number - 1
    val pending = f.phase == "inspecting"
    if (ctrl.running) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = accent)
    if (pending) {
        Text(t(f.phase) + "  ·  " + t(d.op), color = accent, fontSize = 13.sp)
        Text(d.objective, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp)
        toolCard(s, f.symbol, true)
        Text(hint(d), color = quiet)
    } else {
        stepAnchor(
            s,
            i,
            f.target,
            f.symbol,
            if (f.target.isBlank()) null
            else {
                {
                    goto("browser")
                    desk.guide.show(f)
                }
            },
        )
    }
    if (d.op == "finish") {
        if (!pending) {
            Text(t(s.displayOp), fontWeight = FontWeight.Medium, fontSize = 16.sp)
            SelectionContainer { Text(l.conclusion, lineHeight = 24.sp) }
            TextButton({ goto("report") }) { Text(t("openReport"), color = accent) }
        }
    } else {
        val why = l.why.ifBlank { l.prior }
        if (why.isNotBlank()) {
            Text(t("whyThis"), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            SelectionContainer { Text(why, lineHeight = 24.sp) }
        }
        if (!pending) {
            val tool = remember(s, zh, f.symbol, sample) { toolDetails(s, sample, f.symbol, zh) }
            var expanded by remember(i, ctrl.session) { mutableStateOf(false) }
            Row(
                hit(Modifier.fillMaxWidth()) { expanded = !expanded }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Glyph("code", 16, quiet)
                Text(tool?.name ?: t(d.op), Modifier.weight(1f), fontSize = 13.sp, color = quiet)
                Glyph(if (expanded) "down" else "chevron", 15, quiet)
            }
            if (tool != null) {
                Text(tool.action, fontSize = 13.sp, color = quiet, lineHeight = 20.sp)
                if (expanded && tool.summary.isNotBlank())
                    Text(tool.summary, color = accent, fontSize = 12.sp)
            }
            val output = if (expanded) s.result else l.excerpt
            if (output.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(panel, RoundedCornerShape(10.dp))
                        .padding(12.dp, 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        SelectionContainer {
                            Text(
                                output,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                    copyButton(output)
                }
            }
            if (expanded && l.prior.isNotBlank() && l.prior != why) Text(l.prior, color = quiet)
            if (l.conclusion.isNotBlank()) {
                Text(t("meaning"), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                SelectionContainer { Text(l.conclusion, lineHeight = 24.sp) }
            } else if (d.op !in listOf("manual", "import"))
                Text(
                    t(if (ctrl.running) "awaitingReview" else "reviewLater"),
                    fontSize = 13.sp,
                    color = quiet,
                )
        }
    }
    if (!pending) {
        askButton(i)
        if (
            l.next.isNotBlank() &&
                (s.openCheck == null || ctrl.review == null || !desk.history.live)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph("expand", 15, quiet)
                Text(t("nextAim") + " · " + l.next, color = quiet, lineHeight = 22.sp)
            }
        }
        val links = s.refs.filter { it - 1 in ctrl.visibleIndices }
        if (links.isNotEmpty()) {
            Text(t("sourceSteps"), fontSize = 12.sp, color = quiet)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (n in links) {
                    val prior = ctrl.steps.getOrNull(n - 1) ?: continue
                    Text(
                        "#$n  " + t(prior.displayOp),
                        hit { jump(n - 1) }.background(accent.copy(.08f)).padding(9.dp, 5.dp),
                        fontSize = 12.sp,
                        color = accent,
                    )
                }
            }
        }
    }
}
