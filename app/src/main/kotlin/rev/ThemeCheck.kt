package rev

import generic.theme.ThemeManager
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.*

/** Smoke check the embedded views, including theme-sensitive native rendering. */
internal fun Shell.checkNativeTheme(expectedDark: Boolean) {
    check(SwingUtilities.isEventDispatchThread())
    val manager = ThemeManager.getInstance()
    check(dark == expectedDark && manager.isDarkTheme == expectedDark)
    val colors =
        listOf(
            manager.getColor("color.bg.listing"),
            manager.getColor("color.bg.decompiler"),
            UIManager.getColor("Tree.background"),
            UIManager.getColor("MenuItem.background"),
            JOptionPane().background,
            desk.bridge.evidenceColor,
        )
    colors.forEach { c ->
        check((c.red + c.green + c.blue < 3 * 128) == expectedDark) { "Unexpected theme color: $c" }
    }
    check(host.tool.getComponentProvider("Listing").isVisible)
    check(host.tool.getComponentProvider("Decompiler").isVisible)
    val view = (cards.getComponent(0) as JPanel).getComponent(1)
    check(view.isShowing)
    val image = BufferedImage(view.width, view.height, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    try {
        view.printAll(g)
    } finally {
        g.dispose()
    }
    var darkPixels = 0
    var samples = 0
    for (y in 0 until image.height step 7) for (x in 0 until image.width step 7) {
        val c = Color(image.getRGB(x, y))
        if (c.red + c.green + c.blue < 384) darkPixels++
        samples++
    }
    check((darkPixels * 2 > samples) == expectedDark) {
        "Unexpected native rendering $darkPixels/$samples"
    }
    System.getenv("REV_NATIVE_SHOTS")?.let {
        val name = if (expectedDark) "Night" else "Day"
        ImageIO.write(image, "png", File(it, "Ghidra-$name.png"))
    }
}
