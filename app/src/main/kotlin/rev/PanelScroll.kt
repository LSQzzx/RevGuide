package rev

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import java.awt.event.InputEvent
import java.awt.event.MouseWheelEvent

/** macOS already supplies trackpad momentum. Apply each delta once using Compose's Cocoa unit,
 * without starting another interpolated scroll on the Swing event thread. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.wheelPixels(state: ScrollableState, horizontal: Boolean = false) =
    onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
        val wheel = event.nativeEvent as? MouseWheelEvent ?: return@onPointerEvent
        val modifiers = if (horizontal) InputEvent.SHIFT_DOWN_MASK else 0
        if (wheel.isConsumed || wheel.scrollType != MouseWheelEvent.WHEEL_UNIT_SCROLL ||
            wheel.modifiersEx and modifiers.inv() != 0) return@onPointerEvent
        val change = event.changes.firstOrNull() ?: return@onPointerEvent
        if (change.isConsumed) return@onPointerEvent
        val value = if (horizontal) change.scrollDelta.x else change.scrollDelta.y
        val delta = value * 10.dp.toPx() * wheel.scrollAmount.coerceAtLeast(1)
        if (!delta.isFinite() || delta == 0f) return@onPointerEvent
        if (delta > 0 && !state.canScrollForward || delta < 0 && !state.canScrollBackward) return@onPointerEvent
        state.dispatchRawDelta(delta)
        change.consume()
    }

internal fun Modifier.panelVertical(state: ScrollState) = wheelPixels(state).verticalScroll(state)
internal fun Modifier.panelHorizontal(state: ScrollState) =
    wheelPixels(state, horizontal = true).horizontalScroll(state)
