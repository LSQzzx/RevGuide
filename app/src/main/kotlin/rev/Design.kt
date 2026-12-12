package rev

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** One monochrome stroke weight for navigation, playback and composer controls. */
private val paths =
    mapOf(
        "sidebar" to "M5 4H19Q21 4 21 6V18Q21 20 19 20H5Q3 20 3 18V6Q3 4 5 4ZM9 4V20",
        "agent" to "M5 4H19Q21 4 21 6V18Q21 20 19 20H5Q3 20 3 18V6Q3 4 5 4ZM15 4V20",
        "new" to
            "M13 4H6Q3 4 3 7V18Q3 21 6 21H17Q20 21 20 18V11M9 15L10 11L18 3Q19 2 20.5 3.5Q22 5 21 6L13 14Z",
        "import" to "M12 4V20M4 12H20",
        "search" to "M17.5 10.5A7 7 0 1 1 3.5 10.5A7 7 0 1 1 17.5 10.5M16 16L21 21",
        "overview" to "M4 4H10V10H4ZM14 4H20V10H14ZM4 14H10V20H4ZM14 14H20V20H14Z",
        "browser" to "M8 6L2 12L8 18M16 6L22 12L16 18M14 4L10 20",
        "graph" to
            "M14.5 5A2.5 2.5 0 1 1 9.5 5A2.5 2.5 0 1 1 14.5 5M8 18A2.5 2.5 0 1 1 3 18A2.5 2.5 0 1 1 8 18M21 18A2.5 2.5 0 1 1 16 18A2.5 2.5 0 1 1 21 18M12 8V12M5.5 15V12H18.5V15",
        "report" to "M14 3H6Q4 3 4 5V19Q4 21 6 21H18Q20 21 20 19V9L14 3V9H20M8 12H16M8 16H14",
        "file" to "M14 3H6Q4 3 4 5V19Q4 21 6 21H18Q20 21 20 19V9L14 3V9H20",
        "sessions" to "M21 11Q21 19 12 19H9L4 22L5 17Q3 15 3 11Q3 3 12 3Q21 3 21 11Z",
        "folder" to "M3 6Q3 4 5 4H10L13 7H19Q21 7 21 9V18Q21 20 19 20H5Q3 20 3 18ZM3 10H21",
        "settings" to
            "M3 6H7M11 6H21M3 12H13M17 12H21M3 18H6M10 18H21M11 6A2 2 0 1 1 7 6A2 2 0 1 1 11 6M17 12A2 2 0 1 1 13 12A2 2 0 1 1 17 12M10 18A2 2 0 1 1 6 18A2 2 0 1 1 10 18",
        "branch" to
            "M5 6A2 2 0 1 0 9 6A2 2 0 1 0 5 6M5 18A2 2 0 1 0 9 18A2 2 0 1 0 5 18M15 6A2 2 0 1 0 19 6A2 2 0 1 0 15 6M7 8V16M17 8Q17 13 12 13Q7 13 7 16",
        "timeline" to "M4 7A9 9 0 1 1 3 15M3 3V8H8M12 7V12L16 14",
        "down" to "M6 9L12 15L18 9",
        "close" to "M6 6L18 18M6 18L18 6",
        "run" to "M12 20V4M5 11L12 4L19 11",
        "step" to "M6 5L15 12L6 19ZM19 5V19",
        "prev" to "M18 5L9 12L18 19ZM5 5V19",
        "play" to "M7 5L18 12L7 19Z",
        "pause" to "M8 5V19M16 5V19",
        "stop" to "M6 6H18V18H6Z",
        "check" to "M4 12L10 18L20 6",
        "spark" to "M10 3Q10 12 2 13Q10 13 10 22Q10 13 18 13Q10 12 10 3ZM18 2V8M15 5H21",
        "theme" to "M12 3A9 9 0 1 0 21 12Q10 15 12 3Z",
        "language" to "M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M3 12H21M12 3Q4 12 12 21Q20 12 12 3",
        "code" to "M4 5L12 12L4 19M13 19H21",
        "expand" to "M5 12H19M13 6L19 12L13 18",
    )

@Composable
fun Glyph(key: String, size: Int = 17, color: Color = LocalContentColor.current) {
    val path = remember(key) { PathParser().parsePathString(paths.getValue(key)).toPath() }
    Canvas(Modifier.size(size.dp)) {
        val factor = this.size.width / 24f
        scale(factor, factor, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(
                path,
                color,
                style =
                    Stroke(
                        if (size < 16) 2f else 1.7f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
            )
        }
    }
}

val Shell.line
    get() = if (dark) Color(0xff383838) else Color(0xffe6e6e6)
val Shell.nav
    get() = if (dark) Color(0xff191919) else Color(0xfff7f7f7)
val Shell.quiet
    get() = if (dark) Color(0xffa3a3a3) else Color(0xff707070)
val Shell.selected
    get() = if (dark) Color(0xff343434) else Color(0xffe9e9e9)
val Shell.positive
    get() = if (dark) green else Color(0xff188156)
val Shell.warn
    get() = if (dark) gold else Color(0xffad5b10)

@Composable
fun Shell.hit(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    radius: Int = 8,
    action: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    val fill by
        animateColorAsState(
            when {
                active -> selected
                over -> fg.copy(.06f)
                else -> Color.Transparent
            }
        )
    return modifier
        .clip(RoundedCornerShape(radius.dp))
        .background(fill)
        .hoverable(source)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(source, indication = null, role = Role.Button, onClick = action)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Shell.tool(
    icon: String,
    hint: String = t(icon),
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TooltipArea(
        tooltip = {
            Surface(shape = RoundedCornerShape(6.dp), color = fg) {
                Text(hint, Modifier.padding(9.dp, 5.dp), fontSize = 12.sp, color = bg)
            }
        },
        delayMillis = 520,
    ) {
        val base = Modifier.size(30.dp).semantics { contentDescription = hint }
        Box(
            if (enabled) hit(base, active, 7, onClick) else base,
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon, color = if (!enabled) quiet.copy(.35f) else if (active) fg else quiet)
        }
    }
}

@Composable
fun Shell.navItem(
    icon: String,
    title: String,
    active: Boolean = false,
    shortcut: String = "",
    action: () -> Unit,
) {
    Row(
        hit(Modifier.fillMaxWidth().height(34.dp), active, action = action)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(icon, 17, fg)
        Text(
            title,
            Modifier.weight(1f),
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (shortcut.isNotEmpty()) Text(shortcut, color = quiet, fontSize = 12.sp)
    }
}

@Composable
fun Shell.section(title: String) {
    Text(
        title,
        Modifier.padding(start = 10.dp, top = 20.dp, bottom = 6.dp),
        color = quiet,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun Shell.mark(size: Int = 32) {
    Box(
        Modifier.size(size.dp).background(fg, RoundedCornerShape((size * .27).dp)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph("code", (size * .66).toInt(), bg)
    }
}

@Composable
fun Shell.navigation() {
    LaunchedEffect(dark) { host.browser.repaint() }
    Column(Modifier.fillMaxSize().background(nav).padding(horizontal = 10.dp)) {
        Row(
            Modifier.height(48.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            tool("sidebar") { toggle("left") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            navItem("new", t("newAnalysis"), page == "home", "⌘N") { goto("home") }
            navItem("search", t("search"), page == "search", "⇧⌘F") { goto("search") }
            navItem("import", t("import"), shortcut = "⇧⌘O") { importSample() }
            if (sample.isNotEmpty()) {
                section(t("workspace"))
                pages.take(5).forEach { id -> navItem(id, t(id), page == id) { goto(id) } }
            }
            section(t("samples"))
            if (desk.branches.isEmpty()) {
                Text(
                    t("noSamples"),
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = quiet,
                    fontSize = 13.sp,
                )
            }
            desk.branches
                .distinctBy { it.sample }
                .asReversed()
                .forEach { b ->
                    val active = b.sample == desk.current?.sample
                    navItem("folder", b.file, active && page != "home") {
                        if (active && host.active?.isClosed == false) goto("browser")
                        else desk.work { desk.select(b) }
                    }
                    if (active) {
                        desk.ctrl.sessions.take(6).forEach { s ->
                            Text(
                                s.goal.lineSequence().firstOrNull().orEmpty(),
                                hit(
                                        Modifier.fillMaxWidth().padding(start = 25.dp),
                                        s.id == desk.ctrl.session && page == "sessions",
                                    ) {
                                        if (!desk.busy) {
                                            desk.ctrl.resume(s)
                                            showAgent()
                                            goto("browser")
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                color = if (s.id == desk.ctrl.session) fg else quiet,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            val hypotheses = desk.ctrl.steps.take(desk.history.index + 1).hypotheses()
            if (hypotheses.isNotEmpty()) {
                section(t("hyp"))
                hypotheses.forEach { (title, v) ->
                    item("●  " + title, color = phaseColor(v.value.phase)) { jump(v.index) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                navItem("settings", t("settings"), page == "settings", "⌘,") { goto("settings") }
            }
            tool("theme", t(if (dark) "light" else "dark")) {
                dark = !dark
                save()
            }
        }
    }
}
