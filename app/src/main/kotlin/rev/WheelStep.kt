package rev

import kotlin.math.roundToInt

internal enum class WheelStep(val lines: Double, val label: String) {
    QUARTER(0.25, "wheelQuarter"),
    HALF(0.5, "wheelHalf"),
    LINE(1.0, "wheelLine"),
    NATIVE(3.0, "wheelNative");

    companion object {
        fun saved(value: String?) = entries.firstOrNull { it.name == value } ?: LINE
    }
}

/** Keep the subpixel fraction for the next event in this view, not for the next gesture. */
internal class WheelMotion {
    private var residual = 0.0
    private var previous = 0L
    private var direction = 0
    private var scale = 0.0

    fun clear() {
        residual = 0.0
        direction = 0
    }

    fun pixels(rotation: Double, height: Int, step: WheelStep, time: Long): Int {
        if (!rotation.isFinite() || height <= 0) {
            clear()
            return 0
        }
        if (rotation == 0.0) return 0
        val sign = if (rotation > 0) 1 else -1
        val ratio = height * step.lines
        if (direction != sign || time - previous !in 0L..350L || scale != ratio) clear()
        direction = sign
        previous = time
        scale = ratio
        val exact = residual + rotation * ratio
        val pixels = sign * (sign * exact).roundToInt()
        residual = exact - pixels
        return pixels
    }
}
