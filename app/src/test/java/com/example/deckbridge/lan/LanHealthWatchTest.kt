package com.example.deckbridge.lan

import com.example.deckbridge.domain.model.HostDeliveryChannel
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.PlatformSlotState
import com.example.deckbridge.studio.StudioRoute
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class LanHealthWatchTest {
    private val slot = PlatformSlotState(host = "127.0.0.1", pairActive = true, healthOk = true, pairTokenValid = true)

    @Test fun onlyActiveTrustedLanCanPoll() {
        fun target(s: PlatformSlotState = slot, visible: Boolean = true, route: StudioRoute = StudioRoute.STANDARD) =
            s.watchTarget(visible, route, HostPlatform.WINDOWS)
        assertNotNull(target())
        assertEquals(target(), target(slot.copy(healthOk = false, pairTokenValid = null)))
        assertNull(target(visible = false))
        assertNull(target(route = StudioRoute.SECURE))
        assertNull(target(route = StudioRoute.LOCKED))
        assertNull(target(slot.copy(channel = HostDeliveryChannel.MAC_BRIDGE)))
        assertNull(target(slot.copy(pairActive = false)))
        assertNull(target(slot.copy(trustOk = false)))
        assertNull(target(slot.copy(pairTokenValid = false)))
    }

    @Test fun idleChecksRecoverBeyondTheOldRetryLimitWithoutPostingOrRestartingOnNavigation() = runBlocking {
        withTimeout(10_000) {
            val targets = MutableSharedFlow<LanWatchTarget?>(replay = 1)
            val target = slot.watchTarget(true, StudioRoute.STANDARD, HostPlatform.WINDOWS)
            val waits = Channel<Long>()
            val tick = Channel<Unit>()
            var online = false
            var probes = 0
            val watcher = launch {
                watchLanHealth(targets, wait = { waits.send(it); tick.receive() }) {
                    probes++
                    online
                }
            }
            targets.emit(target)
            var interval = waits.receive()
            for (outage in listOf(25_000L, 65_000L, 125_000L, 900_000L)) {
                assertEquals(10_000L, interval)
                var elapsed = 0L
                online = false
                while (elapsed < outage) {
                    elapsed += interval
                    targets.emit(target)
                    val before = probes
                    tick.send(Unit)
                    interval = waits.receive()
                    assertEquals(before + 1, probes)
                    assertTrue(interval in 3_000L..12_000L)
                }
                online = true
                tick.send(Unit)
                interval = waits.receive()
                assertEquals(10_000L, interval)
            }
            watcher.cancelAndJoin()
        }
    }

    @Test fun rejectedCredentialsAreNotTransportFailuresOrReplayed() = runBlocking {
        MockWebServer().use { server ->
            val client = LanHostClient().apply {
                updateEndpoint("127.0.0.1", server.port)
                setPairToken("test-link")
            }
            for (code in listOf(401, 403)) {
                server.enqueue(MockResponse().setResponseCode(code))
                val response = client.getHealthDetailed()
                assertEquals(false, response.pairTokenValid)
                assertFalse(response.transportFailure)
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("/health", request.path)
            }
            assertEquals(2, server.requestCount)
        }
    }
}
