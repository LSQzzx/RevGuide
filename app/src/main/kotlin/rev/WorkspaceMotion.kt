package rev

import androidx.compose.ui.graphics.toArgb
import java.awt.*
import java.awt.image.BufferedImage
import javax.swing.*
import javax.swing.plaf.LayerUI
import kotlin.math.*

/** Damped step response. Dropped ticks do not change the speed or final geometry. */
internal fun springFraction(seconds: Double): Double {
    if (seconds >= .32) return 1.0
    val a = 19.0
    val b = 18.0
    return 1.0 - exp(-a * seconds) * (cos(b * seconds) + a / b * sin(b * seconds))
}

/**
 * A paint delegate, never a glass pane. Swing and lightweight Compose share a backing
 * image. Only dirty areas are updated. A motion tick presents pixels, not a new layout.
 */
internal class WorkspaceMotion(private val shell: Shell) : LayerUI<JSplitPane>() {
    private lateinit var root: JLayer<JSplitPane>
    private val ticks = Timer(16) { pulse() }
    private var start = 0L
    private var prior: BufferedImage? = null
    private var spare: BufferedImage? = null
    private val releaseSpare = Timer(1200) {
        spare?.flush()
        spare = null
    }.apply { isRepeats = false }
    private var base: BufferedImage? = null
    private var scale = 1.0
    private var from = 0
    private var to = 0
    private var leading = true
    private var presenting = false
    private var progress = 0.0
    private var origin = 0
    private var size = Dimension()
    internal var onPaint: ((Rectangle, Long) -> Unit)? = null
    internal var onFrame: ((Int) -> Unit)? = null
    val moving get() = prior != null

    fun wrap(view: JSplitPane) = JLayer(view, this).also { root = it }

    // During a wheel gesture let the moving Compose pane draw to Swing directly.
    // Never restore stale pixels across it from the native arrow animation.
    private var direct: Rectangle? = null
    private val settle = Timer(110) { finishScroll() }.apply { isRepeats = false }

    fun scroll(panel: Component) {
        if (shell.page != "browser" || moving || !panel.isShowing || base == null) return
        val area = SwingUtilities.convertRectangle(panel.parent, panel.bounds, root)
        if (direct != area) {
            finishScroll()
            direct = area
        }
        settle.restart()
    }

    private fun finishScroll() {
        settle.stop()
        val area = direct ?: return
        direct = null
        if (root.isShowing) root.paintImmediately(area)
    }

    fun cancel() {
        settle.stop()
        direct = null
        shell.hints.hide()
        ticks.stop()
        prior?.let {
            spare?.flush()
            spare = it
            releaseSpare.restart()
        }
        prior = null
        if (::root.isInitialized) root.repaint()
    }

    fun close() {
        cancel()
        releaseSpare.stop()
        spare?.flush()
        spare = null
        base?.flush()
        base = null
    }

    private fun boundary(): Int {
        val r = shell.right
        return if (leading) r.x else if (r.rightComponent.isVisible) r.x + r.rightComponent.x else root.width
    }

    fun transition(left: Boolean, change: () -> Unit) {
        finishScroll()
        if (::root.isInitialized && root.isShowing && base == null && root.size == size && !moving) {
            val snapshot = capture()
            val pen = snapshot.createGraphics()
            try {
                pen.scale(scale, scale)
                root.view.paint(pen)
            } finally { pen.dispose() }
        }
        if (!::root.isInitialized || !root.isShowing || base == null || root.size != size) {
            cancel()
            change()
            return
        }
        val reverse = moving && leading == left
        val previous = if (reverse) position() else 0
        cancel()
        leading = left
        from = boundary()
        origin = if (reverse) previous else from
        val old = base
        change()
        root.validate()
        to = boundary()
        if (from == to || size != root.size) return
        prior = old
        base = null
        progress = 0.0
        start = System.nanoTime()
        ticks.start()
        root.repaint()
    }

    private fun position() = (origin + (to - origin) * progress).roundToInt().coerceIn(0, size.width)

    private fun pulse() {
        val previous = position()
        progress = springFraction((System.nanoTime() - start) / 1e9)
        if (progress == 1.0 || size != root.size || !root.isShowing) cancel()
        else if (position() != previous) {
            val x = if (leading) 0 else shell.right.x
            val end = if (leading && shell.right.rightComponent.isVisible)
                shell.right.x + shell.right.rightComponent.x else size.width
            root.repaint(x, 0, end - x, size.height)
        }
    }

    private var pendingClear: Rectangle? = null

    // A change of route damages only the paint overlay. A normal repaint here would
    // render both the assistant and the native browser again for every wheel event.
    fun clearRoutes(bounds: Rectangle) {
        if (!::root.isInitialized || moving || bounds.isEmpty || shell.page != "browser") return
        val pending = pendingClear
        if (pending != null) {
            pending.add(bounds)
            return
        }
        pendingClear = Rectangle(bounds)
        SwingUtilities.invokeLater { pendingClear?.let(::animateRoutes) }
    }

    fun animateRoutes(bounds: Rectangle) {
        val damage = pendingClear?.union(bounds) ?: bounds
        pendingClear = null
        if (moving || base == null || !root.isShowing || damage.isEmpty || shell.page != "browser") return
        val area = SwingUtilities.convertRectangle(shell.arrows.surface, damage, root)
        direct?.let { pane ->
            if (area.intersects(pane)) area.width = pane.x - area.x
        }
        if (area.isEmpty) return
        presenting = true
        try { root.paintImmediately(area) } finally { presenting = false }
    }

    private fun drawTransition(g: Graphics2D, next: BufferedImage) {
        val old = prior ?: return
        val w = size.width
        val h = size.height
        val at = position()
        val low = min(from, to)
        val high = max(from, to)
        val small = if (from < to) old else next
        val large = if (from < to) next else old
        fun slice(image: BufferedImage, dx: Int, x: Int, end: Int, alpha: Float = 1f,
            y: Int = 0, height: Int = h, dy: Int = 0) {
            if (end <= x || alpha <= 0f) return
            val copy = g.create() as Graphics2D
            try {
                copy.clipRect(x, y + dy, end - x, height)
                if (alpha < 1f) copy.composite = AlphaComposite.SrcOver.derive(alpha)
                copy.drawImage(image, dx, dy, w, h, null)
            } finally { copy.dispose() }
        }
        // Keep trailing controls anchored to the opposite edge while the document moves.
        fun chrome(image: BufferedImage, sourceRight: Int, l: Int, r: Int) {
            val dx = r - sourceRight
            val width = r - l
            val controls = min(230, width / 2)
            slice(image, dx, r - controls, r, y = 0, height = 56)
            if (shell.page == "browser") {
                val f = shell.desk.guide.frame
                val buttons = 127 + (if (f?.target.isNullOrBlank()) 0 else 40) +
                    (if (f?.points.isNullOrEmpty()) 0 else 40)
                slice(image, dx, r - min(buttons, width / 2), r, y = 56, height = 66)
            }
            val bar = shell.bottom.bottomComponent
            if (!bar.isVisible) return
            val top = bar.y
            val srcLeft = if (leading) low else shell.right.x
            val center = (l + r) / 2
            slice(image, l - srcLeft, l, center - 84, y = top, height = bar.height)
            slice(image, center - (srcLeft + sourceRight) / 2, center - 84, center + 84,
                y = top, height = bar.height)
            slice(image, dx, center + 84, r, y = top, height = bar.height)
            // Only the track itself scales. Buttons and text never stretch.
            val y = top + bar.height / 2 + 3
            g.drawImage(image, l, y, r, h, (srcLeft * scale).roundToInt(), (y * scale).roundToInt(),
                (sourceRight * scale).roundToInt(), image.height, null)
        }
        if (leading) {
            val right = if (shell.right.rightComponent.isVisible)
                shell.right.x + shell.right.rightComponent.x else w
            val open = ((at - low).toFloat() / max(1, high - low)).coerceIn(0f, 1f)
            // Clip one centre image, never crossfade two shifted copies of the same text.
            if (at < low) slice(small, 0, right - (low - at), right)
            slice(small, at - low, at, min(right, right + at - low))
            chrome(small, right, at, right)
            slice(old, 0, right, w)
            g.color = Color(shell.nav.toArgb())
            g.fillRect(0, 0, at, h)
            // compactNav leaves space above the rail for the macOS window controls.
            // Align its action rows with navigation() before revealing the expanded text.
            val align = min(1f, open / .32f)
            val reveal = ((open - .32f) / .34f).coerceIn(0f, 1f)
            if (reveal < 1f) {
                val move = -(11 * align).roundToInt()
                val button = at - low + (12 * align).roundToInt()
                slice(small, button, max(0, button), at, 1f - reveal,
                    y = 41, height = 38, dy = -(31 * align).roundToInt())
                slice(small, move, 0, min(at, low + move), 1f - reveal,
                    y = 83, height = 113, dy = -(27 * align).roundToInt())
                slice(small, move, 0, min(at, low + move), 1f - reveal,
                    y = 196, height = h - 246, dy = -(8 * align).roundToInt())
                slice(small, move, 0, min(at, low + move), 1f - reveal, y = h - 50, height = 50)
            }
            slice(large, max(0, at - high), 0, at, reveal, y = 56, height = h - 56)
            slice(large, at - high, 0, at, reveal, height = 56)
        } else {
            slice(old, 0, 0, shell.right.x)
            slice(large, 0, shell.right.x, at)
            chrome(large, high, shell.right.x, at)
            if (at < low) {
                g.color = Color(shell.bg.toArgb())
                g.fillRect(w + at - low, 0, low - at, h)
            }
            slice(small, at - low, at, w)
        }
        onFrame?.invoke(at)
    }

    private fun capture() = base ?: (spare ?: BufferedImage((size.width * scale).roundToInt(),
        (size.height * scale).roundToInt(), BufferedImage.TYPE_INT_RGB)).also {
        base = it
        spare = null
        it.accelerationPriority = 0f
    }

    override fun paint(g: Graphics, c: JComponent) {
        val begin = if (onPaint != null) System.nanoTime() else 0L
        if (c.width <= 0 || c.height <= 0) return
        val ratio = c.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
        if (c.size != size || ratio != scale) {
            cancel()
            spare?.flush()
            spare = null
            size = c.size
            scale = ratio
            base?.flush()
            base = null
        }
        val browser = shell.page == "browser"
        if (!moving && (!browser || (!presenting && direct?.contains(g.clipBounds ?: c.bounds) == true))) {
            if (!browser) {
                base?.flush()
                base = null
            }
            super.paint(g, c)
            if (browser) shell.arrows.paintRoutes(g, c)
            shell.hints.paint(g)
            onPaint?.invoke(g.clipBounds ?: c.bounds, System.nanoTime() - begin)
            return
        }
        val fresh = base == null
        val image = capture()
        if (fresh || (!moving && !presenting)) {
            val pen = image.createGraphics()
            try {
                if (fresh && moving) pen.drawImage(prior, 0, 0, null)
                pen.scale(scale, scale)
                if (!fresh) pen.clip = g.clip
                else if (moving) {
                    // On expansion only the incoming rail is new. Reuse the wider document
                    // until the final layout is displayed, including the stationary far edge.
                    val edge = if (leading) 0 else shell.right.x
                    val end = if (leading && shell.right.rightComponent.isVisible)
                        shell.right.x + shell.right.rightComponent.x else size.width
                    when {
                        leading && to > from -> pen.clipRect(0, 0, to, size.height)
                        !leading && to < from -> pen.clipRect(to, 0, size.width - to, size.height)
                        else -> pen.clipRect(edge, 0, end - edge, size.height)
                    }
                }
                super.paint(pen, c)
            } finally { pen.dispose() }
        }
        if (moving) {
            if (fresh) {
                // Start movement on the first painted frame even when the new native layout was expensive.
                val now = System.nanoTime()
                start = now - min(28_000_000L, now - start)
                progress = springFraction((now - start) / 1e9)
            }
            drawTransition(g as Graphics2D, image)
        } else {
            val area = g.clipBounds ?: Rectangle(size)
            val endX = area.x + area.width
            val endY = area.y + area.height
            g.drawImage(image, area.x, area.y, endX, endY,
                (area.x * scale).roundToInt(), (area.y * scale).roundToInt(),
                (endX * scale).roundToInt(), (endY * scale).roundToInt(), null)
            shell.arrows.paintRoutes(g, c)
            shell.hints.paint(g)
            if (!presenting) onPaint?.invoke(g.clipBounds ?: c.bounds, System.nanoTime() - begin)
        }
    }
}
