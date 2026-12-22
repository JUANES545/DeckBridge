package com.example.deckbridge.bluetooth

import com.example.deckbridge.data.deck.FunctionKey

internal class KeyboardPulse(
    private val schedule: (Runnable, Long) -> Boolean,
    private val cancel: (Runnable) -> Unit,
    private val onFailure: () -> Unit,
) {
    fun tap(key: FunctionKey, send: (ByteArray) -> Boolean) = KeyboardReports.tap(key, send)
}
