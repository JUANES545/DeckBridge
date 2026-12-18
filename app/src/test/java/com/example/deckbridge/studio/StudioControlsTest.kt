package com.example.deckbridge.studio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.deckbridge.data.deck.DeckPackage
import com.example.deckbridge.data.deck.readIconPack
import com.example.deckbridge.data.preferences.profileLibrary
import com.example.deckbridge.data.preferences.profileVersions
import com.example.deckbridge.data.preferences.saveProfile
import com.example.deckbridge.domain.deck.DeckStep
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StudioControlsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun checksLiveConditionsBeforeEveryBoundedRepeat() = runBlocking {
        var status = StudioStatus("windows", 10, setOf("media"), null, false, null, null, null, emptyMap(), emptyMap())
        val step = DeckStep("deck.intent.media.mute", repeat = 4, condition = "unmuted")
        assertFalse(step.matches(null))
        var calls = 0
        runDeckSequence(listOf(step), "a", "tap", { StudioConnection(status = status) }, { true }) {
            calls++
            status = status.copy(muted = true)
        }
        assertEquals(1, calls)
        for (invalid in listOf(listOf(step.copy(repeat = 0)), listOf(step.copy(waitMs = 5000)),
            listOf(step, step, step), listOf(step.copy(condition = "other")))) {
            assertThrows(IllegalArgumentException::class.java) { DeckPackage.validateSteps(invalid) }
        }
    }

    @Test fun iconPackHasNoFileExtractionAndRejectsBadOrExcessEntries() {
        fun pack(names: List<String>, size: Int = 10): Map<String, String> {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                for (name in names) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(ByteArray(size))
                    zip.closeEntry()
                }
            }
            return readIconPack(out.toByteArray().inputStream()) { "normalized" }
        }
        assertEquals(setOf("one", "two"), pack(listOf("One.PNG", "two.svg")).keys)
        for (entries in listOf(listOf("../name.png"), listOf("foo.zip"), listOf("a.svg", "A.png"), List(33) { "$it.png" })) {
            assertThrows(IllegalArgumentException::class.java) { pack(entries) }
        }
        assertThrows(DeckPackage.Oversized::class.java) { pack(listOf("icon.png"), 600000) }
    }

    @Test fun historyIsBoundedIndependentAndSkipsDuplicateSaves() = runBlocking {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            temp.root.resolve("versions.preferences_pb")
        }
        try {
            store.saveProfile("B", "other")
            repeat(7) { store.saveProfile("A", "$it") }
            store.saveProfile("A", "6")
            assertEquals("6", store.profileLibrary()["A"])
            assertEquals(listOf("5", "4", "3", "2", "1"), store.profileVersions("A"))
            assertTrue(store.profileVersions("B").isEmpty())
        } finally { job.cancelAndJoin() }
    }
}
