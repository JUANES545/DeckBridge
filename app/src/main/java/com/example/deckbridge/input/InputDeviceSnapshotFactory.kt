package com.example.deckbridge.input

import android.os.Build
import android.view.InputDevice
import com.example.deckbridge.domain.model.InputDeviceSnapshot
import com.example.deckbridge.domain.model.KeyboardInputClassification

internal object InputDeviceSnapshotFactory {

    fun from(device: InputDevice?): InputDeviceSnapshot {
        if (device == null) {
            return InputDeviceSnapshot(
                deviceId = -1,
                name = "Unknown",
                descriptor = null,
                vendorId = null,
                productId = null,
                sourcesFlags = 0,
                sourcesLabel = "—",
                isExternal = false,
                isVirtual = false,
            )
        }
        val vendorId = device.vendorId.takeIf { it != 0 }
        val productId = device.productId.takeIf { it != 0 }

        return InputDeviceSnapshot(
            deviceId = device.id,
            name = device.name ?: "Unnamed",
            descriptor = device.descriptor,
            vendorId = vendorId,
            productId = productId,
            sourcesFlags = device.sources,
            sourcesLabel = describeSources(device.sources),
            isExternal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                device.isExternal
            } else {
                // Older Android versions expose USB/Bluetooth IDs, not the external flag.
                !device.isVirtual && vendorId != null && productId != null
            },
            isVirtual = device.isVirtual,
        )
    }

    fun classify(snapshot: InputDeviceSnapshot): KeyboardInputClassification {
        if (snapshot.deviceId < 0) return KeyboardInputClassification.NON_KEYBOARD_OR_UNKNOWN
        val hasKeyboardSource = snapshot.sourcesFlags and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD
        if (!hasKeyboardSource) return KeyboardInputClassification.NON_KEYBOARD_OR_UNKNOWN
        if (snapshot.isVirtual) return KeyboardInputClassification.SOFTWARE_OR_VIRTUAL_KEYBOARD
        return if (snapshot.isExternal) {
            KeyboardInputClassification.EXTERNAL_HARDWARE_KEYBOARD
        } else {
            KeyboardInputClassification.BUILT_IN_HARDWARE_KEYBOARD
        }
    }

    private fun describeSources(sources: Int): String {
        val parts = mutableListOf<String>()
        fun has(source: Int) = sources and source == source
        if (has(InputDevice.SOURCE_KEYBOARD)) parts += "keyboard"
        if (has(InputDevice.SOURCE_MOUSE)) parts += "mouse"
        if (has(InputDevice.SOURCE_TOUCHSCREEN)) parts += "touchscreen"
        if (has(InputDevice.SOURCE_TOUCHPAD)) parts += "touchpad"
        if (has(InputDevice.SOURCE_JOYSTICK)) parts += "joystick"
        if (has(InputDevice.SOURCE_GAMEPAD)) parts += "gamepad"
        if (has(InputDevice.SOURCE_STYLUS)) parts += "stylus"
        if (has(InputDevice.SOURCE_DPAD)) parts += "dpad"
        return if (parts.isEmpty()) "none" else parts.joinToString(", ")
    }
}
