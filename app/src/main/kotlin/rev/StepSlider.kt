package rev

import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt

/**
 * Keep the continuous thumb position separate from the discrete step preview. Feeding the rounded
 * step back to Slider during its snap animation moves its drag origin.
 */
@Composable
internal fun StepSlider(
    position: Int,
    visible: List<Int>,
    enabled: Boolean,
    preview: (Int) -> Unit,
    commit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val interactive = enabled && visible.size > 1
    var thumb by remember(visible, interactive) { mutableStateOf<Float?>(null) }
    fun target(value: Float) = visible[value.roundToInt().coerceIn(visible.indices)]
    Slider(
        value = thumb ?: position.toFloat(),
        onValueChange = { value ->
            thumb = value
            preview(target(value))
        },
        enabled = interactive,
        valueRange = 0f..maxOf(1, visible.lastIndex).toFloat(),
        onValueChangeFinished = {
            val last = thumb
            thumb = null
            if (last != null && interactive) commit(target(last))
        },
        modifier = modifier,
        steps = if (visible.size in 3..50) visible.size - 2 else 0,
        colors = colors,
    )
}
