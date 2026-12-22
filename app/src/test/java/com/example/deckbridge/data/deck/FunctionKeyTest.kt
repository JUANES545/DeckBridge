package com.example.deckbridge.data.deck

import com.example.deckbridge.bluetooth.KeyboardPulse
import com.example.deckbridge.bluetooth.KeyboardState
import com.example.deckbridge.ui.hardware.hidPadTag
import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckStep
import com.example.deckbridge.domain.model.ButtonTriggerSource
import com.example.deckbridge.domain.model.DeckButtonIntent
import org.junit.Assert.*
import org.junit.Test

class FunctionKeyTest {
    // DeckBridgeAgent 8fea96be3eadfef0924d49156b6ad910c29fbaf6, examples/F1-F24.deckbridge
    private val deck = DeckPackage.decodeForAndroid(
        requireNotNull(javaClass.getResourceAsStream("/F1-F24.deckbridge")).use { it.readBytes() },
    )

    @Test fun agentDeckPreservesAllEditableKeysWithoutTransportActions() {
        assertEquals(2, deck.pages.pages.size)
        assertEquals(deck, DeckPackage.decodeForAndroid(DeckPackage.encode(deck)))
        assertTrue(deck.pages.pages.all { it.columns == 4 && it.rows == 3 })
        val buttons = deck.pages.pages.flatMap { it.sortedButtons() }
        assertEquals((1..24).map { "deck.intent.key.f$it" }, buttons.map { it.intentId })
        buttons.forEachIndexed { index, button ->
            val key = FunctionKey.all[index]
            assertEquals(button, key.assign(button))
            assertTrue(key.allows(button, ButtonTriggerSource.TOUCH, "tap"))
            assertEquals(DeckButtonIntent.Noop, DeckGridIntentCodec.intentFromPersisted(button))
            assertThrows(IllegalStateException::class.java) { DeckPackage.validateSteps(listOf(DeckStep(key.intentId))) }
        }
    }

    @Test fun hostIdentifierRequiresAConfirmedSelectedDeviceAndExposesOnlyItsSuffix() {
        val address = "00:11:22:33:8B:B6"
        val state = KeyboardState(enabled = true, hosts = mapOf(address to "Computer"), selected = address, connected = true)
        assertEquals("deckbridge_hid_host_8bb6", state.hostTag)
        assertNull(state.copy(connected = false).hostTag)
        assertNull(state.copy(enabled = false).hostTag)
        assertNull(state.copy(selected = null).hostTag)
        assertNull(state.copy(hosts = emptyMap()).hostTag)
        assertNull(state.copy(selected = "invalid", hosts = mapOf("invalid" to address)).hostTag)
    }

    @Test fun livePadIdentifiersFollowActionsNotLabelsOrPositions() {
        deck.pages.pages.flatMap { it.sortedButtons() }.forEachIndexed { index, cell ->
            val renamed = cell.copy(label = "F10", id = "custom")
            assertEquals("deckbridge_hid_f${index + 1}", hidPadTag(true, renamed, "custom"))
            assertNull(hidPadTag(false, cell, cell.id))
            assertNull(hidPadTag(true, cell, "other"))
            assertNull(hidPadTag(true, cell.copy(intentId = "deck.intent.key.enter"), cell.id))
        }
    }

    @Test fun onlyAnExplicitVisibleTapCanSend() {
        val button = deck.pages.activePage.buttons.first()
        val key = FunctionKey.all.first()
        ButtonTriggerSource.entries.filterNot { it == ButtonTriggerSource.TOUCH }.forEach {
            assertFalse(key.allows(button, it, "tap"))
        }
        for (gesture in listOf("press", "release", "long", "double", "alternate")) {
            assertFalse(key.allows(button, ButtonTriggerSource.TOUCH, gesture))
        }
        for (cell in listOf(button.copy(enabled = false), button.copy(visible = false), button.copy(toggle = true),
            button.copy(folderPageId = "f2"), button.copy(payload = mapOf("literal" to "F9")),
            button.copy(gestures = mapOf("tap" to listOf(DeckStep("deck.intent.media.mute")))))) {
            assertFalse(key.allows(cell, ButtonTriggerSource.TOUCH, "tap"))
            assertNull(hidPadTag(true, cell, cell.id))
        }
        for (suffix in listOf("F1", "f01", "f0", "f25", "f1 ")) {
            assertNotNull(DeckGridEditValidator.validate(button.copy(intentId = "deck.intent.key.$suffix")))
        }
        assertNotNull(DeckGridEditValidator.validate(button.copy(kind = DeckGridActionKind.COMBO)))
        val knob = deck.knobs.sortedKnobs().first()
        assertNotNull(DeckKnobEditValidator.validate(knob.copy(press = knob.press.copy(kind = button.kind, intentId = button.intentId))))
    }

    @Test fun keyboardUsageRangesAndNeutralRelease() {
        var pending: Runnable? = null
        val pulse = KeyboardPulse({ task, _ -> pending = task; true }, {}, { fail() })
        val usages = (0x3a..0x45) + (0x68..0x73)
        FunctionKey.all.forEachIndexed { index, key ->
            val reports = mutableListOf<ByteArray>()
            assertTrue(pulse.tap(key) { reports.add(it) })
            if (key.number == 10) {
                assertArrayEquals(ByteArray(8), reports.removeAt(0))
                requireNotNull(pending).run()
            }
            pending?.run()
            pending = null
            assertEquals(2, reports.size)
            assertArrayEquals(byteArrayOf(0, 0, usages[index].toByte(), 0, 0, 0, 0, 0), reports.first())
            assertArrayEquals(ByteArray(8), reports.last())
        }
    }

    @Test fun failedReportsRetryOnlyReleaseAndNeverReplayTheKey() {
        val pulse = KeyboardPulse({ _, _ -> false }, {}, {})
        val reports = mutableListOf<ByteArray>()
        assertFalse(pulse.tap(FunctionKey.all.last()) { reports.add(it); false })
        assertEquals(listOf(0x73, 0, 0), reports.map { it[2].toInt() })
        reports.clear()
        assertThrows(SecurityException::class.java) {
            pulse.tap(FunctionKey.all.first()) {
                reports.add(it)
                if (reports.size == 1) throw SecurityException()
                true
            }
        }
        assertEquals(listOf(0x3a, 0), reports.map { it[2].toInt() })
    }
}
