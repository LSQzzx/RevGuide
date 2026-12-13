package rev

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat

/** Render only the isolated smoke-test surface. Never capture other application windows. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Shell.preview(name: String, w: Int, h: Int, content: @Composable () -> Unit) {
    val folder = System.getenv("REV_GUIDE_PREVIEW")?.let(::File) ?: return
    // The live Compose panels observe the same state. Render the isolated surface
    // between Swing frames so two scenes cannot apply layout changes concurrently.
    Host.edt {
        val scene =
            ImageComposeScene(w, h, Density(1f), LayoutDirection.Ltr, Dispatchers.Unconfined) {
                MaterialTheme(
                    colors =
                        if (dark)
                            darkColors(primary = fg, background = bg, surface = bg, onSurface = fg)
                        else
                            lightColors(primary = fg, background = bg, surface = bg, onSurface = fg)
                ) {
                    Surface(Modifier.fillMaxSize(), color = bg, contentColor = fg) { content() }
                }
            }
        try {
            repeat(7) { i ->
                scene.render(i * 100000000L).use { image ->
                    if (i == 6)
                        image.encodeToData(EncodedImageFormat.PNG)?.use {
                            File(folder, "$name.png").writeBytes(it.bytes)
                        }
                }
            }
        } finally {
            scene.close()
        }
    }
}
