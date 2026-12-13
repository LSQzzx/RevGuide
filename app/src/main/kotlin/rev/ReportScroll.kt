package rev

import androidx.compose.foundation.lazy.LazyListState
import java.awt.AWTEvent
import java.awt.event.MouseWheelEvent
import javax.swing.JComponent
import javax.swing.JLayer
import javax.swing.SwingUtilities
import javax.swing.plaf.LayerUI

/**
 * Only watches events routed to the visible report card. In particular, no handling is installed on
 * the code browser, graph, sidebar or question panel.
 */
internal class ReportScroll : LayerUI<JComponent>() {
    var list: LazyListState? = null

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
