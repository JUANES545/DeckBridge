package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckGridLayoutPersisted
import com.example.deckbridge.domain.model.DeckButtonIntent
import com.example.deckbridge.domain.model.MacroButton

/** Builds runtime grid tiles from persisted layout (knobs stay out of this path for now). */
object DeckGridMacroMapper {

    fun iconFor(intentId: String, custom: String?): String? = custom ?: when (intentId) {
        "deck.intent.media.vol_up" -> "volume_up"
        "deck.intent.media.vol_down" -> "volume_down"
        "deck.intent.media.mute" -> "volume_mute"
        "deck.intent.media.play_pause" -> "play_pause"
        "deck.intent.media.prev_track" -> "previous_track"
        "deck.intent.media.next_track" -> "next_track"
        "deck.intent.copy" -> "content_copy"
        "deck.intent.paste" -> "content_paste"
        "deck.intent.cut" -> "content_cut"
        "deck.intent.key.enter" -> "keyboard_enter"
        "deck.intent.snipping_overlay" -> "screen_snip"
        "deck.intent.inject_text" -> "text_jamon"
        else -> intentId.substringAfterLast('.')
    }

    fun toMacroButtons(grid: DeckGridLayoutPersisted): List<MacroButton> =
        grid.sortedButtons().map { cell ->
            val intent = DeckGridIntentCodec.intentFromPersisted(cell)
            MacroButton(
                id = cell.id,
                label = cell.label,
                intent = intent,
                sortIndex = cell.sortIndex,
                iconToken = iconFor(cell.intentId, cell.iconToken),
                resolvedShortcut = "",
                windowsSubtitle = cell.subtitle,
                enabled = cell.enabled,
                visible = cell.visible,
            )
        }
}
