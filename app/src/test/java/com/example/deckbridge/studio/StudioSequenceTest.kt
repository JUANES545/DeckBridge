package com.example.deckbridge.studio

import com.example.deckbridge.data.deck.DeckPackage
import com.example.deckbridge.domain.deck.DeckStep
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StudioSequenceTest {
    private val host = StudioHost("100.64.0.5", 8768, "a".repeat(64))
    private val status = StudioStatus("windows", 24, setOf("app_launch", "obs_hotkey", "volume_set"),
        null, null, null, null, null, mapOf("notes" to "Notes"), mapOf("preview" to "Preview"))
    private val source = JSONObject(String(DeckPackage.read(requireNotNull(javaClass.getResourceAsStream("/Media.deckbridge")))))
    private val steps = run {
        val fixture = JSONArray(String(DeckPackage.read(requireNotNull(javaClass.getResourceAsStream("/studio-sequence.json")))))
        source.getJSONObject("deck").getJSONArray("pages").getJSONObject(0).getJSONArray("buttons").getJSONObject(0)
            .put("gestures", JSONObject().put("tap", fixture))
        val imported = DeckPackage.decode(source.toString().toByteArray())
        val copy = DeckPackage.decode(DeckPackage.encode(imported))
        copy.pages.activePage.buttons.first().gestures.getValue("tap")
    }
    private val grant = SequenceGrant(host, "media_0", "tap", steps)
    private val target = StudioConnection(StudioRoute.SECURE, listOf(host), host, status, grants = setOf(grant))

    @Test fun importingDoesNotGrantExecutionAndCatalogChangesBlockBeforeStepOne() = runBlocking {
        for (connection in listOf(target.copy(grants = emptySet()), target.copy(status = null),
            target.copy(status = status.copy(obs = emptyMap())), target.copy(selected = host.copy(port = 1234)),
            target.copy(status = status.copy(capabilities = setOf("app_launch"))))) {
            var sent = 0
            assertTrue(runCatching {
                runDeckSequence(steps, "media_0", "tap", { connection }, { true }) { sent++ }
            }.isFailure)
            assertEquals(0, sent)
        }
    }

    @Test fun authorizedChainStopsOnFailureOrRevocation() = runBlocking {
        for (revoke in listOf(true, false)) {
            var live = target
            val sent = mutableListOf<String>()
            assertTrue(runCatching {
                runDeckSequence(steps, "media_0", "tap", { live }, { true }) {
                    sent += it.externalAction().getString("type")
                    if (revoke) live = target.copy(grants = emptySet()) else if (sent.size == 2) error("Rejected")
                }
            }.isFailure)
            assertEquals(if (revoke) listOf("app_launch") else listOf("app_launch", "obs_hotkey"), sent)
        }
    }

    @Test fun boundsExcludeNestedCommandsAndFilePaths() {
        val row = DeckStep("studio.volume_set", 5000, volume = 35)
        listOf(List(4) { row }, List(9) { row.copy(waitMs = 0) }, listOf(row.copy(volume = 101)),
            listOf(row.copy(waitMs = -1)), listOf(DeckStep("studio.app_launch", appId = "C:\\example")),
            listOf(DeckStep("studio.shell")), listOf(row.copy(hotkeyId = "preview"))).forEach {
            assertTrue(runCatching { DeckPackage.validateSteps(it) }.isFailure)
        }
    }
}
