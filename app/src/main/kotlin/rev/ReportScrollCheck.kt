package rev

import java.awt.event.InputEvent
import java.awt.event.KeyEvent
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
        if (!desk.history.live && desk.ctrl.state == "finish") {
            check(reportIds() == desk.ctrl.visibleIndices)
        }
    }
    Host.edt {
        val bar = reportScroll.bar
        val state = checkNotNull(reportScroll.list)
        check(bar.isShowing && bar.isEnabled && bar.maximum > bar.visibleAmount)
        val top = bar.locationOnScreen
        val x = bar.width / 2
        fun event(type: Int, y: Int) {
            bar.dispatchEvent(
                MouseEvent(
                    bar,
                    type,
                    System.currentTimeMillis(),
                    if (type == MouseEvent.MOUSE_RELEASED) 0 else InputEvent.BUTTON1_DOWN_MASK,
                    x,
                    y,
                    top.x + x,
                    top.y + y,
                    1,
                    false,
                    if (type == MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON
                    else MouseEvent.BUTTON1,
                )
            )
        }
        val start = bar.height / 10
        event(MouseEvent.MOUSE_PRESSED, start)
        event(MouseEvent.MOUSE_DRAGGED, start + bar.height / 3)
        event(MouseEvent.MOUSE_RELEASED, start + bar.height / 3)
        check(state.canScrollBackward) { "Report thumb did not move the list" }
        fun key(code: Int) {
            check(
                reportScroll.key(
                    KeyEvent(
                        bar,
                        KeyEvent.KEY_PRESSED,
                        System.currentTimeMillis(),
                        0,
                        code,
                        KeyEvent.CHAR_UNDEFINED,
                    )
                )
            )
        }
        key(KeyEvent.VK_PAGE_UP)
        check(!state.canScrollBackward) { "Page Up did not reach report start" }
        key(KeyEvent.VK_PAGE_DOWN)
        check(state.canScrollBackward)
        key(KeyEvent.VK_HOME)
    }
    println("REPORT DRAG AND KEYS OK")
    check(desk.history.index == current && location == address)
    show("browser")
    println("MOUNTED REPORT WHEEL OK")
}


/** Toggle both real databases without changing sessions, the visible page or the draft. */
internal fun Shell.checkTimelineMode() {
    val ctrl = desk.ctrl
    val h = desk.history
    val session = ctrl.session
    val count = ctrl.steps.size
    check(!h.live && h.index == 0 && !desk.bridge.p.canSave())
    val saved = ctrl.state
    try {
        ctrl.state = "finish"
        check(reportIds() == ctrl.visibleIndices)
        ctrl.state = "paused"
        check(reportIds() == listOf(0))
    } finally { ctrl.state = saved }
    ctrl.input = "draft"
    h.toggleMode()
    check(h.live && desk.bridge.p.canSave() && h.index == ctrl.visibleIndices.last())
    h.toggleMode()
    check(!h.live && h.index == 0 && !desk.bridge.p.canSave())
    check(page == "browser" && ctrl.session == session && ctrl.steps.size == count && ctrl.input == "draft")
    println("LIVE HISTORY AND REPORT RANGE OK")
}
