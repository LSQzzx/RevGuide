package rev

import docking.widgets.fieldpanel.FieldPanel
import docking.widgets.indexedscrollpane.IndexedScrollPane
import java.awt.*
import java.awt.event.*
import java.math.BigInteger
import javax.swing.*

/** Intercept only the two stock vertical wheel handlers of an embedded code view. */
internal class CodeScroll(private val host: Host, private val step: () -> WheelStep) {
    private val lifecycle = AWTEventListener { event ->
        val change = event as? HierarchyEvent ?: return@AWTEventListener
        val field = change.component as? FieldPanel ?: return@AWTEventListener
        if (
            change.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L &&
                field.isDisplayable
        ) {
            SwingUtilities.invokeLater {
                if (
                    field.isDisplayable &&
                        host.tool.windowManager.getComponentProvider(field)?.name in views
                ) {
                    bind(field)
                }
            }
        }
    }

    fun start() {
        check(SwingUtilities.isEventDispatchThread())
        Toolkit.getDefaultToolkit().addAWTEventListener(lifecycle, AWTEvent.HIERARCHY_EVENT_MASK)
        for (view in views) fields(view).forEach(::bind)
    }

    fun close() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(lifecycle)
    }

    fun fields(view: String): List<FieldPanel> = buildList {
        fun visit(c: Component) {
            if (c is FieldPanel) add(c) else if (c is Container) c.components.forEach(::visit)
        }
        host.tool.getComponentProvider(view)?.component?.let(::visit)
    }

    private fun bind(field: FieldPanel) {
        val viewport =
            SwingUtilities.getAncestorOfClass(JViewport::class.java, field) as? JViewport ?: return
        val motion =
            field.getClientProperty(WheelMotion::class.java) as? WheelMotion
                ?: WheelMotion().also { field.putClientProperty(WheelMotion::class.java, it) }
        fun wrap(target: Component, owner: Class<*>) {
            // 12.1.2 registers lambdas in FieldPanel and IndexedScrollPane. Leave any other
            // listener alone, including listeners installed by plugins and the look and feel.
            val stock =
                target.mouseWheelListeners.singleOrNull { it.javaClass.nestHost == owner } ?: return
            target.removeMouseWheelListener(stock)
            target.addMouseWheelListener { event ->
                val setting = step()
                if (
                    setting == WheelStep.NATIVE ||
                        event.modifiersEx != 0 ||
                        event.scrollType != MouseWheelEvent.WHEEL_UNIT_SCROLL ||
                        field.hoverHandler.isHoverShowing
                ) {
                    motion.clear()
                    stock.mouseWheelMoved(event)
                } else {
                    // Match FieldPanel's unit (including line spacing), without its 3x multiplier.
                    val unit =
                        field.layoutModel
                            .getLayout(BigInteger.ZERO)
                            ?.getScrollableUnitIncrement(0, 1) ?: 0
                    val dy = motion.pixels(event.preciseWheelRotation, unit, setting, event.`when`)
                    if (dy != 0) {
                        field.hoverHandler.stopHover()
                        field.scrollView(dy)
                    }
                    event.consume()
                }
            }
        }
        wrap(field, FieldPanel::class.java)
        wrap(viewport, IndexedScrollPane::class.java)
    }

    companion object {
        val views = listOf("Listing", "Decompiler")
    }
}
