package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.domain.model.ButtonTriggerSource

// Deliberately outside DeckGridIntentCodec: neither transport nor sequence steps can resolve HID keys.
class FunctionKey private constructor(val number: Int) {
    val label = "F$number"
    val intentId = "deck.intent.key.f$number"
    val usage = (if (number <= 12) 0x3a + number - 1 else 0x68 + number - 13).toByte()

    fun assign(cell: DeckGridButtonPersisted) = cell.copy(
        kind = DeckGridActionKind.KEY, intentId = intentId, payload = emptyMap(),
        label = label, subtitle = "", gestures = emptyMap(), toggle = false, folderPageId = null,
    )

    fun accepts(cell: DeckGridButtonPersisted) = cell.kind == DeckGridActionKind.KEY &&
        cell.intentId == intentId && cell.payload.isEmpty() && cell.gestures.isEmpty() &&
        !cell.toggle && cell.folderPageId == null

    fun allows(cell: DeckGridButtonPersisted, source: ButtonTriggerSource, gesture: String) =
        accepts(cell) && cell.visible && cell.enabled && source == ButtonTriggerSource.TOUCH && gesture == "tap"

    companion object {
        val all = (1..24).map(::FunctionKey)
        private val byId = all.associateBy { it.intentId }
        fun find(id: String) = byId[id]
    }
}
