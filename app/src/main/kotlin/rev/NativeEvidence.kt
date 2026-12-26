package rev

import docking.widgets.fieldpanel.FieldPanel
import docking.widgets.fieldpanel.support.AnchoredLayout
import ghidra.app.decompiler.component.ClangTextField
import ghidra.app.decompiler.component.DecompilerPanel
import ghidra.app.services.CodeViewerService
import ghidra.program.model.address.Address
import java.awt.Rectangle
import java.math.BigInteger
import javax.swing.SwingUtilities

internal data class NativeTarget(
    val panel: FieldPanel,
    val index: BigInteger,
    val fragment: String = "",
)

/** Resolve against the open view on the EDT. Never decompile or change the selection to measure it. */
internal class NativeEvidence(private val ui: Shell) {
    private var source: Any? = null
    private var step: GuideFrame? = null
    private var indices = emptyMap<EvidencePoint, CodeCitation>()

    fun clear() {
        source = null
        step = null
        indices = emptyMap()
    }

    fun locate(frame: GuideFrame, point: EvidencePoint): NativeTarget? {
        val host = ui.host
        val program = host.active ?: return null
        if (program.isClosed || host.manager.currentProgram !== program) return null
        if (point.view.isTable) return null
        if (point.address.isNotEmpty()) {
            val listing = host.tool.getService(CodeViewerService::class.java)?.listingPanel ?: return null
            if (listing.program !== program || !listing.fieldPanel.isShowing) return null
            val address = program.addressFactory.getAddress(point.address) ?: return null
            val row = listing.addressIndexMap.getIndex(address) ?: return null
            return NativeTarget(listing.fieldPanel, row)
        }
        val field = ui.codeScroll.fields("Decompiler").firstOrNull { it.isShowing } ?: return null
        val panel = SwingUtilities.getAncestorOfClass(DecompilerPanel::class.java, field)
            as? DecompilerPanel ?: return null
        val data = panel.controller.decompileData ?: return null
        val function = data.function ?: return null
        val at = program.addressFactory.getAddress(point.function.ifBlank { frame.lesson.step.d.at }.removePrefix("0x")) ?: return null
        if (data.program !== program || !function.body.contains(at)) return null
        if (source !== data || step !== frame) {
            // Native wrapping can change the pixel rectangles without changing line indices.
            val fields = panel.fields
            val code = frame.points.filter { it.view == EvidenceView.CODE }
            val wanted = code.map { it.line }.toSet()
            val matches = mutableMapOf<String, Int>()
            val byAddress = frame.codeAddresses.mapValues { (_, value) ->
                program.addressFactory.getAddress(value)?.takeIf { function.body.contains(it) }
            }
            val anchors = byAddress.values.filterNotNull().toSet()
            val rows = mutableMapOf<Address, MutableList<Int>>()
            for ((i, textField) in fields.withIndex()) {
                val text = textField.text.trim()
                if (text in wanted) matches[text] = if (text in matches) -1 else i
                if (anchors.isEmpty() || text.isEmpty() || textField !is ClangTextField) continue
                val line = textField.firstToken?.lineParent ?: continue
                for (token in line.allTokens) {
                    val address = token.minAddress ?: continue
                    if (address !in anchors) continue
                    val hits = rows.getOrPut(address) { mutableListOf() }
                    if (hits.lastOrNull() != i) hits.add(i)
                }
            }
            indices = code.mapNotNull { item ->
                val candidates = rows[byAddress[item]].orEmpty()
                val match = resolveCitation(item, matches[item.line], candidates) { fields[it].text.trim() }
                match?.let { item to it }
            }.toMap()
            step = frame
            source = data
        }
        val match = indices[point] ?: return null
        return NativeTarget(field, match.index.toBigInteger(), match.fragment)
    }
}

internal fun NativeTarget.box(layout: AnchoredLayout): Rectangle? {
    // Listing layouts can include comments, spacers and function headers. Prefer the instruction.
    var row: Rectangle? = null
    for (n in 0 until layout.numFields) {
        val field = layout.getField(n)
        if (field.text.isBlank()) continue
        if (fragment.isNotBlank()) {
            val start = field.text.indexOf(fragment)
            if (start < 0) continue
            val a = field.textOffsetToScreenLocation(start)
            val b = field.textOffsetToScreenLocation(start + fragment.length - 1)
            val first = layout.getCursorRect(n, a.row(), a.col())
            val last = layout.getCursorRect(n, b.row(), b.col())
            val box = first.union(last)
            if (a.row() != b.row()) {
                box.x = field.startX
                box.width = layout.getFieldBounds(n).width
            } else {
                box.width = (field.getX(b.row(), b.col() + 1) - first.x).coerceAtLeast(box.width)
            }
            return box
        }
        val type = (field as? ghidra.app.util.viewer.field.ListingField)?.fieldFactory?.fieldName
        if (type !in setOf("Address", "Mnemonic", "Operands", "Bytes")) continue
        val first = layout.getCursorRect(n, 0, 0)
        val last = layout.getCursorRect(n, 0, (field.getNumCols(0) - 1).coerceAtLeast(0))
        val rect = first.union(last)
        row = row?.union(rect) ?: rect
    }
    return row
}
