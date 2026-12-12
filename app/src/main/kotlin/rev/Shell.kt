package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.ui.graphics.Color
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

class Shell(val host: Host, val home: File) {
    val config = File(home, "ui.properties")
    val prefs = Properties().apply { if (config.exists()) config.inputStream().use { load(it) } }
    var zh by mutableStateOf(prefs.getProperty("lang", Locale.getDefault().language) == "zh")
    var aiZh by mutableStateOf(prefs.getProperty("agent", "zh") == "zh")
    var dark by mutableStateOf(prefs.getProperty("theme", "dark") == "dark")
    var page by mutableStateOf("browser")
    var status by mutableStateOf("")
    var sample by mutableStateOf("")
    var location by mutableStateOf("")
    val desk = Desk(this)
    val cards = JPanel(CardLayout())
    val frame = host.frame

    fun t(id: String) = labels[id]?.get(if (zh) 2 else 1) ?: id

    val bg
        get() = if (dark) Color(0xff1b2129) else Color(0xffeef2f7)

    val panel
        get() = if (dark) Color(0xff222b37) else Color.White

    val fg
        get() = if (dark) Color(0xffd2dce9) else Color(0xff263448)

    val accent
        get() = if (dark) blue else Color(0xff216099)

    @Synchronized
    fun save() {
        prefs["lang"] = if (zh) "zh" else "en"
        prefs["agent"] = if (aiZh) "zh" else "en"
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

    fun goto(id: String) {
        page = id
        (cards.layout as CardLayout).show(cards, if (id == "browser") "browser" else "page")
        if (id == "browser") host.tool.getComponentProvider("Listing")?.requestFocus()
    }

    fun compose(block: @Composable () -> Unit) =
        ComposePanel().apply {
            minimumSize = Dimension(0, 0)
            setContent {
                MaterialTheme(
                    colors =
                        if (dark) darkColors(primary = blue, surface = panel, onSurface = fg)
                        else lightColors(primary = accent, surface = panel, onSurface = fg)
                ) {
                    Surface(Modifier.fillMaxSize(), color = bg, contentColor = fg) { block() }
                }
            }
        }

    lateinit var left: JSplitPane
    lateinit var right: JSplitPane
    lateinit var bottom: JSplitPane

    fun split(
        id: String,
        a: JComponent,
        b: JComponent,
        size: Int,
        vertical: Boolean = false,
    ): JSplitPane {
        a.minimumSize = Dimension(0, 0)
        b.minimumSize = Dimension(0, 0)
        val split =
            JSplitPane(
                if (vertical) JSplitPane.VERTICAL_SPLIT else JSplitPane.HORIZONTAL_SPLIT,
                a,
                b,
            )
        split.apply {
            border = null
            isContinuousLayout = true
            dividerSize = 5
            background = java.awt.Color(0x12161b)
            setUI(BasicSplitPaneUI())
            (ui as BasicSplitPaneUI).divider.border = null
            resizeWeight = if (id == "left") 0.0 else 1.0
            minimumSize = Dimension(0, 0)
            name = id
            putClientProperty("initial", prefs.getProperty(id)?.toIntOrNull() ?: size)
        }
        return split
    }

    fun mount() {
        val native = host.browser.getComponent(0)
        host.browser.remove(native)
        cards.add(native, "browser")
        cards.add(compose { content() }, "page")
        val stage =
            JPanel(BorderLayout()).apply {
                minimumSize = Dimension(0, 0)
                add(
                    compose {
                            Row(
                                Modifier.background(panel).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(t(page), fontWeight = FontWeight.Medium)
                                Spacer(Modifier.weight(1f))
                                Text(this@Shell.location, color = accent, fontSize = 13.sp)
                                Text(
                                    "   ● " + t(if (desk.history.live) "live" else "history"),
                                    color = if (desk.history.live) green else gold,
                                    fontSize = 14.sp,
                                )
                                IconButton({
                                    right.dividerLocation =
                                        if (right.width - right.dividerLocation < 30)
                                            right.width - 325
                                        else right.width
                                }) {
                                    Icon(Icons.Default.Person, t("agent"))
                                }
                            }
                        }
                        .apply { preferredSize = Dimension(480, 44) },
                    BorderLayout.NORTH,
                )
                add(cards)
            }
        bottom = split("bottom", stage, compose { timeline() }, 110, true)
        right = split("right", bottom, compose { controls() }, 315)
        left = split("left", compose { sidebar() }, right, 218)
        host.browser.add(
            compose { rail() }.apply { preferredSize = Dimension(54, 430) },
            BorderLayout.WEST,
        )
        host.browser.add(left)
        frame.rootPane.registerKeyboardAction(
            { importSample() },
            KeyStroke.getKeyStroke("meta shift O"),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )
        frame.rootPane.registerKeyboardAction(
            { goto("settings") },
            KeyStroke.getKeyStroke("meta COMMA"),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )
        frame.rootPane.registerKeyboardAction(
            { if (desk.ctrl.running) desk.ctrl.interrupt(false) else desk.ctrl.start() },
            KeyStroke.getKeyStroke("meta ENTER"),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )
        frame.minimumSize = Dimension(980, 660)
        host.show()
        if (desk.branches.isEmpty()) goto("overview")
        SwingUtilities.invokeLater {
            frame.validate()
            listOf(left, right, bottom).forEach { split ->
                with(split) {
                    val w = getClientProperty("initial") as Int
                    val len = if (this === bottom) height else width
                    dividerLocation =
                        if (this === left) w else (len - w - dividerSize).coerceAtLeast(0)
                    doLayout()
                    validate()
                    addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY) {
                        val n = if (this === bottom) height else width
                        prefs[name] =
                            (if (this === left) dividerLocation
                                else n - dividerSize - dividerLocation)
                                .toString()
                    }
                }
            }
        }
    }

    @Composable
    fun rail() {
        Column(
            Modifier.fillMaxSize()
                .background(if (dark) Color(0xff171c23) else panel)
                .padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            listOf(
                    Icons.Default.Menu to "workspace",
                    Icons.Default.Add to "import",
                    Icons.Default.Search to "search",
                    Icons.Default.List to "sessions",
                    Icons.Default.DateRange to "timeline",
                )
                .forEach { (icon, id) ->
                    IconButton({
                        when (id) {
                            "workspace" ->
                                left.dividerLocation = if (left.dividerLocation < 25) 218 else 0
                            "import" -> importSample()
                            "timeline" ->
                                bottom.dividerLocation =
                                    if (bottom.height - bottom.dividerLocation < 30)
                                        bottom.height - 115
                                    else bottom.height
                            else -> goto(id)
                        }
                    }) {
                        Icon(icon, t(id), tint = if (id == page) accent else muted)
                    }
                }
            Spacer(Modifier.weight(1f))
            IconButton({ goto("settings") }) {
                Icon(Icons.Default.Settings, t("settings"), tint = muted)
            }
        }
    }

    @Composable
    fun item(title: String, selected: Boolean = false, color: Color = fg, action: () -> Unit) {
        Text(
            title,
            Modifier.fillMaxWidth()
                .background(
                    if (selected) if (dark) Color(0xff354b63) else Color(0xffdcecff)
                    else Color.Transparent,
                    RoundedCornerShape(6.dp),
                )
                .clickable(onClick = action)
                .padding(12.dp, 9.dp),
            color = if (selected) accent else color,
            fontSize = 14.sp,
        )
    }

    @Composable
    fun sidebar() {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp, 18.dp)) {
            Text(
                t("workspace"),
                Modifier.padding(10.dp),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            item("＋  " + t("import"), color = accent) { importSample() }
            desk.branches
                .distinctBy { it.sample }
                .forEach { b ->
                    item(
                        (if (b.sample == desk.current?.sample) "▾  " else "▸  ") + b.file,
                        color = if (b.sample == desk.current?.sample) accent else fg,
                    ) {
                        if (b.sample == desk.current?.sample && host.active?.isClosed == false)
                            goto("overview")
                        else desk.work { desk.select(b) }
                    }
                }
            pages.take(5).forEach { id -> item(t(id), page == id) { goto(id) } }
            Spacer(Modifier.height(22.dp))
            Text(t("hyp"), Modifier.padding(10.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            desk.ctrl.steps.take(desk.history.index + 1).hypotheses().forEach { (title, v) ->
                item("●  " + title, color = phaseColor(v.value.phase)) { jump(v.index) }
            }
        }
    }

    @Composable
    fun card(title: String, body: String) {
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(8.dp)).padding(15.dp)) {
            Text(title, color = accent, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Spacer(Modifier.height(7.dp))
            Text(body, fontSize = 14.sp, lineHeight = 21.sp)
        }
    }

    @Composable
    fun settings() {
        listOf("language", "answer", "theme").forEachIndexed { i, id ->
            Text(t(id), fontWeight = FontWeight.Bold)
            Row {
                val v = listOf(zh, aiZh, dark)[i]
                listOf(true, false).forEach { option ->
                    TextButton({
                        when (i) {
                            0 -> zh = option
                            1 -> aiZh = option
                            else -> dark = option
                        }
                        save()
                    }) {
                        Text(
                            (if (v == option) "●  " else "○  ") +
                                if (i == 2) t(if (option) "dark" else "light")
                                else if (option) "简体中文" else "English"
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun content() {
        if (page == "overview" && sample.isBlank()) {
            Column(
                Modifier.fillMaxSize().padding(42.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("RevGuide", color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    t("welcome"),
                    Modifier.padding(vertical = 12.dp),
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                )
                Text(t("intro"), color = muted, lineHeight = 24.sp)
                Spacer(Modifier.height(26.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button({ importSample() }, enabled = !desk.busy) { Text("＋ " + t("folder")) }
                    TextButton({ goto("settings") }) { Text(t("connect") + " ↗") }
                }
                if (desk.busy) LinearProgressIndicator(Modifier.padding(top = 16.dp))
                Text(
                    "ARM64   ELF  /  SO  /  Mach-O      ·      x86-64   PE",
                    Modifier.padding(top = 28.dp),
                    fontSize = 13.sp,
                    color = muted,
                )
            }
            return
        }
        if (page == "graph") {
            analysisGraph()
            return
        }
        if (page == "report") {
            report()
            return
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(t(page), fontSize = 23.sp, fontWeight = FontWeight.Bold)
            when (page) {
                "sessions" -> {
                    branches()
                    val ctrl = desk.ctrl
                    Text(
                        ctrl.profile["model"] +
                            "  ·  " +
                            ctrl.steps.sumOf { it.d.input + it.d.output } +
                            " tokens  ·  USD %.4f".format(ctrl.steps.sumOf { it.cost })
                    )
                    TextButton({ if (!desk.busy) ctrl.resume(Session("", "", "ready")) }) {
                        Text("＋ " + t("new"))
                    }
                    ctrl.sessions.forEach { session ->
                        item(
                            t(session.state) + "  ·  " + session.goal,
                            ctrl.session == session.id,
                        ) {
                            if (!desk.busy) ctrl.resume(session)
                        }
                    }
                    if (ctrl.sessions.isEmpty()) Text(t("noData"))
                    val conflicts =
                        ctrl.steps.withIndex().filter {
                            it.value.d.op in writes && it.value.result.startsWith("Error:")
                        }
                    if (conflicts.isNotEmpty()) Text(t("review"))
                    conflicts.forEach { (i, s) ->
                        item("#${i+1}  ${s.result}", color = gold) { jump(i) }
                    }
                }
                "settings" -> {
                    settings()
                    providerSettings()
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

    fun importSample() {
        val picker = JFileChooser()
        if (picker.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            desk.work { desk.add(picker.selectedFile) }
        }
    }
}
