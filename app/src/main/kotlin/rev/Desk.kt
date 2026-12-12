package rev

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.Executors
import javax.swing.*

class Desk(val ui:Shell) {
    val host=ui.host
    val store=Store(ui.home)
    val bridge=Bridge(host){ui.location=it}
    val dispatcher=Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val scope=CoroutineScope(dispatcher+SupervisorJob())
    var busy by mutableStateOf(false)
    var branches by mutableStateOf(store.branches())
    var current by mutableStateOf<Branch?>(null)
    var info by mutableStateOf("")
    var results by mutableStateOf(listOf<String>())
    val ctrl=Control(this)
    val history=History(this)
    var closing=false
    var timer=javax.swing.Timer(1300){
        val active=host.active
        if(!busy && history.live && active!=null && !active.isClosed && (active.isChanged || history.revision!=active.modificationNumber))
            work{history.manual()}
    }
    fun work(block:suspend ()->Unit){
        if(busy || closing)return
        busy=true
        ui.status=""
        scope.launch{
            try {block()} catch(e:Exception){e.printStackTrace();ui.status=e.cause?.message?:e.message?:e.toString()}
            finally {busy=false}
        }
    }
    fun saveProgram(){
        host.active?.takeIf{!it.isClosed && it.isChanged && it.canSave()}?.domainFile?.save(Host.MON)
    }
    fun add(file:File) {
        ui.status=ui.t("import")+"…"
        val id=uid()
        val domain=host.importFile(file,id)
        val b=Branch(id,id,file.name,"main",domain.pathname)
        store.add(b)
        select(b)
    }
    fun select(b:Branch) {
        history.manual()
        saveProgram()
        val domain=requireNotNull(host.project.projectData.getFile(b.path))
        host.open(domain,false)
        current=b
        ctrl.load()
        branches=store.branches()
        ui.prefs["current"]=b.id
        ui.sample=b.file
        ui.location=""
        info=bridge.describe()
        results=bridge.functions()
        val addr=results.firstOrNull{it.substringAfter("  ").contains("main")}?:results.firstOrNull()
        addr?.let{bridge.focus(it.substringBefore(" "))}
        history.loaded()
        Host.edt { ui.goto("browser");ui.save() }
        if(ui.status!=ui.t("recovered"))ui.status=""
    }
    fun shutdown(){
        if(closing)return
        ctrl.engine.stopped=true
        closing=true
        scope.launch{
            try {
                history.manual()
                saveProgram()
                Host.edt{ui.save();host.shutdown()}
                store.close()
                kotlin.system.exitProcess(0)
            }catch(e:Exception){closing=false;ui.status=e.toString();e.printStackTrace()}
        }
    }
}
