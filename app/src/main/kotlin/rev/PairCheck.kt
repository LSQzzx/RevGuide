package rev

import kotlinx.serialization.json.*
import java.awt.Component
import java.awt.Container
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Smoke only. All three quotes are obtained from the actual self-built program. */
internal fun Shell.checkViewPair(capture: (String) -> Unit) {
    fun snapshot(name: String) {
        capture(name)
        System.getenv("REV_GUIDE_PREVIEW")?.let { folder ->
            Host.edt {
                val native = arrows.surface
                val image = BufferedImage(native.width, native.height, BufferedImage.TYPE_INT_RGB)
                val g = image.createGraphics()
                try {
                    native.printAll(g)
                    arrows.paintRoutes(g, native)
                } finally { g.dispose() }
                ImageIO.write(image, "png", File(folder, "$name-native.png"))
            }
            preview("$name-assistant", 366, 890) {
                androidx.compose.foundation.layout.Box {
                    controls()
                    evidencePreview()
                }
            }
        }
    }
    val saved = checkNotNull(desk.guide.frame)
    val before = desk.history.index
    val session = desk.ctrl.session
    val at = saved.lesson.step.d.at
    val strings = desk.bridge.read("strings", "", "DEMO")
    val demo = strings.lines().first { it.endsWith("  DEMO") }
    val listing = desk.bridge.read("listing", at)
    val prior = listOf(
        Step(Decision(obj("""{"op":"listing","address":"$at"}""")), listing),
        Step(Decision(obj("""{"op":"strings"}""")), strings),
    )
    val notes = listOf(
        "对应指令" to listing.lines()[2],
        "四字节比较" to saved.points.first().quote,
        "DEMO" to demo,
    )
    val review = Decision(buildJsonObject {
        put("reviewOf", 3)
        putJsonArray("evidence") { add(1); add(2); add(3) }
        put("finding", "伪代码里的四字节比较用到了一个常量。按小端序读取，它就是字符串表中的 DEMO。可以打开对应指令核对。")
        putJsonArray("points") {
            notes.forEachIndexed { i, (note, quote) -> addJsonObject {
                put("quote", quote)
                put("note", note)
                put("source", listOf(1, 3, 2)[i])
                if (i > 0) put("priority", i)
            } }
        }
    })
    val lesson = saved.lesson.copy(number = 3, review = review)
    val view = saved.copy(lesson = lesson, points = lesson.evidencePoints { prior[it - 1] })
    check(view.points.size == 3)
    val code = EvidenceView.CODE
    val text = EvidenceView.STRINGS
    val asm = EvidenceView.LISTING
    check(view.points.primaryViews() == listOf(code, text))
    fun shown() = EvidenceView.entries.filter { host.tool.getComponentProvider(it.provider)?.component?.isShowing == true }
    fun await(label: String, vararg expected: EvidenceView) {
        val limit = System.nanoTime() + 7_000_000_000L
        var since = 0L
        while (true) {
            val ready = Host.edt {
                arrows.updateRoutes()
                !pair.settling && shown().toSet() == expected.toSet() &&
                    arrows.routes.count { it.tabCount == 1 } == 1 &&
                    arrows.routes.count { it.tabCount == 0 && it.box != null } == 2
            }
            if (!ready) since = 0L
            else if (since == 0L) since = System.nanoTime()
            else if (System.nanoTime() - since > 380_000_000L) break
            check(System.nanoTime() < limit) {
                Host.edt { "$label: auto=${pair.automatic} showing=${shown()} ${arrows.routes} status=$status" }
            }
            Thread.sleep(40)
        }
        println("PAIR $label OK")
    }
    try {
        whileMinimized("pair") {
            if (Host.edt { minimized }) {
                val earlier = saved.copy(target = at)
                Host.edt { desk.guide.frame = earlier }
                desk.guide.show(earlier)
                check(desk.guide.contextLocation == at && location != at)
            }
            Host.edt { desk.guide.frame = view }
            desk.guide.show(view)
        }
        await("top two", code, text)
        snapshot("Pair")
        Host.edt {
            val point = view.points.first { it.view == asm }
            arrows.showPreview(point)
            check(arrows.preview?.point?.line == listing.lines()[2])
            check(shown().toSet() == setOf(code, text)) { "Unexpected selected tabs after preview: ${shown()}" }
        }
        snapshot("PairPreview")
        clickFirstPhrase("对应指令", view)
        await("switch", code, asm)
        snapshot("PairListing")
        clickFirstPhrase("DEMO", view)
        await("return", code, text)
        Host.edt {
            check(!host.tool.getComponentProvider("Symbol Tree").component.isShowing)
            check(arrows.preview == null)
            pair.toggle()
        }
        val end = System.nanoTime() + 5_000_000_000L
        while (!Host.edt { !pair.comparing && shown().toSet() == setOf(code, asm) }) {
            check(System.nanoTime() < end) { "Could not restore the initial views" }
            Thread.sleep(40)
        }
        Host.edt { pair.toggle() }
        await("re-enable", code, text)
        check(desk.history.index == before && desk.ctrl.session == session)
        val functionRow = desk.bridge.read("functions", "", "inspect_header").lines().first()
        val symbol = EvidencePoint("函数表", "inspect_header", functionRow,
            functionRow.substringBefore(' '), EvidenceView.FUNCTIONS, priority = 1)
        val secondary = view.points.first { it.view == text }.copy(priority = 2)
        val functions = view.copy(points = listOf(symbol, secondary, view.points.first { it.view == asm }))
        Host.edt { desk.guide.frame = functions }
        desk.guide.show(functions)
        await("two tables", EvidenceView.FUNCTIONS, text)
        snapshot("PairTables")
        val reversed = view.copy(points = view.points.map {
            it.copy(priority = when (it.view) { text -> 1; asm -> 2; else -> 0 })
        })
        Host.edt { desk.guide.frame = reversed }
        desk.guide.show(reversed)
        await("different priorities", text, asm)
        Host.edt {
            check(host.tool.getComponentProvider(text.provider).component.locationOnScreen.x <
                host.tool.getComponentProvider(asm.provider).component.locationOnScreen.x)
        }
    } finally {
        Host.edt {
            pair.arrange(null)
            desk.guide.frame = saved
        }
        desk.guide.show(saved)
    }
    Thread.sleep(700)
    Host.edt {
        check(shown().toSet() == setOf(code, asm) && pair.automatic)
        fun divider(c: Component): Component? = when {
            !c.isShowing -> null
            c.javaClass.name == "docking.SplitPanel\$Divider" -> c
            c is Container -> c.components.firstNotNullOfOrNull(::divider)
            else -> null
        }
        val handle = checkNotNull(divider(arrows.surface))
        handle.dispatchEvent(MouseEvent(handle, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(),
            MouseEvent.BUTTON1_DOWN_MASK, 6, 6, 0, false))
        check(!pair.automatic) { "Manual divider drag must take precedence over auto layout" }
        pair.toggle()
        check(pair.automatic)
        println("MANUAL DIVIDER OK")
    }
    println("DUAL VIEW OK")
}
