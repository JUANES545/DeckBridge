package com.example.deckbridge.bluetooth

import com.example.deckbridge.data.deck.FunctionKey

internal class KeyboardPulse(
    private val schedule: (Runnable, Long) -> Boolean,
    private val cancel: (Runnable) -> Unit,
    private val onFailure: (SecurityException?) -> Unit,
) {
    // All calls run on the session's main looper. A second tap must not replace the pending release.
    private var pending: Release? = null
    val holdingF10 get() = pending != null
    private var closed = false

    private inner class Release(val send: (ByteArray) -> Boolean) : Runnable {
        fun neutral() = send(KeyboardReports.neutral()) || send(KeyboardReports.neutral())

        override fun run() {
            if (pending !== this) return
            pending = null
            try {
                if (!neutral()) onFailure(null)
            } catch (error: SecurityException) {
                onFailure(error)
            }
        }
    }

    fun tap(key: FunctionKey, send: (ByteArray) -> Boolean): Boolean {
        if (closed || pending != null) return false
        val release = Release(send)
        var delayed = false
        val accepted: Boolean
        val released: Boolean
        try {
            val down = send(KeyboardReports.down(key))
            accepted = if (down && key.number == 10) {
                delayed = schedule(release, 100L)
                if (delayed) pending = release
                delayed
            } else down
        } finally {
            released = delayed || release.neutral()
        }
        if (accepted && released) return true
        onFailure(null)
        return false
    }

    fun close(): Boolean {
        closed = true
        val release = pending ?: return true
        pending = null
        cancel(release)
        return release.neutral()
    }
}
