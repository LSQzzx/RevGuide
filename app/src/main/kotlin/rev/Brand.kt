package rev

import docking.framework.ApplicationInformationDisplayFactory
import ghidra.framework.GhidraApplicationConfiguration
import ghidra.framework.PluggableServiceRegistry
import ghidra.framework.main.GhidraApplicationInformationDisplayFactory
import java.awt.Image
import java.awt.Taskbar
import javax.imageio.ImageIO
import javax.swing.Icon
import javax.swing.ImageIcon
import javax.swing.JFrame

/** Install before Ghidra's macOS look-and-feel fixup assigns the Dock image. */
class RevGuideConfiguration : GhidraApplicationConfiguration() {
    init {
        setShowSplashScreen(false)
    }

    override fun installStaticFactories() {
        super.installStaticFactories()
        PluggableServiceRegistry.registerPluggableService(
            ApplicationInformationDisplayFactory::class.java,
            Brand,
        )
    }
}

object Brand : GhidraApplicationInformationDisplayFactory() {
    private val artwork by lazy {
        listOf("16x16", "32x32", "32x32@2x", "128x128", "256x256", "512x512", "512x512@2x").map {
            size ->
            val path = "/rev/icons/icon_$size.png"
            requireNotNull(ImageIO.read(requireNotNull(javaClass.getResource(path))))
        }
    }
    val mark
        get() = artwork[3]

    private val home by lazy { ImageIcon(artwork.first()) }
    private var main: JFrame? = null

    override fun doGetWindowIcons(): List<Image> = artwork

    override fun doGetHomeIcon(): Icon = home

    override fun doGetHomeCallback() = Runnable { main?.toFront() }

    fun bind(frame: JFrame) {
        main = frame
        // On macOS AWT maps frame icons to NSWindow.miniwindowImage, replacing
        // the live thumbnail. Keep the application artwork on the Taskbar only.
        frame.iconImages = emptyList()
        if (Taskbar.isTaskbarSupported()) {
            val dock = Taskbar.getTaskbar()
            if (dock.isSupported(Taskbar.Feature.ICON_IMAGE)) dock.iconImage = artwork.last()
        }
    }

    fun verify(frame: JFrame) {
        check(ApplicationInformationDisplayFactory.getLargestWindowIcon() === artwork.last())
        check(ApplicationInformationDisplayFactory.getHomeIcon() === home)
        check(frame.iconImages.isEmpty()) { "The minimized window must use the system preview" }
        check(artwork.last().width == 1024)
        if (
            Taskbar.isTaskbarSupported() &&
                Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)
        ) {
            val actual = Taskbar.getTaskbar().iconImage
            val preview =
                java.awt.image.BufferedImage(128, 128, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            val canvas = preview.createGraphics()
            try {
                check(canvas.drawImage(actual, 0, 0, 128, 128, null))
            } finally {
                canvas.dispose()
            }
            val gold = java.awt.Color(preview.getRGB(84, 92), true)
            val stroke = java.awt.Color(preview.getRGB(39, 62), true)
            check(gold.red > gold.blue + 50 && stroke.blue > stroke.red + 50) {
                "Dock shows different artwork: $gold / $stroke"
            }
            println("DOCK OK")
        }
        println("ICONS OK")
    }
}
