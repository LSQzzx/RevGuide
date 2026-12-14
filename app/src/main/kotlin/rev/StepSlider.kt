package rev

import androidx.compose.foundation.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

/** The same coordinates drive ticks, pointer preview, hover and the release commit. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun StepSlider(
    position: Int,
    visible: List<Int>,
    enabled: Boolean,
    preview: (Int) -> Unit,
    commit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Color(0xff2866b1),
    background: Color = Color.White,
    line: Color = Color(0xffe9eaec),
    dot: Color = Color(0xffbfc2c7),
    hover: (Int?, Float) -> Unit = { _, _ -> },
    viewportOffset: Int = 0,
    viewportWidth: Int = Int.MAX_VALUE,
) {
    if (visible.isEmpty()) return
    val active = enabled && visible.size > 1
    var pointed by remember(visible) { mutableIntStateOf(-1) }
    LaunchedEffect(viewportOffset, viewportWidth) { pointed = -1 }
    var held by remember(visible, active) { mutableStateOf(false) }
    val onPreview by rememberUpdatedState(preview)
    val onCommit by rememberUpdatedState(commit)
    val onHover by rememberUpdatedState(hover)
    val last = visible.lastIndex
    val step by rememberUpdatedState(position.coerceIn(0, last))
    Canvas(
        modifier
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics {
                progressBarRangeInfo =
                    ProgressBarRangeInfo(
                        step.toFloat(),
                        0f..last.toFloat(),
                        (last - 1).coerceAtLeast(0),
                    )
                if (active)
                    setProgress { v ->
                        onCommit(visible[v.roundToInt().coerceIn(0, last)])
                        true
                    }
            }
            .onPointerEvent(PointerEventType.Exit) {
                pointed = -1
                onHover(null, 0f)
            }
            .pointerInput(visible, active) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val change = e.changes.firstOrNull() ?: continue
                        val pad = 10.dp.toPx().coerceAtMost(size.width / 2f)
                        val gap = (size.width - 2 * pad) / last.coerceAtLeast(1)
                        val i =
                            ((change.position.x - pad) / gap.coerceAtLeast(.000001f))
                                .roundToInt()
                                .coerceIn(0, last)
                        when (e.type) {
                            PointerEventType.Press ->
                                if (active && e.buttons.isPrimaryPressed) {
                                    held = true
                                    pointed = -1
                                    onHover(null, 0f)
                                    change.consume()
                                    onPreview(visible[i])
                                }
                            PointerEventType.Move,
                            PointerEventType.Enter -> {
                                if (held) {
                                    change.consume()
                                    onPreview(visible[i])
                                } else {
                                    // Clicks and drags can use the whole track. Titles belong to dots only.
                                    val center = Offset(pad + i * gap, size.height / 2f)
                                    val radius = if (i == step) 7.dp else 6.dp
                                    if ((change.position - center).getDistance() <= radius.toPx()) {
                                        pointed = i
                                        onHover(visible[i], center.x)
                                    } else {
                                        pointed = -1
                                        onHover(null, 0f)
                                    }
                                }
                            }
                            PointerEventType.Release ->
                                if (held && !e.buttons.isPrimaryPressed) {
                                    held = false
                                    change.consume()
                                    onCommit(visible[i])
                                }
                        }
                    }
                }
            }
    ) {
        val pad = 10.dp.toPx().coerceAtMost(size.width / 2f)
        val gap = (size.width - 2 * pad) / last.coerceAtLeast(1)
        val mid = size.height / 2
        fun pt(i: Int) = Offset(pad + i * gap, mid)
        drawLine(line, pt(0), Offset(size.width - pad, mid), 2.dp.toPx())
        drawLine(accent, pt(0), pt(step), 2.dp.toPx())
        val lo = if (gap > 0) (viewportOffset / gap).toInt().minus(2).coerceAtLeast(0) else 0
        val hi =
            if (viewportWidth < size.width && gap > 0)
                ((viewportOffset + viewportWidth) / gap).toInt().plus(2).coerceAtMost(last)
            else last
        for (i in lo..hi) {
            val c = pt(i)
            if (i == pointed || step == i) drawCircle(accent.copy(.14f), 12.dp.toPx(), c)
            val radius =
                when (i) {
                    step -> 7f
                    pointed -> 6f
                    else -> 4f
                }
            drawCircle(if (i <= step || i == pointed) accent else dot, radius.dp.toPx(), c)
            if (i == step) drawCircle(background, 3.dp.toPx(), c)
        }
    }
}
