@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.deckbridge.ui.studio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.deckbridge.BuildConfig
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.DeckPackage
import com.example.deckbridge.domain.deck.DeckMultiPageSurface
import com.example.deckbridge.studio.*
import com.example.deckbridge.ui.ModalButtonTouches
import com.example.deckbridge.ui.connect.QrScanScreen
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.deckbridge.ui.touchClick
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun studioError(e: Exception): Int = when (e) {
    is DeckPackage.UnsupportedVersion -> R.string.studio_version_error
    is DeckPackage.InvalidGrid -> R.string.studio_grid_error
    is DeckPackage.Oversized -> R.string.studio_size_error
    is java.io.FileNotFoundException, is SecurityException -> R.string.studio_file_error
    else -> R.string.studio_error
}

private suspend fun readQr(context: android.content.Context, uri: Uri): String {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
    )
    try {
        return suspendCancellableCoroutine { continuation ->
            scanner.process(image).addOnSuccessListener { codes ->
                val text = codes.singleOrNull()?.rawValue
                if (text == null) continuation.resumeWithException(IllegalArgumentException("QR"))
                else continuation.resume(text)
            }.addOnFailureListener { continuation.resumeWithException(it) }
        }
    } finally { scanner.close() }
}

@Composable
internal fun receiptLabel(receipt: Receipt) = stringResource(when (receipt) {
    Receipt.NONE -> R.string.studio_idle
    Receipt.SENDING -> R.string.studio_sending
    Receipt.CONFIRMED -> R.string.studio_confirmed
    Receipt.REJECTED -> R.string.studio_rejected
    Receipt.OFFLINE -> R.string.studio_offline
    Receipt.BLOCKED -> R.string.studio_blocked
    Receipt.UNKNOWN -> R.string.studio_unknown
})

@Composable
internal fun StudioHostsPanel(
    studio: StudioHosts,
    profiles: Set<String>,
    draft: DeckMultiPageSurface,
    onShowHosts: () -> Unit,
    onProfile: (DeckMultiPageSurface) -> Unit,
) {
    val state by studio.connection.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf("") }
    var invitation by remember { mutableStateOf<StudioInvitation?>(null) }
    var scanning by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var adding by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var recent by remember(state.selected) { mutableStateOf<StudioHost?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember(state.selected) { mutableStateOf("") }
    var proposal by remember(state.selected) { mutableStateOf<ProposalReview?>(null) }
    val error = stringResource(R.string.studio_host_error)
    fun showHost(host: StudioHost, notice: String) {
        recent = host
        adding = false
        manual = ""
        message = notice
        onShowHosts()
    }
    fun perform(pairing: Boolean = false, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: StudioHttpError) {
                message = when {
                    pairing && e.code in listOf(400, 401, 403, 409, 410) -> context.getString(R.string.studio_renew)
                    e.code == 409 -> context.getString(R.string.studio_conflict)
                    else -> "$error · HTTP ${e.code}"
                }
            } catch (e: Exception) {
                // URI and network exceptions can include invitation or credential material.
                message = when {
                    e.isCertificateDateError() -> context.getString(R.string.studio_tls_date)
                    e is StudioProtocolError -> context.getString(R.string.studio_incompatible)
                    e is javax.net.ssl.SSLException -> context.getString(R.string.studio_tls_failed)
                    e is java.io.FileNotFoundException -> context.getString(R.string.studio_file_error)
                    e is java.io.IOException -> context.getString(R.string.studio_network)
                    else -> context.getString(studioError(e))
                }
            } finally { busy = false }
        }
    }
    fun review(raw: String) {
        message = ""
        invitation = try {
            val parsed = StudioInvitation.parse(raw)
            val saved = state.hosts.firstOrNull { it.fingerprint == parsed.host.fingerprint }
            if (saved != null) {
                showHost(saved, context.getString(R.string.studio_already_paired))
                null
            } else parsed
        } catch (_: StudioProtocolError) {
            message = context.getString(R.string.studio_incompatible)
            null
        } catch (_: IllegalArgumentException) {
            message = context.getString(R.string.studio_qr_only)
            null
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform {
            val raw = withContext(Dispatchers.IO) {
                val bytes = DeckPackage.read(requireNotNull(context.contentResolver.openInputStream(uri)), 2048)
                bytes.toString(Charsets.UTF_8)
            }
            review(raw)
        }
    }
    val qr = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform { review(readQr(context, uri)) }
    }
    if (scanning) Dialog(
        onDismissRequest = { scanning = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ModalButtonTouches {
            QrScanScreen(null, onBack = { scanning = false }, onDecoded = { raw ->
                scanning = false
                review(raw)
                true
            })
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (message.isNotBlank()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    state.status?.let { status ->
        Text("${state.selected?.address.orEmpty()} · HTTPS · ${status.latencyMs} ms", style = MaterialTheme.typography.titleMedium)
        if (status.needsAgentUpdate) Text(stringResource(R.string.studio_update_agent), color = MaterialTheme.colorScheme.error)
    }
    state.error?.let {
        Text(when (it) {
            "PROTOCOL" -> stringResource(R.string.studio_incompatible)
            "OFFLINE" -> stringResource(R.string.studio_network)
            "HTTP 401", "HTTP 403" -> stringResource(R.string.studio_repair)
            "TLS_DATE" -> stringResource(R.string.studio_tls_date)
            "TLS" -> stringResource(R.string.studio_tls_failed)
            else -> "$error · $it"
        }, color = MaterialTheme.colorScheme.error)
    }
    if (state.route == StudioRoute.LOCKED) Text(stringResource(R.string.studio_locked))
    if (state.selected != null && state.status == null) {
        if (state.error == null) Text(stringResource(R.string.connect_reconnect_title))
        else StudioButton(R.string.studio_retry_status) { studio.retryStatus() }
    }
    val hosts = remember(state.hosts, state.selected, recent) {
        state.hosts.sortedBy { when (it) { recent -> 0; state.selected -> 1; else -> 2 } }
    }
    hosts.forEach { host ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(state.selected == host, touchClick { perform { studio.select(host); onShowHosts() } },
                label = { Text("${host.address}:${host.port} · ${host.fingerprint.take(8)}") })
            TextButton(onClick = touchClick { perform { studio.forget(host); recent = null } }) {
                Text(stringResource(R.string.studio_forget))
            }
        }
    }
    if (hosts.isNotEmpty()) {
        StudioButton(if (adding) R.string.grid_edit_cancel else R.string.settings_add_another_host_title) {
            if (!busy) {
                adding = !adding
                if (!adding) manual = ""
            }
        }
    }
    if (hosts.isEmpty() || adding) {
        Text(stringResource(R.string.studio_tls_hint))
        Text(stringResource(R.string.onboarding_studio_steps))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(R.string.studio_scan) { if (!busy) scanning = true }
            StudioButton(R.string.studio_file) { if (!busy) file.launch(arrayOf("*/*")) }
            StudioButton(R.string.studio_qr) { if (!busy) qr.launch(arrayOf("image/*")) }
        }
        OutlinedTextField(
            value = manual, onValueChange = { manual = it.take(2049) }, singleLine = true,
            label = { Text(stringResource(R.string.studio_invite)) }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        if (manual.isNotBlank()) StudioButton(R.string.studio_review) {
            if (!busy) {
                review(manual)
                manual = ""
            }
        }
    }
    if (state.route != StudioRoute.STANDARD) {
        StudioButton(R.string.studio_legacy) { perform { studio.select(null) } }
        Text(receiptLabel(state.receipt), style = MaterialTheme.typography.titleMedium)
    }
    state.status?.let { status ->
        Text("Android ${BuildConfig.VERSION_NAME} · Agent ${status.version ?: "—"} · ${status.agentOs} · Studio v1")
        if (status.capabilities.isNotEmpty()) {
            var details by remember { mutableStateOf(false) }
            StudioButton(R.string.studio_diagnostics) { details = !details }
            if (details) {
                Text(status.capabilities.sorted().joinToString(" · "))
                Text("SHA-256: ${state.selected?.fingerprint.orEmpty()}")
            }
        }
        val playback = MediaIndicator.playback(status.playback)
        val sound = MediaIndicator.sound(status.muted)
        Text("${stringResource(R.string.studio_volume)}: ${status.volume?.let { "$it%" } ?: "—"} · ${playback?.let { stringResource(it.label) } ?: "—"}")
        if ("test_echo" in status.capabilities) {
            StudioButton(R.string.studio_echo) { perform { studio.send(JSONObject().put("type", "test_echo")) } }
        }
        if ("volume_set" in status.capabilities && status.volume != null) {
            var level by remember(state.selected) { mutableStateOf<Float?>(null) }
            Slider(value = level ?: status.volume.toFloat(), onValueChange = { level = it }, valueRange = 0f..100f,
                onValueChangeFinished = {
                    val value = level?.toInt()
                    level = null
                    if (value != null) perform { studio.send(JSONObject().put("type", "volume_set").put("volume", value)) }
                })
        }
        if ("media" in status.capabilities) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((action, label) in listOf("mute" to R.string.deck_action_mute, "play_pause" to R.string.grid_edit_media_play_pause)) {
                    val indicator = if (action == "mute") sound else playback
                    FilterChip(
                        selected = indicator == MediaIndicator.MUTED || indicator == MediaIndicator.PLAYING,
                        onClick = touchClick { perform { studio.send(JSONObject().put("type", "media").put("action", action)) } },
                        label = { Text(stringResource(label)) },
                        leadingIcon = indicator?.let { media ->
                            @Composable {
                                Icon(media.icon, stringResource(media.label),
                                    Modifier.size(22.dp).background(MediaIndicator.background, CircleShape).padding(2.dp),
                                    tint = media.tint)
                            }
                        },
                    )
                }
            }
        }
        StudioNativeControls(status, busy) { action -> perform { studio.send(action) } }
        for ((type, options) in listOf("app_launch" to status.apps, "obs_hotkey" to status.obs)) {
            if (type in status.capabilities && options.isNotEmpty()) {
                Text(stringResource(if (type == "app_launch") R.string.studio_apps else R.string.studio_obs))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (id, label) ->
                        OutlinedButton(onClick = touchClick {
                            perform { studio.send(JSONObject().put("type", type).put(if (type == "app_launch") "app_id" else "id", id)) }
                        }) { Text(label) }
                    }
                }
            }
        }
        status.activeApp?.let { app ->
            Text(stringResource(R.string.studio_auto, app))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { name ->
                    FilterChip(state.bindings[app] == name, touchClick {
                        perform { studio.bind(app, if (state.bindings[app] == name) null else name) }
                    }, label = { Text(name) })
                }
            }
        }
        state.bindings.forEach { (app, profile) ->
            TextButton(onClick = touchClick { perform { studio.bind(app, null) } }) {
                Text("$app → $profile · ${stringResource(R.string.studio_forget)}")
            }
        }
        Text(stringResource(R.string.studio_mcp_hint))
        StudioButton(R.string.studio_mcp) {
            perform {
                val config = studio.config()
                if (config == null) message = context.getString(R.string.studio_no_config)
                else onProfile(withContext(Dispatchers.Default) { DeckPackage.decodeForAndroid(config) })
            }
        }
        val selectedHost = state.selected
        if ("profile_sync" in status.capabilities && selectedHost != null) {
            val reported = status.proposal
            val current = state.proposedRevision
            val result = when {
                current != null && reported == null && status.revision != current -> R.string.studio_pending
                current != null && reported != null && reported.revision != current -> R.string.studio_conflict
                reported?.status == "conflict" -> R.string.studio_conflict
                reported?.status == "accepted" && reported.revision == status.revision -> R.string.studio_accepted
                reported?.status == "rejected" -> R.string.studio_declined
                reported?.status == "pending" -> R.string.studio_pending
                current != null && status.revision == current -> R.string.studio_accepted
                else -> null
            }
            if (result != null) Text(stringResource(result), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text(stringResource(R.string.studio_shared_revision, status.revision?.take(12) ?: "—"))
            OutlinedButton(
                enabled = !busy && reported?.status != "pending",
                onClick = touchClick { proposal = ProposalReview(selectedHost, status.revision, draft) },
            ) { Text(stringResource(R.string.studio_propose)) }
        }
    }
    proposal?.let { review ->
        AlertDialog(
            onDismissRequest = { proposal = null },
            title = { Text(stringResource(R.string.studio_propose)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.studio_propose_details, review.deck.profileName, review.host.address,
                        review.revision?.take(12) ?: "—"))
                    Text(stringResource(R.string.studio_privacy))
                }
            },
            confirmButton = {
                ModalButtonTouches {
                    Button(enabled = !busy, onClick = touchClick {
                        proposal = null
                        perform {
                            val bytes = withContext(Dispatchers.Default) { DeckPackage.encode(review.deck) }
                            studio.propose(review.host, review.revision, bytes)
                        }
                    }) { Text(stringResource(R.string.studio_send_review)) }
                }
            },
            dismissButton = {
                ModalButtonTouches {
                    TextButton(onClick = touchClick { proposal = null }) { Text(stringResource(R.string.grid_edit_cancel)) }
                }
            },
        )
    }
    invitation?.let { pending ->
        AlertDialog(
            onDismissRequest = { invitation = null },
            title = { Text("${pending.host.address}:${pending.host.port}") },
            text = { Text(stringResource(R.string.studio_pin, pending.host.fingerprint), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                ModalButtonTouches {
                    Button(enabled = !busy, onClick = touchClick {
                        invitation = null
                        perform(pairing = true) {
                            studio.pair(pending)
                            showHost(pending.host, context.getString(R.string.studio_saved_select, pending.host.address))
                        }
                    }) { Text(stringResource(R.string.settings_add_another_host_title)) }
                }
            },
            dismissButton = {
                ModalButtonTouches {
                    TextButton(onClick = touchClick { invitation = null }) { Text(stringResource(R.string.grid_edit_cancel)) }
                }
            },
        )
    }
}
