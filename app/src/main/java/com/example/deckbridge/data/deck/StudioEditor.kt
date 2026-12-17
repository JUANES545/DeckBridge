package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.domain.deck.DeckGridLayoutPersisted
import com.example.deckbridge.domain.deck.DeckMultiPageSurface
import com.example.deckbridge.domain.deck.DeckPagesPersisted
import com.example.deckbridge.domain.model.DeckButtonIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Edits are local until Save; the history includes the whole profile, including cropped cells. */
class StudioEditor(val original: DeckMultiPageSurface) {
    private val mutable = MutableStateFlow(original)
    val draft = mutable.asStateFlow()
    private val past = ArrayDeque<DeckMultiPageSurface>()
    private val future = ArrayDeque<DeckMultiPageSurface>()
    private var clipboard: DeckGridButtonPersisted? = null
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    var restored = false
        private set

    fun edit(next: DeckMultiPageSurface) {
        if (next == mutable.value) return
        if (past.size == 20) past.removeFirst()
        past.addLast(mutable.value)
        future.clear()
        mutable.value = next
    }

    fun restore(profile: DeckMultiPageSurface) {
        restored = true
        edit(profile)
    }

    fun undo() {
        if (!canUndo) return
        future.addLast(mutable.value)
        mutable.value = past.removeLast()
    }

    fun redo() {
        if (!canRedo) return
        past.addLast(mutable.value)
        mutable.value = future.removeLast()
    }

    fun grid(change: (DeckGridLayoutPersisted) -> DeckGridLayoutPersisted) {
        val deck = mutable.value
        val pages = deck.pages.pages.toMutableList()
        pages[deck.pages.activePageIndex] = change(deck.pages.activePage)
        edit(deck.copy(pages = deck.pages.copy(pages = pages)))
    }

    fun copy(index: Int) { clipboard = mutable.value.pages.activePage.buttons[index] }

    fun paste(index: Int) = grid { it.pasteButton(index, requireNotNull(clipboard)) }

    fun button(index: Int, transform: (DeckGridButtonPersisted) -> DeckGridButtonPersisted) = grid {
        it.pasteButton(index, transform(it.buttons[index]))
    }
}

val studioTemplates = mapOf(
    "VS Code" to listOf("search", "copy", "paste", "cut", "undo", "redo", "key.enter", "key.escape", "snipping_overlay"),
    "OBS" to listOf("media.mute", "media.vol_down", "media.vol_up", "snipping_overlay", "show_desktop", "media.play_pause"),
    "Spotify" to listOf("media.prev_track", "media.play_pause", "media.next_track", "media.vol_down", "media.mute", "media.vol_up", "search"),
    "Discord" to listOf("search", "key.escape", "key.enter", "copy", "paste", "media.mute"),
    "Premiere" to listOf("undo", "redo", "cut", "copy", "paste", "key.enter", "media.prev_track", "media.play_pause", "media.next_track"),
    "Games" to listOf("key.escape", "key.enter", "snipping_overlay", "media.vol_down", "media.mute", "media.vol_up"),
)

fun DeckMultiPageSurface.template(name: String, label: (String) -> String): DeckMultiPageSurface {
    val choices = studioTemplates.getValue(name)
    val grid = pages.activePage.resizeGrid(3, 3)
    val cells = grid.buttons.mapIndexed { i, old ->
        val id = "deck.intent." + (choices.getOrNull(i) ?: "noop")
        val kind = when (DeckGridIntentCodec.intentFromId(id, emptyMap())) {
            is DeckButtonIntent.SystemMedia -> DeckGridActionKind.MEDIA
            is DeckButtonIntent.KeyboardChord -> DeckGridActionKind.COMBO
            is DeckButtonIntent.SingleKey -> DeckGridActionKind.KEY
            else -> DeckGridActionKind.NOOP
        }
        DeckGridButtonPersisted(old.id, i, label(id), "", kind, id)
    }
    return copy(profileName = name, pages = DeckPagesPersisted(listOf(grid.copy(name = name, buttons = cells)), 0))
}
