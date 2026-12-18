package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.domain.deck.DeckGridLayoutPersisted
import com.example.deckbridge.domain.deck.DeckGridLayoutPersisted.Companion.MAX_SIDE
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

    fun edit(next: DeckMultiPageSurface) {
        if (next == mutable.value) return
        if (past.size == 20) past.removeFirst()
        past.addLast(mutable.value)
        future.clear()
        mutable.value = next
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

    /** Returns the selected index, or null without changing the draft when the active grid and page list are full. */
    fun addButton(label: (Int) -> String): Int? {
        val deck = mutable.value
        val pages = deck.pages.pages.toMutableList()
        var pageIndex = deck.pages.activePageIndex
        val page = pages[pageIndex]
        val empty = page.sortedButtons().indexOfFirst { it.isEmptySlot }
        val target = when {
            empty >= 0 -> page
            page.columns <= page.rows && page.columns < MAX_SIDE -> page.resizeGrid(page.columns + 1, page.rows)
            page.rows < MAX_SIDE -> page.resizeGrid(page.columns, page.rows + 1)
            pages.size < DeckPagesPersisted.MAX_PAGES -> {
                pageIndex = pages.size
                val blank = emptyPage()
                pages.add(blank)
                blank
            }
            else -> return null
        }
        val index = when {
            empty >= 0 -> empty
            pageIndex == deck.pages.activePageIndex -> page.buttons.size
            else -> 0
        }
        val title = label(index + 1)
        require(title.isNotBlank() && title.length <= 100)
        val button = target.sortedButtons()[index]
        pages[pageIndex] = target.pasteButton(index, button.copy(label = title))
        edit(deck.copy(pages = DeckPagesPersisted(pages, pageIndex)))
        return index
    }

    fun grid(change: (DeckGridLayoutPersisted) -> DeckGridLayoutPersisted) {
        val deck = mutable.value
        val pages = deck.pages.pages.toMutableList()
        val before = deck.pages.activePage
        val next = change(before)
        pages[deck.pages.activePageIndex] = next
        if (next.buttons.size < before.buttons.size) {
            val removed = before.buttons.drop(next.buttons.size).map { it.id }.toSet()
            pages.replaceAll { page ->
                if (page.buttons.none { it.folderPageId in removed }) page
                else page.copy(buttons = page.buttons.map {
                    if (it.folderPageId in removed) it.copy(folderPageId = next.buttons.first().id) else it
                })
            }
        }
        edit(deck.copy(pages = deck.pages.copy(pages = pages)))
    }

    fun copy(index: Int) { clipboard = mutable.value.pages.activePage.buttons[index] }

    fun paste(index: Int) = grid { page ->
        val cell = requireNotNull(clipboard)
        require(cell.folderPageId == null || page.buttons.none { it.id == cell.folderPageId })
        page.pasteButton(index, cell)
    }

    fun button(index: Int, transform: (DeckGridButtonPersisted) -> DeckGridButtonPersisted) = grid {
        it.pasteButton(index, transform(it.buttons[index]))
    }
}

val studioTemplates = mapOf(
    "VS Code" to listOf("vscode_palette", "vscode_quick_open", "vscode_sidebar", "search", "copy", "paste", "undo", "redo", "key.escape"),
    "OBS" to listOf("media.mute", "media.vol_down", "media.vol_up"),
    "Spotify" to listOf("media.prev_track", "media.play_pause", "media.next_track", "media.vol_down", "media.mute", "media.vol_up", "search"),
    "Discord" to listOf("discord_mute", "discord_deafen", "discord_switch", "search", "key.escape", "key.enter"),
    "Premiere" to listOf("premiere_cut", "premiere_export", "premiere_save", "undo", "redo", "cut", "copy", "paste", "key.enter"),
    "Games" to listOf("key.escape", "key.enter", "snipping_overlay", "media.vol_down", "media.mute", "media.vol_up"),
)

fun DeckMultiPageSurface.template(name: String, obs: Map<String, String> = emptyMap(), label: (String) -> String): DeckMultiPageSurface {
    val choices = studioTemplates.getValue(name)
    val grid = pages.activePage.resizeGrid(3, 3)
    val hotkeys = if (name == "OBS") obs.entries.take(9) else emptyList()
    val cells = grid.buttons.mapIndexed { i, old ->
        val hotkey = hotkeys.getOrNull(i)
        if (hotkey != null) return@mapIndexed DeckGridButtonPersisted(
            old.id, i, hotkey.value, "OBS", DeckGridActionKind.NOOP, DeckButtonIntent.Noop.intentId,
            gestures = mapOf("tap" to listOf(com.example.deckbridge.domain.deck.DeckStep("studio.obs_hotkey", hotkeyId = hotkey.key))),
        )
        val id = "deck.intent." + (choices.getOrNull(i - hotkeys.size) ?: "noop")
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
