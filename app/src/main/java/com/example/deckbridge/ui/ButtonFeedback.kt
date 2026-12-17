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
import android.os.SystemClock
import androidx.compose.ui.platform.LocalViewConfiguration

internal class ButtonTouch {
    private var eligible = false
    private var pendingUntil = -1L

    fun begin(touch: Boolean) {
        pendingUntil = -1L
        eligible = touch
    }

    fun end() {
        eligible = false
        pendingUntil = -1L
    }

    fun releaseForDoubleTap(now: Long, timeout: Long) {
        if (eligible) pendingUntil = now + timeout
        eligible = false
    }

    fun activateDeferred(enabled: Boolean, now: Long): Boolean {
        val pulse = enabled && (eligible || now <= pendingUntil)
        end()
        return pulse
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

// combinedClickable delays its single-click decision until after the original up event.
@Composable
internal fun Modifier.deferredTouchTarget(touch: ButtonTouch): Modifier {
    val timeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
    return pointerInput(touch, timeout) {
        try {
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial)
                touch.begin(down.type == PointerType.Touch)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.singleOrNull()
                    if (change == null || change.id != down.id ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    ) {
                        touch.end()
                        break
                    }
                    if (!change.pressed) {
                        if (change.isConsumed) touch.releaseForDoubleTap(SystemClock.uptimeMillis(), timeout + 100)
                        else touch.end()
                        break
                    }
                }
            }
        } finally { touch.end() }
    }
}

@Composable
internal fun deferredClick(touch: ButtonTouch, action: () -> Unit): () -> Unit {
    val enabled = LocalFeedbackEnabled.current
    val pulse = LocalButtonPulse.current
    return {
        if (touch.activateDeferred(enabled(), SystemClock.uptimeMillis())) pulse()
        action()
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
