package rev

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.v2.ScrollbarAdapter
import java.awt.AWTEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseWheelEvent
import javax.swing.JComponent
import javax.swing.JLayer
import javax.swing.JScrollBar
import javax.swing.SwingUtilities
import javax.swing.plaf.LayerUI
import kotlin.math.roundToInt

/**
 * Only watches events routed to the visible report card. In particular, no handling is installed on
 * the code browser, graph, sidebar or question panel.
 */
internal class ReportScroll : LayerUI<JComponent>() {
    var list: LazyListState? = null
    private var syncing = false
    private var previous = 0
    val bar =
        JScrollBar(JScrollBar.VERTICAL).apply {
            addAdjustmentListener { e ->
                val state = list ?: return@addAdjustmentListener
                if (syncing) return@addAdjustmentListener
                val delta = e.value - previous
                previous = e.value
                if (delta != 0) state.dispatchRawDelta(delta.toFloat())
                if (!e.valueIsAdjusting) refresh()
            }
        }
    var adapter: ScrollbarAdapter? = null

    fun refresh() {
        val a = adapter ?: return
        if (bar.valueIsAdjusting) return
        val extent = a.viewportSize.roundToInt().coerceAtLeast(1)
        val max = a.contentSize.roundToInt().coerceAtLeast(extent)
        val pos = a.scrollOffset.roundToInt().coerceIn(0, max - extent)
        syncing = true
        try {
            bar.setValues(pos, extent, 0, max)
            bar.isEnabled = max > extent
            bar.unitIncrement = 20
            bar.blockIncrement = extent * 9 / 10
            previous = pos
        } finally {
            syncing = false
        }
    }

    fun key(event: KeyEvent): Boolean {
        val state = list ?: return false
        if (event.id != KeyEvent.KEY_PRESSED || event.modifiersEx != 0 || !bar.isShowing)
            return false
        val page = state.layoutInfo.viewportSize.height * .9f
        when (event.keyCode) {
            KeyEvent.VK_PAGE_DOWN -> state.dispatchRawDelta(page)
            KeyEvent.VK_PAGE_UP -> state.dispatchRawDelta(-page)
            KeyEvent.VK_HOME -> state.requestScrollToItem(0)
            KeyEvent.VK_END ->
                state.requestScrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            else -> return false
        }
        return true
    }

    override fun installUI(c: JComponent) {
        super.installUI(c)
        (c as JLayer<*>).layerEventMask = AWTEvent.MOUSE_WHEEL_EVENT_MASK
    }

    override fun uninstallUI(c: JComponent) {
        (c as JLayer<*>).layerEventMask = 0
        list = null
        super.uninstallUI(c)
    }

    override fun processMouseWheelEvent(event: MouseWheelEvent, layer: JLayer<out JComponent>) {
        if (!layer.isShowing || event.isConsumed || event.modifiersEx != 0) return
        val state = list ?: return
        if (state.layoutInfo.visibleItemsInfo.isEmpty()) return
        val unit =
            when (event.scrollType) {
                MouseWheelEvent.WHEEL_BLOCK_SCROLL -> state.layoutInfo.viewportSize.height * .9
                else ->
                    10.0 *
                        layer.graphicsConfiguration.defaultTransform.scaleY *
                        event.scrollAmount.coerceAtLeast(1)
            }
        val delta = (event.preciseWheelRotation * unit).toFloat()
        if (!delta.isFinite() || delta == 0f) return
        check(SwingUtilities.isEventDispatchThread())
        state.dispatchRawDelta(delta)
        event.consume()
    }
}
