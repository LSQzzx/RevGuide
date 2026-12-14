package rev

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat

/** Called only by --smoke with the self-compiled demo in a temporary project. */
internal fun Shell.checkReview(index: Int) {
    val useLocal = System.getenv("REV_SIDE_MODEL") == "1"
    val c = desk.ctrl
    val prior = c.profile
    val steps = c.steps.toList()
    val session = c.session
    val cursor = desk.history.index
    val locationBefore = location
    val memory = c.context(4096)
    val goal = c.goal
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/v1/chat/completions") { r ->
        val input = obj(r.requestBody.bufferedReader().readText())
        check("tools" !in input && "0x4f4d4544" in input.toString())
        val out =
            """{"choices":[{"message":{"role":"assistant","content":"## 字节顺序\n小端序将**最低有效字节**存放在最低地址。\n按地址读取 `0x4f4d4544`，得到以下字节。\n```text\n44 45 4D 4F\n```\n对应 **DEMO**。"},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":8}}"""
                .toByteArray()
        r.sendResponseHeaders(200, out.size.toLong())
        r.responseBody.use { it.write(out) }
    }
    server.start()
    try {
        val port = if (useLocal) 18851 else server.address.port
        c.profile =
            Profile(
                "test-" + uid(),
                Profile.defaults +
                    mapOf(
                        "url" to "http://127.0.0.1:$port/v1",
                        "model" to "revtest",
                        "context" to "8192",
                        "output" to "1024",
                        "timeout" to "180",
                    ),
            )
        checkReviewInput(index)
        val question = checkNotNull(desk.chat.pinned)
        runBlocking { withTimeout(6000) { while (!question.loaded) delay(20) } }
        preview("SideStart", 366, 890) { controls() }
        question.draft = "为什么要按小端序读取？请将 0x4f4d4544 按小端序还原为四个 ASCII 字符，简短说明。"
        Host.edt { desk.chat.send() }
        runBlocking { withTimeout(if (useLocal) 210000L else 12000L) { question.job?.join() } }
        check(question.history.singleOrNull()?.answer?.contains("DEMO") == true) { question.error }
        check(desk.store.thread(question.key) == question.history)
        check(
            c.steps.toList() == steps &&
                c.session == session &&
                c.goal == goal &&
                c.context(4096) == memory
        )
        check(location == locationBefore && cursor == desk.history.index)
        check(question.history.single().answer !in markdown(steps))
        if (useLocal) println("LOCAL SIDE MODEL OK")
        Thread.sleep(320)
        preview("SideQuestion", 366, 890) { controls() }
        preview("SideNarrow", 265, 780) { controls() }
        Host.edt { desk.chat.back() }
        preview("GuideNarrow", 265, 780) { controls() }
        preview("Reading", 900, 734) { report() }
        preview("Track", 900, 98) { timeline() }
        println("SIDE CHAT OK")
    } finally {
        server.stop(0)
        c.profile = prior
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Shell.checkReviewInput(index: Int) {
    val state = LazyListState()
    val list =
        Host.edt {
            ImageComposeScene(820, 340, Density(1f), LayoutDirection.Ltr, Dispatchers.Unconfined) {
                report(state)
            }
        }
    var time = 0L
    fun draw(scene: ImageComposeScene, picture: String? = null) {
        Host.edt {
            time += 24_000_000L
            scene.render(time).use { image ->
                if (picture != null)
                    System.getenv("REV_GUIDE_PREVIEW")?.let { folder ->
                        image.encodeToData(EncodedImageFormat.PNG)?.use {
                            File(folder, "$picture.png").writeBytes(it.bytes)
                        }
                    }
            }
        }
    }
    try {
        repeat(4) { draw(list) }
        check(state.canScrollForward)
        repeat(8) {
            Host.edt {
                list.sendPointerEvent(
                    PointerEventType.Scroll,
                    Offset(315f, 190f),
                    scrollDelta = Offset(0f, 6f),
                    type = PointerType.Mouse,
                )
            }
            repeat(6) { draw(list) }
        }
        repeat(10) { draw(list) }
        check(state.firstVisibleItemIndex > 0) { "Report did not scroll" }
        println("REPORT SCROLL OK")
    } finally {
        Host.edt { list.close() }
    }
    val readerState = LazyListState()
    val reader =
        Host.edt {
            ImageComposeScene(235, 295, Density(1f), LayoutDirection.Ltr, Dispatchers.Unconfined) {
                androidx.compose.material.Surface(color = bg, contentColor = fg) {
                    sidebarReader(Modifier, readerState) { lessonPanel() }
                }
            }
        }
    try {
        repeat(4) { draw(reader) }
        check(readerState.canScrollForward)
        fun wheel(delta: Float) {
            Host.edt {
                reader.sendPointerEvent(
                    PointerEventType.Scroll,
                    Offset(110f, 142f),
                    scrollDelta = Offset(0f, delta),
                    type = PointerType.Mouse,
                )
            }
            repeat(15) { draw(reader) }
        }
        wheel(4f)
        val moved = readerState.firstVisibleItemScrollOffset
        check(moved > 0) { "Narrow walkthrough did not scroll" }
        wheel(-4f)
        check(readerState.firstVisibleItemScrollOffset < moved) { "Walkthrough did not scroll back" }
        println("SIDEBAR READER OK")
    } finally {
        Host.edt { reader.close() }
    }
    val track =
        Host.edt {
            ImageComposeScene(900, 98, Density(1f), LayoutDirection.Ltr, Dispatchers.Unconfined) {
                androidx.compose.material.Surface(color = bg, contentColor = fg) { timeline() }
            }
        }
    val ids = desk.ctrl.visibleIndices
    val x = 26f + 848f * ids.indexOf(index) / ids.lastIndex
    val button = (x - 155f).coerceIn(16f, 574f) + 251f
    fun mouse(type: PointerEventType, x: Float, y: Float) {
        Host.edt {
            track.sendPointerEvent(
                type,
                Offset(x, y),
                type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = type == PointerEventType.Press),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary,
            )
        }
        draw(track)
    }
    try {
        repeat(4) { draw(track) }
        mouse(PointerEventType.Move, x, 69f)
        Thread.sleep(210)
        repeat(6) { draw(track) }
        draw(track, "Hover")
        mouse(PointerEventType.Move, button, 23f)
        mouse(PointerEventType.Press, button, 23f)
        mouse(PointerEventType.Release, button, 23f)
        check(desk.chat.pinned?.index == index) { "Timeline question did not pin the hovered step" }
        println("HOVER QUESTION OK")
    } finally {
        Host.edt { track.close() }
    }
}

/** Exercise the actual Compose link hit targets in a throwaway reader, using the fixture workspace. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Shell.clickFirstPhrase(text: String, guide: GuideFrame? = null) {
    Host.edt {
        val surface = ImageComposeScene(265, 110, Density(1f), LayoutDirection.Ltr, Dispatchers.Unconfined) {
            reportBody(text, setOf(1), guide, preserveNotes = false)
        }
        try {
            var time = 0L
            fun draw() = surface.render(time.also { time += 24_000_000L }).close()
            repeat(5) { draw() }
            for (event in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) {
                surface.sendPointerEvent(
                    event, Offset(8f, 13f),
                    type = PointerType.Mouse,
                    buttons = PointerButtons(isPrimaryPressed = event == PointerEventType.Press),
                    button = if (event == PointerEventType.Move) null else PointerButton.Primary,
                )
                draw()
            }
            repeat(3) { draw() }
        } finally {
            surface.close()
        }
    }
}

internal fun Shell.checkInlineHistory() {
    check(desk.history.index != 0)
    clickFirstPhrase("[第 1 步导入的样本](#step-1)里，函数会检查标记。")
    runBlocking {
        withTimeout(10000) {
            while (desk.busy || desk.history.index != 0) delay(25)
        }
    }
    check(!desk.history.live && page == "browser")
    println("INLINE STEP LINK OK")
}
