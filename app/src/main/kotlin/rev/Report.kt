package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.swing.*

private fun Shell.reportIds(): List<Int> {
    val ctrl = desk.ctrl
    return if (desk.history.live || ctrl.fullReport) ctrl.visibleIndices
    else ctrl.visibleIndices.takeWhile { it <= desk.history.index }
}

@Composable
fun Shell.reportActions() {
    val ids = reportIds()
    val ctrl = desk.ctrl
    fun output(save: Boolean) {
        val steps = ctrl.steps.take((ids.lastOrNull() ?: -1) + 1)
        val visible = ids.toSet()
        if (!save) {
            Toolkit.getDefaultToolkit()
                .systemClipboard
                .setContents(StringSelection(markdown(steps, visible)), null)
            status = t("copied")
            return
        }
        val chooser =
            JFileChooser().apply { selectedFile = File("${sample.substringAfterLast('/')}.md") }
        if (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
            val file = chooser.selectedFile
            if (
                !file.exists() ||
                    JOptionPane.showConfirmDialog(
                        frame,
                        file.name + "?",
                        t("replace"),
                        JOptionPane.YES_NO_OPTION,
                    ) == JOptionPane.YES_OPTION
            )
                desk.work {
                    file.writeText(markdown(steps, visible))
                    status = t("reportSaved") + " · " + file.name
                }
        }
    }
    // The header is its own short ComposePanel. A dropdown there is clipped to
    // its height and cannot dismiss on clicks in the separate reading surface.
    tool("copy", t("reportCopy"), enabled = ids.isNotEmpty()) { output(false) }
    Row(
        hit(Modifier.border(1.dp, line, CircleShape), radius = 19) {
                if (ids.isNotEmpty() && !desk.busy) output(true)
            }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glyph("download", 15)
        Text(t("reportExport"), fontSize = 13.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Shell.referencesFor(ids: List<Int>, source: Int) {
    val steps = desk.ctrl.steps
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (i in ids) {
            val s = steps.getOrNull(i) ?: continue
            Row(
                hit(Modifier.widthIn(max = 218.dp)) { jump(i) }
                    .background(accent.copy(.085f))
                    .padding(9.dp, 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    "#${i+1}   " + t(s.displayOp),
                    fontSize = 12.sp,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Glyph("out", 14, accent)
            }
        }
        if (source >= 0) askButton(source, true)
    }
}

@Composable
private fun Shell.stepDetails(i: Int, s: Step, steps: List<Step>, visible: Set<Int>) {
    val lesson = steps.lesson(i) ?: return
    var open by remember(i, s) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Divider(color = line)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "#${i+1}   " + stepTitle(s),
                hit(Modifier.weight(1f)) { jump(i) }.padding(vertical = 8.dp),
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            tool("bubble", t("askHere")) { desk.chat.open(i) }
        }
        val summary = lesson.conclusion.ifBlank { lesson.why }
        if (summary.isNotBlank()) reportBody(summary)
        if (
            lesson.excerpt.isNotBlank() &&
                s.d.op in listOf("decompile", "data", "listing", "navigate")
        )
            reportSnippet(s.d.args.str("symbol").ifBlank { t(s.d.op) }, lesson.excerpt)
        val cited = s.evidenceIds.map { it - 1 }.filter { it in visible }
        if (cited.isNotEmpty()) referencesFor(cited, -1)
        if (s.d.op in writes && i > 0 && !s.failure) {
            TextButton(
                {
                    val name = JOptionPane.showInputDialog(frame, t("undo"), "restore-$i")
                    if (!name.isNullOrBlank())
                        desk.work {
                            desk.history.seek(i - 1, allowBranchCheckpoint = true)
                            desk.history.fork(name)
                        }
                },
                enabled = !desk.busy,
            ) {
                Text(t("undo"), color = accent)
            }
        }
        Row(
            hit { open = !open }.padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Glyph(if (open) "down" else "chevron", 14, quiet)
            Text(t("reportSource") + " · " + s.d.op, fontSize = 13.sp, color = quiet)
        }
        if (open) {
            toolCard(s, "", false)
            if (s.result.isNotBlank()) reportSnippet(t("toolRaw"), s.result)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Shell.report(testScroll: LazyListState? = null) {
    val ctrl = desk.ctrl
    val steps = ctrl.steps.toList()
    val ids = reportIds()
    val visible = remember(ids) { ids.toSet() }
    val end =
        ids.lastOrNull {
            steps.getOrNull(it)?.let { s ->
                s.d.op == "finish" && (s.session == ctrl.session || ctrl.sessions.isEmpty())
            } == true
        }
    val report = end?.let { steps[it] }
    val parts = rememberReportParts(report?.d?.assessment.orEmpty())
    val trace = ids.filter { it != end }

    val focus = remember { FocusRequester() }
    val state =
        testScroll
            ?: remember(ctrl.session, desk.current?.id) {
                LazyListState(ctrl.reportRow, ctrl.reportOffset)
            }
    LaunchedEffect(state) {
        if (testScroll == null) {
            withFrameNanos {}
            if (page == "report") focus.requestFocus()
        }
    }
    val adapter = rememberScrollbarAdapter(state)
    LaunchedEffect(adapter) {
        if (testScroll == null) {
            snapshotFlow { Triple(adapter.contentSize, adapter.viewportSize, adapter.scrollOffset) }
                .collect { if (reportScroll.adapter === adapter) reportScroll.refresh() }
        }
    }
    DisposableEffect(state) {
        if (testScroll == null) {
            reportScroll.list = state
            reportScroll.adapter = adapter
        }
        val session = ctrl.session
        val branch = desk.current?.id
        onDispose {
            if (reportScroll.list === state) {
                reportScroll.list = null
                reportScroll.adapter = null
            }
            if (testScroll == null && session == ctrl.session && branch == desk.current?.id) {
                ctrl.reportRow = state.firstVisibleItemIndex
                ctrl.reportOffset = state.firstVisibleItemScrollOffset
            }
        }
    }
    val objective = ctrl.goal
    val title =
        report?.d?.objective?.takeIf { it.isNotBlank() && it.length <= 70 } ?: t("reportTitle")
    Column(
        Modifier.fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) {
                focus.requestFocus()
            }
            .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
                // Swing may still forward consumed wheel events into the Compose scene.
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                if (change.scrollDelta.y == 0f) return@onPointerEvent
                if (
                    (event.nativeEvent as? java.awt.event.MouseWheelEvent)?.isConsumed != true &&
                        !change.isConsumed
                )
                    state.dispatchRawDelta(change.scrollDelta.y * 10.dp.toPx())
                change.consume()
            }
    ) {
        if (!desk.history.live) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                for (full in listOf(false, true)) {
                    Text(
                        t(if (full) "reportAll" else "reportThrough"),
                        hit(active = ctrl.fullReport) { ctrl.fullReport = full }
                            .padding(11.dp, 7.dp),
                        fontSize = 13.sp,
                    )
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = state,
                contentPadding =
                    PaddingValues(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(readingGap),
            ) {
                if (objective.isNotBlank())
                    item("prompt") { ReadingWidth { questionBubble(objective) } }
                item("title") {
                    ReadingWidth {
                        Text(
                            title,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 37.sp,
                        )
                        Row(
                            Modifier.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            val completed =
                                report != null && report.openCheck == null && ctrl.state == "finish"
                            Glyph(
                                if (completed) "check" else "timeline",
                                16,
                                if (completed) positive else quiet,
                            )
                            Text(
                                t(
                                    if (completed) "finish"
                                    else if (report?.openCheck != null) "partial"
                                    else "reportProgress"
                                ),
                                fontSize = 13.sp,
                                color = if (completed) positive else quiet,
                            )
                            Text(
                                listOf(
                                        sample,
                                        desk.info.lines().getOrNull(1).orEmpty(),
                                        "${ids.size} " + t("reportSteps"),
                                    )
                                    .filter { it.isNotEmpty() }
                                    .joinToString("   ·   "),
                                color = quiet,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (ids.size <= 1 && report == null) Text(t("reportNoData"), color = quiet)
                    }
                }
                items(parts) { part -> ReadingWidth { reportPart(part) } }
                if (end != null && report != null)
                    item("links") {
                        ReadingWidth {
                            referencesFor(
                                report.evidenceIds.map { it - 1 }.filter { it in visible },
                                end,
                            )
                            if (report.openCheck != null && report.d.next.isNotBlank())
                                Text(t("nextAim") + " · " + report.d.next, color = warn)
                        }
                    }
                item("evidence") {
                    ReadingWidth {
                        reportHeading(t("reportEvidence"))
                    }
                }
                items(trace, key = { it }) { i ->
                    ReadingWidth { stepDetails(i, steps[i], steps, visible) }
                }
            }
            if (testScroll != null)
                VerticalScrollbar(
                    adapter,
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp),
                )
        }
    }
}

@Composable
private fun ReadingWidth(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 694.dp).fillMaxWidth(), content = content)
}
