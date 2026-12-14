package rev

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

internal val LocalArrows = staticCompositionLocalOf<EvidenceOverlay?> { null }
private val hues = listOf("current", "supports", "revised", "pending", "cites", "report")

/** Draw only the short part inside the Compose surface. Swing draws the rest of the curve. */
@Composable
internal fun EvidenceOverlay.leaders(modifier: Modifier) {
    Canvas(modifier) {
        for (tip in tips) {
            val color = Color(tip.rgb)
            val source = Offset(tip.x.dp.toPx(), tip.y.dp.toPx())
            val edge = Offset(0f, source.y)
            drawLine(color.copy(if (tip.active) .95f else .52f), edge, source, 1.dp.toPx())
            drawCircle(color, if (tip.active) 3.dp.toPx() else 2.dp.toPx(), source)
        }
    }
}

private class TextAnchor(val mention: Mention, val color: Color)

/** Track glyphs through wrapping, selection, resizing, scrolling and theme changes. */
private class TextPins(
    val anchors: List<TextAnchor>,
    val frame: GuideFrame?,
    val overlay: EvidenceOverlay?,
    val density: Float,
) {
    var layout: TextLayoutResult? = null
    var coordinates: LayoutCoordinates? = null
    fun clear() = anchors.forEach { overlay?.removePin(it) }

    fun position() {
        val view = coordinates ?: return
        val text = layout ?: return
        if (!view.isAttached || overlay == null || frame == null) return
        val clip = view.boundsInRoot()
        val lanes = mutableMapOf<Int, Int>()
        for (anchor in anchors) {
            val index = anchor.mention.point ?: continue
            val offset = anchor.mention.range.first
            val line = text.getLineForOffset(offset)
            val glyph = text.getBoundingBox(offset)
            val lane = lanes.getOrDefault(line, 0)
            lanes[line] = lane + 1
            val y = text.getLineBottom(line) - density * (2f - lane.coerceAtMost(2) * 2f)
            val start = view.localToRoot(Offset(glyph.left + density * 2f, y))
            if (!clip.contains(view.localToRoot(glyph.center))) {
                overlay.removePin(anchor)
                continue
            }
            overlay.pin(anchor, frame, frame.points[index], (start.x / density).roundToInt(),
                (start.y / density).roundToInt(), anchor.color.toArgb())
        }
    }

    fun hover(pos: Offset?) {
        val result = layout ?: return
        val offset = pos?.let { result.getOffsetForPosition(it) }
        for (anchor in anchors) {
            if (anchor.mention.point == null) continue
            val hit = offset != null && offset in anchor.mention.range &&
                result.getBoundingBox(offset).contains(pos)
            overlay?.hover(anchor, hit)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Shell.answerText(
    text: String,
    mentions: List<Mention>,
    frame: GuideFrame?,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val base = inlineText(text)
    if (mentions.isEmpty()) {
        SelectionContainer { Text(base, modifier, style = style) }
        return
    }
    val (display, spans) = remember(base, mentions) { decorateSteps(base, mentions) }
    val anchors = remember(spans, dark) {
        spans.map { m -> TextAnchor(m, m.point?.let { tint(hues[it % hues.size]) } ?: accent) }
    }
    val overlay = LocalArrows.current
    val scale = LocalDensity.current.density
    val pins = remember(anchors, frame, overlay, scale) { TextPins(anchors, frame, overlay, scale) }
    DisposableEffect(pins) { onDispose { pins.clear() } }
    val session = desk.ctrl.session
    val branch = desk.current?.id
    val rich = remember(display, anchors, frame, session, branch) {
        buildAnnotatedString {
            append(display)
            for (a in anchors) {
                val m = a.mention
                val color = a.color
                val styles = TextLinkStyles(
                    style = SpanStyle(color = color, fontWeight = FontWeight.SemiBold,
                        background = color.copy(if (m.step != null) .105f else .055f)),
                    hoveredStyle = SpanStyle(textDecoration = TextDecoration.Underline, background = color.copy(.15f)),
                )
                val tag = m.step?.let { "step-$it" } ?: "evidence-${m.point}"
                val link = LinkAnnotation.Clickable(tag, styles) {
                    if (session == desk.ctrl.session && branch == desk.current?.id) {
                        if (m.step != null && m.step - 1 in desk.ctrl.visibleIndices) jump(m.step - 1)
                        else if (m.point != null && frame != null) arrows.reveal(frame, frame.points[m.point])
                    }
                }
                addLink(link, m.range.first, m.range.last + 1)
            }
        }
    }
    SelectionContainer {
        Text(
            rich,
            modifier = modifier
                .onGloballyPositioned { pins.coordinates = it; pins.position() }
                .onPointerEvent(PointerEventType.Move) { pins.hover(it.changes.firstOrNull()?.position) }
                .onPointerEvent(PointerEventType.Exit) { pins.hover(null) },
            style = style,
            onTextLayout = { pins.layout = it; pins.position() },
        )
    }
}
