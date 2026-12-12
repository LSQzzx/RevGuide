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
                    println("THEME RESTART OK")
                    val original = desk.branches.single { it.id == shell.prefs["current"] }
                    desk.select(original)
                    check(desk.bridge.functions("check_demo_header").isNotEmpty())
                    check(desk.bridge.p.dataTypeManager.getDataType("/RevGuide/DemoHeader") != null)
                    check(desk.ctrl.steps.size > 3)
                    desk.history.seek(0)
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
                    val image = java.awt.Robot().createScreenCapture(host.frame.bounds)
                    javax.imageio.ImageIO.write(image, "png", File(folder, "$page.png"))
                }
                capture("Home")
                if (System.getenv("REV_KEYS") != null) {
                    // Focus handoff is asynchronous when another application owns the desktop.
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
                        val target = requireNotNull(keyboard.focusOwner)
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
                                    "context" to "4096",
                                    "output" to "512",
                                ),
                        )
                    ctrl.goal =
                        "Read decompile at ${f.entryPoint}, then finish with a brief description of what it checks."
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withTimeout(240000) {
                            OpenModel(ctrl.profile, "", false).use { ctrl.run(it) }
                        }
                    }
                    println("MODEL " + ctrl.steps.map { it.d.op + " " + it.d.assessment })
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
                    c.goal = "Review the file header"
                    val actions = listOf("decompile", "comment", "finish").iterator()
                    val test = Model {
                        val op = actions.next()
                        Decision(
                            obj(
                                """{"op":"$op","address":"$address","objective":"Read header","hypothesis":"Header check","state":"supported","evidence":[${if(op=="decompile")1 else c.steps.size}],"payload":"{\"text\":\"Review\",\"scope\":\"function\"}"}"""
                            )
                        )
                    }
                    kotlinx.coroutines.runBlocking { c.run(test) }
                    check(c.state == "finish" && c.steps.last().snapshot.isNotEmpty())
                    check(f.comment == "Review")
                    check(evidenceGraph(c.steps, "supported").edgeSet().isNotEmpty())
                    check(shell.markdown(c.steps).contains("[#1](#step-1)"))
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
                    if (id == "settings") capture("Settings")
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
                            !shell.left.leftComponent.isVisible &&
                            !shell.bottom.bottomComponent.isVisible
                    )
                    shell.goto("home")
                }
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
                    shell.changeTheme(true)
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
