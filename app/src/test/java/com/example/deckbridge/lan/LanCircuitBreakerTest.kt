package com.example.deckbridge.lan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanCircuitBreakerTest {
    private var now = 0L
    private val breaker = LanCircuitBreaker(failThreshold = 2, openWindowMs = 100) { now }

    @Test
    fun failedProbeStartsAnotherWindowAndOnlyOneActionCanProbe() {
        breaker.recordFailure()
        assertTrue(breaker.tryAcquire())
        breaker.recordFailure()
        now = 99
        assertFalse(breaker.tryAcquire())
        now = 100
        assertTrue(breaker.tryAcquire())
        assertFalse(breaker.tryAcquire())
        now = 110
        breaker.recordFailure()
        now = 209
        assertFalse(breaker.tryAcquire())
        now = 210
        assertTrue(breaker.tryAcquire())
    }

    @Test
    fun healthyHostReopensImmediatelyAndClearsFailures() {
        repeat(2) { breaker.recordFailure() }
        assertFalse(breaker.tryAcquire())
        breaker.recordSuccess()
        breaker.recordFailure()
        assertTrue(breaker.tryAcquire())
    }
}
