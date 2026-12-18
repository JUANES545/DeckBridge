package com.example.deckbridge.domain.deck

/**
 * One persisted cell in a customizable macro grid.
 *
 * @param intentId Stable id matching [com.example.deckbridge.domain.model.DeckButtonIntent.intentId] where applicable.
 * @param payload String map (e.g. `literal` for inject text); interpreted when loading into [com.example.deckbridge.domain.model.DeckButtonIntent].
 */
data class DeckGridButtonPersisted(
    val id: String,
    val sortIndex: Int,
    val label: String,
    val subtitle: String,
    val kind: DeckGridActionKind,
    val intentId: String,
    val payload: Map<String, String> = emptyMap(),
    val iconToken: String? = null,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val color: String? = null,
    val gestures: Map<String, List<DeckStep>> = emptyMap(),
    val activeColor: String? = null,
    val folderPageId: String? = null,
    val toggle: Boolean = false,
) {
    /** Match only the pristine placeholder; hidden or styled no-ops are user content. */
    val isEmptySlot: Boolean
        get() = kind == DeckGridActionKind.NOOP && intentId == "deck.intent.noop" &&
            label.isEmpty() && subtitle.isEmpty() && enabled && visible && !toggle &&
            iconToken == null && color == null && activeColor == null && folderPageId == null &&
            gestures.isEmpty() && payload.isEmpty()
}

data class DeckStep(
    val intentId: String,
    val waitMs: Int = 0,
    val appId: String? = null,
    val hotkeyId: String? = null,
    val volume: Int? = null,
    val repeat: Int = 1,
    val condition: String? = null,
) {
    val external get() = intentId.startsWith("studio.")
}
