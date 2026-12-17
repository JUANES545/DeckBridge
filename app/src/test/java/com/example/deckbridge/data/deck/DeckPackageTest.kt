package com.example.deckbridge.data.deck

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.deckbridge.data.preferences.*
import com.example.deckbridge.domain.deck.*
import com.example.deckbridge.domain.PlatformActionResolver
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.lan.LanActionJsonFactory
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeckPackageTest {
    @get:Rule val temporary = TemporaryFolder()
    private val play = DeckKnobActionPersisted(DeckGridActionKind.MEDIA, "deck.intent.media.play_pause")
    private val grid = DeckGridLayoutPersisted(List(9) {
        DeckGridButtonPersisted("pad$it", it, "Pad $it", "", play.kind, play.intentId,
            gestures = mapOf("double" to listOf(DeckStep(play.intentId, 250))))
    }, "Music")
    private val deck = DeckMultiPageSurface(
        pages = DeckPagesPersisted(listOf(grid), 0),
        knobs = DeckKnobsLayoutPersisted(listOf("top", "middle", "bottom").mapIndexed { i, label ->
            DeckKnobPersisted("knob_$label", i, label, rotateCcw = play, rotateCw = play, press = play)
        }),
        style = DeckStyle(DeckTheme.TITANIUM, DeckBackdrop.GRADIENT, 18),
    )

    @Test fun portableRoundTripPreservesGesturesAndAllGridDimensions() {
        for (width in 1..6) for (height in 1..6) {
            val resized = deck.copy(pages = DeckPagesPersisted(listOf(grid.resizeGrid(width, height)), 0))
            assertEquals(resized, DeckPackage.decode(DeckPackage.encode(resized)))
        }

    }

    @Test fun agentProfilesRoundTripIncludingPngGestureAndUnnamedPage() {
        for (name in listOf("Media.deckbridge", "studio-roundtrip.deckbridge")) {
            val bytes = DeckPackage.read(requireNotNull(javaClass.getResourceAsStream("/$name")))
            val imported = DeckPackage.decode(bytes)
            val exported = DeckPackage.encode(imported)
            assertEquals(imported, DeckPackage.decode(exported))
            if (name.startsWith("studio")) {
                assertNotNull(imported.style.image)
                assertEquals("deck.intent.media.next_track", imported.pages.activePage.buttons.single()
                    .gestures.getValue("double").single().intentId)
            } else {
                val icons = DeckGridMacroMapper.toMacroButtons(imported.pages.activePage).mapNotNull { it.iconToken }
                assertEquals(6, icons.distinct().size)
            }
        }
    }

    @Test fun rejectUnknownFieldsBadTypesAndMalformedProfiles() {
        val text = String(DeckPackage.encode(deck))
        val changes = listOf<(JSONObject) -> Unit>(
            { it.put("token", "not portable") },
            { it.put("version", 2) },
            { it.getJSONObject("deck").put("activePageIndex", 99) },
            { it.getJSONObject("deck").put("knobs", false) },
            { it.getJSONObject("deck").getJSONArray("pages").getJSONObject(0).put("rows", 6) },
            { it.getJSONObject("deck").getJSONArray("pages").getJSONObject(0).put("columns", "3") },
        )
        changes.forEach { mutate ->
            assertThrows(Exception::class.java) { DeckPackage.decode(JSONObject(text).also(mutate).toString().toByteArray()) }
        }

        listOf(text + "{}", text.replaceFirst("{", "{\"version\":1,"), text.replace("pad0", "pad1"),
            text.replace("media", "script"), text.replace("250", "9000")).forEach { invalid ->
            assertThrows(Exception::class.java) { DeckPackage.decode(invalid.toByteArray()) }
        }
        assertThrows(Exception::class.java) { DeckPackage.read(ByteArray(DeckPackage.LIMIT + 1).inputStream()) }
    }

    @Test fun templatesResolveToNativeChordsAndObsOnlyUsesPublishedIds() {
        val expected = mapOf("VS Code" to listOf("shift", "p"), "Discord" to listOf("shift", "m"), "Premiere" to listOf("k"))
        for ((name, suffix) in expected) {
            val profile = DeckPackage.decode(DeckPackage.encode(deck.template(name) { it }))
            val intent = DeckGridMacroMapper.toMacroButtons(profile.pages.activePage).first().intent
            for ((platform, modifier) in listOf(HostPlatform.WINDOWS to "ctrl", HostPlatform.MAC to "cmd")) {
                val action = PlatformActionResolver.resolve(intent, platform)
                val json = JSONObject(requireNotNull(LanActionJsonFactory.actionJsonOrNull(action)))
                assertEquals("combo", json.getString("type"))
                val keys = json.getJSONArray("keys")
                assertEquals(listOf(modifier) + suffix, List(keys.length()) { keys.getString(it) })
            }
        }
        val obs = deck.template("OBS", mapOf("preview" to "Preview")) { it }
        assertEquals("preview", obs.pages.activePage.buttons.first().gestures.getValue("tap").single().hotkeyId)
    }

    @Test fun editingCanRestoreCroppedCellsAndPasteWithoutDuplicatingIds() {
        val editor = StudioEditor(deck)
        editor.copy(0)
        editor.paste(1)
        editor.grid { it.swapButtons(1, 8) }
        val swapped = editor.draft.value
        assertEquals("pad1", swapped.pages.activePage.buttons[8].id)
        assertEquals("Pad 0", swapped.pages.activePage.buttons[8].label)
        editor.grid { it.resizeGrid(2, 2) }
        editor.undo()
        assertEquals(swapped, editor.draft.value)
        editor.redo()
        assertEquals(4, editor.draft.value.pages.activePage.buttons.size)
        editor.undo()
        editor.grid { it.resizeGrid(4, 3) }
        assertFalse(editor.canRedo)
    }

    @Test fun staleWriteCannotReplaceTheRestoredDeckOrItsUndoSnapshot() = runBlocking {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            temporary.root.resolve("test.preferences_pb")
        }
        try {
            store.writeDeckPagesLayoutJson("before")
            store.writeDeckPagesLayoutJson("restored", "before", true)
            assertTrue(runCatching { store.writeDeckPagesLayoutJson("stale", "before", true) }.isFailure)
            assertEquals("restored", store.readDeckPagesLayoutJson())
            assertEquals("before", store.readPreviousDeck())
        } finally { job.cancelAndJoin() }
    }
}
