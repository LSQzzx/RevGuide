package rev

import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.image.BufferedImage
import java.io.File
import java.lang.management.ManagementFactory
import javax.imageio.ImageIO
import kotlin.system.measureNanoTime


/** Opt-in measurement on the mounted demo. Never run against an open user project. */
internal fun Shell.measureMotion() {
    if (System.getenv("REV_MOTION") != "1") return
    measureReportRange()
    val clock = ManagementFactory.getThreadMXBean()
    val intervals = mutableListOf<Double>()
    var last = 0L
    var measured = false
    var resizes = 0
    var previous = -1
    val starts = mutableListOf<Double>()
    val setup = mutableListOf<Double>()
    var first = false
    val resize = object : ComponentAdapter() {
        override fun componentResized(e: ComponentEvent) {
            if (measured) resizes++
        }
    }
    Host.edt {
        motion.onFrame = { x ->
            if (measured && previous != x) {
                val now = System.nanoTime()
                val delta = (now - last) / 1e6
                if (first) starts.add(delta)
                first = false
                intervals.add(delta)
                last = now
                previous = x
            }
        }
        arrows.surface.addComponentListener(resize)
    }
    try {
        var cpu = 0L
        repeat(8) { i ->
            val begin = Host.edt {
                measured = i >= 2
                previous = left.rightComponent.x
                first = true
                last = System.nanoTime()
                val start = clock.currentThreadCpuTime
                toggle("left")
                if (measured) setup.add((System.nanoTime() - last) / 1e6)
                start
            }
            if (i < 2 && System.getenv("REV_GUIDE_PREVIEW") != null) {
                Thread.sleep(35)
                val image = Host.edt {
                    val snap = BufferedImage(left.width, left.height, BufferedImage.TYPE_INT_RGB)
                    val g = snap.createGraphics()
                    try { left.parent.paint(g) } finally { g.dispose() }
                    snap
                }
                ImageIO.write(image, "png", File(System.getenv("REV_GUIDE_PREVIEW"), "Motion-$i.png"))
            }
            Thread.sleep(450)
            Host.edt {
                if (measured) cpu += clock.currentThreadCpuTime - begin
                check(if (sideOpen) left.dividerLocation >= 185 else left.dividerLocation == 78)
            }
        }
        measured = false
        val samples = intervals.sorted()
        println("MOTION first movement ms=$starts")
        println("MOTION setup ms=$setup")
        println("MOTION sidebar transitions=6 changes=${samples.size} nativeResizes=$resizes " +
            "medianMs=${samples[samples.size/2]} p95Ms=${samples[(samples.size-1)*95/100]} edtCpuMs=${cpu/1e6}")
        // Interrupt both drawers while moving, then verify their real bounds at rest.
        for (id in listOf("left", "right")) {
            val width = Host.edt { if (id == "left") left.dividerLocation else right.rightComponent.width }
            Host.edt { toggle(id) }
            Thread.sleep(85)
            Host.edt { toggle(id) }
            Thread.sleep(430)
            Host.edt {
                check(!motion.moving && sideOpen && agentOpen)
                check((if (id == "left") left.dividerLocation else right.rightComponent.width) == width)
            }
        }
        println("MOTION REVERSAL OK")
        System.getenv("REV_GUIDE_PREVIEW")?.let { folder ->
            val image = Host.edt {
                arrows.updateRoutes()
                val snap = BufferedImage(left.width, left.height, BufferedImage.TYPE_INT_RGB)
                val g = snap.createGraphics()
                try { left.parent.paint(g) } finally { g.dispose() }
                snap
            }
            ImageIO.write(image, "png", File(folder, "Workspace.png"))
        }
    } finally {
        Host.edt {
            motion.onFrame = null
            arrows.surface.removeComponentListener(resize)
        }
    }
}

@Volatile private var measuredRange: List<Int> = emptyList()

/** Same filtered index list and cursors for both versions. This measures range lookup only. */
private fun measureReportRange() {
    val ids = List(10_000) { it * 2 }
    fun time(old: Boolean) = measureNanoTime {
        repeat(1_000) { i ->
            val cursor = 8_000 + i * 9
            measuredRange = if (old) ids.takeWhile { it <= cursor } else reportRange(ids, cursor, false)
        }
    }
    time(true)
    time(false)
    val old = List(5) { time(true) }.sorted()[2]
    val new = List(5) { time(false) }.sorted()[2]
    measuredRange = emptyList()
    println("MOTION reportRange steps=10000 requests=1000 beforeMs=${old/1e6} afterMs=${new/1e6}")
}
