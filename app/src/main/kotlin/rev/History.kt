package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import ghidra.framework.model.DomainFile
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import javax.swing.JOptionPane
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
        get() = if (preview >= 0) preview else if (live) ctrl.steps.lastIndex else cursor

    val snapshot
        get() = ctrl.steps.getOrNull(index)?.snapshot.orEmpty()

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

    fun seek(i: Int) {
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
        if (step.d.at.isNotBlank()) runCatching { desk.bridge.focus(step.d.at) }
    }

    fun fork(name: String) {
        if (live) manual()
        val b = desk.current!!
        val id = uid()
        require(
            name.isNotBlank() && desk.branches.none { it.sample == b.sample && it.name == name }
        )
        val fork = Branch(id, b.sample, b.file, name, host.restore(checked(snapshot), id).pathname)
        db.transaction {
            db.add(fork)
            db.exec("INSERT INTO ancestry VALUES(?,?,?)", id, b.id, index + 1)
            db.exec(
                "INSERT INTO steps SELECT ?,seq,args,result,snap,session,inp,outp,cost FROM steps WHERE branch=? AND seq<=?",
                id,
                b.id,
                index + 1,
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
            for (table in listOf("pending", "ancestry", "sessions", "steps")) db.exec(
                "DELETE FROM $table WHERE branch=?",
                b.id,
            )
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
    Column(Modifier.fillMaxSize().background(panel).padding(horizontal = 14.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("timeline"), fontSize = 12.sp, color = muted)
            Spacer(Modifier.weight(1f))
            Text(
                desk.current?.name.orEmpty() + "   " + (index + 1) + " / " + steps.size,
                color = accent,
                fontSize = 13.sp,
            )
        }
        if (steps.isNotEmpty()) {
            Slider(
                index.toFloat(),
                {
                    h.replay = false
                    h.preview = it.toInt().coerceAtMost(steps.lastIndex)
                },
                enabled = !desk.busy,
                valueRange = 0f..maxOf(1, steps.lastIndex).toFloat(),
                onValueChangeFinished = {
                    val i = h.preview.coerceIn(0, steps.lastIndex)
                    desk.work { h.seek(i) }
                },
                modifier = Modifier.fillMaxWidth().height(30.dp),
                steps = if (steps.size in 3..50) steps.size - 2 else 0,
                colors = SliderDefaults.colors(thumbColor = gold, activeTrackColor = blue),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton({ desk.work { h.seek(index - 1) } }, enabled = index > 0 && !desk.busy) {
                    Text("◀")
                }
                TextButton({
                    if (h.live || index == steps.lastIndex)
                        desk.work {
                            h.seek(0)
                            h.replay = true
                        }
                    else h.replay = !h.replay
                }) {
                    Text(if (h.replay) "Ⅱ" else "▶")
                }
                TextButton(
                    { desk.work { h.seek(index + 1) } },
                    enabled = index < steps.lastIndex && !desk.busy,
                ) {
                    Text("▶▏")
                }
                TextButton({ h.speed = if (h.speed >= 4) 0.5f else h.speed * 2 }) {
                    Text("${h.speed}×")
                }
                if (!h.live)
                    TextButton({ desk.work { desk.select(desk.current!!) } }) { Text(t("back")) }
                TextButton({ fork() }, enabled = !desk.busy) { Text("⑂ " + t("branch")) }
            }
        } else Text(t("noData"), Modifier.padding(top = 18.dp), color = muted)
    }
    LaunchedEffect(h.replay, h.cursor, h.speed) {
        if (h.replay) {
            kotlinx.coroutines.delay((1500 / h.speed).toLong())
            if (h.cursor < steps.lastIndex) desk.work { h.seek(h.cursor + 1) } else h.replay = false
        }
    }
}
