package com.example.deckbridge.bluetooth

import com.example.deckbridge.data.deck.FunctionKey
import org.junit.Assert.*
import org.junit.Test

class KeyboardPulseTest {
    private var now = 0L
    private val tasks = mutableMapOf<Runnable, Long>()
    private val events = mutableListOf<Pair<Long, Int>>()
    private var failures = 0
    private val f10 = FunctionKey.all.single { it.number == 10 }
    private val pulse = KeyboardPulse(
        schedule = { task, delay -> tasks[task] = now + delay; true },
        cancel = { tasks.remove(it) },
        onFailure = { failures++ },
    )

    private fun advance(ms: Long) {
        now += ms
        tasks.filterValues { it <= now }.keys.forEach { tasks.remove(it); it.run() }
    }

    private fun send(report: ByteArray) = events.add(now to report[2].toInt())

    @Test fun onlyF10RemainsDownUntil100ms() {
        assertTrue(pulse.tap(f10, ::send))
        advance(99)
        assertEquals(listOf(0L to 0x43), events)
        advance(1)
        assertEquals(listOf(0L to 0x43, 100L to 0), events)
        for (key in FunctionKey.all.filter { it != f10 }) {
            events.clear()
            assertTrue(pulse.tap(key, ::send))
            assertEquals(listOf(now to key.usage.toInt(), now to 0), events)
        }
        assertTrue(tasks.isEmpty())
    }
}
