package com.example.deckbridge.lan

import com.example.deckbridge.actions.LoggingActionDispatcher
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.ResolvedAction
import com.example.deckbridge.domain.model.ResolvedActionKind
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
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
    fun commandsUseFreshConnectionsWhenTheHostClosesAfterEachReply() = runBlocking {
        MockWebServer().use { server ->
            client.updateEndpoint("127.0.0.1", server.port)
            server.enqueue(MockResponse().setBody("""{"ok":true}"""))
            assertTrue(client.getHealthDetailed().httpOk)
            assertEquals("/health", server.takeRequest().path)
            repeat(9) {
                server.enqueue(
                    MockResponse().setStatus("HTTP/1.0 200 OK").setBody("""{"ok":true}""")
                        .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END),
                )
            }
            val results = List(9) { dispatcher.dispatch(action.copy(keyToken = "f${it + 1}")) }
            assertEquals(9, results.count { it.isSuccess })
            assertEquals(10, server.requestCount)
            repeat(9) {
                val request = server.takeRequest()
                assertEquals(0, request.sequenceNumber)
                assertEquals("/action", request.path)
                assertTrue(request.body.readUtf8().contains("\"f${it + 1}\""))
            }
        }
    }

    @Test
    fun lostReplyDoesNotReplayACommandAlreadyReceivedByTheHost() = runBlocking {
        MockWebServer().use { server ->
            client.updateEndpoint("127.0.0.1", server.port)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            server.enqueue(MockResponse().setResponseCode(204))
            assertTrue(dispatcher.dispatch(action).isFailure)
            assertEquals(1, server.requestCount)
            assertTrue(dispatcher.dispatch(action.copy(keyToken = "escape")).isSuccess)
            assertEquals(2, server.requestCount)
            assertTrue(server.takeRequest().body.readUtf8().contains("enter"))
            assertTrue(server.takeRequest().body.readUtf8().contains("escape"))
        }
    }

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
