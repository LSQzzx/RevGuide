package rev

import java.awt.Point
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities

/** Mounted Compose guide and header, using only the isolated fixture window. */
internal fun Shell.checkButtonHints() {
    fun move(p: Point) {
        val c = checkNotNull(SwingUtilities.getDeepestComponentAt(left, p.x, p.y))
        val local = SwingUtilities.convertPoint(left, p, c)
        val screen = left.locationOnScreen
        c.dispatchEvent(MouseEvent(c, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
            local.x, local.y, screen.x + p.x, screen.y + p.y, 0, false, MouseEvent.NOBUTTON))
    }
    val target = Host.edt {
        val surface = arrows.surface
        val start = SwingUtilities.convertPoint(surface, surface.width, -33, left)
        move(Point(start.x - 300, start.y))
        // Locate an icon on the guide bar independently of locale and Follow label width.
        (92..220 step 9).firstNotNullOfOrNull { x ->
            val p = Point(start.x - x, start.y)
            move(p)
            if (hints.pending) p else null
        } ?: error("No guide hint armed")
    }
    Thread.sleep(670)
    Host.edt {
        val box = checkNotNull(hints.bounds) { "Guide hint missing at $target" }
        check(box.y + box.height < target.y - 14) { "Hint overlaps the guide button: $box" }
        val over = Point(box.centerX.toInt(), box.centerY.toInt())
        move(over)
        check(hints.bounds == null) { "Hint retained by its own area" }
        // Cross-panel synthetic moves do not synthesize the OS exit from the old panel.
        move(Point(target.x - 280, target.y))
        move(target)
        check(hints.pending)
        move(Point(target.x - 280, target.y))
        check(!hints.pending)
    }
    Thread.sleep(580)
    val header = Host.edt {
        check(!hints.visible && !hints.pending)
        val p = SwingUtilities.convertPoint(cards, cards.width - 27, -28, left)
        move(p)
        check(hints.pending)
        p
    }
    Thread.sleep(670)
    Host.edt {
        check(hints.visible) { "Header hint missing" }
        move(Point(header.x - 245, header.y))
        check(!hints.visible)
    }
    println("PASSIVE GUIDE AND HEADER HINTS OK")
}
