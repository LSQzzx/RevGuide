package rev

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

fun Shell.stepTitle(step: Step) =
    step.d.objective.ifBlank { t(step.displayOp) }.lineSequence().first().take(180)

@Composable
fun Shell.copyButton(value: String) {
    var copied by remember(value) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1200)
            copied = false
        }
    }
    tool(if (copied) "check" else "copy", t(if (copied) "copied" else "copyText")) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(value), null)
        copied = true
    }
}

@Composable
fun Shell.stepAnchor(
    s: Step,
    index: Int,
    address: String = s.offsetAddress,
    symbol: String = s.d.args.str("symbol"),
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val ids = desk.ctrl.visibleIndices
    val pos = ids.binarySearch(index)
    val number =
        if (pos == index)
            "${(pos+1).toString().padStart(2,'0')} / ${ids.size.toString().padStart(2,'0')}"
        else "#${index+1}"
    val base = Modifier.fillMaxWidth()
    Column(
        (if (onClick != null) hit(base, action = onClick) else base).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                inlineText(stepTitle(s)),
                Modifier.weight(1f),
                style = readingHeadingStyle,
                maxLines = if (compact) 2 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
            if (onClick != null) Glyph("out", 14, quiet)
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(number, color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            for (label in listOf(symbol, address).filter { it.isNotBlank() }.distinct()) {
                Text(
                    label,
                    color = quiet,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun Shell.askButton(index: Int, short: Boolean = false) {
    Row(
        hit(Modifier.border(1.dp, line, CircleShape), radius = 20) { desk.chat.open(index) }
            .padding(13.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Glyph("bubble", 16)
        Text(
            t(if (short) "askHere" else "askThis"),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun Shell.sideConversation(thread: QuestionThread) {
    val busy = thread.sending.isNotEmpty()
    val history = thread.history
    val turns = history.size + if (busy) 1 else 0
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, turns - 1))
    val focus = remember { FocusRequester() }
    LaunchedEffect(thread) {
        withFrameNanos {}
        focus.requestFocus()
    }
    // Keep the question visible when a long reply replaces the pending indicator.
    LaunchedEffect(history.size, busy) {
        if (turns > 0) scroll.scrollToItem(turns - 1)
    }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(14.dp))
        Box(Modifier.padding(start = 4.dp, end = 12.dp)) {
            stepAnchor(thread.step, thread.index, compact = true)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph("pin", 15, quiet)
            Text(t("sideScope"), fontSize = 12.sp, lineHeight = 18.sp, color = quiet)
        }
        sidebarReader(Modifier.weight(1f), scroll, maxOf(1, turns)) { index ->
            if (turns == 0 && thread.loaded) {
                reportHeading(t("sideTitle"))
                reportBody(t("sideIntro"))
                listOf("sideWhy", "sideProof", "sideExplain").forEach { id ->
                    Row(
                        hit(Modifier.fillMaxWidth()) {
                                thread.draft = t(id)
                                focus.requestFocus()
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Glyph("sessions", 16, quiet)
                        Text(t(id), Modifier.weight(1f), fontSize = 15.sp, lineHeight = 27.sp)
                        Glyph("out", 15, quiet)
                    }
                }
            } else if (index < history.size) {
                val turn = history[index]
                questionBubble(turn.question)
                val steps = thread.step.refs.filter { it - 1 in desk.ctrl.visibleIndices }.toSet()
                val frame = desk.guide.frame?.takeIf {
                    page == "browser" && showArrows && desk.chat.pinned === thread &&
                        it.lesson.number == thread.index + 1 && it.lesson.step == thread.step
                }
                reportBody(turn.answer, steps, frame, preserveNotes = false)
                copyButton(turn.answer)
            } else if (busy) {
                questionBubble(thread.sending)
                Text(t("sideSending"), color = quiet)
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = accent)
            }
            if (index == maxOf(0, turns - 1) && thread.error.isNotBlank()) Text(thread.error, color = warn)
        }
        TextButton({ desk.chat.back() }) { Text(t("sideBack"), color = accent) }
        Column(
            Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(18.dp)).padding(12.dp)
        ) {
            BasicTextField(
                thread.draft,
                { thread.draft = it },
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 43.dp)
                        .focusRequester(focus)
                        .onPreviewKeyEvent {
                            if (
                                it.type == KeyEventType.KeyDown &&
                                    it.key == Key.Enter &&
                                    !it.isShiftPressed &&
                                    !it.isAltPressed
                            ) {
                                desk.chat.send()
                                true
                            } else false
                        },
                readOnly = busy,
                maxLines = 6,
                textStyle = TextStyle(color = fg, fontSize = 14.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(fg),
                decorationBox = { inner ->
                    Box {
                        if (thread.draft.isEmpty())
                            Text(
                                t(if (thread.history.isEmpty()) "sidePrompt" else "sideAgain"),
                                color = quiet,
                            )
                        inner()
                    }
                },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("sideStep") +
                        " " +
                        (thread.index + 1) +
                        "  ·  " +
                        desk.ctrl.profile["model"].ifBlank { t("connect") },
                    Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (busy) tool("stop") { thread.job?.cancel() }
                else
                    IconButton(
                        { desk.chat.send() },
                        enabled = thread.loaded && thread.draft.isNotBlank(),
                        modifier =
                            Modifier.size(33.dp)
                                .background(
                                    if (thread.draft.isBlank()) selected else fg,
                                    CircleShape,
                                ),
                    ) {
                        Glyph("run", 18, if (thread.draft.isBlank()) quiet else bg)
                    }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
