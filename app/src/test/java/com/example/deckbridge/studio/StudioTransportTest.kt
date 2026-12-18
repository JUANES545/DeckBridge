package com.example.deckbridge.studio

import com.example.deckbridge.domain.pairing.DeckbridgePairingPayload
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import com.example.deckbridge.lan.LanHostClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.cert.CertificateException

class StudioTransportTest {
    private val cert = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
    private val fp = cert.certificate.encoded.toByteString().sha256().hex()
    private val host = StudioHost("127.0.0.1", 8768, fp)
    private val invite = "deckbridge://studio?v=1&h=100.64.0.1&p=8768&fp=$fp&invite=${"a".repeat(32)}"

    @Test fun clockFailuresSurviveTlsWrappingWithoutMatchingErrorText() {
        val error = javax.net.ssl.SSLHandshakeException("handshake")
        error.initCause(CertificateException("invalid", java.security.cert.CertificateNotYetValidException()))
        assertTrue(error.isCertificateDateError())
        assertTrue(java.security.cert.CertificateExpiredException().isCertificateDateError())
        assertFalse(CertificateException("Expired").isCertificateDateError())
    }

    @Test fun restartingNeverSelectsHttpForMissingOrUnavailableStudioTargets() {
        val vault = JSONObject()
        assertEquals(StudioRoute.STANDARD, storedRoute(vault))
        vault.put(fp, JSONObject())
        assertEquals(StudioRoute.LOCKED, storedRoute(vault))
        vault.put("selected", fp)
        assertEquals(StudioRoute.SECURE, storedRoute(JSONObject(vault.toString())))
        vault.remove(fp)
        assertEquals(StudioRoute.LOCKED, storedRoute(vault))
        vault.put("selected", "standard")
        assertEquals(StudioRoute.STANDARD, storedRoute(vault))
    }

    @Test fun onlyExplicitReturnToStandardProbesTheSavedHostOnce() = runBlocking {
        MockWebServer().use { server ->
            val client = LanHostClient().apply {
                updateEndpoint("127.0.0.1", server.port)
                setPairToken("saved-link")
            }
            val vault = object : HostVault {
                var stored = JSONObject().put(fp, JSONObject().put("address", host.address).put("port", host.port)
                    .put("fp", fp).put("token", "studio-test"))
                    .put("selected", fp)
                override fun read() = stored
                override fun write(data: JSONObject) { stored = data }
            }
            repeat(2) { server.enqueue(MockResponse().setBody("""{"ok":true,"pairing":{"pair_token_valid":true}}""")) }
            val probes = mutableListOf<Job>()
            val hosts = StudioHosts(vault, this@runBlocking) {
                assertEquals(StudioRoute.STANDARD, storedRoute(vault.stored))
                probes += launch { assertEquals(true, client.getHealthDetailed().pairTokenValid) }
            }
            withTimeout(3000) { hosts.connection.first { it.route == StudioRoute.SECURE } }
            assertTrue(probes.isEmpty())
            hosts.select(null)
            assertEquals(1, probes.size)
            probes.joinAll()
            hosts.select(host)
            hosts.forget(host)
            assertEquals(StudioRoute.LOCKED, hosts.connection.value.route)
            assertEquals(1, probes.size)
            hosts.select(null)
            hosts.select(null)
            assertEquals(2, probes.size)
            probes.joinAll()
            val restarted = StudioHosts(vault, this@runBlocking) { fail("Startup must not trigger an explicit return") }
            withTimeout(3000) { restarted.connection.first { it.route == StudioRoute.STANDARD } }
            assertEquals(2, server.requestCount)
            repeat(2) {
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("/health", request.path)
                assertEquals("saved-link", request.getHeader(LanHostClient.HEADER_PAIR_TOKEN))
                assertNull(request.getHeader("Authorization"))
            }
        }
    }

    @Test fun studioInvitesCannotFallBackToLegacyHttp() {
        assertNull(DeckbridgePairingPayload.parse(invite))
        assertEquals("100.64.0.1", StudioInvitation.parse(invite).host.address)
        for (s in listOf(invite + "&h=127.0.0.1", invite.replace("v=1", "v=2"),
            invite.replace(fp, "wrong"), invite.replace("100.64.0.1", "example.org"))) {
            assertTrue(runCatching { StudioInvitation.parse(s) }.isFailure)
        }
    }

    @Test fun certificateAndIpMustBothMatch() {
        PinnedTrust(host).checkServerTrusted(arrayOf(cert.certificate), "EC")
        for (target in listOf(host.copy(fingerprint = "0".repeat(64)), host.copy(address = "127.0.0.2"))) {
            assertThrows(CertificateException::class.java) {
                PinnedTrust(target).checkServerTrusted(arrayOf(cert.certificate), "EC")
            }

        }
    }

    @Test fun offlineAndUnsupportedAreLocalAndNotAgentRejections() {
        val disconnected = StudioConnection(route = StudioRoute.SECURE, selected = host)
        val echo = JSONObject().put("type", "test_echo")
        assertEquals(Receipt.OFFLINE, disconnected.blockReason(echo, null))
        assertEquals(Receipt.BLOCKED, disconnected.copy(error = "PROTOCOL").blockReason(echo, null))
        val status = StudioStatus("windows", 12, setOf("test_echo"), null, null, null, null, null, emptyMap(), emptyMap())
        val online = disconnected.copy(status = status)
        assertNull(online.blockReason(echo, null))
        assertEquals(Receipt.BLOCKED, online.blockReason(JSONObject().put("type", "media"), null))
        assertEquals(Receipt.REJECTED, receiptForFailure(StudioHttpError(403)))
        assertEquals(Receipt.OFFLINE, receiptForFailure(java.net.ConnectException()))
        assertEquals(Receipt.UNKNOWN, receiptForFailure(java.net.SocketTimeoutException()))
        assertEquals(Receipt.UNKNOWN, receiptForFailure(StudioHttpError(409)))
        assertThrows(StudioProtocolError::class.java) {
            StudioStatus.parse(JSONObject().put("protocol", 2), host, 1)
        }
    }

    @Test fun encryptedEchoRequiresMatchingReceiptAndDoesNotFollowRedirects() = runBlocking {
        val tls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        MockWebServer().use { server ->
            server.useHttps(tls.sslSocketFactory(), false)
            var attempts = 0
            val token = "synthetic-test-token"
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val response = MockResponse()
                    return when (request.path) {
                        "/studio/v1/pair" -> response.setBody("""{"ok":true,"host_id":"$fp","token":"$token"}""")
                        "/studio/v1/action" -> {
                            val id = JSONObject(request.body.readUtf8()).getString("id")
                            if (++attempts == 1) response.setBody("""{"ok":true,"id":"$id"}""")
                            else response.setBody("""{"ok":true,"id":"wrong"}""")
                        }
                        "/studio/v1/config" -> response.setResponseCode(302).addHeader("Location", "/other")
                        else -> response.setResponseCode(404)
                    }
                }
            }
            val api = StudioTransport(host.copy(port = server.port))
            assertEquals(token, api.pair("test-invitation", "device"))
            val echo = JSONObject().put("type", "test_echo")
            api.action(token, echo)
            assertTrue(runCatching { api.action(token, echo) }.isFailure)
            assertTrue(runCatching { api.config(token) }.isFailure)
            assertEquals(4, server.requestCount)
            assertNull(server.takeRequest().getHeader("Authorization"))
            repeat(3) { assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization")) }
        }
    }
}
