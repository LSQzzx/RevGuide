package rev

import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.roundToInt

/** Drives real AWT wheel events on the mounted report card after a cold start. */
internal fun Shell.checkMountedReport() {
    val current = desk.history.index
    val address = location
    fun show(name: String) {
        Host.edt { goto(name) }
        val deadline = System.nanoTime() + 4_000_000_000L
        while (
            !Host.edt {
                if (name == "report") reportScroll.list?.canScrollForward == true
                else reportScroll.list == null
            }
        ) {
            check(System.nanoTime() < deadline) { "Report mount timeout for $name" }
            Thread.sleep(25)
        }
    }
    fun scroll(delta: Double, margin: Boolean = false, shift: Boolean = false) {
        val expected =
            Host.edt {
                val left = if (margin) 8 else cards.width / 2
                val target =
                    checkNotNull(
                        SwingUtilities.getDeepestComponentAt(cards, left, cards.height / 2)
                    )
                val screen = target.locationOnScreen
                val point = SwingUtilities.convertPoint(cards, left, cards.height / 2, target)
                val now = System.currentTimeMillis()
                target.dispatchEvent(
                    MouseEvent(target, MouseEvent.MOUSE_MOVED, now, 0, point.x, point.y, 0, false)
                )
                target.dispatchEvent(
                    MouseWheelEvent(
                        target,
                        MouseEvent.MOUSE_WHEEL,
                        now + 1,
                        if (shift) InputEvent.SHIFT_DOWN_MASK else 0,
                        point.x,
                        point.y,
                        screen.x + point.x,
                        screen.y + point.y,
                        0,
                        false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL,
                        1,
                        delta.toInt(),
                        delta,
                    )
                )
                if (shift || delta < 0) 0
                else
                    (10 * delta * target.graphicsConfiguration.defaultTransform.scaleY).roundToInt()
            }
        Thread.sleep(180)
        Host.edt {
            val state = checkNotNull(reportScroll.list)
            check(
                state.firstVisibleItemIndex == 0 &&
                    abs(state.firstVisibleItemScrollOffset - expected) <= 1
            ) {
                "Report wheel expected=$expected actual=${state.firstVisibleItemIndex}/${state.firstVisibleItemScrollOffset}"
            }
        }
    }
    for (prev in listOf("browser", "overview", "settings", "browser")) {
        show(prev)
        show("report")
        scroll(2.0)
        if (prev == "settings") {
            val offset = Host.edt { checkNotNull(reportScroll.list).firstVisibleItemScrollOffset }
            show("browser")
            show("report")
            check(Host.edt { reportScroll.list?.firstVisibleItemScrollOffset == offset }) {
                "Lost report position on re-entry"
            }
        }
        scroll(-2.0)
        scroll(1.5, margin = true)
        scroll(-1.5, margin = true)
        scroll(2.0, shift = true)
        if (!desk.history.live) {
            val old =
                Host.edt {
                    val prior = reportScroll.list
                    desk.ctrl.fullReport = !desk.ctrl.fullReport
                    prior
                }
            Thread.sleep(200)
            check(Host.edt { reportScroll.list === old }) {
                "Range switch replaced the active reader"
            }
            scroll(1.0)
            scroll(-1.0)
        }
    }
    check(desk.history.index == current && location == address)
    show("browser")
    println("MOUNTED REPORT WHEEL OK")
}
