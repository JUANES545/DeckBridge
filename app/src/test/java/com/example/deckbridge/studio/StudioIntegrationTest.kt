package com.example.deckbridge.studio

import com.example.deckbridge.data.deck.DeckPackage
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StudioIntegrationTest {
    private val fp = "a".repeat(64)
    private val revision = "b".repeat(64)
    private val host = StudioHost("127.0.0.1", 8768, fp)
    private val status = JSONObject("""{
        "ok":true,"protocol":1,"agent_os":"windows","agent_version":"2.0.0","host_id":"$fp",
        "capabilities":["profile_sync","mixer_set","obs_scene","active_app"],
        "obs":{"connected":true,"scene":"Work","scenes":["Work","Pause"],"recording":false,"streaming":true},
        "mixer":[{"id":"music","label":"Player","volume":25,"muted":false}],
        "active_app":"code.exe","config_revision":"$revision",
        "config_proposal":{"status":"pending","revision":"$fp"}
    }""")

    @Test fun liveCatalogIsRequiredForSceneAndMixerChanges() {
        val parsed = StudioStatus.parse(status, host, 12)
        val live = StudioConnection(route = StudioRoute.SECURE, selected = host, status = parsed)
        assertEquals("Work", parsed.obsState?.scene)
        assertEquals(25, parsed.mixer.single().volume)
        assertEquals("pending", parsed.proposal?.status)
        assertEquals(revision, parsed.revision)
        assertFalse(parsed.needsAgentUpdate)
        assertTrue(parsed.copy(version = "1.9.9").needsAgentUpdate)
        val scene = JSONObject("""{"type":"obs_scene","scene":"Pause"}""")
        val mixer = JSONObject("""{"type":"mixer_set","id":"music","volume":42}""")
        assertNull(live.blockReason(scene, null))
        assertNull(live.blockReason(mixer, null))
        assertEquals(Receipt.BLOCKED, live.blockReason(mixer.put("muted", true), null))
        mixer.remove("volume")
        assertNull(live.blockReason(mixer, null))
        assertEquals(Receipt.BLOCKED, live.blockReason(mixer.put("id", "gone"), null))
        assertEquals(Receipt.BLOCKED, live.blockReason(scene.put("scene", "missing"), null))
        assertEquals(Receipt.BLOCKED, live.blockReason(JSONObject("""{"type":"obs_record"}"""), null))
    }

    @Test fun syncRequiresPendingReceiptAndDetectsConflictWithoutRetryOrAction() = runBlocking {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName(host.address).build()
        val tls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val profile = DeckPackage.read(requireNotNull(javaClass.getResourceAsStream("/Media.deckbridge")))
        MockWebServer().use { server ->
            server.useHttps(tls.sslSocketFactory(), false)
            val api = StudioTransport(host.copy(port = server.port, fingerprint = certificate.certificate.encoded.toByteString().sha256().hex()))
            server.enqueue(MockResponse().setResponseCode(202).setBody("""{"ok":true,"pending":true,"revision":"$fp"}"""))
            server.enqueue(MockResponse().setResponseCode(409))
            server.enqueue(MockResponse().setBody(String(profile)).setHeader("ETag", "\"$revision\""))
            server.enqueue(MockResponse().setBody(String(profile)).setHeader("ETag", "\"${profile.toByteString().sha256().hex()}\""))
            assertEquals(fp, api.propose("sample", null, profile))
            assertEquals(409, (runCatching { api.propose("sample", revision, profile) }.exceptionOrNull() as StudioHttpError).code)
            assertTrue(runCatching { api.config("sample") }.isFailure)
            assertArrayEquals(profile, api.config("sample"))
            assertEquals(4, server.requestCount)
            repeat(4) { i ->
                val request = server.takeRequest()
                assertEquals("/studio/v1/config", request.path)
                if (i < 2) {
                    val payload = JSONObject(request.body.readUtf8())
                    assertTrue(payload.has("base_revision"))
                    if (i == 0) assertTrue(payload.isNull("base_revision")) else assertEquals(revision, payload.getString("base_revision"))
                    assertEquals("deckbridge", payload.getJSONObject("profile").getString("format"))
                }
            }
        }
    }
}
