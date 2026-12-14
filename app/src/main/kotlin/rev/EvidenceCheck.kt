package rev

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
    capture("Arrows")
    val field = Host.edt { codeScroll.fields("Decompiler").first { it.isShowing } }
    val position = Host.edt { field.viewerPosition }
    val saved = Host.edt { field.bounds }
    try {
        Host.edt {
            check(arrows.routes.map { it.from }.distinct().size == 3)
            val box = arrows.routes.firstNotNullOf { it.box }
            check(!arrows.contains(box.x, box.y))
            val c = SwingUtilities.getDeepestComponentAt(arrows.parent, box.x + 1, box.y + 1)
            check(c !== arrows && c != null)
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
        capture("ArrowsNight")
        Host.edt { changeTheme(false) }
        Host.edt { showArrows = false }
        awaitRoutes("toggle off") { it.isEmpty() }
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
