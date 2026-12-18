package com.example.deckbridge.lan

import com.example.deckbridge.domain.model.HostDeliveryChannel
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.PlatformSlotState
import com.example.deckbridge.studio.StudioRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class LanWatchTarget(val platform: HostPlatform, val host: String, val port: Int)

internal fun PlatformSlotState.watchTarget(
    foreground: Boolean,
    route: StudioRoute,
    platform: HostPlatform,
): LanWatchTarget? {
    if (!foreground || route != StudioRoute.STANDARD || channel != HostDeliveryChannel.LAN ||
        host.isBlank() || !pairActive || !trustOk || pairTokenValid == false
    ) return null
    return LanWatchTarget(platform, host, port)
}

/** Only changes of destination restart the timer. Status updates must not restart their own probe. */
internal suspend fun watchLanHealth(
    targets: Flow<LanWatchTarget?>,
    wait: suspend (Long) -> Unit = { delay(it) },
    probe: suspend (LanWatchTarget) -> Boolean,
) {
    targets.distinctUntilChanged().collectLatest { target ->
        if (target == null) return@collectLatest
        var failures = 0
        while (true) {
            wait(when (failures) {
                0 -> 10_000L
                1 -> 3_000L
                2 -> 6_000L
                else -> 12_000L
            })
            failures = if (probe(target)) 0 else (failures + 1).coerceAtMost(3)
        }
    }
}
