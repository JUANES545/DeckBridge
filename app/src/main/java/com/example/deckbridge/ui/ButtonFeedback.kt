package com.example.deckbridge.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView

internal class ButtonTouch {
    private var eligible = false

    fun begin(touch: Boolean) {
        eligible = touch
    }

    fun end() {
        eligible = false
    }

    fun activate(enabled: Boolean): Boolean {
        val pulse = eligible && enabled
        end()
        return pulse
    }
}

private val LocalButtonTouch = staticCompositionLocalOf<ButtonTouch?> { null }
private val LocalFeedbackEnabled = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
internal fun ButtonFeedback(enabled: Boolean, content: @Composable () -> Unit) {
    val current = rememberUpdatedState(enabled)
    val readEnabled = remember { { current.value } }
    CompositionLocalProvider(
        LocalButtonTouch provides remember { ButtonTouch() },
        LocalFeedbackEnabled provides readEnabled,
        content = content,
    )
}

// Observe each Compose window without consuming events. Only the actual click callback pulses.
@Composable
internal fun Modifier.trackButtonTouches(): Modifier {
    val gesture = LocalButtonTouch.current ?: return this
    return pointerInput(gesture) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gesture.begin(down.type == PointerType.Touch)
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    if (event.changes.size > 1) gesture.end()
                } while (event.changes.any { it.pressed })
            } finally {
                gesture.end()
            }
        }
    }
}

@Composable
internal fun touchClick(onClick: () -> Unit): () -> Unit = touchClick(null, onClick)

@Composable
internal fun touchClick(previewEnabled: Boolean?, onClick: () -> Unit): () -> Unit {
    val gesture = LocalButtonTouch.current ?: return onClick
    val enabled = LocalFeedbackEnabled.current
    val view = LocalView.current
    return {
        if (gesture.activate(previewEnabled ?: enabled())) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onClick()
    }
}
