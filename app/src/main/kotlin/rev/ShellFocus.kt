package rev

import androidx.compose.ui.awt.ComposePanel
import java.awt.Component
import java.awt.KeyboardFocusManager
import java.beans.PropertyChangeListener
import javax.swing.SwingUtilities

/** CodeBrowser normally redirects any non-docking focus back to the last provider. */
object ShellFocus {
    private fun inCompose(target: Component?): Boolean =
        target != null &&
            (target is ComposePanel ||
                SwingUtilities.getAncestorOfClass(ComposePanel::class.java, target) != null)

    /** Install before the Ghidra action dispatcher, so "G" and "I" remain text in the editor. */
    fun installKeys() {
        val keys = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        keys.addKeyEventDispatcher { event ->
            val owner = keys.focusOwner
            val layer =
                owner?.let { SwingUtilities.getAncestorOfClass(javax.swing.JLayer::class.java, it) }
                    as? javax.swing.JLayer<*>
            val report = layer?.ui as? ReportScroll
            if (report?.key(event) == true) true
            else if (!inCompose(owner)) false
            else {
                keys.redispatchEvent(owner, event)
                true
            }
        }
    }

    fun allowPanels(host: Host) {
        val keys = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val docking = host.tool.windowManager
        val property = "permanentFocusOwner"
        keys.removePropertyChangeListener(property, docking)
        val listener = PropertyChangeListener { event ->
            if (!inCompose(event.newValue as? Component)) docking.propertyChange(event)
        }
        keys.addPropertyChangeListener(property, listener)
        host.frame.addWindowListener(
            object : java.awt.event.WindowAdapter() {
                override fun windowClosed(e: java.awt.event.WindowEvent) {
                    keys.removePropertyChangeListener(property, listener)
                }
            }
        )
    }
}
