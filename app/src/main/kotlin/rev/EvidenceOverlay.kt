package rev

import androidx.compose.runtime.mutableStateOf
import java.awt.*
import java.awt.geom.*
import javax.swing.*
import javax.swing.plaf.LayerUI
import kotlin.math.*

private data class Pin(
    val frame: GuideFrame, val point: EvidencePoint, val from: Point, val color: Color,
)

internal data class Tip(val x: Int, val y: Int, val rgb: Int, val active: Boolean)

internal data class EvidenceRoute(
    val from: Point,
    val end: Point,
    val box: Rectangle?,
    val color: Color,
    val active: Boolean,
    val direction: Int = 0,
)

/**
 * Paint inside the Swing browser only. A frame-wide transparent component still masks
 * the heavyweight Compose canvases in AWT, even when contains() always returns false.
 */
internal class EvidenceOverlay(private val shell: Shell) : LayerUI<JComponent>() {
    internal lateinit var surface: JLayer<JComponent>
        private set
    private val native = NativeEvidence(shell)
    private val pins = linkedMapOf<Any, Pin>()
    private var hovered: Any? = null
    internal var routes = emptyList<EvidenceRoute>()
        private set
    private val renderedTips = mutableStateOf(emptyList<Tip>())
    internal val tips get() = renderedTips.value
    private val refresh = Timer(40) { updateRoutes() }

    fun wrap(view: JComponent): JLayer<JComponent> =
        JLayer(view, this).also { surface = it }

    fun close() {
        refresh.stop()
        pins.clear()
        native.clear()
        routes = emptyList()
        renderedTips.value = emptyList()
    }

    fun pin(key: Any, frame: GuideFrame, point: EvidencePoint, x: Int, y: Int, color: Int) {
        if (shell.desk.closing) return
        pins[key] = Pin(frame, point, Point(x, y), Color(color))
        if (!refresh.isRunning) refresh.start()
    }

    fun removePin(key: Any) {
        pins.remove(key)
        if (hovered === key) hovered = null
        if (pins.isEmpty()) {
            refresh.stop()
            native.clear()
            renderedTips.value = emptyList()
            routes = emptyList()
            surface.repaint()
        }
    }

    fun hover(key: Any, active: Boolean) {
        if (active || hovered === key) hovered = if (active) key else null
    }

    fun reveal(frame: GuideFrame, point: EvidencePoint) {
        if (frame != shell.desk.guide.frame) return
        val target = native.locate(frame, point)
        if (point.address.isEmpty() && target != null) {
            target.panel.showIndex(target.index, target.panel.visibleRect.height / 3)
            return
        }
        val address = point.address.ifEmpty { shell.desk.bridge.lineAddress(frame.lesson.step.d.at, point.line) }
        if (!address.isNullOrBlank()) {
            runCatching {
                shell.desk.bridge.focus(address, 1, point.line,
                    if (point.address.isEmpty()) "Decompiler" else "Listing")
            }.onFailure { shell.status = it.message.orEmpty() }
        } else shell.desk.guide.show(frame)
    }

    private fun route(pin: Pin, active: Boolean): EvidenceRoute? {
        if (shell.desk.guide.frame != pin.frame) return null
        val target = native.locate(pin.frame, pin.point) ?: return null
        val panel = target.panel
        if (SwingUtilities.getWindowAncestor(panel) !== shell.frame) return null
        val view = SwingUtilities.convertRectangle(panel, panel.visibleRect, surface)
        if (view.width < 36 || view.height < 24) return null
        val from = SwingUtilities.convertPoint(shell.right.rightComponent, 0, pin.from.y, surface)
        val rows = panel.visibleLayouts
        if (rows.isEmpty()) return null
        val row = rows.firstOrNull { it.index == target.index }
        if (row != null) {
            val bounds = target.box(row) ?: return null
            val rect = SwingUtilities.convertRectangle(panel, bounds, surface)
            rect.grow(4, 1)
            val visible = rect.intersection(view)
            if (visible.width > 2 && visible.height > 3) {
                val end = Point(visible.x + visible.width + 2, visible.centerY.toInt())
                return EvidenceRoute(from, end, visible, pin.color, active)
            }
            if (rect.centerY in view.minY..view.maxY) {
                val x = if (rect.centerX < view.centerX) view.x + 6 else view.x + view.width - 6
                return EvidenceRoute(from, Point(x, rect.centerY.toInt()), null, pin.color, active)
            }
        }
        // Leave a directional stub at the *native* viewport edge, not on unrelated visible code.
        val up = target.index <= rows.first().index
        val end = Point(view.x + view.width - 22, if (up) view.y + 6 else view.y + view.height - 6)
        return EvidenceRoute(from, end, null, pin.color, active, if (up) -1 else 1)
    }

    internal fun updateRoutes() {
        check(SwingUtilities.isEventDispatchThread())
        if (!::surface.isInitialized || shell.desk.closing) return
        val connected = mutableListOf<Tip>()
        val lanes = mutableMapOf<Int, Int>()
        val next =
            if (shell.page != "browser" || !shell.agentOpen || !shell.showArrows ||
                shell.desk.history.preview >= 0 || !surface.isShowing) emptyList()
            else pins.entries.sortedBy { it.value.from.y }.mapNotNull { (key, pin) ->
                val path = route(pin, hovered === key) ?: return@mapNotNull null
                connected.add(Tip(pin.from.x, pin.from.y, pin.color.rgb, hovered === key))
                // Stagger tips along the edge when several rows are beyond the same viewport.
                if (path.direction != 0) {
                    val lane = lanes.getOrDefault(path.direction, 0)
                    lanes[path.direction] = lane + 1
                    path.end.x -= 15 * (lane % 10)
                }
                path
            }.sortedBy { it.active }
        renderedTips.value = connected
        if (next != routes) {
            routes = next
            surface.repaint()
        } else if (hovered != null) {
            next.firstOrNull { it.active }?.let {
                surface.repaint(min(it.from.x, it.end.x) - 6, min(it.from.y, it.end.y) - 56,
                    abs(it.from.x - it.end.x) + 12, abs(it.from.y - it.end.y) + 112)
            }
        }
    }

    override fun paint(g: Graphics, c: JComponent) {
        super.paint(g, c)
        if (routes.isEmpty()) return
        val pen = g.create() as Graphics2D
        try {
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val focus = routes.any { it.active }
            for (r in routes) {
                val strength = if (r.active) 1f else if (focus) .23f else .83f
                val width = if (r.active) 2.1f else 1.35f
                val x = r.from.x.toDouble()
                val y = r.from.y.toDouble()
                val u = r.end.x.toDouble()
                val v = r.end.y.toDouble()
                val dx = (x - u).coerceAtLeast(1.0)
                val c = if (r.direction == 0) u + dx * .55 else u
                val d = v - r.direction * min(48.0, abs(v - y) * .45 + 10)
                val path = CubicCurve2D.Double(x, y, x - dx * .38, y, c, d, u, v)
                pen.composite = AlphaComposite.SrcOver.derive(strength)
                pen.color = r.color
                pen.stroke = if (r.box == null)
                    BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, floatArrayOf(4f, 4f), 0f)
                else BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                pen.draw(path)
                if (r.active) {
                    val t = System.nanoTime().mod(1_600_000_000L) / 1_600_000_000.0
                    val s = 1 - t
                    fun along(a: Double, b: Double, c: Double, d: Double) =
                        s*s*s*a + 3*s*s*t*b + 3*s*t*t*c + t*t*t*d
                    val px = along(x, path.ctrlX1, c, u)
                    val py = along(y, y, d, v)
                    pen.fill(Ellipse2D.Double(px - 3, py - 3, 6.0, 6.0))
                }
                val arrow = Path2D.Double().apply {
                    moveTo(0.0, 0.0)
                    lineTo(-8.0, 4.2)
                    lineTo(-8.0, -4.2)
                    closePath()
                }
                val transform = AffineTransform.getTranslateInstance(u, v)
                transform.rotate(atan2(v - d, u - c))
                pen.fill(transform.createTransformedShape(arrow))
                val b = r.box ?: continue
                pen.drawRoundRect(b.x, b.y, b.width, b.height, 8, 8)
                pen.composite = AlphaComposite.SrcOver.derive(strength * .11f)
                pen.fillRoundRect(b.x, b.y, b.width, b.height, 8, 8)
            }
        } finally {
            pen.dispose()
        }
    }
}
