package com.example.deckbridge.studio

import com.example.deckbridge.data.deck.DeckPackage
import com.example.deckbridge.domain.deck.DeckStep
import kotlinx.coroutines.delay
import org.json.JSONObject

internal fun DeckStep.matches(status: StudioStatus?): Boolean = when (condition) {
    null -> true
    "muted" -> status?.muted == true
    "unmuted" -> status?.muted == false
    "playing", "paused" -> status?.playback == condition
    else -> false
}

/** Consent is session-only and never serialized into an imported or shared profile. */
data class SequenceGrant(
    val host: StudioHost,
    val button: String,
    val gesture: String,
    val steps: List<DeckStep>,
)

internal fun StudioStatus.allows(step: DeckStep): Boolean = when (step.intentId) {
    "studio.app_launch" -> "app_launch" in capabilities && step.appId in apps
    "studio.obs_hotkey" -> "obs_hotkey" in capabilities && step.hotkeyId in obs
    "studio.volume_set" -> "volume_set" in capabilities && step.volume in 0..100
    else -> !step.external
}

internal fun DeckStep.externalAction(): JSONObject = when (intentId) {
    "studio.app_launch" -> JSONObject().put("type", "app_launch").put("app_id", requireNotNull(appId))
    "studio.obs_hotkey" -> JSONObject().put("type", "obs_hotkey").put("id", requireNotNull(hotkeyId))
    "studio.volume_set" -> JSONObject().put("type", "volume_set").put("volume", requireNotNull(volume))
    else -> error("Not a Studio command")
}

internal suspend fun runDeckSequence(
    steps: List<DeckStep>,
    button: String,
    gesture: String,
    connection: () -> StudioConnection,
    unchanged: () -> Boolean,
    perform: suspend (DeckStep) -> Unit,
) {
    DeckPackage.validateSteps(steps)
    val initial = connection()
    val grant = if (steps.any { it.external }) {
        SequenceGrant(requireNotNull(initial.selected), button, gesture, steps)
    } else null
    fun verify() {
        val current = connection()
        check(unchanged() && current.route == initial.route && current.selected == initial.selected)
        if (grant != null) {
            val status = requireNotNull(current.status)
            require(current.route == StudioRoute.SECURE && grant in current.grants && steps.all(status::allows))
        }
    }
    verify()
    var performed = false
    for (step in steps) {
        repeat(step.repeat) {
            delay(step.waitMs.toLong())
            verify()
            if (step.matches(connection().status)) {
                perform(step)
                performed = true
            }
        }
    }
    check(performed) { "No matching condition" }
}
