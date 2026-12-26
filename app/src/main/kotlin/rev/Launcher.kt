package rev

import ghidra.*
import ghidra.framework.*
import java.awt.event.KeyEvent
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.swing.*
import kotlin.system.exitProcess

class Launcher : GhidraLaunchable {
    override fun launch(layout: GhidraApplicationLayout, args: Array<String>) {
        try {
            val uiError = AtomicReference<Throwable>()
            if (args.firstOrNull() == "--smoke") {
                Thread.setDefaultUncaughtExceptionHandler { _, ex ->
                    uiError.compareAndSet(null, ex)
                    ex.printStackTrace()
                }
            }
            val home = File(System.getProperty("rev.home"))
            ShellFocus.installKeys()
            Application.initializeApplication(layout, RevGuideConfiguration())
            ghidra.base.help.GhidraHelpService.install()
            val prefs = java.util.Properties()
            val config = File(home, "ui.properties")
            if (config.exists()) config.inputStream().use { prefs.load(it) }
            val host =
                Host.edt {
                    NativeTheme.apply(prefs.getProperty("theme", "light") == "dark")
                    Host(File(home, "project"))
                }
            val shell = Host.edt { Shell(host, home, prefs) }
            Host.edt {
                host.onClose = Runnable { shell.desk.shutdown() }
                ShellFocus.allowPanels(host)
                shell.mount()
                if (args.firstOrNull() == "--smoke" &&
                    (System.getenv("REV_NARROW") == "1" || System.getenv("REV_MINIMIZE") == "1"))
                    host.frame.setSize(1024, 740)
                Brand.bind(host.frame)
            }
            if (args.firstOrNull() == "--smoke") {
                Host.edt {
                    check(
                        ghidra.framework.preferences.Preferences.getProperty(
                            "SHOW_TIPS",
                            "true",
                            true,
                        ) == "false"
                    )
                    check(
                        java.awt.Window.getWindows().filterIsInstance<java.awt.Dialog>().none {
                            it.isShowing && it.title == "Tip of the Day"
                        }
                    )
                    check(host.tool.globalActions.any { it.name == "Show Ghidra Tips" })
                    Brand.verify(host.frame)
                    println("TIPS OK")
                }
                if (args.getOrNull(1) == "--resume") {
                    val desk = shell.desk
                    check(shell.dark && generic.theme.ThemeManager.getInstance().isDarkTheme)
                    check(shell.wheelStep == WheelStep.HALF)
                    println("WHEEL RESTART OK")
                    println("THEME RESTART OK")
                    val original = desk.branches.single { it.id == shell.prefs["current"] }
                    desk.select(original)
                    check(desk.bridge.functions("check_demo_header").isNotEmpty())
                    check(desk.bridge.p.dataTypeManager.getDataType("/RevGuide/DemoHeader") != null)
                    check(desk.ctrl.steps.size > 3)
                    val ci=desk.ctrl.steps.indexOfLast{it.d.op=="decompile"}
                    val key=ThreadKey(original.id,desk.ctrl.steps[ci].session,desk.ctrl.storedNumber(ci))
                    check(desk.store.thread(key).single().answer.contains("DEMO"))
                    println("SIDE CHAT RESTART OK")
                    check(desk.ctrl.steps.lesson(ci)?.evidencePoints()?.size == 3)
                    println("POINTS RESTART OK")
                    desk.history.seek(desk.ctrl.visibleIndices.last())
                    shell.profileWheel()
                    shell.checkMountedReport()
                    shell.checkInlineHistory()
                    shell.checkTimelineMode()
                    check(desk.bridge.p.dataTypeManager.getDataType("/RevGuide/DemoHeader") == null)
                    desk.select(original)
                    check(desk.bridge.p.dataTypeManager.getDataType("/RevGuide/DemoHeader") != null)
                    uiError.get()?.let { throw it }
                    println("RESTART OK")
                    Host.edt { host.onClose.run() }
                    return
                }
                fun capture(page: String) {
                    val folder = System.getenv("REV_SHOT")?.let { File(it).parentFile } ?: return
                    Thread.sleep(750)
                    if (!Host.edt { host.frame.isActive }) return
                    val image = java.awt.Robot().createScreenCapture(host.frame.bounds)
                    javax.imageio.ImageIO.write(image, "png", File(folder, "$page.png"))
                }
                capture("Home")
                if (System.getenv("REV_KEYS") != null) {
                    // A second JVM can initially be behind the user's running app. Request
                    // activation once for this isolated keyboard test, never on normal launch.
                    Host.edt {
                        val desktop = java.awt.Desktop.getDesktop()
                        if (!host.frame.isFocused &&
                            desktop.isSupported(java.awt.Desktop.Action.APP_REQUEST_FOREGROUND)
                        ) desktop.requestForeground(true)
                    }
                    var stable = 0
                    val deadline = System.nanoTime() + 6_000_000_000L
                    while (System.nanoTime() < deadline) {
                        val ready =
                            Host.edt {
                                val owner = host.frame.focusOwner
                                if (
                                    owner != null &&
                                        SwingUtilities.isDescendingFrom(owner, shell.cards)
                                )
                                    true
                                else {
                                    if (!host.frame.isFocused) {
                                        host.frame.toFront()
                                        host.frame.requestFocus()
                                    }
                                    val editor = shell.cards.getComponent(1)
                                    if (!editor.requestFocusInWindow()) editor.requestFocus()
                                    false
                                }
                            }
                        stable = if (ready) stable + 1 else 0
                        if (stable >= 4) break
                        Thread.sleep(150)
                    }
                    Host.edt {
                        val keyboard =
                            java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
                        val target = checkNotNull(keyboard.focusOwner) {
                            "No keyboard focus for smoke window (active=${host.frame.isActive})"
                        }
                        check(javax.swing.SwingUtilities.isDescendingFrom(target, shell.cards)) {
                            "Unexpected focus: " +
                                generateSequence(target) { it.parent }
                                    .map { it.javaClass.name }
                                    .joinToString()
                        }
                        for (ch in "gi1") {
                            val code = KeyEvent.getExtendedKeyCodeForChar(ch.code)
                            for (id in
                                listOf(
                                    KeyEvent.KEY_PRESSED,
                                    KeyEvent.KEY_TYPED,
                                    KeyEvent.KEY_RELEASED,
                                )) {
                                keyboard.dispatchEvent(
                                    KeyEvent(
                                        target,
                                        id,
                                        System.currentTimeMillis(),
                                        0,
                                        if (id == KeyEvent.KEY_TYPED) KeyEvent.VK_UNDEFINED
                                        else code,
                                        ch,
                                    )
                                )
                            }
                        }
                    }
                    Thread.sleep(250)
                    check(shell.draft == "gi1") { "Editor lost focus or keystrokes" }
                    println("KEYS OK")
                }
                Host.edt {
                    check(
                        shell.page == "home" &&
                            !shell.right.rightComponent.isVisible &&
                            !shell.bottom.bottomComponent.isVisible
                    )
                    shell.draft = "Review the file header"
                    shell.goto("settings")
                    shell.goto("home")
                    check(shell.draft == "Review the file header")
                    shell.draft = ""
                }
                val src = File(args[1])
                val desk = shell.desk
                check(Keys.access(Profile(uid(), Profile.defaults)).isEmpty())
                desk.add(src)
                val original = desk.current!!
                val program = host.active
                val undefined =
                    program.memory.allInitializedAddressSet
                        .getAddresses(true)
                        .iterator()
                        .asSequence()
                        .first {
                            program.listing.getCodeUnitContaining(it)?.let { unit ->
                                unit is ghidra.program.model.listing.Data && !unit.isDefined
                            } == true
                        }
                val bytes = desk.bridge.read("data", undefined.toString(true))
                check(bytes.contains("No defined data type"))
                check(
                    bytes.lines()[1].split(" ").first() ==
                        java.util.HexFormat.of().toHexDigits(program.memory.getByte(undefined))
                )
                check(runCatching { desk.bridge.data(undefined.toString(), 65) }.isFailure)
                val end = program.memory.getBlock(undefined).end.toString()
                check(desk.bridge.data(end, 16).contains("Partial read"))
                println("DATA OK")

                if (System.getenv("REV_FORMATS") != null) {
                    listOf(".so", ".elf", ".exe").forEach {
                        desk.add(File(src.path + it))
                        check(desk.bridge.functions("inspect_header").isNotEmpty())
                    }
                    desk.select(original)
                    check(desk.branches.size == 4)
                }
                val f =
                    host.active.functionManager.getFunctions(true).iterator().asSequence().first {
                        "inspect_header" in it.name
                    }
                println(host.decompile(f))
                desk.bridge.focus(f.entryPoint.toString())
                check(desk.bridge.read("listing", f.entryPoint.toString()).isNotBlank())
                check(shell.location.contains(f.entryPoint.toString()))
                if (System.getenv("REV_MODEL") != null) {
                    val ctrl = desk.ctrl
                    ctrl.profile =
                        Profile(
                            "test",
                            Profile.defaults +
                                mapOf(
                                    "url" to "http://127.0.0.1:18851/v1",
                                    "model" to "revtest",
                                    "context" to "8192",
                                    "output" to "1408",
                                ),
                        )
                    ctrl.goal =
                        "Read decompile at ${f.entryPoint}, then finish with a brief description of what it checks."
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withTimeout(240000) {
                            OpenModel(ctrl.profile, "", false).use { ctrl.run(it) }
                        }
                    }
                    println(
                        "MODEL " +
                            ctrl.steps.map {
                                it.d.op +
                                    " " +
                                    it.d.args.str("why") +
                                    " " +
                                    it.d.args.str("lookFor") +
                                    " " +
                                    it.d.assessment
                            }
                    )
                    val read = ctrl.steps.indexOfFirst { it.d.op == "decompile" && !it.failure }
                    if (read >= 0) {
                        val lesson = ctrl.steps.lesson(read)!!
                        println(
                            "TEACH " +
                                listOf(lesson.why, lesson.excerpt, lesson.conclusion, lesson.next)
                        )
                        desk.guide.restore(read)
                        shell.preview("LiveLesson", 360, 880) { shell.controls() }
                    }
                    check(
                        ctrl.steps.any { it.d.op == "decompile" && it.result.contains("return") } &&
                            ctrl.state == "finish" &&
                            ctrl.steps.last().d.assessment.contains("DEMO", true)
                    )
                }
                val address = f.entryPoint
                check(desk.bridge.read("decompile", address.toString()).contains("DEMO"))
                if (System.getenv("REV_PIPELINE") != null) {
                    val c = desk.ctrl
                    c.goal = "从入口开始，解释文件头检查的逻辑"
                    val beforeSteps = c.steps.size
                    val beforeRows = desk.store.historyRows(c.branch).size
                    fun attempt(json:String) {
                        kotlinx.coroutines.runBlocking { c.run(Model { Decision(obj(json)) }, single=true) }
                    }
                    attempt("""{"op":"data"}""")
                    check("Unrecorded attempt" in c.context(4096) && "Memory" in shell.status)
                    attempt("""{"op":"functions","query":"__revguide_no_such_function__"}""")
                    check("No results" in c.context(4096) && "FunctionManager" in shell.status)
                    check(c.steps.size==beforeSteps && desk.store.historyRows(c.branch).size==beforeRows)
                    repeat(2) {attempt("""{"op":"functions"}""")}
                    check("Identical to #" in c.context(4096))
                    check(c.steps.size==beforeSteps+1 && desk.store.historyRows(c.branch).size==beforeRows+1)
                    println("ATTEMPTS OK")
                    val chosenBefore = c.session
                    val blocked=Decision(obj("""{"op":"finish","completion":"blocked","assessment":"部分完成","blocker":"缺少配置","next":"补充配置。"}"""))
                    kotlinx.coroutines.runBlocking { c.run(Model { blocked }) }
                    check(c.state=="blocked" && c.engine.paused && c.steps.size==beforeSteps+1)
                    c.load()
                    shell.preview("Waiting",360,870){shell.controls()}
                    check(c.session==chosenBefore && c.review?.detail=="缺少配置")
                    c.engine=Agent()
                    val actions = listOf("partial","decompile", "comment", "finish").iterator()
                    val test = Model { context ->
                        val op = actions.next()
                        if(op=="partial") return@Model Decision(obj("""{"op":"finish","assessment":"只有函数名","hypothesis":"输入有四字节标记","state":"pending","next":"查看条件判断","evidence":[1]}"""))
                        if(op=="decompile") {
                            check("查看条件判断" in context && "输入有四字节标记" in context)
                            check(c.steps.size==beforeSteps+1)
                            check(c.review?.afterStep==beforeSteps+1)
                        }
                        val question =
                            when (op) {
                                "decompile" -> "函数怎样识别输入格式？"
                                "comment" -> "标注文件头的校验条件"
                                else -> "汇总文件头的校验逻辑"
                            }
                        Decision(
                            obj(
                                """{"op":"$op","completion":"complete","address":"$address","objective":"$question","why":"调用方传入一段缓冲区。先看它在哪个条件下被拒绝，就能缩小需要解释的范围。","lookFor":"看高亮的比较语句，再对照下方跳转和返回值。","reviewOf":${c.steps.size},"quote":"0x4f4d4544","points":[{"quote":"0x4f4d4544","note":"DEMO"},{"quote":"return -1;","note":"标记不匹配"},{"quote":"return 0;","note":"版本或标志不符合要求"}],"finding":"在[第 1 步导入的样本](#step-1)里，函数先检查文件头的前四个字节是否为 `DEMO`。\n\n如果标记不匹配，函数立即返回 `-1`。如果标记正确，但版本或标志不符合要求，函数会返回 `0`。","assessment":"按小端字节序读取常量，得到 DEMO。","hypothesis":"文件格式检查","state":"supported","evidence":[${if(op=="decompile")1 else c.steps.size}],"payload":"{\"text\":\"Review\",\"scope\":\"function\"}"}"""
                            )
                        )
                    }
                    shell.whileMinimized("agent") {
                        kotlinx.coroutines.runBlocking { c.run(test) }
                    }
                    check(c.state == "finish" && c.steps.last().snapshot.isNotEmpty())
                    check(c.session==chosenBefore && c.review==null && c.steps.size==beforeSteps+4)
                    check(desk.store.sessions(c.branch).single{it.id==chosenBefore}.review==null)
                    println("COMPLETION REVIEW OK")
                    check(f.comment == "Review")
                    val codeIndex = c.steps.indexOfLast { it.d.op == "decompile" }
                    val lesson = checkNotNull(c.steps.lesson(codeIndex))
                    check(
                        lesson.excerpt.contains("0x4f4d4544") && lesson.conclusion.contains("DEMO")
                    )
                    check(lesson.step.offsetAddress.isNotEmpty())
                    desk.guide.restore(codeIndex)
                    check(desk.guide.frame?.symbol?.contains("inspect_header") == true)
                    val spot=checkNotNull(desk.guide.frame?.target)
                    check(desk.bridge.address(spot)!=address && shell.location==spot)
                    val chosen=c.session
                    val selection=c.sessions.single{it.id==chosen}
                    c.resume(Session("","","ready"))
                    check(codeIndex !in c.visibleIndices && "0x4f4d4544" !in c.context(4096))
                    c.resume(selection)
                    check(codeIndex in c.visibleIndices)
                    desk.guide.restore(codeIndex)
                    val evidence=evidenceGraph(c.steps,"all")
                    val positions=evidence.positions(evidence.vertexSet().toList())
                    check(positions.size==evidence.vertexSet().size && positions.values.toSet().size==positions.size)
                    check(evidence.relations.values.any{it=="supports"})
                    Host.edt {
                        pages.take(5).forEach{shell.goto(it);check(c.session==chosen)}
                        shell.goto("browser")
                    }
                    println("SESSION & GRAPH OK")
                    shell.checkEvidenceArrows(::capture)
                    shell.checkViewPair(::capture)
                    shell.checkReview(codeIndex)
                    shell.preview("Walkthrough", 360, 870) { shell.controls() }
                    shell.preview("Navigation", 240, 870) { shell.navigation() }
                    shell.preview("EvidenceMap", 975, 708) { shell.analysisGraph() }
                    println("GUIDE OK " + desk.guide.frame?.target)
                    check(evidenceGraph(c.steps, "supported").edgeSet().isNotEmpty())
                    check(shell.markdown(c.steps).contains("在[第 1 步导入的样本](#step-1)里"))
                    check(!shell.markdown(c.steps).contains("[[第 1 步]"))
                    check(shell.markdown(c.steps).contains("Ghidra · Decompiler"))
                    check("Unrecorded attempt" !in c.context(4096))
                    val accepted = c.steps.size
                    val comment = c.steps.single { it.d.op=="comment" }.d
                    kotlinx.coroutines.runBlocking { c.run(Model { comment }, single=true) }
                    check(c.engine.paused && c.steps.size==accepted && f.comment=="Review")
                    check(c.writeConflicts.single().failure)
                    check(desk.store.query("SELECT * FROM pending WHERE branch=?",c.branch){1}.isEmpty())
                    c.engine=Agent()
                    c.state="finish"
                    c.persist()
                    shell.status=""
                    println("WRITE CONFLICT OK")
                    println("PIPELINE OK")
                }
                if (System.getenv("REV_EDITS") != null) {
                    val bridge = desk.bridge
                    fun edit(op: String, json: String) =
                        bridge.write(
                            Decision(
                                kotlinx.serialization.json.buildJsonObject {
                                    put("op", kotlinx.serialization.json.JsonPrimitive(op))
                                    put(
                                        "address",
                                        kotlinx.serialization.json.JsonPrimitive(address.toString()),
                                    )
                                    put("payload", kotlinx.serialization.json.JsonPrimitive(json))
                                }
                            ),
                            bridge.p.modificationNumber,
                        )
                    edit(
                        "structure",
                        """{"name":"DemoHeader","size":12,"fields":[{"name":"magic","type":"char[4]","offset":0},{"name":"version","type":"u16","offset":4},{"name":"flags","type":"u16","offset":6},{"name":"size","type":"u32","offset":8}]}""",
                    )
                    val struct =
                        bridge.p.dataTypeManager.getDataType("/RevGuide/DemoHeader")
                            as ghidra.program.model.data.Structure
                    check(
                        struct.length == 12 &&
                            struct.definedComponents.map { it.offset } == listOf(0, 4, 6, 8)
                    )
                    edit(
                        "signature",
                        """{"params":[{"name":"header","type":"DemoHeader*"}],"returns":"int"}""",
                    )
                    check(host.decompile(f).contains("DemoHeader"))
                    edit("rename", """{"name":"check_demo_header"}""")
                    edit("comment", """{"text":"Header check"}""")
                    check(runCatching { edit("comment", """{"text":"Conflict"}""") }.isFailure)
                    check(f.name == "check_demo_header")
                    println("EDITS OK " + host.decompile(f))
                }
                Thread.sleep(750)
                Host.edt {
                    check(host.browser.isShowing)
                    val menu = host.frame.jMenuBar.getMenu(0)
                    menu.isPopupMenuVisible = true
                    check(menu.isPopupMenuVisible)
                    menu.isPopupMenuVisible = false
                    val listing = host.tool.getComponentProvider("Listing")
                    listing.requestFocus()
                    check(listing.isVisible)
                }
                Host.edt {
                    pages.forEach { shell.goto(it) }
                    shell.goto("browser")
                    check(host.browser.isShowing && shell.left.dividerLocation > 0)
                    println(
                        "PANELS " +
                            listOf(
                                shell.left.leftComponent.size,
                                shell.right.rightComponent.size,
                                shell.bottom.bottomComponent.size,
                            )
                    )
                    check(
                        shell.right.rightComponent.width > 200 &&
                            shell.bottom.bottomComponent.height > 75
                    )
                }
                Thread.sleep(800)
                System.getenv("REV_SHOT")?.let {
                    val image = java.awt.Robot().createScreenCapture(host.frame.bounds)
                    javax.imageio.ImageIO.write(image, "png", File(it))
                }
                val originalColor = desk.bridge.evidenceColor.rgb
                val currentProgram = host.active
                val currentAddress = shell.location
                val panelWidths =
                    Host.edt {
                        listOf(
                            shell.left.dividerLocation,
                            shell.right.dividerLocation,
                            shell.bottom.dividerLocation,
                        )
                    }
                Host.edt {
                    shell.checkNativeTheme(false)
                    shell.checkCodeScroll()
                    shell.changeTheme(true)
                }
                Thread.sleep(450)
                Host.edt {
                    check(host.active === currentProgram && currentAddress == shell.location)
                    check(desk.bridge.evidenceColor.rgb != originalColor)
                    check(
                        panelWidths ==
                            listOf(
                                shell.left.dividerLocation,
                                shell.right.dividerLocation,
                                shell.bottom.dividerLocation,
                            )
                    )
                    shell.checkNativeTheme(true)
                    shell.checkCodeScroll()
                    shell.goto("settings")
                    shell.changeTheme(false)
                    shell.goto("browser")
                    check(!generic.theme.ThemeManager.getInstance().isDarkTheme)
                    check(desk.bridge.evidenceColor.rgb == originalColor)
                }
                Thread.sleep(450)
                Host.edt { shell.checkNativeTheme(false) }
                println("THEME OK")
                if (System.getenv("REV_EDITS") != null) {
                    val h = desk.history
                    h.manual(true)
                    check(desk.ctrl.steps.size >= 2)
                    val prior=desk.ctrl.steps.indexOfLast{it.d.op=="decompile"}
                    if(prior>=0){
                        h.seek(prior)
                        val replay=checkNotNull(desk.guide.frame)
                        check(replay.lesson.number==prior+1 && replay.target==shell.location)
                        check(replay.lesson.excerpt.contains("0x4f4d4544"))
                        if (System.getenv("REV_PIPELINE") != null) check(replay.points.size == 3)
                        println("GUIDED REPLAY OK")
                    }
                    h.seek(0)
                    check(
                        !host.active.canSave() &&
                            host.active.dataTypeManager.getDataType("/RevGuide/DemoHeader") == null
                    )
                    h.fork("alternative")
                    check(desk.current!!.id != original.id && host.active.canSave())
                    check(
                        host.active.functionManager.getFunctionAt(address).name !=
                            "check_demo_header"
                    )
                    desk.select(original)
                    check(
                        host.active.functionManager.getFunctionAt(address).name ==
                            "check_demo_header"
                    )
                    val alternative = desk.branches.single { it.name == "alternative" }
                    h.rename(alternative, "test2")
                    h.delete(desk.branches.single { it.name == "test2" })
                    check(desk.branches.none { it.id == alternative.id })
                    println("BRANCH OK")
                }
                check(desk.bridge.neighbors(address.toString()).vertexSet().isNotEmpty())
                check(shell.markdown(desk.ctrl.steps).contains("id=\"step-1\""))
                System.getenv("REV_CATALOG_BASE")?.let { endpoint ->
                    check(java.net.URI(endpoint).host == "127.0.0.1")
                    val selected =
                        Profile(
                            "default",
                            Profile.defaults +
                                mapOf(
                                    "url" to endpoint,
                                    "model" to System.getenv("REV_CATALOG_MODEL"),
                                ),
                        )
                    val resolved = kotlinx.coroutines.runBlocking { Catalog.refresh(selected, "") }
                    resolved.validate()
                    check(resolved.caps != null)
                    desk.ctrl.rememberProfile(resolved)
                    check(Profile.from(shell.prefs) == resolved)
                    println(
                        "DISCOVERY OK window=${resolved.context} output=${resolved.output} prices=${resolved.inputPrice}/${resolved.outputPrice}"
                    )
                }
                for (id in listOf("graph", "report", "settings", "sessions", "browser")) {
                    Host.edt { shell.goto(id) }
                    Thread.sleep(300)
                    if (id == "settings") {
                        capture("Settings")
                        shell.preview("WheelPreference", 760, 405) { shell.content() }
                    }
                }
                val originalSize = host.frame.size
                Host.edt {
                    for (id in listOf("left", "right", "bottom")) {
                        shell.toggle(id)
                        shell.toggle(id)
                    }
                    shell.changeTheme(true)
                    shell.zh = false
                    host.frame.setSize(1000, 690)
                }
                capture("Compact")
                // macOS dispatches the resize after setSize returns. Wait for the new split layout.
                val deadline = System.nanoTime() + 3_000_000_000L
                while (System.nanoTime() < deadline) {
                    val ready =
                        Host.edt {
                            shell.left.width <= 1000 &&
                                shell.right.rightComponent.width >= 265 &&
                                shell.bottom.bottomComponent.height >= 80
                        }
                    if (ready) break
                    Thread.sleep(60)
                }
                Host.edt {
                    check(
                        shell.right.rightComponent.width >= 265 &&
                            shell.bottom.bottomComponent.height >= 80
                    ) {
                        "After resize: ${shell.right.rightComponent.size}, ${shell.bottom.bottomComponent.size}"
                    }
                    shell.toggle("left")
                    shell.toggle("right")
                    shell.toggle("bottom")
                    check(
                        !shell.right.rightComponent.isVisible &&
                            shell.left.leftComponent.isVisible && !shell.sideOpen &&
                            !shell.bottom.bottomComponent.isVisible
                    )
                    shell.goto("home")
                }
                Thread.sleep(360)
                Host.edt{check(shell.left.dividerLocation==78){"Compact width ${shell.left.dividerLocation}"}}
                capture("Night")
                Host.edt {
                    shell.toggle("left")
                    shell.toggle("right")
                    shell.toggle("bottom")
                    shell.changeTheme(false)
                    shell.zh = true
                    host.frame.size = originalSize
                    shell.goto("browser")
                }
                Thread.sleep(360)
                Host.edt{check(shell.left.dividerLocation>=185)}
                println("LAYOUT OK")
                val snap = File(home, "test.gzf")
                host.pack(snap)
                val copy = host.restore(snap, "copy" + System.nanoTime())
                host.open(copy, true)
                check(host.active.functionManager.getFunctionAt(address) != null)
                check(host.frame.jMenuBar.menuCount > 1)
                Thread.sleep(2000)
                uiError.get()?.let { throw it }
                Host.edt { Brand.verify(host.frame) }
                println("SMOKE OK")
                Host.edt {
                    shell.wheelStep = WheelStep.HALF
                    shell.changeTheme(true)
                    shell.pair.close()
                    shell.codeScroll.close()
                    host.shutdown()
                }
                desk.store.close()
                exitProcess(0)
            } else {
                val desk = shell.desk
                java.awt.Desktop.getDesktop().setQuitHandler { _, response ->
                    response.cancelQuit()
                    Host.edt { desk.shutdown() }
                }
                desk.timer.start()
                desk.ctrl.discover(startup = true)
                (desk.branches.find { it.id == shell.prefs["current"] }
                        ?: desk.branches.firstOrNull())
                    ?.let { desk.work { desk.select(it) } }
            }
        } catch (t: Throwable) {
            t.printStackTrace()
            exitProcess(1)
        }
    }
}
