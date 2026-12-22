@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.deckbridge.ui.studio

import androidx.core.graphics.toColorInt

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.*
import com.example.deckbridge.domain.deck.*
import com.example.deckbridge.ui.deck.deckGridSlotGlyph
import com.example.deckbridge.ui.deck.FunctionKeyPicker
import com.example.deckbridge.ui.touchClick
import com.example.deckbridge.studio.StudioConnection
import com.example.deckbridge.studio.SequenceGrant
import com.example.deckbridge.studio.allows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.LruCache
import android.graphics.Bitmap

private val iconCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount + key.length * 2
}

internal val studioActions = DeckGridEditorCatalog.run { mediaOptions + comboOptions + keyOptions }

internal fun studioBase(theme: DeckTheme): Color = when (theme) {
    DeckTheme.OBSIDIAN -> Color(0xFF080A0F)
    DeckTheme.TITANIUM -> Color(0xFF242C32)
    DeckTheme.MIDNIGHT -> Color(0xFF080D28)
}

internal fun studioTile(theme: DeckTheme, color: String?) = when {
    color != null -> Color(color.toColorInt())
    theme == DeckTheme.TITANIUM -> Color(0xFF475460)
    theme == DeckTheme.MIDNIGHT -> Color(0xFF273570)
    else -> Color(0xFF222632)
}

@Composable
internal fun StudioIcon(token: String?, modifier: Modifier, crop: Boolean = false) {
    if (token == null || !token.startsWith(StudioImage.PREFIX)) {
        Text(deckGridSlotGlyph(token), fontSize = 20.sp, color = Color.White)
        return
    }
    key(token) {
        val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, token) {
            value = withContext(Dispatchers.Default) {
                val bitmap = iconCache.get(token) ?: StudioImage.bitmap(token).also { iconCache.put(token, it) }
                bitmap.asImageBitmap()
            }
        }
        image?.let { Image(it, null, modifier, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit) }
    }
}

@Composable
internal fun StudioBackdrop(style: DeckStyle, modifier: Modifier) {
    when (style.backdrop) {
        DeckBackdrop.IMAGE -> style.image?.let { StudioIcon(it, modifier, true) }
        DeckBackdrop.GRADIENT, DeckBackdrop.ANIMATED -> Box(modifier.background(
            Brush.linearGradient(listOf(studioTile(style.theme, null), studioBase(style.theme))),
        ))
        DeckBackdrop.GRID -> Unit
    }
}

@Composable
internal fun StudioStyleControls(editor: StudioEditor, deck: DeckMultiPageSurface, index: Int, image: () -> Unit) {
    val grid = deck.pages.activePage
    val style = deck.style
    fun apply(next: DeckStyle) = editor.edit(deck.copy(style = next))
    Text(stringResource(R.string.studio_size, grid.columns, grid.rows))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((w, h) in listOf(3 to 3, 4 to 3, 4 to 4)) {
            OutlinedButton(onClick = touchClick { editor.grid { it.resizeGrid(w, h) } }) { Text("$w × $h") }
        }
        for ((delta, label) in listOf(-1 to "−", 1 to "+")) {
            val w = grid.columns + delta
            val h = grid.rows + delta
            OutlinedButton(enabled = w in 1..6, onClick = touchClick { editor.grid { it.resizeGrid(w, grid.rows) } }) {
                Text("$label ${stringResource(R.string.studio_column)}")
            }
            OutlinedButton(enabled = h in 1..6, onClick = touchClick { editor.grid { it.resizeGrid(grid.columns, h) } }) {
                Text("$label ${stringResource(R.string.studio_row)}")
            }
        }
    }
    Text(stringResource(R.string.studio_crop), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeckTheme.entries.forEach { theme ->
            FilterChip(style.theme == theme, touchClick { apply(style.copy(theme = theme)) },
                label = { Text(theme.name.lowercase().replaceFirstChar { it.uppercase() }) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val options = listOf(R.string.studio_grid, R.string.studio_gradient, R.string.studio_image, R.string.settings_section_animated_background)
        DeckBackdrop.entries.forEachIndexed { i, background ->
            FilterChip(style.backdrop == background, touchClick {
                if (background == DeckBackdrop.IMAGE) image() else apply(style.copy(backdrop = background, image = null))
            }, label = { Text(stringResource(options[i])) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(style.immersive, touchClick { apply(style.copy(immersive = !style.immersive)) },
            label = { Text(stringResource(R.string.studio_immersive)) })
        OutlinedButton(enabled = style.textSize > 10, onClick = touchClick { apply(style.copy(textSize = style.textSize - 1)) }) { Text("A−") }
        OutlinedButton(enabled = style.textSize < 24, onClick = touchClick { apply(style.copy(textSize = style.textSize + 1)) }) { Text("A+  ${style.textSize} sp") }
    }
    Text(stringResource(R.string.studio_color, index + 1))
    var active by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!active, touchClick { active = false }, label = { Text(stringResource(R.string.studio_inactive)) })
        FilterChip(active, touchClick { active = true }, label = { Text(stringResource(R.string.studio_active)) })
    }
    val current = if (active) grid.buttons[index].activeColor else grid.buttons[index].color
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(null, "#164E63", "#065F46", "#713F12", "#881337", "#4C1D95").forEach { color ->
            FilterChip(current == color, touchClick { editor.button(index) {
                if (active) it.copy(activeColor = color) else it.copy(color = color)
            } },
                label = { Text(color ?: "Auto") }, leadingIcon = {
                    Box(Modifier.size(18.dp).background(studioTile(style.theme, color)))
                })
        }
    }
}

@Composable
internal fun StudioBindings(
    cell: DeckGridButtonPersisted,
    pages: DeckPagesPersisted,
    connection: StudioConnection,
    saved: Boolean,
    authorize: (SequenceGrant, Boolean) -> Unit,
    update: (DeckGridButtonPersisted) -> Unit,
) {
    var gesture by remember(cell.id) { mutableStateOf(if ("press" in cell.gestures || "release" in cell.gestures) "press" else "tap") }
    var waiting by remember(cell.id) { mutableIntStateOf(0) }
    var repetitions by remember(cell.id) { mutableIntStateOf(1) }
    var condition by remember(cell.id) { mutableStateOf<String?>(null) }
    var sequence by remember(cell.id) { mutableStateOf(gesture != "tap" || "tap" in cell.gestures) }
    val conditions = mapOf(null to R.string.studio_always, "muted" to R.string.studio_muted,
        "unmuted" to R.string.studio_audible, "playing" to R.string.studio_playing, "paused" to R.string.studio_paused)
    val edge = gesture == "press" || gesture == "release"
    val steps = cell.gestures[gesture].orEmpty()
    val canAppend = steps.sumOf { it.repeat } + repetitions <= 8 &&
        steps.sumOf { it.waitMs * it.repeat } + waiting * repetitions <= 15000
    fun replace(list: List<DeckStep>) {
        val compatible = cell.gestures.filterKeys { (it == "press" || it == "release") == edge }
        var gestures = if (list.isEmpty()) compatible - gesture else compatible + (gesture to list)
        if ("tap" !in gestures) gestures = gestures - "alternate"
        update(cell.copy(gestures = gestures, toggle = "alternate" in gestures))
    }
    fun append(step: DeckStep) {
        replace(steps + step.copy(repeat = repetitions, condition = condition))
    }
    if (pages.pages.size > 1 || cell.folderPageId != null) {
        Text(stringResource(R.string.studio_folder_hint))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(cell.folderPageId == null, touchClick { update(cell.copy(folderPageId = null)) },
                label = { Text(stringResource(R.string.studio_action)) })
            pages.pages.forEachIndexed { i, page ->
                if (i != pages.activePageIndex) FilterChip(page.buttons.any { it.id == cell.folderPageId }, touchClick {
                    update(cell.copy(folderPageId = page.buttons.first().id, gestures = emptyMap(), toggle = false,
                        kind = DeckGridActionKind.NOOP, intentId = "deck.intent.noop", payload = emptyMap(), subtitle = "",
                        label = cell.label.ifBlank { page.name ?: "${i + 1}" }))
                }, label = { Text(page.name ?: stringResource(R.string.deck_page_number, i + 1)) })
            }
        }
    }
    if (cell.folderPageId != null) return
    val localKey = FunctionKey.find(cell.intentId) != null
    if (!localKey) Text(stringResource(R.string.studio_edge_hint), style = MaterialTheme.typography.bodySmall)
    if (!localKey) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("tap" to R.string.studio_tap, "double" to R.string.studio_double, "long" to R.string.studio_long,
            "alternate" to R.string.studio_alternate, "press" to R.string.studio_press, "release" to R.string.studio_release).forEach { (key, label) ->
            FilterChip(key == gesture, touchClick { gesture = key; sequence = key != "tap" || key in cell.gestures },
                enabled = key != "alternate" || "tap" in cell.gestures,
                label = { Text(stringResource(label)) })
        }
        if (gesture == "tap") {
            FilterChip(sequence, touchClick { sequence = !sequence; if (!sequence) replace(emptyList()) },
                label = { Text(stringResource(R.string.studio_sequence)) })
        }
    }
    if (!localKey && sequence) {
        val status = connection.status
        val host = connection.selected
        Text(stringResource(R.string.studio_sequence_hint))
        steps.forEachIndexed { i, step ->
            val title = when (step.intentId) {
                "studio.app_launch" -> "${stringResource(R.string.studio_apps)}: ${status?.apps?.get(step.appId) ?: step.appId}"
                "studio.obs_hotkey" -> "OBS: ${status?.obs?.get(step.hotkeyId) ?: step.hotkeyId}"
                "studio.volume_set" -> "${stringResource(R.string.studio_volume)}: ${step.volume}%"
                else -> stringResource(studioActions.first { it.intentId == step.intentId }.labelRes)
            }
            Text("${i + 1}. ${step.waitMs} ms → $title ×${step.repeat} · ${stringResource(conditions.getValue(step.condition))}")
        }
        if (steps.any { it.external }) {
            val grant = host?.let { SequenceGrant(it, cell.id, gesture, steps) }
            val approved = grant != null && grant in connection.grants
            Text(stringResource(R.string.studio_grant_hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                enabled = saved && grant != null && (approved || (status != null && steps.all(status::allows))),
                onClick = touchClick { if (grant != null) authorize(grant, !approved) },
            ) {
                Text(stringResource(if (approved) R.string.studio_revoke else R.string.studio_enable, host?.address ?: "—"))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..4).forEach { count ->
                FilterChip(count == repetitions, touchClick { repetitions = count }, label = { Text("×$count") })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            conditions.forEach { (key, label) ->
                FilterChip(key == condition, touchClick { condition = key }, label = { Text(stringResource(label)) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 250, 500, 1000, 2000, 5000).forEach { ms ->
                FilterChip(waiting == ms, touchClick { waiting = ms }, label = { Text("$ms ms") })
            }
            if (steps.isNotEmpty()) StudioButton(R.string.studio_remove_step) { replace(steps.dropLast(1)) }
        }
        if (status != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if ("app_launch" in status.capabilities) status.apps.forEach { (id, name) ->
                    OutlinedButton(enabled = canAppend, onClick = touchClick {
                        append(DeckStep("studio.app_launch", waiting, appId = id))
                    }) { Text("+ $name") }
                }
                if ("obs_hotkey" in status.capabilities) status.obs.forEach { (id, name) ->
                    OutlinedButton(enabled = canAppend, onClick = touchClick {
                        append(DeckStep("studio.obs_hotkey", waiting, hotkeyId = id))
                    }) { Text("+ OBS · $name") }
                }
            }
            if ("volume_set" in status.capabilities) {
                var volume by remember(cell.id) { mutableFloatStateOf((status.volume ?: 50).toFloat()) }
                Slider(volume, { volume = it }, valueRange = 0f..100f, steps = 99)
                OutlinedButton(enabled = canAppend, onClick = touchClick {
                    append(DeckStep("studio.volume_set", waiting, volume = volume.toInt()))
                }) { Text("+ ${stringResource(R.string.studio_volume)} ${volume.toInt()}%") }
            }
        }
    }
    if (localKey || (!sequence && gesture == "tap")) FunctionKeyPicker(cell, update)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        studioActions.forEach { opt ->
            FilterChip(
                selected = !sequence && cell.intentId == opt.intentId,
                enabled = localKey || !sequence || canAppend,
                onClick = touchClick {
                    if (!localKey && sequence) append(DeckStep(opt.intentId, waiting)) else {
                        val kind = when (opt) {
                            in DeckGridEditorCatalog.mediaOptions -> DeckGridActionKind.MEDIA
                            in DeckGridEditorCatalog.keyOptions -> DeckGridActionKind.KEY
                            else -> DeckGridActionKind.COMBO
                        }
                        update(cell.copy(kind = kind, intentId = opt.intentId, payload = emptyMap(), subtitle = "",
                            gestures = cell.gestures.filterKeys { it == "double" || it == "long" }, toggle = false))
                    }
                },
                label = { Text(stringResource(opt.labelRes)) },
            )
        }
    }
    Text(stringResource(R.string.studio_library))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DeckGridEditorCatalog.suggestedIconTokens.forEach { option ->
            FilterChip(cell.iconToken == option.token, touchClick { update(cell.copy(iconToken = option.token)) },
                label = { Text("${deckGridSlotGlyph(option.token)} ${stringResource(option.labelRes)}") })
        }
    }
}
