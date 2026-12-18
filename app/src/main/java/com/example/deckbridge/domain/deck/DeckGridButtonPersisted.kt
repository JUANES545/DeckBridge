package com.example.deckbridge.domain.deck

/**
 * One persisted cell in the 3×3 macro grid (future: same file may host knob rows).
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
)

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
