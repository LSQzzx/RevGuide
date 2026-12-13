package rev

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class WheelStepTest {
    @Test
    fun defaultAndRestoredSpeed() {
        assertEquals(WheelStep.LINE, WheelStep.saved(null))
        assertEquals(WheelStep.LINE, WheelStep.saved("invalid"))
        WheelStep.entries.forEach { assertEquals(it, WheelStep.saved(it.name)) }
    }

    @Test
    fun slowTrackpadAndReversal() {
        val motion = WheelMotion()
        val fine = WheelStep.QUARTER
        assertEquals(4, (1L..128L).sumOf { motion.pixels(1.0 / 128, 16, fine, it) })
        assertEquals(-4, (129L..256L).sumOf { motion.pixels(-1.0 / 128, 16, fine, it) })
        assertEquals(0, motion.pixels(0.1, 16, fine, 300))
        assertEquals(-1, motion.pixels(-0.15, 16, fine, 301))
    }

    @Test
    fun fractionsDoNotLeakAcrossViewsPausesOrSettings() {
        val a = WheelMotion()
        val b = WheelMotion()
        val line = WheelStep.LINE
        assertEquals(0, a.pixels(.025, 16, line, 0))
        assertEquals(0, b.pixels(.025, 16, line, 1))
        assertEquals(0, a.pixels(.025, 16, line, 900))
        assertEquals(0, a.pixels(.05, 16, WheelStep.HALF, 901))
        assertEquals(0, a.pixels(.04, 20, WheelStep.HALF, 902))
        assertEquals(1, a.pixels(.04, 20, WheelStep.HALF, 903))
    }

    @Test
    fun oddLineHeightsAndMultipleNotches() {
        for (sign in listOf(1, -1)) {
            val motion = WheelMotion()
            assertEquals(sign * 8, motion.pixels(sign.toDouble(), 15, WheelStep.HALF, 0))
            assertEquals(sign * 7, motion.pixels(sign.toDouble(), 15, WheelStep.HALF, 1))
            assertEquals(sign * 45, motion.pixels(3.0 * sign, 15, WheelStep.LINE, 3))
        }
    }
}
