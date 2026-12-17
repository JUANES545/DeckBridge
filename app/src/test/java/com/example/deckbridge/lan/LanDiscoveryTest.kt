package com.example.deckbridge.lan

import com.example.deckbridge.domain.model.HostDeliveryChannel
import com.example.deckbridge.domain.model.LanLinkStatus
import com.example.deckbridge.domain.model.PlatformSlotState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanDiscoveryTest {
    private val phone = "192.168.1.23"

    private fun parse(json: String) = LanDiscovery.parseDiscoveredAgent(JSONObject(json), 8765, phone)

    @Test
    fun ignoreAndroidRepliesEvenWhenAnotherPhoneAnswersBeforeTheComputer() {
        val replies = listOf(
            """{"ok":true,"ip":"$phone","port":8767,"agent_os":"android"}""",
            """{"ok":true,"ip":"192.168.1.44","port":8767,"agent_os":" Android "}""",
            """{"ok":true,"ip":"192.168.1.45","device":"android"}""",
            """{"ok":true,"ip":"192.168.1.10","agent_os":"windows"}""",
        )
        val pc = replies.mapNotNull(::parse).single()
        assertEquals("192.168.1.10", pc.address)
        assertEquals(8765, pc.httpPort)
    }

    @Test
    fun filterLocalAddressesOnlyDuringDiscoveryAndRetainDesktopCompatibility() {
        for (host in listOf(phone, "localhost", "127.0.0.1", "::1", "0.0.0.0")) {
            assertNull(parse("""{"ok":true,"ip":"$host"}"""))
        }
        assertEquals(8767, parse("""{"ok":true,"ip":"192.168.1.7","port":8767,"agent_os":"darwin"}""")?.httpPort)
        assertEquals(8765, parse("""{"ok":true,"ip":"192.168.1.9"}""")?.httpPort)
        assertTrue(LanDiscovery.isLocalReceiver(phone, 8767, phone))
        assertFalse(LanDiscovery.isLocalReceiver("127.0.0.1", 8765, phone))
        assertFalse(LanDiscovery.isLocalReceiver("192.168.1.7", 8767, phone))
        val client = LanHostClient()
        assertNull(client.baseUrlOrNull())
        client.updateEndpoint("localhost", 8765)
        assertEquals("http://localhost:8765", client.baseUrlOrNull())
    }

    @Test
    fun healthAloneDoesNotVerifyPairing() {
        val reachable = PlatformSlotState(host = "localhost", healthOk = true)
        assertEquals(LanLinkStatus.UNPAIRED, reachable.lanLinkStatus)
        assertEquals(LanLinkStatus.UNPAIRED, reachable.copy(healthOk = false).lanLinkStatus)
        val saved = reachable.copy(pairActive = true)
        assertEquals(LanLinkStatus.UNVERIFIED, saved.lanLinkStatus)
        assertEquals(LanLinkStatus.VERIFIED, saved.copy(pairTokenValid = true).lanLinkStatus)
        assertEquals(LanLinkStatus.EXPIRED, reachable.copy(trustOk = false).lanLinkStatus)
    }

    @Test
    fun reconnectDialogRequiresAPairedLanComputer() {
        val slot = PlatformSlotState(host = phone, port = 8767, healthOk = false)
        assertFalse(slot.awaitingLanReconnect)
        val paired = slot.copy(host = "localhost", port = 8765, pairActive = true)
        assertTrue(paired.awaitingLanReconnect)
        assertFalse(paired.copy(host = "").awaitingLanReconnect)
        assertFalse(paired.copy(channel = HostDeliveryChannel.MAC_BRIDGE).awaitingLanReconnect)
        assertFalse(paired.copy(healthOk = true).awaitingLanReconnect)
    }
}
