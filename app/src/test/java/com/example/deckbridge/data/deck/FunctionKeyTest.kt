package com.example.deckbridge.data.deck

import com.example.deckbridge.bluetooth.KeyboardReports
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
        }
        for (suffix in listOf("F1", "f01", "f0", "f25", "f1 ")) {
            assertNotNull(DeckGridEditValidator.validate(button.copy(intentId = "deck.intent.key.$suffix")))
        }
        assertNotNull(DeckGridEditValidator.validate(button.copy(kind = DeckGridActionKind.COMBO)))
        val knob = deck.knobs.sortedKnobs().first()
        assertNotNull(DeckKnobEditValidator.validate(knob.copy(press = knob.press.copy(kind = button.kind, intentId = button.intentId))))
    }

    @Test fun keyboardUsageRangesAndNeutralRelease() {
        val usages = (0x3a..0x45) + (0x68..0x73)
        FunctionKey.all.forEachIndexed { index, key ->
            val reports = mutableListOf<ByteArray>()
            assertTrue(KeyboardReports.tap(key) { reports.add(it) })
            assertEquals(2, reports.size)
            assertArrayEquals(byteArrayOf(0, 0, usages[index].toByte(), 0, 0, 0, 0, 0), reports.first())
            assertArrayEquals(ByteArray(8), reports.last())
        }
    }

    @Test fun failedReportsRetryOnlyReleaseAndNeverReplayTheKey() {
        val reports = mutableListOf<ByteArray>()
        assertFalse(KeyboardReports.tap(FunctionKey.all.last()) { reports.add(it); false })
        assertEquals(listOf(0x73, 0, 0), reports.map { it[2].toInt() })
        reports.clear()
        assertThrows(SecurityException::class.java) {
            KeyboardReports.tap(FunctionKey.all.first()) {
                reports.add(it)
                if (reports.size == 1) throw SecurityException()
                true
            }
        }
        assertEquals(listOf(0x3a, 0), reports.map { it[2].toInt() })
    }
}
