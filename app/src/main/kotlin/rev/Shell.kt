package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Dimension
import java.io.File
import java.util.*
import javax.swing.*
import javax.swing.plaf.basic.BasicSplitPaneUI

val blue = Color(0xff82bce8)
val gold = Color(0xffecc374)
val green = Color(0xff80cfa4)
val muted = Color(0xff90a2b9)
val pages = listOf("overview", "browser", "graph", "sessions", "report", "settings", "search")
val labels =
    object {}
        .javaClass
        .getResourceAsStream("/labels.tsv")!!
        .bufferedReader()
        .readLines()
        .filter { it.isNotBlank() }
        .map { it.split('|') }
        .associateBy { it.first() }

class Shell(val host: Host, val home: File, val prefs: Properties) {
    val config = File(home, "ui.properties")
    var zh by mutableStateOf(prefs.getProperty("lang", Locale.getDefault().language) == "zh")
    var aiZh by mutableStateOf(prefs.getProperty("agent", "zh") == "zh")
    var dark by mutableStateOf(prefs.getProperty("theme", "light") == "dark")
        private set

    fun changeTheme(night: Boolean) {
        check(SwingUtilities.isEventDispatchThread())
        motion.cancel()
        // A look-and-feel switch installs new Swing UIs, including on our custom splitters.
        // Avoid persisting their transient sizes while the native component tree is updated.
        layingOut = true
        try {
            NativeTheme.apply(night)
            dark = night
            for (split in listOf(left, right, bottom)) styleDivider(split)
        } finally {
            layingOut = false
            arrange()
            host.browser.revalidate()
            host.browser.repaint()
        }
        save()
    }

    var page by mutableStateOf("browser")
    var status by mutableStateOf("")
    var sample by mutableStateOf("")
    var location by mutableStateOf("")
    val desk = Desk(this)
    val cards = JPanel(CardLayout())
    internal val reportScroll = ReportScroll()
    internal val arrows = EvidenceOverlay(this)
    internal val pair = ViewPair(this)
    internal var showArrows by mutableStateOf(prefs["guide.arrows"] != "false")
    private val reportCard = JPanel(BorderLayout())
    val frame = host.frame
    // A minimized Swing frame can still report isShowing. Check the state on the EDT.
    internal val minimized get() = frame.extendedState and java.awt.Frame.ICONIFIED != 0
    internal var wheelStep by mutableStateOf(WheelStep.saved(prefs.getProperty("wheel.step")))
    internal val codeScroll = CodeScroll(host) { wheelStep }

    fun t(id: String) = labels[id]?.get(if (zh) 2 else 1) ?: id

    val bg
        get() = if (dark) Color(0xff202122) else Color(0xffffffff)

    val panel
        get() = if (dark) Color(0xff292a2d) else Color(0xfff5f6f7)

    val fg
        get() = if (dark) Color(0xffececec) else Color(0xff202020)

    val accent
        get() = if (dark) blue else Color(0xff2868b1)

    @Synchronized
    fun save() {
        prefs["lang"] = if (zh) "zh" else "en"
        prefs["agent"] = if (aiZh) "zh" else "en"
        prefs["wheel.step"] = wheelStep.name
        prefs["theme"] = if (dark) "dark" else "light"
        val temp = File.createTempFile("prefs", ".tmp", home)
        temp.outputStream().use { prefs.store(it, null) }
        java.nio.file.Files.move(
            temp.toPath(),
            config.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
        )
    }

    private var mounted = false
    private var layingOut = false
    var sideOpen by mutableStateOf(prefs["show.left"] != "false")
    var agentOpen by mutableStateOf(prefs["show.right"] != "false")
    var timeOpen by mutableStateOf(prefs["show.bottom"] != "false")
    val analyzing
        get() = sample.isNotBlank() && page !in listOf("home", "settings")

    var previous = "home"
    var draft by mutableStateOf("")
    var attached by mutableStateOf<File?>(null)
    var dragging by mutableStateOf(false)

    // Split widths change independently of evidence. Keep the index across rail transitions.
    internal val navigationHypotheses by derivedStateOf {
        val steps = desk.ctrl.steps.toList()
        val end = (desk.history.index + 1).coerceIn(0, steps.size)
        steps.subList(0, end).hypotheses(desk.ctrl.visibleIndices.toSet())
    }
    internal val hints = ButtonHints(this)
    internal val motion = WorkspaceMotion(this)

    // Finish the Compose pointer dispatch before changing the component hierarchy.
    fun toggleFromButton(id: String) {
        SwingUtilities.invokeLater { if (!desk.closing) toggle(id) }
    }

    fun toggle(id: String) {
        fun change() {
            when (id) {
                "left" -> sideOpen = !sideOpen
                "right" -> agentOpen = !agentOpen
                "bottom" -> timeOpen = !timeOpen
            }
            prefs["show.$id"] = when (id) {
                "left" -> sideOpen
                "right" -> agentOpen
                else -> timeOpen
            }.toString()
            arrange()
        }
        if (mounted && id != "bottom") motion.transition(id == "left", ::change)
        else {
            motion.cancel()
            change()
        }
    }

    fun showAgent() {
        if (!agentOpen) toggle("right")
    }

    fun goto(id: String) {
        motion.cancel()
        if (id == "settings" || id == "home") desk.history.replay = false
        if (id == "settings" && page != "settings") previous = page
        // Hidden Swing cards do not necessarily advance the Compose frame clock.
        // Remove the previous reader explicitly instead of waiting for it to recompose.
        if (reportCard.componentCount > 0) {
            reportCard.removeAll()
            reportScroll.list = null
        }
        page = id
        if (id == "report") {
            val reader = compose { report() }
            val surface =
                JPanel(BorderLayout()).apply {
                    add(reader)
                    add(reportScroll.bar, BorderLayout.EAST)
                }
            reportCard.add(JLayer<JComponent>(surface, reportScroll), BorderLayout.CENTER)
            SwingUtilities.invokeLater { if (reader.isShowing) reader.requestFocusInWindow() }
            reportCard.revalidate()
        }
        val card =
            when (id) {
                "browser",
                "report" -> id
                else -> "page"
            }
        (cards.layout as CardLayout).show(cards, card)
        arrange()
        if (id == "browser" && !minimized) {
            val current = desk.guide.frame
            val primary = current?.points?.primaryViews()?.firstOrNull()
            if (desk.guide.follow && current != null) {
                pair.arrange(current)
                arrows.follow(current)
            }
            val name = if (pair.comparing) primary?.provider else null
            host.tool.getComponentProvider(name ?: "Listing")?.requestFocus()
        }
        if (id == "home")
            SwingUtilities.invokeLater {
                if (page == "home") cards.getComponent(1).requestFocusInWindow()
            }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    fun compose(block: @Composable () -> Unit) =
        ComposePanel().apply {
            minimumSize = Dimension(0, 0)
            val pane = this
            setContent {
                val scheme = if (dark) darkColors() else lightColors()
                MaterialTheme(
                    colors =
                        scheme.copy(
                            primary = fg,
                            onPrimary = bg,
                            background = bg,
                            surface = bg,
                            onSurface = fg,
                            onBackground = fg,
                            secondary = accent,
                        ),
                    shapes =
                        Shapes(
                            small = androidx.compose.foundation.shape.RoundedCornerShape(9.dp),
                            medium = RoundedCornerShape(12.dp),
                        ),
                    typography =
                        Typography(
                            body1 =
                                androidx.compose.ui.text.TextStyle(
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                ),
                            button =
                                androidx.compose.ui.text.TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                        ),
                ) {
                    val surface = Modifier.fillMaxSize()
                        .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) {
                            motion.scroll(pane)
                        }
                    Surface(surface, color = bg, contentColor = fg) { block() }
                }
            }
        }

    lateinit var left: JSplitPane
    lateinit var right: JSplitPane
    lateinit var bottom: JSplitPane

    private fun styleDivider(split: JSplitPane) {
        val id = split.name
        val vertical = split.orientation == JSplitPane.VERTICAL_SPLIT
        with(split) {
            setUI(
                object : BasicSplitPaneUI() {
                    override fun createDefaultDivider() =
                        object : javax.swing.plaf.basic.BasicSplitPaneDivider(this) {
                            override fun paint(g: java.awt.Graphics) {
                                g.color = java.awt.Color((if (id == "left") nav else bg).toArgb())
                                g.fillRect(0, 0, width, height)
                                g.color = java.awt.Color(line.toArgb())
                                if (vertical) g.drawLine(0, 2, width, 2)
                                else g.drawLine(2, 0, 2, height)
                            }
                        }
                }
            )
            border = null
            (ui as BasicSplitPaneUI).divider.border = null
        }
    }

    private fun split(
        id: String,
        a: JComponent,
        b: JComponent,
        vertical: Boolean = false,
    ): JSplitPane {
        a.minimumSize = Dimension(0, 0)
        b.minimumSize = Dimension(0, 0)
        return JSplitPane(
                if (vertical) JSplitPane.VERTICAL_SPLIT else JSplitPane.HORIZONTAL_SPLIT,
                a,
                b,
            )
            .apply {
                name = id
                styleDivider(this)
                dividerSize = 5
                isContinuousLayout = true
                resizeWeight = if (id == "left") 0.0 else 1.0
                minimumSize = Dimension(0, 0)
                addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY) {
                    if (mounted && !layingOut && dividerSize > 0) {
                        val px =
                            if (id == "left") dividerLocation
                            else (if (vertical) height else width) - dividerLocation - dividerSize
                        if (px >= if (vertical) 75 else 155) prefs["size.$id"] = px.toString()
                    }
                }
            }
    }

    private fun arrange() {
        if (!mounted) return
        layingOut = true
        try {
            fun place(
                split: JSplitPane,
                child: java.awt.Component,
                open: Boolean,
                size: Int,
                low: Int,
                high: Int,
            ) {
                child.minimumSize =
                    when {
                        !open -> Dimension(0, 0)
                        split === bottom -> Dimension(0, low)
                        else -> Dimension(low, 0)
                    }
                child.isVisible = open
                split.dividerSize = if (open) 5 else 0
                val length = if (split === bottom) split.height else split.width
                val extent =
                    if (open)
                        (prefs.getProperty("size." + split.name)?.toIntOrNull() ?: size).coerceIn(
                            low,
                            high.coerceAtLeast(low),
                        )
                    else 0
                split.dividerLocation =
                    if (split === left) extent
                    else (length - extent - split.dividerSize).coerceAtLeast(0)
                split.doLayout()
                split.validate()
            }
            if (!sideOpen) {
                left.leftComponent.isVisible = true
                left.leftComponent.minimumSize = Dimension(0, 0)
                left.dividerSize = 0
                left.dividerLocation = 78
                left.doLayout()
            } else place(left, left.leftComponent, true, 246, 185, left.width / 3)
            place(right, right.rightComponent, analyzing && agentOpen, 366, 265, right.width - 430)
            place(bottom, bottom.bottomComponent, analyzing && timeOpen, 98, 86, bottom.height / 3)
        } finally {
            layingOut = false
        }
    }

    fun mount() {
        val native = host.browser.getComponent(0)
        host.browser.remove(native)
        val guidedBrowser =
            JPanel(BorderLayout()).apply {
                add(
                    compose { guideBar() }.apply { preferredSize = Dimension(400, 66) },
                    BorderLayout.NORTH,
                )
                add(arrows.wrap(native as JComponent))
            }
        cards.add(guidedBrowser, "browser")
        val view = compose { if (page != "report" && page != "browser") content() }
        installDrop(view)
        cards.add(view, "page")
        cards.add(reportCard, "report")
        val stage =
            JPanel(BorderLayout()).apply {
                add(
                    compose { header() }.apply { preferredSize = Dimension(450, 56) },
                    BorderLayout.NORTH,
                )
                add(cards)
            }
        bottom = split("bottom", stage, compose { timeline() }, true)
        right = split("right", bottom, compose {
            CompositionLocalProvider(LocalArrows provides arrows) {
                Box(Modifier.fillMaxSize()) {
                    controls()
                    evidencePreview()
                }
            }
        })
        left = split("left", compose { navigation() }, right)
        bottom.minimumSize = Dimension(370, 0)
        right.minimumSize = Dimension(645, 0)
        host.browser.add(motion.wrap(left))
        fun shortcut(key: String, block: () -> Unit) {
            frame.rootPane.registerKeyboardAction(
                { block() },
                KeyStroke.getKeyStroke(key),
                JComponent.WHEN_IN_FOCUSED_WINDOW,
            )
        }
        val root = frame.rootPane
        root.putClientProperty("apple.awt.fullWindowContent", true)
        root.putClientProperty("apple.awt.transparentTitleBar", true)
        root.putClientProperty("apple.awt.windowTitleVisible", false)
        shortcut("meta shift O") { importSample() }
        shortcut("meta COMMA") { goto("settings") }
        shortcut("meta N") { goto("home") }
        shortcut("meta shift F") { goto("search") }
        shortcut("meta ENTER") {
            when {
                analyzing && agentOpen && desk.chat.pinned != null -> desk.chat.send()
                desk.ctrl.running -> desk.ctrl.interrupt(false)
                page == "home" -> submitDraft()
                analyzing -> desk.ctrl.start()
            }
        }
        frame.minimumSize = Dimension(980, 660)
        frame.addWindowFocusListener(
            object : java.awt.event.WindowAdapter() {
                override fun windowGainedFocus(e: java.awt.event.WindowEvent) {
                    frame.removeWindowFocusListener(this)
                    SwingUtilities.invokeLater { if (page == "home") view.requestFocusInWindow() }
                }
            }
        )
        // Put the editor in the component tree before AWT chooses its first focus owner.
        if (desk.branches.isEmpty()) goto("home")
        frame.focusTraversalPolicy =
            object : LayoutFocusTraversalPolicy() {
                override fun getDefaultComponent(
                    container: java.awt.Container
                ): java.awt.Component? =
                    if (page == "home" && view.isVisible) view
                    else super.getDefaultComponent(container)
            }
        frame.addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowIconified(e: java.awt.event.WindowEvent) {
                hints.hide()
                desk.guide.suspendPresentation()
                pair.endRestore()
                arrows.suspendTracking()
            }

            override fun windowDeiconified(e: java.awt.event.WindowEvent) {
                SwingUtilities.invokeLater {
                    if (desk.closing || minimized || !frame.isShowing) return@invokeLater
                    desk.guide.resumePresentation()
                    arrows.resumeTracking()
                }
            }
        })
        host.show()
        codeScroll.start()
        SwingUtilities.invokeLater {
            frame.validate()
            pair.start()
            if (page == "home") view.requestFocusInWindow()
            mounted = true
            arrange()
            frame.addComponentListener(
                object : java.awt.event.ComponentAdapter() {
                    override fun componentResized(e: java.awt.event.ComponentEvent) {
                        SwingUtilities.invokeLater { arrange() }
                    }
                }
            )
        }
    }

    fun choose(): File? {
        val dialog = java.awt.FileDialog(frame, t("attach"), java.awt.FileDialog.LOAD)
        try {
            dialog.isVisible = true
            return dialog.files.firstOrNull()
        } finally {
            dialog.dispose()
        }
    }

    fun importSample() {
        if (!desk.busy) choose()?.let { file -> desk.work { desk.add(file) } }
    }

    fun submitDraft() {
        if (desk.busy) return
        val file = attached ?: choose() ?: return
        val prompt = draft
        desk.work {
            desk.add(file)
            Host.edt {
                desk.ctrl.input = prompt
                draft = ""
                attached = null
                showAgent()
            }
        }
    }

    private fun installDrop(view: JComponent) {
        val flavor = java.awt.datatransfer.DataFlavor.javaFileListFlavor
        java.awt.dnd.DropTarget(
            view,
            object : java.awt.dnd.DropTargetAdapter() {
                override fun dragEnter(e: java.awt.dnd.DropTargetDragEvent) {
                    dragging = page == "home" && !desk.busy && e.isDataFlavorSupported(flavor)
                    if (!dragging) e.rejectDrag()
                    else e.acceptDrag(java.awt.dnd.DnDConstants.ACTION_COPY)
                }

                override fun dragExit(e: java.awt.dnd.DropTargetEvent) {
                    dragging = false
                }

                override fun drop(e: java.awt.dnd.DropTargetDropEvent) {
                    if (!dragging) {
                        e.rejectDrop()
                        return
                    }
                    dragging = false
                    e.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY)
                    val file =
                        runCatching {
                                (e.transferable.getTransferData(flavor) as List<*>).singleOrNull()
                                    as? File
                            }
                            .getOrNull()
                    if (file != null && file.isFile) {
                        attached = file
                        status = ""
                        e.dropComplete(true)
                    } else {
                        status = t("drop")
                        e.dropComplete(false)
                    }
                }
            },
        )
    }

    @Composable
    fun item(title: String, selected: Boolean = false, color: Color = fg, action: () -> Unit) {
        Text(
            title,
            Modifier.fillMaxWidth()
                .background(
                    if (selected) this.selected else Color.Transparent,
                    RoundedCornerShape(6.dp),
                )
                .clickable(onClick = action)
                .padding(12.dp, 9.dp),
            color = if (selected) accent else color,
            fontSize = 14.sp,
        )
    }

    @Composable
    fun card(title: String, body: String) {
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(8.dp)).padding(15.dp)) {
            Text(title, color = fg, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Spacer(Modifier.height(7.dp))
            Text(body, fontSize = 14.sp, lineHeight = 21.sp)
        }
    }

    @Composable
    fun settings() {
        Text(t("general"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.fillMaxWidth()
                .border(1.dp, line, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp)
        ) {
            listOf("language", "answer", "theme").forEachIndexed { i, id ->
                if (i != 0) Divider(color = line)
                Row(
                    Modifier.fillMaxWidth().height(62.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Glyph(listOf("language", "spark", "theme")[i], 17, quiet)
                    Text(t(id), Modifier.weight(1f))
                    val value = listOf(zh, aiZh, dark)[i]
                    Row(Modifier.background(panel, RoundedCornerShape(9.dp)).padding(3.dp)) {
                        listOf(true, false).forEach { v ->
                            val label =
                                if (i == 2) t(if (v) "dark" else "light")
                                else if (v) "简体中文" else "English"
                            val selected = value == v
                            Text(
                                label,
                                hit(
                                        Modifier.background(
                                            if (selected) bg else Color.Transparent,
                                            RoundedCornerShape(7.dp),
                                        ),
                                        radius = 7,
                                    ) {
                                        if (i == 2) changeTheme(v)
                                        else {
                                            if (i == 0) zh = v else aiZh = v
                                            save()
                                        }
                                    }
                                    .padding(13.dp, 5.dp),
                                fontSize = 13.sp,
                                color = if (selected) fg else quiet,
                            )
                        }
                    }
                }
            }
            Divider(color = line)
            Column(
                Modifier.fillMaxWidth().padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Glyph("browser", 17, quiet)
                    Text(t("wheelSpeed"), fontWeight = FontWeight.Medium)
                }
                Row(
                    Modifier.panelHorizontal(rememberScrollState())
                        .background(panel, RoundedCornerShape(9.dp))
                        .padding(3.dp)
                ) {
                    WheelStep.entries.forEach { speed ->
                        val active = wheelStep == speed
                        Text(
                            t(speed.label),
                            hit(
                                    Modifier.background(
                                        if (active) bg else Color.Transparent,
                                        RoundedCornerShape(7.dp),
                                    ),
                                    radius = 7,
                                ) {
                                    wheelStep = speed
                                    save()
                                }
                                .padding(13.dp, 6.dp),
                            fontSize = 13.sp,
                            color = if (active) fg else quiet,
                        )
                    }
                }
                Text(t("wheelHint"), fontSize = 12.sp, lineHeight = 18.sp, color = quiet)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(t("models"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }

    @Composable
    fun content() {
        if (page == "home") {
            landing()
            return
        }
        if (page == "search" && sample.isBlank()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Glyph("search", 30, quiet)
                    Text(t("searchEmpty"), color = quiet)
                    Button({ importSample() }) { Text(t("folder")) }
                }
            }
            return
        }
        if (page == "graph") {
            analysisGraph()
            return
        }
        Column(
            Modifier.fillMaxSize()
                .panelVertical(rememberScrollState())
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (status.isNotBlank() && !analyzing && page != "settings") Text(status, color = warn)
            when (page) {
                "sessions" -> {
                    branches()
                    val ctrl = desk.ctrl
                    val usage = ctrl.usage
                    val total =
                        if (usage.missing == 0) "USD %.6f".format(usage.usd)
                        else if (usage.usd > 0) "USD %.6f · ".format(usage.usd) + t("partialCost")
                        else t("unpriced")
                    card(
                        t("usage"),
                        "${t("inputTokens")} ${usage.input}  ·  ${t("cachedTokens")} ${usage.cached}  ·  ${t("outputTokens")} ${usage.output}\n${t("estimate")} $total",
                    )
                    if (ctrl.promptLimit > 0)
                        Text(
                            t("budget") + "  ${ctrl.promptSize} / ${ctrl.promptLimit}",
                            color = quiet,
                        )
                    TextButton({ ctrl.chooseSession(Session("", "", "ready")) }) {
                        Text("＋ " + t("new"))
                    }
                    ctrl.sessions.forEach { session ->
                        item(
                            t(session.state) + "  ·  " + session.goal,
                            ctrl.session == session.id,
                        ) {
                            ctrl.chooseSession(session)
                        }
                    }
                    if (ctrl.sessions.isEmpty()) Text(t("noData"))
                    val conflicts = ctrl.writeConflicts.filter { it.session == ctrl.session }
                    if (conflicts.isNotEmpty()) Text(t("review"))
                    conflicts.forEach { s ->
                        Text(attemptNotice(Attempt(s)), color = gold, fontSize = 13.sp)
                        if (s.d.at.isNotBlank())
                            TextButton({
                                goto("browser")
                                desk.work { desk.bridge.focus(s.d.at) }
                            }) {
                                Text(s.d.at + " ↗")
                            }
                    }
                }
                "settings" -> {
                    settings()
                    providerSettings()
                    Divider(color = line)
                    card(t("engine"), "Ghidra 12.1.2    ·    " + System.getProperty("os.arch"))
                    card(
                        t("storage"),
                        home.path + "\n%.1f MB".format(desk.history.bytes / 1048576.0),
                    )
                    TextButton({ java.awt.Desktop.getDesktop().open(home) }) {
                        Text(t("showFiles"))
                    }
                }
                "overview",
                "search" -> {
                    if (page == "overview") card(sample, desk.info.ifBlank { t("open") })
                    if (sample.isNotEmpty()) {
                        var q by remember { mutableStateOf("") }
                        OutlinedTextField(
                            q,
                            { q = it },
                            label = { Text(t("address")) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton({
                            desk.work {
                                desk.results = desk.bridge.functions(q)
                                if (desk.results.isEmpty() && q.isNotBlank()) {
                                    desk.bridge.focus(q)
                                    Host.edt { goto("browser") }
                                }
                            }
                        }) {
                            Text(t("search"))
                        }
                        desk.results.forEach { row ->
                            item(row) {
                                desk.work {
                                    desk.bridge.focus(row.substringBefore(" "))
                                    Host.edt { goto("browser") }
                                }
                            }
                        }
                    }
                }
                else -> Text(if (sample.isBlank()) t("open") else t("noData"))
            }
        }
    }
}
