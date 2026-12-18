@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.deckbridge.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.deckbridge.R
import com.example.deckbridge.domain.deck.DeckMultiPageSurface
import com.example.deckbridge.studio.StudioHost
import com.example.deckbridge.studio.StudioStatus
import com.example.deckbridge.ui.touchClick
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class ProposalReview(val host: StudioHost, val revision: String?, val deck: DeckMultiPageSurface)

@Composable
internal fun StudioNativeControls(status: StudioStatus, busy: Boolean, send: (JSONObject) -> Unit) {
    status.obsState?.let { obs ->
        Text("OBS · ${obs.scene ?: "—"}", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (obs.recording == true) Text(stringResource(R.string.studio_recording))
        if (obs.streaming == true) Text(stringResource(R.string.studio_streaming))
        if ("obs_scene" in status.capabilities) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                obs.scenes.forEach { scene ->
                    FilterChip(scene == obs.scene, touchClick {
                        send(JSONObject().put("type", "obs_scene").put("scene", scene))
                    }, enabled = !busy && scene != obs.scene, label = { Text(scene) })
                }
            }
        }
    }
    if (status.mixer.isNotEmpty()) {
        Text(stringResource(R.string.studio_mixer), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        status.mixer.forEach { channel ->
            key(channel.id) {
                val enabled = !busy && "mixer_set" in status.capabilities
                var level by remember { mutableStateOf<Float?>(null) }
                val label = "${channel.label} · ${stringResource(R.string.studio_volume)}"
                fun action() = JSONObject().put("type", "mixer_set").put("id", channel.id)
                Text("${channel.label} · ${level?.roundToInt() ?: channel.volume}%")
                Slider(
                    value = level ?: channel.volume.toFloat(),
                    onValueChange = { level = it },
                    modifier = Modifier.semantics { contentDescription = label },
                    enabled = enabled, valueRange = 0f..100f,
                    onValueChangeFinished = {
                        val value = level?.roundToInt()
                        level = null
                        if (value != null && value != channel.volume) send(action().put("volume", value))
                    },
                )
                FilterChip(channel.muted, touchClick { send(action().put("muted", !channel.muted)) },
                    enabled = enabled,
                    label = { Text("${channel.label} · ${stringResource(if (channel.muted) R.string.studio_muted else R.string.studio_audible)}") })
            }
        }
    }
}
