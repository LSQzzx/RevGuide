package rev

import androidx.compose.ui.awt.ComposePanel
import java.awt.Component
import java.awt.Container
import java.math.BigInteger
import javax.swing.SwingUtilities
import kotlinx.serialization.json.*

/** Isolated demo only. Resolve live pixels, never infer positions from fixture line numbers. */
internal fun Shell.checkEvidenceArrows(capture: (String) -> Unit) {
    val guide = desk.guide
    val original = checkNotNull(guide.frame)
    val start = location
    val cursor = desk.history.index
    fun awaitRoutes(label: String, condition: (List<EvidenceRoute>) -> Boolean) {
        val deadline = System.nanoTime() + 8_000_000_000L
        while (!Host.edt {
            arrows.updateRoutes()
            condition(arrows.routes)
        }) {
            check(System.nanoTime() < deadline) { "$label: ${Host.edt { arrows.routes }}" }
            Thread.sleep(30)
        }
    }
    check(original.points.size == 3)
    awaitRoutes("decompiler") { it.size == 3 && it.any { route -> route.box != null } }
    Host.edt {
        val primary = original.points.first()
        check(original.codeAddresses[primary] == original.target)
        val native = NativeEvidence(this)
        val expected = checkNotNull(native.locate(original, primary))
        // Force address-based resolution without relying on an exact match in another row.
        val missing = primary.copy(line = primary.line.replace("!=", "=="))
        val changed = original.copy(points = listOf(missing), codeAddresses = mapOf(missing to original.target))
        check(native.locate(changed, missing) == null)
        check(native.locate(original, primary) == expected)
    }
    println("CODE CITATION ADDRESS OK")
    measureMotion()
    checkButtonHints()
    capture("Arrows")
    val field = Host.edt { codeScroll.fields("Decompiler").first { it.isShowing } }
    val position = Host.edt { field.viewerPosition }
    val saved = Host.edt { field.bounds }
    try {
        Host.edt {
            check(arrows.routes.map { it.from }.distinct().size == 3)
            checkArrowSurface()
            val box = arrows.routes.firstNotNullOf { it.box }
            val layer = arrows.surface
            val c = SwingUtilities.getDeepestComponentAt(layer, box.x + 1, box.y + 1)
            check(SwingUtilities.isDescendingFrom(c, field))
            field.setSize(field.width, 80)
            field.showIndex(BigInteger.ZERO, 0)
        }
        awaitRoutes("clipped") { it.size == 3 && it.any { r -> r.direction == 1 && r.box == null } }
        Host.edt {
            val tips = arrows.routes.filter { it.direction == 1 }.map { it.end }
            check(tips.distinct().size == tips.size)
        }
        clickFirstPhrase(original.points.last().note, original)
        awaitRoutes("reveal") { it.size == 3 && it.last().box != null }
        Host.edt {
            field.bounds = saved
            field.showIndex(BigInteger.valueOf(3), 0)
        }
        capture("ArrowsVisible")
        Host.edt { changeTheme(true) }
        awaitRoutes("night") { routes -> routes.size == 3 && routes.any { it.color.red == 115 } }
        Host.edt { checkArrowSurface() }
        capture("ArrowsNight")
        Host.edt { changeTheme(false) }
        Host.edt { showArrows = false }
        awaitRoutes("toggle off") { it.isEmpty() }
        Host.edt { checkArrowSurface() }
        Host.edt { showArrows = true }
        awaitRoutes("toggle on") { it.size == 3 }
        val address = original.lesson.step.d.at
        val lines = desk.bridge.read("listing", address).lines()
        val step = Step(Decision(obj("""{"op":"listing","address":"$address"}""")), lines.joinToString("\n"))
        val decision = Decision(buildJsonObject {
            put("reviewOf", 1)
            put("finding", "先看 ${lines[1].substringAfter(' ')}，再对照 ${lines[3].substringAfter(' ')}。")
            putJsonArray("points") {
                for (row in listOf(lines[1], lines[3])) addJsonObject {
                    put("quote", row)
                    put("note", row.substringAfter(' '))
                }
            }
        })
        val lesson = Lesson(step, 1, decision, lines[1])
        val review = GuideFrame(lesson, "reviewing", address, original.symbol, "Listing", lesson.evidencePoints())
        Host.edt { guide.frame = review }
        awaitRoutes("listing") { it.size == 2 && it.all { r -> r.box != null } }
        Host.edt { checkArrowSurface() }
        capture("ListingArrows")
        check(cursor == desk.history.index && location == start)
        println("EVIDENCE ARROWS OK")
    } finally {
        Host.edt {
            field.bounds = saved
            field.setViewerPosition(position.index, position.xOffset, position.yOffset)
            guide.frame = original
            showArrows = true
        }
    }
}

/** AWT can mask a Canvas even when Swing hit-testing succeeds. Check actual layer geometry. */
private fun Shell.checkArrowSurface() {
    check(SwingUtilities.isEventDispatchThread())
    val layer = arrows.surface
    check(layer.isShowing && SwingUtilities.isDescendingFrom(layer, cards))
    check(!layer.glassPane.isVisible && layer.layerEventMask == 0L)
    val area = SwingUtilities.convertRectangle(layer.parent, layer.bounds, frame)
    check(!area.isEmpty)
    var panels = 0
    fun visit(c: Component) {
        if (!c.isShowing) return
        if (c is ComposePanel) {
            val bounds = SwingUtilities.convertRectangle(c.parent, c.bounds, frame)
            check(!area.intersects(bounds)) { "Evidence paint area $area overlaps Compose $bounds" }
            panels++
        } else if (c is Container && c !== layer) {
            c.components.forEach(::visit)
        }
    }
    visit(left)
    check(panels == 5) { "Expected navigation, header, guide, timeline and assistant, got $panels" }
}
