package rev

import ghidra.program.model.address.Address
import ghidra.util.table.GhidraProgramTableModel
import ghidra.util.table.GhidraTable
import java.awt.Component
import java.awt.Container
import java.awt.Rectangle
import javax.swing.*
import javax.swing.event.TableModelListener

/** The address comes from a verified result row. View row numbers depend on filters and sorting. */
internal class TableEvidence(private val ui: Shell) {
    private class Index(val model: GhidraProgramTableModel<*>) {
        private var cursor = 0
        private val rows = mutableMapOf<Address, Int>()
        val invalidated = TableModelListener {
            cursor = 0
            rows.clear()
        }
        init { model.addTableModelListener(invalidated) }

        fun find(wanted: Address): Int? {
            if (model.isBusy) return null
            rows[wanted]?.let { return it }
            // A large program can have hundreds of thousands of strings. Yield to input.
            val end = minOf(model.rowCount, cursor + 512)
            while (cursor < end) {
                val row = cursor++
                val address = model.getAddress(row) ?: continue
                rows.putIfAbsent(address, row)
                if (address == wanted) return row
            }
            return null
        }
    }

    private val indices = mutableMapOf<EvidenceView, Index>()

    fun clear() {
        for (index in indices.values) index.model.removeTableModelListener(index.invalidated)
        indices.clear()
    }

    private fun findTable(c: Component): GhidraTable? = when (c) {
        is GhidraTable -> c
        is Container -> c.components.firstNotNullOfOrNull(::findTable)
        else -> null
    }

    fun row(point: EvidencePoint): Pair<GhidraTable, Rectangle>? {
        val host = ui.host
        val provider = host.tool.getComponentProvider(point.view.provider) ?: return null
        if (!provider.component.isShowing) return null
        val table = findTable(provider.component) ?: return null
        if (SwingUtilities.getWindowAncestor(table) !== ui.frame) return null
        val model = table.model as? GhidraProgramTableModel<*> ?: return null
        val program = host.active ?: return null
        if (program.isClosed || program !== model.program || host.manager.currentProgram !== program) return null
        val address = program.addressFactory.getAddress(point.address) ?: return null
        val index = indices[point.view]
        val current = if (index?.model === model) index else {
            index?.model?.removeTableModelListener(index.invalidated)
            Index(model).also { indices[point.view] = it }
        }
        val modelRow = current.find(address) ?: return null
        if (modelRow >= model.rowCount || model.getAddress(modelRow) != address) return null
        val row = table.convertRowIndexToView(modelRow)
        if (row !in 0 until table.rowCount || table.columnCount == 0) return null
        val box = table.getCellRect(row, 0, true)
        val view = table.visibleRect
        box.x = view.x + 3
        box.width = (view.width - 8).coerceAtLeast(1)
        return table to box
    }
}

internal val EvidenceView.isTable get() = this == EvidenceView.STRINGS || this == EvidenceView.FUNCTIONS

internal data class DockTab(val tabs: JTabbedPane, val index: Int)

internal fun Shell.hiddenTab(view: EvidenceView): DockTab? {
    val provider = host.tool.getComponentProvider(view.provider) ?: return null
    if (!provider.isVisible || provider.component.isShowing) return null
    var child: Component = provider.component
    while (true) {
        val parent = child.parent ?: return null
        if (parent is JTabbedPane && parent.isShowing && SwingUtilities.getWindowAncestor(parent) === frame) {
            val index = parent.indexOfComponent(child)
            if (index >= 0 && index != parent.selectedIndex) return DockTab(parent, index)
        }
        child = parent
    }
}
