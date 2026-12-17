package com.example.deckbridge.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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

    fun click(enabled: Boolean, pulse: () -> Unit, onClick: () -> Unit) {
        if (activate(enabled)) pulse()
        onClick()
    }
}

private val LocalButtonTouch = staticCompositionLocalOf<ButtonTouch?> { null }
private val LocalFeedbackEnabled = staticCompositionLocalOf<() -> Boolean> { { false } }
private val LocalButtonPulse = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun ButtonFeedback(enabled: () -> Boolean, content: @Composable () -> Unit) {
    // A modal's view can disappear on the same click. Keep the feedback target on the activity.
    val host = LocalView.current
    val pulse: () -> Unit = remember(host) {
        {
            host.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Unit
        }
    }
    CompositionLocalProvider(
        LocalButtonTouch provides remember { ButtonTouch() },
        LocalFeedbackEnabled provides enabled,
        LocalButtonPulse provides pulse,
        content = content,
    )
}

@Composable
internal fun ModalButtonTouches(content: @Composable () -> Unit) {
    // Sheets and dialogs dispatch in another window. Observe inside their content, not the draggable shell.
    CompositionLocalProvider(LocalButtonTouch provides remember { ButtonTouch() }) {
        Box(Modifier.trackButtonTouches()) { content() }
    }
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
    val pulse = LocalButtonPulse.current
    return { gesture.click(previewEnabled ?: enabled(), pulse, onClick) }
}
