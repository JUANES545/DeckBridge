package com.example.deckbridge.lan

import android.os.SystemClock

/** Shared by action dispatch and health checks for a single host. */
class LanCircuitBreaker(
    private val failThreshold: Int = 3,
    private val openWindowMs: Long = 30_000L,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var consecutiveFailures = 0
    private var openedAtMs = 0L

    @Synchronized
    fun tryAcquire(): Boolean {
        if (consecutiveFailures < failThreshold) return true
        val now = nowMs()
        if (now - openedAtMs < openWindowMs) return false
        // Reserve the probe before suspending. Cancellation cannot lock out future probes.
        openedAtMs = now
        return true
    }

    @Synchronized
    fun recordSuccess() {
        consecutiveFailures = 0
    }

    @Synchronized
    fun recordFailure() {
        if (consecutiveFailures < failThreshold) consecutiveFailures++
        if (consecutiveFailures == failThreshold) {
            openedAtMs = nowMs()
        }
    }
}
