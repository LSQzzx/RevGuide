package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.swing.*
import kotlinx.coroutines.launch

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

@Composable
private fun Shell.prose(text: String, heading: Boolean) {
    val formatted =
        remember(text, heading, accent) {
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
        }
    SelectionContainer {
        Text(
            formatted,
            fontSize = if (heading) 19.sp else 15.sp,
            lineHeight = if (heading) 30.sp else 27.sp,
            fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(top = if (heading) 12.dp else 0.dp),
        )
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
internal fun Shell.reportPart(part: ReportPart) {
    when (part) {
        is ReportPart.Paragraph -> prose(part.value, part.heading)
        is ReportPart.Snippet -> reportSnippet(part.language.ifBlank { t("toolRaw") }, part.code)
        is ReportPart.Grid -> {
            val cols = part.rows.maxOf { it.size }.coerceAtLeast(1)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = maxOf(maxWidth, cols * 105.dp)
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    part.rows.forEachIndexed { idx, values ->
                        Row(Modifier.width(width).padding(vertical = 11.dp)) {
                            for (n in 0 until cols) Box(Modifier.weight(1f).padding(end = 10.dp)) {
                                SelectionContainer {
                                    Text(
                                        values.getOrNull(n).orEmpty().removeSurrounding("`"),
                                        color = if (idx == 0) quiet else fg,
                                        fontSize = 14.sp,
                                        fontWeight =
                                            if (idx == 0) FontWeight.Medium else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                        Divider(color = line)
                    }
                }
            }
        }
    }
}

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
private fun Shell.referencesFor(ids: List<Int>, source: Int) {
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
        if (summary.isNotBlank()) prose(summary, false)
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
    val parts = remember(report) { reportParts(report?.d?.assessment.orEmpty()) }
    val trace = ids.filter { it != end }
    val scope = rememberCoroutineScope()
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
    DisposableEffect(state) {
        if (testScroll == null) reportScroll.list = state
        val session = ctrl.session
        val branch = desk.current?.id
        onDispose {
            if (reportScroll.list === state) reportScroll.list = null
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
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val distance = state.layoutInfo.viewportSize.height * .9f
                when (event.key) {
                    Key.PageDown -> state.dispatchRawDelta(distance)
                    Key.PageUp -> state.dispatchRawDelta(-distance)
                    Key.MoveHome -> scope.launch { state.scrollToItem(0) }
                    Key.MoveEnd ->
                        scope.launch {
                            state.scrollToItem(
                                (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                            )
                        }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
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
                verticalArrangement = Arrangement.spacedBy(18.dp),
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
                        Text(
                            t("reportEvidence"),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                items(trace, key = { it }) { i ->
                    ReadingWidth { stepDetails(i, steps[i], steps, visible) }
                }
            }
            VerticalScrollbar(
                rememberScrollbarAdapter(state),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ReadingWidth(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 694.dp).fillMaxWidth(), content = content)
}
