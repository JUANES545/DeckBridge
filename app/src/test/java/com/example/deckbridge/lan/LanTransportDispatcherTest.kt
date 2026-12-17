package com.example.deckbridge.lan

import com.example.deckbridge.actions.LoggingActionDispatcher
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.ResolvedAction
import com.example.deckbridge.domain.model.ResolvedActionKind
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanTransportDispatcherTest {
    private val client = LanHostClient()
    private val breaker = LanCircuitBreaker { 0L }
    private val dispatcher = LanTransportDispatcher(client, LoggingActionDispatcher(), breaker)
    private val action = ResolvedAction(
        "enter", "Enter", HostPlatform.WINDOWS, "Enter", ResolvedActionKind.KEY, keyToken = "enter",
    )

    @Test
    fun rejectedActionsStayFailuresWithoutBlockingTheNextCommand() = runBlocking {
        MockWebServer().use { server ->
            client.updateEndpoint(server.hostName, server.port)
            client.setPairToken("test-token")
            for (code in listOf(403, 403, 403, 401, 503)) {
                server.enqueue(MockResponse().setResponseCode(code).addHeader("Retry-After", "0"))
                val error = dispatcher.dispatch(action).exceptionOrNull()
                assertEquals(code, (error as LanActionRejected).statusCode)
            }
            server.enqueue(MockResponse().setResponseCode(204))
            assertTrue(dispatcher.dispatch(action).isSuccess)
            assertEquals(6, server.requestCount)
            repeat(6) {
                val request = server.takeRequest()
                assertEquals("/action", request.path)
                assertEquals("test-token", request.getHeader("X-DeckBridge-Pair-Token"))
            }
        }
    }

    @Test
    fun failedHealthResponsesAreNotNetworkOutages() = runBlocking {
        MockWebServer().use { server ->
            client.updateEndpoint(server.hostName, server.port)
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setBody("invalid"))
            server.enqueue(MockResponse().setBody("""{"ok":false}"""))
            repeat(3) {
                val result = client.getHealthDetailed()
                assertFalse(result.httpOk)
                assertFalse(result.transportFailure)
            }
            server.enqueue(MockResponse().setBody("""{"ok":true,"pairing":{"pair_token_valid":false}}"""))
            assertEquals(false, client.getHealthDetailed().pairTokenValid)
        }
    }

    @Test
    fun connectionFailuresStillOpenTheCircuit() = runBlocking {
        MockWebServer().use { server -> client.updateEndpoint("127.0.0.1", server.port) }
        assertTrue(client.getHealthDetailed().transportFailure)
        repeat(3) { assertTrue(dispatcher.dispatch(action).isFailure) }
        assertFalse(breaker.tryAcquire())
    }
}
