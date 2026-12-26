package rev

import androidx.compose.ui.graphics.toArgb
import java.awt.*
import java.awt.event.*
import javax.swing.*

/** Logical coordinates. At the display's top edge, tuck the label alongside the button. */
internal fun hintBounds(button: Rectangle, size: Dimension, available: Rectangle): Rectangle {
    val gap = 6
    val top = button.y - size.height - gap
    val x = when {
        top >= available.y -> button.x + (button.width - size.width) / 2
        button.centerX < available.centerX -> button.x + button.width + gap
        else -> button.x - size.width - gap
    }
    val last = available.x + available.width - size.width
    return Rectangle(x.coerceIn(available.x, maxOf(last, available.x)), maxOf(top, available.y),
        size.width, size.height)
}

/** One owner at a time. Only the button can start the delay or keep the hint alive. */
internal class ButtonHints(private val shell: Shell) {
    private val font = Font(Font.DIALOG, Font.PLAIN, 12)
    private val delay = Timer(520) { show() }.apply { isRepeats = false }
    private var owner: Any? = null
    internal val pending get() = delay.isRunning
    private var text = ""
    private var anchor = Rectangle()
    private var external: JWindow? = null
    internal var bounds: Rectangle? = null
        private set
    internal val visible get() = bounds != null || external?.isShowing == true
    private val root get() = shell.left
    private val events = AWTEventListener { e ->
        when (e) {
            is MouseEvent -> when (e.id) {
                MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_WHEEL -> hide()
                MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_ENTERED, MouseEvent.MOUSE_EXITED ->
                    if (!anchor.contains(e.locationOnScreen)) hide()
            }
            is WindowEvent -> if (e.window === shell.frame && e.id == WindowEvent.WINDOW_LOST_FOCUS) hide()
            is KeyEvent -> if (e.id == KeyEvent.KEY_PRESSED) hide()
        }
    }

    fun enter(key: Any, label: String, button: Rectangle) {
        if (shell.minimized || shell.motion.moving || shell.desk.closing || !root.isShowing) return
        if (owner === key && text == label) return
        hide()
        text = label
        owner = key
        anchor = button
        Toolkit.getDefaultToolkit().addAWTEventListener(events,
            AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_MOTION_EVENT_MASK or
                AWTEvent.WINDOW_FOCUS_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK or AWTEvent.KEY_EVENT_MASK)
        delay.restart()
    }

    fun hide(key: Any? = null) {
        if (owner == null || (key != null && key !== owner)) return
        owner = null
        delay.stop()
        Toolkit.getDefaultToolkit().removeAWTEventListener(events)
        external?.dispose()
        external = null
        val old = bounds
        bounds = null
        if (old != null) root.repaint(old)
    }

    private fun show() {
        if (owner == null || !root.isShowing || shell.minimized || shell.motion.moving) return hide()
        val metrics = root.getFontMetrics(font)
        val size = Dimension(metrics.stringWidth(text) + 20, metrics.height + 10)
        val screen = root.graphicsConfiguration
        val inset = Toolkit.getDefaultToolkit().getScreenInsets(screen)
        val origin = root.locationOnScreen
        val available = Rectangle(origin.x, screen.bounds.y + inset.top, root.width, root.height)
        val box = hintBounds(anchor, size, available)
        if (box.y >= origin.y) {
            box.translate(-origin.x, -origin.y)
            bounds = box
            root.repaint(box)
        } else {
            // Only top-row controls can need pixels outside the frame. Keep the
            // popup separated from the button and dismiss it on the first exit.
            external = JWindow(shell.frame).apply {
                type = Window.Type.POPUP
                focusableWindowState = false
                isAutoRequestFocus = false
                background = Color(0, true)
                contentPane = object : JComponent() {
                    override fun paintComponent(g: Graphics) = draw(g, Rectangle(size))
                }
                bounds = box
                isVisible = true
            }
        }
    }

    fun paint(g: Graphics) {
        val box = bounds ?: return
        if (g.hitClip(box.x, box.y, box.width, box.height)) draw(g, box)
    }

    private fun draw(g: Graphics, box: Rectangle) {
        val pen = g.create() as Graphics2D
        try {
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            pen.color = Color(shell.fg.toArgb(), true)
            pen.fillRoundRect(box.x, box.y, box.width, box.height, 13, 13)
            pen.font = font
            pen.color = Color(shell.bg.toArgb(), true)
            pen.drawString(text, box.x + 10, box.y + 5 + pen.fontMetrics.ascent)
        } finally { pen.dispose() }
    }
}
