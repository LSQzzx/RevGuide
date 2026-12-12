package rev

import ghidra.*
import ghidra.framework.*
import ghidra.app.services.GoToService
import java.io.File
import javax.swing.*
import kotlin.system.exitProcess

class Launcher : GhidraLaunchable {
    override fun launch(layout: GhidraApplicationLayout, args: Array<String>) {
        try {
            val home = File(System.getProperty("rev.home"))
            Application.initializeApplication(layout, GhidraApplicationConfiguration().apply {setShowSplashScreen(false)})
            ghidra.base.help.GhidraHelpService.install()
            val host = Host.edt { Host(File(home,"project")) }
            val shell=Shell(host,home)
            Host.edt {
                host.onClose = Runnable { shell.save(); host.shutdown(); exitProcess(0) }
                shell.mount()
            }
            if (args.firstOrNull()=="--smoke") {
                val src=File(args[1])
                host.open(host.importFile(src,"run"+System.nanoTime()),false)
                val f=host.active.functionManager.getFunctions(true).iterator().asSequence().first { "inspect_header" in it.name }
                println(host.decompile(f))
                Host.edt { check(host.tool.getService(GoToService::class.java).goTo(f.entryPoint)) }
                val address=f.entryPoint
                Thread.sleep(750)
                Host.edt {
                    check(host.browser.isShowing)
                    val menu=host.frame.jMenuBar.getMenu(0)
                    menu.isPopupMenuVisible=true
                    check(menu.isPopupMenuVisible)
                    menu.isPopupMenuVisible=false
                    val listing=host.tool.getComponentProvider("Listing")
                    listing.requestFocus()
                    check(listing.isVisible)
                }
                Host.edt {
                    pages.forEach { shell.goto(it) }
                    shell.goto("browser")
                    check(host.browser.isShowing && shell.left.dividerLocation>0)
                    check(shell.right.rightComponent.width>200 && shell.bottom.bottomComponent.height>75)
                }
                Thread.sleep(800)
                System.getenv("REV_SHOT")?.let {
                    val image=java.awt.Robot().createScreenCapture(host.frame.bounds)
                    javax.imageio.ImageIO.write(image,"png",File(it))
                }
                val snap=File(home,"test.gzf")
                host.pack(snap)
                val copy=host.restore(snap,"copy"+System.nanoTime())
                host.open(copy,true)
                check(host.active.functionManager.getFunctionAt(address)!=null)
                check(host.frame.jMenuBar.menuCount>1)
                Thread.sleep(2000)
                println("SMOKE OK")
                Host.edt { host.onClose.run() }
            }
        } catch(t:Throwable) {t.printStackTrace(); exitProcess(1)}
    }
}
