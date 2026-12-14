package rev

import org.junit.jupiter.api.Test

class WorkspaceMotionTest {
    @Test
    fun hintStaysAboveItsButtonAndInsideTheScreen() {
        val screen = java.awt.Rectangle(-1200, 20, 1100, 800)
        for (x in listOf(-1200, -650, -130)) {
            val button = java.awt.Rectangle(x, 80, 30, 30)
            val size = java.awt.Dimension(200, 25)
            val hint = hintBounds(button, size, screen)
            check(screen.contains(hint) && hint.maxY < button.y)
            button.y = screen.y + 10
            val edge = hintBounds(button, size, screen)
            check(screen.contains(edge) && !edge.intersects(button))
        }
    }

    @Test
    fun reportUsesCompletionAndVisibleStepIds() {
        val filtered = listOf(0, 4, 8, 20, 27)
        check(reportRange(filtered, 4, true) == filtered)
        for (cursor in -1..28) check(reportRange(filtered, cursor, false) == filtered.takeWhile { it <= cursor })
        check(reportRange(emptyList(), -1, false).isEmpty())
    }

    @Test
    fun springHasControlledOvershootAndSettles() {
        val positions = (0..400).map { springFraction(it / 1000.0) }
        check(positions.first() == 0.0 && positions.last() == 1.0)
        check(positions.min() >= 0 && positions.max() in 1.01..1.05)
        check(positions[110] > .85 && positions[320] == 1.0)
    }

    @Test
    fun dashesTravelAlongThePathFromSourceToTarget() {
        val phases = (0..5).map { dashPhase(it * 50_000_000L) }
        check(phases.zipWithNext().all { (a, b) -> a > b })
        check(dashPhase(300_000_000L) == phases.first())
    }
}
