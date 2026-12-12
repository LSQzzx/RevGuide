package rev

import generic.theme.ThemeManager
import generic.theme.builtin.FlatDarkTheme
import generic.theme.builtin.FlatLightTheme
import javax.swing.SwingUtilities

/** Apply RevGuide's preference before the first CodeBrowser is built and on each mode change. */
object NativeTheme {
    fun apply(dark: Boolean) {
        check(SwingUtilities.isEventDispatchThread())
        val manager = ThemeManager.getInstance()
        val theme = if (dark) FlatDarkTheme() else FlatLightTheme()
        if (manager.activeTheme.javaClass != theme.javaClass || manager.isDarkTheme != dark) {
            manager.setTheme(theme)
        }
    }
}
