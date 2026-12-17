package com.example.deckbridge.input

import android.view.InputDevice
import com.example.deckbridge.domain.model.KeyboardInputClassification
import org.junit.Assert.assertEquals
import org.junit.Test

class InputDeviceSnapshotFactoryTest {
    @Test
    fun gamepadSharingTheButtonClassBitIsNotAKeyboard() {
        val gamepad = InputDeviceSnapshotFactory.from(null).copy(
            deviceId = 5,
            sourcesFlags = InputDevice.SOURCE_GAMEPAD,
            isExternal = true,
        )
        assertEquals(
            KeyboardInputClassification.NON_KEYBOARD_OR_UNKNOWN,
            InputDeviceSnapshotFactory.classify(gamepad),
        )
        val composite = gamepad.copy(sourcesFlags = gamepad.sourcesFlags or InputDevice.SOURCE_KEYBOARD)
        assertEquals(
            KeyboardInputClassification.EXTERNAL_HARDWARE_KEYBOARD,
            InputDeviceSnapshotFactory.classify(composite),
        )
    }
}
