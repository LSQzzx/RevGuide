package rev

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalComposeUiApi::class)
class StepSliderTest {
    private class Track(val width: Int, val visible: List<Int>, val scale: Float = 1f) :
        AutoCloseable {
        val commits = mutableListOf<Int>()
        var position by mutableIntStateOf(visible.lastIndex)
        var hovered: Int? = null
        var time = 0L
        private val scene =
            ImageComposeScene(
                width,
                (48 * scale).toInt(),
                Density(scale),
                LayoutDirection.Ltr,
                Dispatchers.Unconfined,
            ) {
                StepSlider(
                    position,
                    visible,
                    true,
                    preview = { position = visible.indexOf(it) },
                    commit = {
                        commits += it
                        position = visible.indexOf(it)
                    },
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                    hover = { i, _ -> hovered = i },
                )
            }

        fun frame() {
            scene.render(time).close()
            time += 16_000_000
        }

        init {
            frame()
        }

        fun tick(i: Int) =
            10 * scale + (width - 20 * scale) * i / visible.lastIndex.coerceAtLeast(1)

        fun mouse(kind: PointerEventType, x: Float) {
            scene.sendPointerEvent(
                kind,
                Offset(x, 14 * scale),
                type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = kind != PointerEventType.Release),
                button = if (kind == PointerEventType.Move) null else PointerButton.Primary,
            )
            frame()
        }

        fun hover(x: Float, y: Float = 14 * scale) {
            scene.sendPointerEvent(
                PointerEventType.Move,
                Offset(x, y),
                type = PointerType.Mouse,
            )
            frame()
        }

        fun click(x: Float) {
            mouse(PointerEventType.Press, x)
            mouse(PointerEventType.Release, x)
            repeat(16) { frame() }
        }

        override fun close() = scene.close()
    }

    @Test
    fun selectEighteenth() {
        for (w in listOf(743, 742, 741, 708, 596, 500, 384)) {
            Track(w, (0..18).toList()).use { t ->
                t.click(t.tick(17).toInt().toFloat())
                assertEquals(listOf(17), t.commits, "width=$w")
            }
        }
    }

    @Test
    fun allNineteenTicksRoundToNearestPixel() {
        for (scale in listOf(1f, 2f)) Track((743 * scale).toInt(), (0..18).toList(), scale).use { t
            ->
            for (i in (0..18) + (18 downTo 0)) {
                val jitter = if (i % 2 == 0) -1 else 1
                t.click(t.tick(i).toInt() + jitter.toFloat())
                assertEquals(i, t.position, "tick=${i+1}, scale=$scale")
                assertEquals(i, t.commits.last())
            }
        }
    }

    @Test
    fun dragPreviewsAndCommitsOnce() {
        Track(743, (0..18).toList()).use { t ->
            t.mouse(PointerEventType.Press, t.tick(18))
            t.mouse(PointerEventType.Move, t.tick(5))
            t.mouse(PointerEventType.Move, t.tick(17) - 1)
            assertTrue(t.commits.isEmpty())
            assertEquals(17, t.position)
            t.mouse(PointerEventType.Release, t.tick(17) - 1)
            repeat(20) { t.frame() }
            assertEquals(listOf(17), t.commits)
        }
    }

    @Test
    fun filteredIndicesAndContinuousTrack() {
        for (ids in listOf(listOf(0, 4, 9, 17, 18), (0..80).map { it * 2 }, listOf(3, 26))) {
            Track(740, ids).use { t ->
                ids.forEachIndexed { i, id ->
                    t.click(t.tick(i) - .6f)
                    assertEquals(id, t.commits.last(), "index=$i count=${ids.size}")
                }
            }
        }
    }

    @Test
    fun hoverUsesTheSameCoordinatesButNeverChangesSelection() {
        val ids = listOf(0, 1, 4, 6, 12, 18)
        for (density in listOf(1f, 2f)) {
            Track((823 * density).toInt(), ids, density).use { track ->
                ids.forEachIndexed { i, id ->
                    track.hover(track.tick(i) + .4f)
                    assertEquals(id, track.hovered)
                    assertEquals(ids.lastIndex, track.position)
                    assertTrue(track.commits.isEmpty())
                }
            }
        }
    }

    @Test
    fun leavingTheDotImmediatelyClearsHoverInsideTheTrackAndOverTheTip() {
        for (scale in listOf(1f, 2f)) {
            Track((760 * scale).toInt(), listOf(0, 1, 5, 9, 12), scale).use { t ->
                val x = t.tick(2)
                for ((dx, dy) in listOf(9 to 0, 0 to -9, 5 to 5, 0 to -26)) {
                    t.hover(x)
                    assertEquals(5, t.hovered)
                    t.hover(x + dx * scale, (14 + dy) * scale)
                    assertNull(t.hovered)
                }
                t.hover((x + t.tick(3)) / 2)
                assertNull(t.hovered)
                assertTrue(t.commits.isEmpty())
                t.click(x + 10 * scale)
                assertEquals(listOf(5), t.commits)
            }
        }
    }

    @Test
    fun singleStepIsInert() {
        Track(520, listOf(0)).use { t ->
            t.click(230f)
            assertTrue(t.commits.isEmpty())
        }
    }
}
