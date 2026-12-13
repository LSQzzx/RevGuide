package rev

import java.awt.Component
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.math.BigInteger
import javax.swing.JViewport
import javax.swing.SwingUtilities

/** Only called from the isolated desktop smoke suite, never against a user project. */
internal fun Shell.checkCodeScroll() {
    check(SwingUtilities.isEventDispatchThread())
    val saved = wheelStep
    val symbols = host.tool.getComponentProvider("Symbol Tree")?.component
    if (symbols != null)
        check(
            codeScroll.fields("Symbol Tree").none {
                it.getClientProperty(WheelMotion::class.java) != null
            }
        )
    for (name in CodeScroll.views) {
        val field = codeScroll.fields(name).first { it.isShowing }
        val viewport = SwingUtilities.getAncestorOfClass(JViewport::class.java, field) as JViewport
        val pos = field.viewerPosition
        val bounds = field.bounds
        val unit =
            checkNotNull(field.layoutModel.getLayout(BigInteger.ZERO)) { "No $name layout" }
                .getScrollableUnitIncrement(0, 1)
        check(unit > 0)
        try {
            // The tiny demo function can fit in a normal decompiler viewport.
            field.setSize(field.width, unit * 5)
            field.showIndex(BigInteger.ZERO, 0)
            var time = System.currentTimeMillis()
            fun scroll(c: Component, delta: Double, modifiers: Int = 0): Int {
                val before = field.visibleLayouts.associate { it.index to it.yPos }
                c.dispatchEvent(
                    MouseWheelEvent(
                        c,
                        MouseEvent.MOUSE_WHEEL,
                        time++,
                        modifiers,
                        4,
                        4,
                        40,
                        40,
                        0,
                        false,
                        MouseWheelEvent.WHEEL_UNIT_SCROLL,
                        1,
                        delta.toInt(),
                        delta,
                    )
                )
                return field.visibleLayouts.firstNotNullOfOrNull { a ->
                    before[a.index]?.minus(a.yPos)
                } ?: error("No common $name row after wheel motion")
            }
            fun move(setting: WheelStep, c: Component = field): Int {
                wheelStep = setting
                field.showIndex(BigInteger.ZERO, 0)
                return scroll(c, 1.0)
            }
            val native = move(WheelStep.NATIVE)
            val normal = move(WheelStep.LINE)
            val half = move(WheelStep.HALF, viewport)
            val quarter = move(WheelStep.QUARTER)
            println(
                "SCROLL $name unit=$unit native=$native line=$normal half=$half quarter=$quarter"
            )
            check(
                native == unit * 3 &&
                    normal == unit &&
                    half == (unit + 1) / 2 &&
                    quarter == (unit + 2) / 4
            )
            check(scroll(field, 1.0, InputEvent.SHIFT_DOWN_MASK) == 0)
            check(scroll(field, -1.0) == -quarter)
            wheelStep = WheelStep.LINE
            field.showIndex(BigInteger.ZERO, 0)
            val fractional =
                (0 until 32).sumOf { scroll(if (it % 2 == 0) field else viewport, 1.0 / 32) }
            check(fractional == unit) { "$name lost fractional events: $fractional" }
            check(scroll(viewport, -1.0) == -unit)
        } finally {
            wheelStep = saved
            field.bounds = bounds
            field.setViewerPosition(pos.index, pos.xOffset, pos.yOffset)
        }
    }
    println("CODE WHEEL OK")
}
