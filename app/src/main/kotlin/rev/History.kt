package rev

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import ghidra.framework.model.DomainFile
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import javax.swing.JOptionPane
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

class History(val desk: Desk) {
    val host = desk.host
    val ctrl
        get() = desk.ctrl

    val db = desk.store
    val ui = desk.ui
    val dir = File(ui.home, "snapshots").apply { mkdirs() }
    var cursor by mutableIntStateOf(-1)
    var preview by mutableIntStateOf(-1)
    var replay by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var bytes by mutableLongStateOf(0)
    var revision = -1L
    var temp: DomainFile? = null
    val live
        get() = cursor < 0

    val index
        get() =
            if (preview >= 0) preview
            else if (live) ctrl.visibleIndices.lastOrNull() ?: -1 else cursor

    private fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return java.util.HexFormat.of().formatHex(md.digest())
    }

    fun cleanup() {
        val refs =
            db.query("SELECT snap,COUNT(*) FROM steps GROUP BY snap") {
                    it.getString(1) to it.getInt(2)
                }
                .toMap()
        bytes =
            dir.listFiles().orEmpty().sumOf {
                if (
                    it.extension == "gzf" &&
                        it.nameWithoutExtension.matches(Regex("[0-9a-f]{64}")) &&
                        it.nameWithoutExtension !in refs
                )
                    it.delete()
                it.length()
            }
    }

    fun capture(): String {
        check(live)
        val p = desk.bridge.p
        desk.saveProgram()
        val before = p.modificationNumber
        val tmp = File.createTempFile("snapshot", ".part", dir)
        try {
            host.pack(tmp)
            check(!p.isChanged && p.modificationNumber == before) {
                "Program changed during snapshot"
            }
            val hash = digest(tmp)
            val out = File(dir, "$hash.gzf")
            if (!out.exists()) {
                Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                bytes += out.length()
            }
            revision = before
            return hash
        } finally {
            tmp.delete()
        }
    }

    fun manual(force: Boolean = false) {
        if (!live || desk.current == null || host.active == null || host.active.isClosed) return
        val p = desk.bridge.p
        if (!force && revision == p.modificationNumber && !p.isChanged) return
        if (!p.canLock() && !force) return
        val first = ctrl.steps.isEmpty()
        val snapshot = capture()
        if (!first && snapshot == ctrl.steps.last().snapshot) return
        val d =
            Decision(
                buildJsonObject {
                    put("op", if (first) "import" else "manual")
                    put("address", ui.location)
                }
            )
        ctrl.record(Step(d, if (first) desk.info else p.undoName.orEmpty(), snapshot, ctrl.session))
        desk.guide.restore(ctrl.steps.lastIndex, false)
    }

    fun loaded() {
        discard()
        revision = host.active.modificationNumber
        if (
            ctrl.steps.isEmpty() ||
                ctrl.steps.last().snapshot.isEmpty() ||
                host.active.isChanged ||
                ui.status == ui.t("recovered")
        )
            manual(true)
        cleanup()
    }

    private fun checked(hash: String): File {
        require(hash.matches(Regex("[0-9a-f]{64}")))
        val f = File(dir, "$hash.gzf")
        check(digest(f) == hash) { "Invalid checkpoint" }
        return f
    }

    fun discard() {
        cursor = -1
        preview = -1
        replay = false
        val prev = temp
        temp = null
        if (prev != null)
            runCatching {
                prev.delete()
                prev.parent.delete()
            }
    }

    fun seek(i: Int, allowBranchCheckpoint: Boolean = false) {
        require(allowBranchCheckpoint || i in ctrl.visibleIndices) {
            "Step belongs to a different session"
        }
        val step = ctrl.steps[i]
        if (live) manual()
        if (live || ctrl.steps[cursor].snapshot != step.snapshot) {
            val file = host.restore(checked(step.snapshot), "history-" + uid())
            host.open(file, true)
            val playing = replay
            discard()
            replay = playing
            temp = file
        }
        cursor = i
        preview = -1
        desk.results = desk.bridge.functions()
        desk.info = desk.bridge.describe()
        desk.guide.restore(i)
    }

    fun fork(name: String) {
        if (live) manual()
        val base = if (live) ctrl.steps.lastIndex else cursor
        val originalSnapshot = ctrl.steps[base].snapshot
        val seq = ctrl.storedNumber(base)
        val b = desk.current!!
        val id = uid()
        require(
            name.isNotBlank() && desk.branches.none { it.sample == b.sample && it.name == name }
        )
        val fork =
            Branch(id, b.sample, b.file, name, host.restore(checked(originalSnapshot), id).pathname)
        db.transaction {
            db.add(fork)
            db.exec("INSERT INTO ancestry VALUES(?,?,?)", id, b.id, seq)
            db.exec(
                "INSERT INTO steps SELECT ?,seq,args,result,snap,session,inp,outp,cost FROM steps WHERE branch=? AND seq<=?",
                id,
                b.id,
                seq,
            )
        }
        desk.select(fork)
    }

    fun rename(b: Branch, name: String) {
        require(name.isNotBlank())
        db.exec("UPDATE branches SET name=? WHERE id=?", name, b.id)
        desk.branches = db.branches()
        if (desk.current == b) desk.current = b.copy(name = name)
    }

    fun delete(b: Branch) {
        require(b.id != b.sample && desk.current?.id != b.id)
        val file = host.project.projectData.getFile(b.path)
        db.transaction {
            for (table in
                listOf(
                    "pending",
                    "ancestry",
                    "sessions",
                    "session_checks",
                    "questions",
                    "steps",
                    "usage_total",
                )) db.exec("DELETE FROM $table WHERE branch=?", b.id)
            db.exec("DELETE FROM branches WHERE id=?", b.id)
        }
        desk.branches = db.branches()
        file?.delete()
        cleanup()
    }
}

@Composable
fun Shell.branches() {
    val h = desk.history
    val current = desk.current ?: return
    Text(t("branches") + "  ·  %.1f MB".format(h.bytes / 1048576.0))
    desk.branches
        .filter { it.sample == current.sample }
        .forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ desk.work { desk.select(b) } }) {
                    Text((if (b == current) "● " else "") + b.name)
                }
                TextButton({
                    JOptionPane.showInputDialog(frame, t("rename"), b.name)?.trim()?.let {
                        desk.work { h.rename(b, it) }
                    }
                }) {
                    Text(t("rename"))
                }
                if (b != current && b.id != b.sample)
                    TextButton({
                        if (
                            JOptionPane.showConfirmDialog(
                                frame,
                                b.name + "?",
                                t("delete"),
                                JOptionPane.YES_NO_OPTION,
                            ) == 0
                        )
                            desk.work { h.delete(b) }
                    }) {
                        Text(t("delete"))
                    }
            }
        }
    TextButton({ fork() }) { Text("＋ " + t("branch")) }
}

fun Shell.fork() {
    val name =
        JOptionPane.showInputDialog(frame, t("branch"), "branch-" + (desk.branches.size)) ?: return
    desk.work { desk.history.fork(name.trim()) }
}

@Composable
fun Shell.timeline() {
    val h = desk.history
    val steps = desk.ctrl.steps
    val index = h.index
    val visible = desk.ctrl.visibleIndices
    if (steps.isEmpty() || visible.isEmpty()) return
    val position = visible.indexOf(index).coerceAtLeast(0)
    val available = !desk.busy
    fun select(step: Int) {
        h.replay = false
        if (desk.busy || desk.closing) {
            h.preview = -1
            return
        }
        desk.work {
            try {
                h.seek(step)
            } finally {
                h.preview = -1
            }
        }
    }
    timelineBar(visible, position, available, ::select)
    LaunchedEffect(h.replay, h.cursor, h.speed) {
        if (h.replay) {
            val lesson = steps.lesson(index)
            val words =
                listOf(lesson?.step?.d?.objective, lesson?.why, lesson?.conclusion).sumOf {
                    it.orEmpty().length
                }
            val dwell = (1600 + words * 34).coerceAtMost(9000)
            kotlinx.coroutines.delay((dwell / h.speed).toLong())
            if (h.replay && position < visible.lastIndex && !desk.busy)
                desk.work { h.seek(visible[position + 1]) }
            else h.replay = false
        }
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun Shell.timelineBar(
    visible: List<Int>,
    position: Int,
    available: Boolean,
    select: (Int) -> Unit,
) {
    val h = desk.history
    val ctrl = desk.ctrl
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    var hover by remember(visible, desk.current) { mutableStateOf<Pair<Int, Float>?>(null) }
    var bubble by remember(visible, desk.current) { mutableStateOf<Pair<Int, Float>?>(null) }
    var overBubble by remember(visible, desk.current) { mutableStateOf(false) }
    LaunchedEffect(hover, overBubble, scroll.value) {
        val at = hover
        if (at != null) {
            delay(120)
            bubble = at
        } else if (!overBubble) {
            delay(280)
            bubble = null
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val width = maxWidth
        val long = visible.size > 1 && (visible.size - 1) * 18f + 20 > width.value
        val track =
            if (long) minOf((20 + 24f * visible.lastIndex).dp, with(density) { 240000.toDp() })
            else width
        LaunchedEffect(position, track, width, h.preview) {
            if (h.preview >= 0) return@LaunchedEffect
            val px =
                with(density) {
                    (10.dp +
                            (track - 20.dp) * position.toFloat() /
                                visible.lastIndex.coerceAtLeast(1).toFloat())
                        .toPx()
                }
            val size = with(density) { width.toPx() }
            if (px - scroll.value !in 8f..size - 8f)
                scroll.scrollTo((px - size / 2).toInt().coerceAtLeast(0))
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.fillMaxWidth().height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph("timeline", 15, quiet)
                if (width > 560.dp)
                    Text(
                        t("timeline"),
                        Modifier.padding(start = 7.dp),
                        fontSize = 13.sp,
                        color = quiet,
                    )
                Spacer(Modifier.weight(1f))
                tool("prev", enabled = position > 0 && available) { select(visible[position - 1]) }
                tool(if (h.replay) "pause" else "play", enabled = available && visible.size > 1) {
                    when {
                        h.replay -> h.replay = false
                        h.live || position == visible.lastIndex ->
                            desk.work {
                                h.seek(visible.first())
                                h.replay = true
                            }
                        else -> h.replay = true
                    }
                }
                tool("step", t("stepNext"), enabled = position < visible.lastIndex && available) {
                    select(visible[position + 1])
                }
                Text(
                    (if (h.speed % 1f == 0f) h.speed.toInt().toString() else h.speed.toString()) +
                        "×",
                    hit { h.speed = if (h.speed >= 4) 0.5f else h.speed * 2 }.padding(6.dp),
                    fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                if (width > 416.dp) tool("branch", t("branch"), enabled = available) { fork() }
                var menu by remember { mutableStateOf(false) }
                Box {
                    Row(
                        hit { menu = true }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (width > 485.dp)
                            Text(
                                if (h.live) desk.current?.name.orEmpty() else t("history"),
                                Modifier.widthIn(max = 76.dp),
                                color = if (h.live) quiet else accent,
                                maxLines = 1,
                                fontSize = 12.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        Glyph(if (width > 485.dp) "down" else "branch", 14, quiet)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({
                            menu = false
                            goto("sessions")
                        }) {
                            Text(t("sessions"))
                        }
                        DropdownMenuItem(
                            {
                                menu = false
                                fork()
                            },
                            enabled = available,
                        ) {
                            Text(t("branch"))
                        }
                        if (!h.live)
                            DropdownMenuItem(
                                {
                                    menu = false
                                    desk.work { desk.select(desk.current!!) }
                                },
                                enabled = available,
                            ) {
                                Text(t("back"))
                            }
                    }
                }
                Box(Modifier.padding(horizontal = 6.dp).height(14.dp).width(1.dp).background(line))
                Text(
                    "${(position+1).toString().padStart(2,'0')} / ${visible.size.toString().padStart(2,'0')}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
            Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                StepSlider(
                    position,
                    visible,
                    available,
                    { h.preview = it },
                    select,
                    Modifier.width(track).height(36.dp),
                    accent,
                    bg,
                    line,
                    if (dark) Color(0xff686a70) else Color(0xffbfc2c7),
                    { idx, x -> hover = idx?.let { it to x } },
                    scroll.value,
                    with(density) { width.roundToPx() },
                )
            }
        }
        val tip = bubble
        if (tip != null && tip.first in visible) {
            val s = ctrl.steps.getOrNull(tip.first) ?: return@BoxWithConstraints
            val w = minOf(310.dp, width)
            val left =
                (with(density) { (tip.second - scroll.value).toDp() } - w / 2).coerceIn(
                    0.dp,
                    width - w,
                )
            Row(
                Modifier.offset(x = left)
                    .width(w)
                    .height(48.dp)
                    .onPointerEvent(PointerEventType.Enter) { overBubble = true }
                    .onPointerEvent(PointerEventType.Exit) { overBubble = false }
                    .background(fg, RoundedCornerShape(11.dp))
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "#${tip.first+1}   " + stepTitle(s),
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = bg,
                        lineHeight = 19.sp,
                    )
                    Text(
                        s.offsetAddress.ifBlank { t(s.displayOp) },
                        color = bg.copy(.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp,
                    )
                }
                Row(
                    Modifier.clickable {
                            desk.chat.open(tip.first)
                            bubble = null
                            overBubble = false
                        }
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("bubble", 16, bg)
                    Text(t("askHere"), Modifier.padding(start = 5.dp), color = bg, fontSize = 12.sp)
                }
            }
        }
    }
}
