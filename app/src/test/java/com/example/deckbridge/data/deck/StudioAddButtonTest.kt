package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.domain.deck.DeckPagesPersisted
import com.example.deckbridge.domain.deck.DeckStep
import com.example.deckbridge.domain.model.HostPlatform
import org.junit.Assert.*
import org.junit.Test

class StudioAddButtonTest {
    private val deck = DeckPackage.decode(DeckPackage.read(requireNotNull(javaClass.getResourceAsStream("/Media.deckbridge"))))

    private fun filled(columns: Int, rows: Int, prefix: String = "cell") = emptyPage().resizeGrid(columns, rows).let { page ->
        page.copy(name = prefix, buttons = page.buttons.mapIndexed { i, btn ->
            btn.copy(id = "${prefix}_$i", label = "Saved $i")
        })
    }

    @Test fun onlyPristineSlotsCanBeReusedAndTheirIdentityIsPreserved() {
        val clean = emptyPage().resizeGrid(4, 4)
        val other = filled(3, 3, "other")
        val custom = listOf<(DeckGridButtonPersisted) -> DeckGridButtonPersisted>(
            { it.copy(visible = false) }, { it.copy(enabled = false) },
            { it.copy(label = "Saved") }, { it.copy(subtitle = "Help") },
            { it.copy(activeColor = "#111111") }, { it.copy(color = "#333333") },
            { it.copy(iconToken = "play_pause") }, { it.copy(folderPageId = "other_0") },
            { it.copy(gestures = mapOf("release" to listOf(DeckStep("deck.intent.media.play_pause")))) },
            { it.copy(kind = DeckGridActionKind.MEDIA, label = "Mute", intentId = "deck.intent.media.mute") },
        )
        val original = clean.copy(buttons = clean.buttons.mapIndexed { i, btn -> custom.getOrNull(i)?.invoke(btn) ?: btn })
        val editor = StudioEditor(deck.copy(pages = DeckPagesPersisted(listOf(other, original), 1)))
        assertEquals(custom.size, editor.addButton { "New $it" })
        val result = editor.draft.value
        val new = result.pages.activePage.buttons[custom.size]
        assertEquals(original.buttons[custom.size].copy(label = "New 11"), new)
        assertEquals(original.buttons.take(custom.size), result.pages.activePage.buttons.take(custom.size))
        assertEquals(other, result.pages.pages.first())
        assertEquals(result, DeckPackage.decode(DeckPackage.encode(result)))
        assertEquals(11, editor.addButton { "New $it" })
        editor.undo()
        assertEquals(result, editor.draft.value)
        editor.undo()
        assertEquals(editor.original, editor.draft.value)
        editor.redo()
        assertEquals(result, editor.draft.value)
    }

    @Test fun growingEveryShapeKeepsBindingsOrderAndSquareCellInputs() {
        for (columns in 1..6) for (rows in 1..6) {
            if (columns == 6 && rows == 6) continue
            val page = filled(columns, rows)
            val editor = StudioEditor(deck.copy(pages = DeckPagesPersisted(listOf(page), 0)))
            val index = requireNotNull(editor.addButton { "New $it" })
            val result = editor.draft.value
            val next = result.pages.activePage
            assertEquals(page.buttons.size, index)
            assertEquals(page.buttons, next.buttons.take(index))
            assertEquals(page.name, next.name)
            assertEquals(1, next.columns + next.rows - columns - rows)
            assertEquals(next.columns * next.rows, next.buttons.size)
            assertEquals(DeckGridActionKind.NOOP, next.buttons[index].kind)
            assertTrue(next.buttons[index].gestures.isEmpty())
            if (page.buttons.size >= 9) {
                fun bindings(buttons: List<DeckGridButtonPersisted>) =
                    DeckCatalog.physicalBindingsForFKeys(HostPlatform.WINDOWS, buttons.map { it.id })
                assertEquals(bindings(page.buttons), bindings(next.buttons))
            }
            assertEquals(result, DeckPackage.decode(DeckPackage.encode(result)))
        }
    }

    @Test fun fullPageAppendsOneEditablePageAndFullDeckIsUnchanged() {
        val pages = List(10) { filled(6, 6, "page$it") }
        val editor = StudioEditor(deck.copy(pages = DeckPagesPersisted(pages.take(9), 3)))
        assertEquals(0, editor.addButton { "New $it" })
        val result = editor.draft.value
        assertEquals(9, result.pages.activePageIndex)
        assertEquals(pages.take(9), result.pages.pages.take(9))
        assertEquals(8, result.pages.activePage.buttons.count { it.isEmptySlot })
        assertEquals(result, DeckPackage.decode(DeckPackage.encode(result)))
        editor.undo()
        assertEquals(editor.original, editor.draft.value)
        editor.redo()
        assertEquals(result, editor.draft.value)
        val full = StudioEditor(deck.copy(pages = DeckPagesPersisted(pages, 9)))
        assertNull(full.addButton { fail("At capacity"); "New" })
        assertFalse(full.canUndo)
        assertEquals(full.original, full.draft.value)
    }
}
