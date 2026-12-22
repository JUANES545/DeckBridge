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

    @Test fun onlyF10WakesTheLinkFor900msThenHoldsFor180ms() {
        assertTrue(pulse.tap(f10, ::send))
        advance(899)
        assertEquals(listOf(0L to 0), events)
        assertArrayEquals(ByteArray(8), pulse.inputReport())
        advance(1)
        advance(179)
        assertEquals(listOf(0L to 0, 900L to 0x43), events)
        assertEquals(0x43, pulse.inputReport()[2].toInt())
        advance(1)
        assertArrayEquals(ByteArray(8), pulse.inputReport())
        assertEquals(listOf(0L to 0, 900L to 0x43, 1080L to 0), events)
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
        advance(200)
        assertFalse(pulse.tap(f10, ::send))
        advance(700)
        stale.run()
        assertFalse(pulse.tap(FunctionKey.all.first(), ::send))
        assertEquals(0, failures)
        advance(180)
        assertTrue(pulse.tap(f10, ::send))
        stale.run()
        advance(900)
        advance(180)
        assertEquals(listOf(0L to 0, 900L to 0x43, 1080L to 0, 1080L to 0, 1980L to 0x43, 2160L to 0), events)
    }

    @Test fun closingDuringWarmupNeverPressesTheKey() {
        pulse.tap(f10, ::send)
        val stale = tasks.keys.single()
        advance(899)
        assertTrue(pulse.close())
        assertTrue(tasks.isEmpty())
        stale.run()
        assertEquals(listOf(0L to 0), events)
    }

    @Test fun disconnectReleasesOriginalHostAndInvalidatesQueuedTask() {
        pulse.tap(f10, ::send)
        advance(900)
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
        assertEquals(listOf(0), other)
        advance(900)
        advance(180)
        assertEquals(listOf(0, 0x43, 0), other)
        assertEquals(listOf(0L to 0, 900L to 0x43, 930L to 0), events)
    }

    @Test fun failedDownOrRejectedTimerReleasesImmediately() {
        assertTrue(pulse.tap(f10) { send(it); it[2].toInt() == 0 })
        advance(900)
        assertTrue(tasks.isEmpty())
        val rejected = KeyboardPulse({ task, delay ->
            if (delay == 900L) { tasks[task] = now + delay; true } else false
        }, {}, { failures++ })
        assertTrue(rejected.tap(f10, ::send))
        advance(900)
        assertEquals(2, failures)
        assertEquals(listOf(0, 0x43, 0, 0, 0x43, 0), events.map { it.second })
    }

    @Test fun failedWakeNeverSchedulesDown() {
        assertFalse(pulse.tap(f10) { send(it); false })
        assertTrue(tasks.isEmpty())
        assertEquals(1, failures)
        assertEquals(listOf(0L to 0), events)
    }

    @Test fun failedReleaseRetriesOnlyTheNeutralReport() {
        assertTrue(pulse.tap(f10) { send(it); now < 1080 })
        advance(900)
        advance(180)
        assertEquals(1, failures)
        assertEquals(listOf(0L to 0, 900L to 0x43, 1080L to 0, 1080L to 0), events)
    }

    @Test fun permissionLossOnReleaseDoesNotEscapeTheTimer() {
        assertTrue(pulse.tap(f10) { if (now >= 1080) throw SecurityException() else send(it) })
        advance(900)
        advance(180)
        assertEquals(1, failures)
        assertTrue(tasks.isEmpty())
    }
}
