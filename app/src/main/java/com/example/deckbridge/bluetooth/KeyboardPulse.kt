package com.example.deckbridge.bluetooth

import com.example.deckbridge.data.deck.FunctionKey

internal class KeyboardPulse(
    private val schedule: (Runnable, Long) -> Boolean,
    private val cancel: (Runnable) -> Unit,
    private val onFailure: (SecurityException?) -> Unit,
) {
    // Both phases run on the session's main looper. Each timer owns only its original host.
    private var pending: Runnable? = null
    private var held: FunctionKey? = null
    private var sender: ((ByteArray) -> Boolean)? = null
    val busy get() = pending != null
    private var closed = false

    fun inputReport() = held?.let(KeyboardReports::down) ?: KeyboardReports.neutral()

    private fun later(delay: Long, action: () -> Boolean): Boolean {
        val task = object : Runnable {
            override fun run() {
                if (closed || pending !== this) return
                pending = null
                val ok = try {
                    action()
                } catch (error: SecurityException) {
                    return onFailure(error)
                }
                if (!ok) onFailure(null)
            }
        }
        if (!schedule(task, delay)) return false
        pending = task
        return true
    }

    fun tap(key: FunctionKey, send: (ByteArray) -> Boolean): Boolean {
        if (closed || busy) return false
        val accepted = if (key.number == 10) {
            // Wake a sleeping Bluetooth link before starting the actual press.
            send(KeyboardReports.neutral()) && later(280L) { press(key, send) }
        } else press(key, send)
        if (!accepted) onFailure(null)
        return accepted
    }

    private fun press(key: FunctionKey, send: (ByteArray) -> Boolean): Boolean {
        held = key
        sender = send
        var delayed = false
        val accepted: Boolean
        val released: Boolean
        try {
            val down = send(KeyboardReports.down(key))
            accepted = if (down && key.number == 10) {
                delayed = later(100L, ::release)
                delayed
            } else down
        } finally {
            released = delayed || release()
        }
        return accepted && released
    }

    private fun release(): Boolean {
        val send = sender ?: return true
        held = null
        sender = null
        return send(KeyboardReports.neutral()) || send(KeyboardReports.neutral())
    }

    fun close(): Boolean {
        closed = true
        val task = pending
        pending = null
        if (task != null) cancel(task)
        return release()
    }
}
