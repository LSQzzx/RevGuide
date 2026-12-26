package rev

import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.atomic.AtomicInteger

/** Drive an actual minimized frame, only in the isolated desktop fixture. */
internal fun Shell.whileMinimized(label: String, work: () -> Unit) {
    if (System.getenv("REV_MINIMIZE") != "1") {
        work()
        return
    }
    val restored = AtomicInteger()
    val iconified = AtomicInteger()
    val listener = object : WindowAdapter() {
        override fun windowDeiconified(e: WindowEvent) { restored.incrementAndGet() }
        override fun windowIconified(e: WindowEvent) { iconified.incrementAndGet() }
    }
    val state = Host.edt {
        check(frame.extendedState == Frame.NORMAL) { "Use a non-zoomed test window on macOS" }
        frame.addWindowListener(listener)
        frame.extendedState.also { frame.extendedState = it or Frame.ICONIFIED }
    }
    fun awaitState(minimized: Boolean) {
        val limit = System.nanoTime() + 8_000_000_000L
        while (!Host.edt {
            if (minimized) iconified.get() > 0 && frame.extendedState and Frame.ICONIFIED != 0
            else restored.get() > 0 && frame.extendedState and Frame.ICONIFIED == 0
        }) {
            check(System.nanoTime() < limit) { "Window did not enter minimized=$minimized" }
            Thread.sleep(40)
        }
    }
    try {
        awaitState(true)
        val before = Host.edt { location }
        work()
        Thread.sleep(1100)
        Host.edt {
            println("MINIMIZE $label state=${frame.extendedState} restores=${restored.get()} cursorMoved=${location != before} icons=${frame.iconImages.size}")
            check(restored.get() == 0 && minimized) { "Background $label restored the window" }
            check(!pair.comparing && !pair.settling) { "Background layout replaced the visible docks" }
            check(location == before) { "Native cursor moved while minimized" }
            check(frame.iconImages.isEmpty()) { "Static window icon overrides Dock preview" }
        }
    } finally {
        Host.edt { frame.extendedState = state }
        try { awaitState(false) } finally { Host.edt { frame.removeWindowListener(listener) } }
    }
    println("MINIMIZE $label OK")
}
