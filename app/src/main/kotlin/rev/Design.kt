package rev

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.awt.Rectangle
import java.awt.event.MouseEvent
import kotlin.math.roundToInt

/** One monochrome stroke weight for navigation, playback and composer controls. */
private val paths =
    mapOf(
        "bubble" to
            "M21 11Q21 19 12 19H9L4 22L5 17Q3 15 3 11Q3 3 12 3Q21 3 21 11ZM9 9Q9 6 12 6Q15 6 15 9Q15 10 13 11Q12 11.5 12 13M12 15.5V15.7",
        "copy" to
            "M10 8H19Q21 8 21 10V19Q21 21 19 21H10Q8 21 8 19V10Q8 8 10 8ZM5 16Q3 16 3 14V5Q3 3 5 3H14Q16 3 16 5",
        "chevron" to "M9 6L15 12L9 18",
        "openFolder" to
            "M3 18V6Q3 4 5 4H10L12 7H19Q21 7 21 9M3 18Q3 20 5 20H18Q19 20 20 18L22 11H6Z",
        "out" to "M5 19L18 6M6 6H18V18",
        "download" to "M12 3V15M7 10L12 15L17 10M4 15V19Q4 21 6 21H18Q20 21 20 19V15",
        "pin" to "M8 3H16L15 10L19 14H5L9 10ZM12 14V21",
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
        "dual" to "M3 4H21V20H3ZM12 4V20",
        "pointers" to
            "M20 12C11 12 14 5 4 5M8 2L4 5L8 8M20 12C11 12 14 19 4 19M8 16L4 19L8 22",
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

private val glyphPaths by lazy { paths.mapValues { PathParser().parsePathString(it.value).toPath() } }

@Composable
fun Glyph(key: String, size: Int = 17, color: Color = LocalContentColor.current) {
    val path = glyphPaths.getValue(key)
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
    get() = if (dark) Color(0xff191a1b) else Color(0xfff8f9fa)
val Shell.quiet
    get() = if (dark) Color(0xffa3a3a3) else Color(0xff676a70)
val Shell.selected
    get() = if (dark) Color(0xff353639) else Color(0xffe9eaed)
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Shell.tool(
    icon: String,
    hint: String = t(icon),
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val key = remember { Any() }
    DisposableEffect(key, hint) { onDispose { hints.hide(key) } }
    val base = Modifier.size(30.dp).semantics { contentDescription = hint }
        .onPointerEvent(PointerEventType.Enter) { event ->
            val mouse = event.nativeEvent as? MouseEvent ?: return@onPointerEvent
            val local = event.changes.firstOrNull()?.position ?: return@onPointerEvent
            hints.enter(key, hint, Rectangle(
                mouse.xOnScreen - (local.x / density).roundToInt(),
                mouse.yOnScreen - (local.y / density).roundToInt(),
                (size.width / density).roundToInt(), (size.height / density).roundToInt()))
        }
        .onPointerEvent(PointerEventType.Exit) { hints.hide(key) }
        .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { hints.hide(key) }
    Box(
        if (enabled) hit(base, active, 7, onClick) else base,
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, color = if (!enabled) quiet.copy(.35f) else if (active) fg else quiet)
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
    val workspace = icon in pages.take(5)
    Row(
        hit(Modifier.fillMaxWidth().height(36.dp), active && !workspace, action = action)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val tint = if (active && workspace) accent else fg
        Glyph(icon, 17, tint)
        Text(
            title,
            Modifier.weight(1f),
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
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
    Image(
        remember { Brand.mark.toComposeImageBitmap() },
        "RevGuide",
        Modifier.size((size * 1.2).dp),
    )
}

@Composable
private fun Shell.projectFolder(root: Branch) {
    val active = desk.current?.sample == root.sample
    val branch = if (active) desk.current ?: root else root
    val key = "project.${root.sample}.open"
    var open by
        remember(root.sample, active) {
            mutableStateOf(prefs.getProperty(key, active.toString()).toBoolean())
        }
    val sessions = if (active) desk.ctrl.sessions else desk.projectThreads[branch.id].orEmpty()
    fun expand(value: Boolean) {
        open = value
        prefs[key] = value.toString()
    }
    val angle by animateFloatAsState(if (open) 90f else 0f, spring(dampingRatio = .68f, stiffness = 670f))
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(hit(Modifier.size(25.dp)) { expand(!open) }, contentAlignment = Alignment.Center) {
            Box(
                Modifier.graphicsLayer { rotationZ = angle }.semantics {
                    contentDescription = t(if (open) "collapseProject" else "expandProject")
                }
            ) {
                Glyph("chevron", 14, quiet)
            }
        }
        Row(
            hit(Modifier.weight(1f).fillMaxHeight()) {
                if (active) expand(!open)
                else if (!desk.busy) {
                    expand(true)
                    desk.work { desk.select(branch) }
                }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Glyph(if (open) "openFolder" else "folder", 18)
            Text(
                root.file,
                Modifier.weight(1f),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) tool("browser", t("browser")) { goto("browser") }
    }
    AnimatedVisibility(
        open,
        enter = expandVertically(spring(dampingRatio = .78f, stiffness = 630f), expandFrom = Alignment.Top) + fadeIn(tween(140)),
        exit = shrinkVertically(spring(dampingRatio = .92f, stiffness = 820f), shrinkTowards = Alignment.Top) + fadeOut(tween(95)),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(start = 31.dp, bottom = 4.dp)
                .drawBehind {
                    if (size.height > 8.dp.toPx())
                        drawLine(
                            line,
                            androidx.compose.ui.geometry.Offset(0f, 4.dp.toPx()),
                            androidx.compose.ui.geometry.Offset(0f, size.height - 4.dp.toPx()),
                            1.dp.toPx(),
                        )
                }
                .padding(start = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (sessions.isEmpty()) {
                Text(
                    t("new"),
                    hit(Modifier.fillMaxWidth()) {
                            if (active) desk.ctrl.chooseSession(Session("", "", "ready"))
                            else desk.work { desk.select(branch) }
                        }
                        .padding(8.dp),
                    fontSize = 13.sp,
                    color = quiet,
                )
            }
            for (s in sessions) {
                val current = active && desk.ctrl.session == s.id
                Row(
                    hit(Modifier.fillMaxWidth().height(34.dp), current) {
                            desk.ctrl.chooseSession(s, branch)
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        s.goal.lineSequence().firstOrNull().orEmpty(),
                        Modifier.weight(1f),
                        fontSize = 13.sp,
                        color = if (current) fg else quiet,
                        fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (current) Box(Modifier.size(6.dp).background(accent, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Shell.compactNav() {
    Column(
        Modifier.fillMaxSize().background(nav).padding(top = 44.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tool("sidebar") { toggleFromButton("left") }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.weight(1f).panelVertical(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tool("new", t("newAnalysis"), page == "home") { goto("home") }
            tool("search", active = page == "search") { goto("search") }
            tool("import") { importSample() }
            if (sample.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                for (id in pages.take(5)) tool(id, active = page == id) { goto(id) }
            }
            var choosing by remember { mutableStateOf(false) }
            Box {
                tool("folder", t("projectList"), enabled = desk.branches.isNotEmpty()) {
                    choosing = true
                }
                DropdownMenu(choosing, { choosing = false }) {
                    desk.branches
                        .distinctBy { it.sample }
                        .asReversed()
                        .forEach { b ->
                            DropdownMenuItem({
                                choosing = false
                                if (b.sample == desk.current?.sample) goto("browser")
                                else desk.work { desk.select(b) }
                            }) {
                                Text(b.file)
                            }
                        }
                }
            }
        }
        tool("settings", active = page == "settings") { goto("settings") }
    }
}

@Composable
fun Shell.navigation() {
    BoxWithConstraints(Modifier.fillMaxSize().background(nav)) {
        if (maxWidth < 175.dp) {
            compactNav()
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            Row(
                Modifier.height(56.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                tool("sidebar") { toggleFromButton("left") }
            }
            Column(Modifier.weight(1f).panelVertical(rememberScrollState())) {
                navItem("new", t("newAnalysis"), page == "home", "⌘ N") { goto("home") }
                navItem("search", t("search"), page == "search", "⇧⌘ F") { goto("search") }
                navItem("import", t("import"), shortcut = "⇧⌘ O") { importSample() }
                if (sample.isNotBlank()) {
                    section(t("workspace"))
                    pages.take(5).forEach { id -> navItem(id, t(id), page == id) { goto(id) } }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 13.dp, start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("projects"),
                        Modifier.weight(1f),
                        fontSize = 12.sp,
                        color = quiet,
                        fontWeight = FontWeight.Medium,
                    )
                    tool("import", t("import")) { importSample() }
                }
                if (desk.branches.isEmpty())
                    Text(
                        t("noSamples"),
                        Modifier.padding(10.dp, 4.dp),
                        color = quiet,
                        fontSize = 13.sp,
                    )
                desk.branches
                    .distinctBy { it.sample }
                    .asReversed()
                    .forEach { b -> key(b.sample) { projectFolder(b) } }
                val hypotheses = navigationHypotheses
                if (hypotheses.isNotEmpty()) {
                    var show by remember { mutableStateOf(false) }
                    Row(
                        hit(Modifier.fillMaxWidth().padding(top = 14.dp)) { show = !show }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t("hyp") + "  ·  " + hypotheses.size,
                            Modifier.weight(1f),
                            color = quiet,
                            fontSize = 12.sp,
                        )
                        Glyph(if (show) "down" else "chevron", 14, quiet)
                    }
                    AnimatedVisibility(show) {
                        Column {
                            hypotheses.forEach { (title, v) ->
                                item("●  " + title, color = phaseColor(v.value.phase)) {
                                    jump(v.index)
                                }
                            }
                        }
                    }
                }
            }
            Divider(color = line)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    navItem("settings", t("settings"), page == "settings", "⌘,") {
                        goto("settings")
                    }
                }
                tool("theme", t(if (dark) "light" else "dark")) { changeTheme(!dark) }
            }
        }
    }
}
