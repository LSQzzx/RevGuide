package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

// Offscreen previews have their own coordinate space and must never update the real window.
internal val LocalArrows = staticCompositionLocalOf<EvidenceOverlay?> { null }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Shell.evidenceLinks(frame: GuideFrame) {
    val overlay = LocalArrows.current
    val density = LocalDensity.current.density
    val hues = listOf("current", "supports", "revised", "pending", "cites", "report")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        frame.points.forEachIndexed { i, point ->
            key(frame, i) {
                val color = tint(hues[i % hues.size])
                val rgb = color.toArgb()
                val key = remember(frame, i, overlay, density, rgb) { Any() }
                DisposableEffect(key) { onDispose { overlay?.removePin(key) } }
                Row(
                    hit(Modifier.fillMaxWidth().drawBehind {
                        // The native layer ends at the edge of the heavyweight Compose surface.
                        if (overlay?.connected(key) != true) return@drawBehind
                        val y = 18.dp.toPx()
                        drawLine(color.copy(.8f), Offset(-19.dp.toPx(), y), Offset(0f, y), 1.35.dp.toPx())
                    }) { arrows.reveal(frame, point) }
                        .onPointerEvent(PointerEventType.Enter) { overlay?.hover(key, true) }
                        .onPointerEvent(PointerEventType.Exit) { overlay?.hover(key, false) }
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(22.dp)
                            .background(color.copy(.12f), CircleShape)
                            .border(1.dp, color.copy(.46f), CircleShape)
                            .onGloballyPositioned { coordinates ->
                                val rect = coordinates.boundsInRoot()
                                if (rect.height < 12 * density || rect.width < 12 * density)
                                    overlay?.removePin(key)
                                else
                                    overlay?.pin(
                                        key,
                                        frame,
                                        point,
                                        (rect.left / density).roundToInt(),
                                        (rect.center.y / density).roundToInt(),
                                        rgb,
                                    )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${i + 1}", fontSize = 12.sp, color = color, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (point.note.isNotBlank())
                            Text(inlineText(point.note), fontSize = 15.sp, lineHeight = 23.sp)
                        Text(
                            point.quote,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            fontSize = 13.sp,
                            lineHeight = 21.sp,
                        )
                    }
                    Glyph("out", 14, quiet)
                }
            }
        }
    }
}
