package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
fun Shell.header() {
    val drag =
        Modifier.pointerInput(Unit) {
            var offset = java.awt.Point()
            detectDragGestures(
                onDragStart = {
                    val p = java.awt.MouseInfo.getPointerInfo().location
                    offset = java.awt.Point(p.x - frame.x, p.y - frame.y)
                }
            ) { change, _ ->
                if (frame.extendedState == java.awt.Frame.NORMAL) {
                    val p = java.awt.MouseInfo.getPointerInfo().location
                    frame.setLocation(p.x - offset.x, p.y - offset.y)
                    change.consume()
                }
            }
        }
    Row(
        drag.fillMaxSize().padding(start = if (sideOpen) 14.dp else 82.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!sideOpen) tool("sidebar") { toggle("left") }
        if (analyzing) {
            Text(
                sample,
                color = quiet,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Text("/", color = quiet.copy(.6f))
        }
        Text(
            t(page),
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        if (analyzing) {
            if (location.isNotEmpty())
                Text(
                    location,
                    Modifier.widthIn(max = 120.dp),
                    overflow = TextOverflow.Ellipsis,
                    color = quiet,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            tool("timeline", active = timeOpen) { toggle("bottom") }
            tool("agent", active = agentOpen) { toggle("right") }
        } else if (page == "settings") {
            tool("close", t("back")) { goto(previous) }
        } else if (page == "home" && sample.isNotEmpty()) {
            Text(t("browser") + " ↗", hit { goto("browser") }.padding(7.dp), fontSize = 13.sp)
        }
    }
}

@Composable
fun Shell.landing() {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        focus.requestFocus()
    }
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 660.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            mark(40)
            Spacer(Modifier.height(19.dp))
            Text(
                t("ask"),
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                letterSpacing = (-.6).sp,
            )
            Spacer(Modifier.height(28.dp))
            composer(true, focus)
            Row(
                Modifier.fillMaxWidth().padding(12.dp, 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "ARM64 ELF  ·  Android SO  ·  Mach-O  ·  x86-64 PE",
                    color = quiet,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                Text("⌘ Enter", color = quiet, fontSize = 12.sp)
            }
            if (desk.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            if (status.isNotEmpty()) Text(status, color = warn, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))
            listOf("browser", "search", "graph").forEachIndexed { index, icon ->
                val prompt = t("hint" + (index + 1))
                Row(
                    hit(Modifier.fillMaxWidth().height(41.dp)) {
                            draft = prompt
                            focus.requestFocus()
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(icon, 16, quiet)
                    Text(
                        prompt,
                        Modifier.padding(start = 12.dp).weight(1f),
                        color = quiet,
                        fontSize = 14.sp,
                    )
                    Glyph("expand", 15, quiet)
                }
            }
        }
    }
}

@Composable
fun Shell.composer(homePage: Boolean, focus: FocusRequester = remember { FocusRequester() }) {
    val ctrl = desk.ctrl
    val field = if (homePage) draft else ctrl.input
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (homePage) 21.dp else 18.dp)
    val history = desk.history
    val readOnly = !homePage && (!history.live || history.replay)
    val enabled = !desk.busy && (homePage || field.isNotBlank() || ctrl.goal.isNotBlank())
    Column(
        Modifier.fillMaxWidth()
            .shadow(
                if (homePage) 6.dp else 3.dp,
                shape,
                ambientColor = Color.Black.copy(.16f),
                spotColor = Color.Black.copy(.16f),
            )
            .background(if (dark) Color(0xff303030) else bg, shape)
            .border(
                1.dp,
                when {
                    dragging -> accent
                    focused -> quiet.copy(.65f)
                    else -> if (dark) Color(0xff464646) else Color(0xffdfdfdf)
                },
                shape,
            )
            .padding(if (homePage) 14.dp else 10.dp)
    ) {
        if (homePage)
            attached?.let { file ->
                Row(
                    Modifier.padding(bottom = 8.dp)
                        .background(selected, RoundedCornerShape(9.dp))
                        .padding(start = 9.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("file", 15)
                    Text(
                        file.name,
                        Modifier.padding(horizontal = 7.dp).widthIn(max = 385.dp),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    tool("close", t("remove")) { attached = null }
                }
            }
        BasicTextField(
            field,
            { if (homePage) draft = it else ctrl.input = it },
            Modifier.fillMaxWidth()
                .focusRequester(focus)
                .padding(6.dp)
                .heightIn(min = if (homePage) 56.dp else 42.dp),
            interactionSource = source,
            enabled = !readOnly,
            textStyle =
                TextStyle(
                    color = fg,
                    fontSize = if (homePage) 16.sp else 14.sp,
                    lineHeight = 22.sp,
                ),
            cursorBrush = SolidColor(fg),
            maxLines = 6,
            decorationBox = { inner ->
                Box {
                    if (field.isEmpty())
                        Text(
                            t(
                                when {
                                    dragging -> "drop"
                                    homePage -> "draft"
                                    readOnly -> "history"
                                    else -> "direct"
                                }
                            ),
                            color = quiet,
                            fontSize = if (homePage) 16.sp else 14.sp,
                        )
                    inner()
                }
            },
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (homePage) {
                Row(
                    hit(Modifier.height(32.dp)) {
                            choose()?.let {
                                attached = it
                                status = ""
                            }
                        }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Glyph("import", 18)
                    Text(t("attach"), fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
            } else if (!readOnly) {
                tool("new", t("agentNew"), enabled = !desk.busy) {
                    ctrl.resume(Session("", "", "ready"))
                    focus.requestFocus()
                }
            }
            Box(if (homePage) Modifier.widthIn(max = 240.dp) else Modifier.weight(1f)) {
                var selecting by remember { mutableStateOf(false) }
                val configured =
                    prefs
                        .getProperty("profiles", "default")
                        .split(",")
                        .map { Profile.from(prefs, it) }
                        .filter { it["model"].isNotBlank() }
                Row(
                    hit { if (configured.isEmpty()) goto("settings") else selecting = true }
                        .padding(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        ctrl.profile["model"].ifBlank { t("connect") },
                        Modifier.weight(1f, fill = false),
                        color = quiet,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Glyph("down", 13, quiet)
                }
                DropdownMenu(selecting, { selecting = false }) {
                    configured.forEach { profile ->
                        DropdownMenuItem(
                            onClick = {
                                ctrl.profile = profile
                                prefs["selected"] = profile.id
                                save()
                                selecting = false
                            },
                            enabled = !desk.busy,
                        ) {
                            Text(
                                profile["provider"] + " · " + profile["model"],
                                Modifier.widthIn(max = 220.dp),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (ctrl.profile.id == profile.id) Glyph("check", 15, positive)
                        }
                    }
                    Divider(color = line)
                    DropdownMenuItem(
                        onClick = {
                            selecting = false
                            goto("settings")
                        }
                    ) {
                        Text(t("settings"))
                    }
                }
            }
            if (readOnly) {
                TextButton({ desk.work { desk.select(desk.current!!) } }) { Text(t("back")) }
            } else if (!homePage && ctrl.running) {
                tool("pause") { ctrl.interrupt(false) }
                tool("stop") { ctrl.interrupt(true) }
            } else {
                if (!homePage) tool("step", enabled = enabled) { ctrl.start(true) }
                val label = t(if (homePage) "openDraft" else "send")
                Box(
                    Modifier.size(32.dp)
                        .clip(CircleShape)
                        .background(if (enabled) fg else selected)
                        .semantics { contentDescription = label }
                        .clickable(
                            enabled = enabled,
                            role = androidx.compose.ui.semantics.Role.Button,
                        ) {
                            if (homePage) submitDraft() else ctrl.start()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph("run", 18, if (enabled) bg else quiet)
                }
            }
        }
    }
}

@Composable
fun Shell.controls() {
    val ctrl = desk.ctrl
    val history = desk.history
    val steps = ctrl.steps.take(history.index + 1)
    val latest = steps.lastOrNull()
    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp)) {
        Row(
            Modifier.height(48.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph("spark", 18)
            Text(t("agent"), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(6.dp)
                    .background(
                        if (!history.live) warn
                        else if (ctrl.running || desk.current != null) positive else quiet,
                        CircleShape,
                    )
            )
            Text(t(if (history.live) ctrl.state else "history"), fontSize = 12.sp, color = quiet)
            tool("close", t("agent")) { toggle("right") }
        }
        val scroll = rememberScrollState()
        LaunchedEffect(history.index, desk.current) { scroll.scrollTo(0) }
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 4.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            if (status.isNotBlank()) Text(status, color = warn, fontSize = 13.sp)
            if (ctrl.goal.isNotEmpty())
                Text(
                    ctrl.goal,
                    Modifier.align(Alignment.End)
                        .padding(start = 20.dp)
                        .background(panel, RoundedCornerShape(15.dp))
                        .padding(13.dp, 10.dp),
                    lineHeight = 21.sp,
                )
            if (steps.size <= 1 && ctrl.goal.isEmpty()) {
                Text(t("helper"), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(t("providerHelp"), color = quiet, fontSize = 13.sp)
                listOf("hint1", "hint2", "hint3").forEach { id ->
                    Row(
                        hit(Modifier.fillMaxWidth()) { ctrl.input = t(id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph("expand", 15, quiet)
                        Text(t(id), Modifier.padding(start = 8.dp), fontSize = 13.sp)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    steps.takeLast(4).forEach { step ->
                        val failed = step.result.startsWith("Error:")
                        Row(
                            hit(Modifier.fillMaxWidth()) {
                                    if (step.d.at.isNotBlank())
                                        desk.work {
                                            desk.bridge.focus(step.d.at)
                                            Host.edt { goto("browser") }
                                        }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Glyph(
                                if (failed) "close" else "check",
                                14,
                                if (failed) warn else positive,
                            )
                            Text(t(step.d.op), color = quiet, fontSize = 13.sp)
                            Text(
                                step.d.at,
                                color = quiet,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (ctrl.running)
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = quiet)
                latest?.let { s ->
                    val d = s.d
                    listOf(
                            "goal" to d.objective,
                            "observation" to d.observation,
                            "decision" to d.assessment,
                            "next" to d.next,
                        )
                        .forEach { (id, text) ->
                            if (text.isNotBlank()) {
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(t(id), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    SelectionContainer {
                                        Text(text, lineHeight = 22.sp, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    if (s.refs.isNotEmpty())
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            s.refs.forEach { n ->
                                TextButton({ jump(n - 1) }) { Text("#$n ↗", color = accent) }
                            }
                        }
                    if (s.result.isNotBlank() && s.result != d.assessment) {
                        var open by remember(s) { mutableStateOf(s.result.startsWith("Error:")) }
                        Column(
                            Modifier.fillMaxWidth().background(panel, RoundedCornerShape(10.dp))
                        ) {
                            Row(
                                hit(Modifier.fillMaxWidth()) { open = !open }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph("code", 16, quiet)
                                Text(
                                    t("evidence"),
                                    Modifier.padding(start = 8.dp).weight(1f),
                                    fontSize = 13.sp,
                                )
                                Glyph(if (open) "down" else "expand", 14, quiet)
                            }
                            if (open)
                                SelectionContainer {
                                    Text(
                                        s.result,
                                        Modifier.padding(10.dp),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(top = 9.dp, bottom = 16.dp)) { composer(false) }
    }
}
