package rev

import java.awt.*
import java.awt.event.*
import javax.swing.*

/** Optional fixture-only trace. Drive the real event path and time completed, non-overlay paints. */
internal fun Shell.profileWheel() {
    if (System.getenv("REV_SCROLL_PROFILE") != "1") return
    fun drive(name: String, area: Component) {
        val target = Host.edt {
            val x = area.width / 2
            val y = area.height / 3
            val c = SwingUtilities.getDeepestComponentAt(area, x, y)
            c to SwingUtilities.convertPoint(area, x, y, c)
        }
        val (c, point) = target
        val screen = Host.edt {
            c.dispatchEvent(MouseEvent(c, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                point.x, point.y, 0, false))
            c.locationOnScreen
        }
        val frames = mutableListOf<Long>()
        val costs = mutableListOf<Long>()
        val lags = mutableListOf<Long>()
        val start = System.nanoTime()
        Host.edt {
            val watched = SwingUtilities.convertPoint(c, point, left)
            motion.onPaint = { clip, time ->
                if (clip.contains(watched) && System.nanoTime() - start > 400_000_000) {
                    frames += System.nanoTime()
                    costs += time
                }
            }
        }
        try {
            repeat(192) { i ->
                val due = start + i * 8_333_333L
                val wait = due - System.nanoTime()
                if (wait > 0) java.util.concurrent.locks.LockSupport.parkNanos(wait)
                val delta = if (i / 24 % 2 == 0) .35 else -.35
                SwingUtilities.invokeLater {
                    if (i >= 48) lags += System.nanoTime() - due
                    c.dispatchEvent(MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
                        point.x, point.y, screen.x + point.x, screen.y + point.y, 0, false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, 0, delta))
                }
            }
            Host.edt { motion.onPaint = null }
            fun List<Long>.ms(p: Double) = sorted().getOrNull(((size - 1) * p).toInt())?.div(1e6)
            val gaps = frames.zipWithNext { a, b -> b - a }
            println("SCROLL TRACE $name paints=${frames.size} paintMs=${costs.ms(.5)} medianMs=${gaps.ms(.5)} p95Ms=${gaps.ms(.95)} dispatchP95Ms=${lags.ms(.95)}")
        } finally { Host.edt { motion.onPaint = null } }
    }
    val size = Host.edt { frame.size }
    val current = desk.history.index
    val row = desk.ctrl.reportRow
    val offset = desk.ctrl.reportOffset
    try {
        Host.edt { frame.setSize(size.width, 670); goto("report") }
        Thread.sleep(1000)
        drive("report", cards)
        Host.edt { goto("browser") }
        desk.history.seek(desk.ctrl.steps.indexOfLast { it.d.op == "decompile" })
        Thread.sleep(1100)
        drive("assistant", right.rightComponent)
        val field = Host.edt { codeScroll.fields("Listing").first { it.isShowing } }
        drive("listing", field)
    } finally {
        Host.edt { frame.size = size; goto("browser") }
        desk.ctrl.reportRow = row
        desk.ctrl.reportOffset = offset
        desk.history.seek(current)
        Thread.sleep(400)
    }
}
