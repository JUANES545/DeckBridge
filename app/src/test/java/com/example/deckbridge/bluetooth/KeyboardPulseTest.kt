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

    @Test fun competingTapsCannotShortenExtendOrReplayAPulse() {
        assertTrue(pulse.tap(f10, ::send))
        val stale = tasks.keys.single()
        advance(60)
        assertFalse(pulse.tap(f10, ::send))
        assertFalse(pulse.tap(FunctionKey.all.first(), ::send))
        assertEquals(0, failures)
        advance(40)
        assertTrue(pulse.tap(f10, ::send))
        stale.run()
        advance(100)
        assertEquals(listOf(0L to 0x43, 100L to 0, 100L to 0x43, 200L to 0), events)
    }

    @Test fun disconnectReleasesOriginalHostAndInvalidatesQueuedTask() {
        pulse.tap(f10, ::send)
        val stale = tasks.keys.single()
        advance(30)
        assertTrue(pulse.close())
        assertTrue(tasks.isEmpty())
        assertTrue(pulse.close())
        assertFalse(pulse.tap(f10, ::send))
        val other = mutableListOf<Int>()
        val next = KeyboardPulse({ task, delay -> tasks[task] = now + delay; true }, {}, { fail() })
        next.tap(f10) { other.add(it[2].toInt()) }
        stale.run()
        assertEquals(listOf(0x43), other)
        advance(100)
        assertEquals(listOf(0x43, 0), other)
        assertEquals(listOf(0L to 0x43, 30L to 0), events)
    }

    @Test fun failedDownOrRejectedTimerReleasesImmediately() {
        assertFalse(pulse.tap(f10) { send(it); it[2].toInt() == 0 })
        assertTrue(tasks.isEmpty())
        val rejected = KeyboardPulse({ _, _ -> false }, {}, { failures++ })
        assertFalse(rejected.tap(f10, ::send))
        assertEquals(2, failures)
        assertEquals(listOf(0x43, 0, 0x43, 0), events.map { it.second })
    }

    @Test fun failedReleaseRetriesOnlyTheNeutralReport() {
        assertTrue(pulse.tap(f10) { send(it); it[2].toInt() != 0 })
        advance(100)
        assertEquals(1, failures)
        assertEquals(listOf(0L to 0x43, 100L to 0, 100L to 0), events)
    }

    @Test fun permissionLossOnReleaseDoesNotEscapeTheTimer() {
        assertTrue(pulse.tap(f10) { if (it[2].toInt() == 0) throw SecurityException() else send(it) })
        advance(100)
        assertEquals(1, failures)
        assertTrue(tasks.isEmpty())
    }
}
