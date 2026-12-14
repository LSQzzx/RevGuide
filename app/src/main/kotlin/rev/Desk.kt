package rev

import androidx.compose.runtime.*
import java.io.File
import java.util.concurrent.Executors
import javax.swing.*
import kotlinx.coroutines.*

class Desk(val ui: Shell) {
    val host = ui.host
    val store = Store(ui.home)
    val bridge = Bridge(host) { ui.location = it }
    val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val scope = CoroutineScope(dispatcher + SupervisorJob())
    var busy by mutableStateOf(false)
    var branches by mutableStateOf(store.branches())
    var projectThreads by mutableStateOf<Map<String, List<Session>>>(emptyMap())

    fun refreshProjects() {
        projectThreads =
            store
                .query("SELECT branch,id,goal,state FROM sessions ORDER BY rowid DESC") {
                    it.getString(1) to Session(it.getString(2), it.getString(3), it.getString(4))
                }
                .groupBy({ it.first }, { it.second })
    }

    var current by mutableStateOf<Branch?>(null)
    var info by mutableStateOf("")
    var results by mutableStateOf(listOf<String>())
    val ctrl = Control(this)
    val chat = SideChat(this)
    val guide = Guidance(this)
    val history = History(this)
    var closing = false
    var timer =
        javax.swing.Timer(1300) {
            val active = host.active
            if (
                !busy &&
                    history.live &&
                    active != null &&
                    active === host.manager.currentProgram &&
                    !active.isClosed &&
                    (active.isChanged || history.revision != active.modificationNumber)
            )
                work { history.manual() }
        }

    fun work(block: suspend () -> Unit) {
        if (busy || closing) {
            if (ctrl.running) ui.status = ui.t("retryHint")
            return
        }
        busy = true
        ui.status = ""
        scope.launch {
            try {
                block()
            } catch (_: CancellationException) {} catch (e: Exception) {
                e.printStackTrace()
                ui.status = e.cause?.message ?: e.message ?: e.toString()
            } finally {
                busy = false
            }
        }
    }

    fun saveProgram() {
        host.active
            ?.takeIf { !it.isClosed && it.isChanged && it.canSave() }
            ?.domainFile
            ?.save(Host.MON)
    }

    fun add(file: File) {
        require(file.isFile && file.canRead()) { "Unreadable file" }
        ui.status = ui.t("import") + "…"
        val id = uid()
        val domain = host.importFile(file, id)
        val b = Branch(id, id, file.name, "main", domain.pathname)
        store.add(b)
        select(b)
    }

    fun select(b: Branch) {
        if (host.manager.currentProgram === host.active) history.manual()
        saveProgram()
        val domain = requireNotNull(host.project.projectData.getFile(b.path))
        host.open(domain, false)
        current = b
        ctrl.load()
        branches = store.branches()
        ui.prefs["current"] = b.id
        ui.sample = b.file
        ui.location = ""
        info = bridge.describe()
        results = bridge.functions()
        val addr =
            ctrl.visibleIndices.asReversed().firstNotNullOfOrNull {
                ctrl.steps[it].offsetAddress.takeIf(String::isNotBlank)
            }
                ?: results.firstOrNull { it.substringAfter("  ").contains("main") }
                ?: results.firstOrNull()
        addr?.let { runCatching { bridge.focus(it.substringBefore(" ")) } }
        history.loaded()
        guide.restore(history.index, false)
        Host.edt {
            ui.goto("browser")
            ui.save()
        }
        if (ui.status != ui.t("recovered")) ui.status = ""
    }

    fun shutdown() {
        if (closing) return
        ctrl.interrupt(true)
        chat.reset()
        closing = true
        timer.stop()
        scope.launch {
            try {
                if (history.live) {
                    if (host.manager.currentProgram === host.active) history.manual()
                    saveProgram()
                } else {
                    Host.edt { host.manager.closeAllPrograms(true) }
                    history.discard()
                }
                Host.edt {
                    ui.save()
                    ui.pair.endRestore()
                    ui.motion.close()
                    ui.arrows.close()
                    ui.codeScroll.close()
                    host.shutdown()
                }
                store.close()
                kotlin.system.exitProcess(0)
            } catch (e: Exception) {
                closing = false
                timer.start()
                ui.status = e.toString()
                e.printStackTrace()
            }
        }
    }
}
