package rev

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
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
    onClick: (() -> Unit)? = null,
) {
    val ids = desk.ctrl.visibleIndices
    val pos = ids.indexOf(index)
    val number =
        if (pos == index)
            "${(pos+1).toString().padStart(2,'0')} / ${ids.size.toString().padStart(2,'0')}"
        else "#${index+1}"
    val details =
        listOf(symbol, address).filter { it.isNotBlank() }.distinct().joinToString("  ·  ")
    val base = Modifier.fillMaxWidth().background(panel, RoundedCornerShape(12.dp))
    Column(
        (if (onClick != null) hit(base, action = onClick) else base).padding(13.dp, 11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(number, color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            Text(
                stepTitle(s),
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClick != null) Glyph("out", 14, quiet)
        }
        if (details.isNotBlank())
            Text(
                details,
                color = quiet,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
fun Shell.questionBubble(body: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        SelectionContainer(
            Modifier.widthIn(max = 520.dp)
                .background(panel, RoundedCornerShape(18.dp))
                .padding(16.dp, 11.dp)
        ) {
            Text(body, fontSize = 15.sp, lineHeight = 24.sp)
        }
    }
}

@Composable
fun Shell.sideConversation(thread: QuestionThread) {
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(thread) {
        withFrameNanos {}
        focus.requestFocus()
    }
    val busy = thread.sending.isNotEmpty()
    LaunchedEffect(thread.history.size, busy) {
        withFrameNanos {}
        if (thread.history.isNotEmpty() || busy) scroll.scrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 5.dp)) {
        Spacer(Modifier.height(18.dp))
        stepAnchor(thread.step, thread.index)
        Row(
            Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph("pin", 15, quiet)
            Text(t("sideScope"), fontSize = 12.sp, lineHeight = 18.sp, color = quiet)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (thread.history.isEmpty() && !busy && thread.loaded) {
                Text(t("sideTitle"), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(t("sideIntro"), color = quiet, lineHeight = 23.sp)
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
                        Text(t(id), Modifier.weight(1f))
                        Glyph("out", 15, quiet)
                    }
                }
            }
            for (turn in thread.history) {
                questionBubble(turn.question)
                remember(turn.answer) { reportParts(turn.answer) }
                    .forEach { part -> reportPart(part) }
                copyButton(turn.answer)
            }
            if (busy) {
                questionBubble(thread.sending)
                Text(t("sideSending"), color = quiet)
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = accent)
            }
            if (thread.error.isNotBlank()) Text(thread.error, color = warn)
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
