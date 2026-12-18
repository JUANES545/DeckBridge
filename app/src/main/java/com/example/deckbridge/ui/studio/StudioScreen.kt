@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.deckbridge.ui.studio

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.*
import com.example.deckbridge.data.preferences.deckBridgePreferences
import com.example.deckbridge.data.preferences.profileLibrary
import com.example.deckbridge.data.preferences.readPreviousDeck
import com.example.deckbridge.data.preferences.saveProfile
import com.example.deckbridge.data.preferences.profileVersions
import com.example.deckbridge.data.preferences.readIcons
import com.example.deckbridge.data.preferences.replaceIcons
import com.example.deckbridge.ui.hardware.HardwareMirrorPanel
import com.example.deckbridge.ui.hardware.MirrorPanelChrome
import com.example.deckbridge.ui.hardware.MirrorLayoutDensity
import com.example.deckbridge.ui.home.mirrorPadSlotsFromButtons
import com.example.deckbridge.ui.home.DashboardHexBackground
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import com.example.deckbridge.data.repository.DeckBridgeRepository
import com.example.deckbridge.domain.deck.*
import com.example.deckbridge.ui.ModalButtonTouches
import com.example.deckbridge.ui.touchClick
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import com.example.deckbridge.ui.hardware.padDropIndex
import com.example.deckbridge.ui.hardware.squarePadSide

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun StudioScreen(repository: DeckBridgeRepository, onBack: () -> Unit, openHosts: Boolean = false) {
    val state by repository.appState.collectAsStateWithLifecycle()
    val initial = state.studioDeck
    if (initial == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val editor = remember { StudioEditor(initial) }
    val deck by editor.draft.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val store = remember { context.deckBridgePreferences() }
    val scope = rememberCoroutineScope()
    val panelScroll = rememberScrollState()
    val messages = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<DeckMultiPageSurface?>(null) }
    var profiles by remember { mutableStateOf(emptyMap<String, String>()) }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var icons by remember { mutableStateOf(emptyMap<String, String>()) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(if (openHosts) 3 else 0) }
    var selected by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var newButton by remember { mutableStateOf<String?>(null) }
    val editTarget = remember { BringIntoViewRequester() }
    val page = deck.pages.activePage
    val index = selected.coerceIn(page.buttons.indices)
    val cell = page.buttons[index]
    fun runTask(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                scope.launch { messages.showSnackbar(context.getString(studioError(e))) }
            } finally {
                busy = false
            }
        }
    }
    fun leave() {
        if (!busy) {
            if (editor.original != deck) discard = true else onBack()
        }
    }
    BackHandler { leave() }
    LaunchedEffect(Unit) {
        runTask {
            profiles = withContext(Dispatchers.IO) { store.profileLibrary() }
            icons = withContext(Dispatchers.IO) { store.readIcons() }
        }
    }
    LaunchedEffect(deck.profileName, profiles, tab) {
        if (tab == 2) {
            history = emptyList()
            if (deck.profileName in profiles) history = withContext(Dispatchers.IO) { store.profileVersions(deck.profileName) }
        }
    }
    val pack = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask {
            icons = withContext(Dispatchers.IO) {
                val next = readIconPack(requireNotNull(context.contentResolver.openInputStream(uri))) { StudioImage.normalize(it, 192) }
                store.replaceIcons(next)
                next
            }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask {
            candidate = withContext(Dispatchers.IO) {
                DeckPackage.decodeForAndroid(DeckPackage.read(requireNotNull(context.contentResolver.openInputStream(uri))))
            }
        }
    }
    suspend fun checkedExport(): ByteArray = withContext(Dispatchers.Default) {
        DeckPackage.encode(deck).also { DeckPackage.decode(it) }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runTask {
            val bytes = checkedExport()
            withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            scope.launch { messages.showSnackbar(context.getString(R.string.studio_exported)) }
        }
    }
    var pickingBackground by remember { mutableStateOf(false) }
    val artwork = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask {
            val image = withContext(Dispatchers.IO) {
                val bytes = DeckPackage.read(requireNotNull(context.contentResolver.openInputStream(uri)), 4 * DeckPackage.LIMIT)
                StudioImage.normalize(bytes, if (pickingBackground) 1280 else 192)
            }
            if (pickingBackground) editor.edit(deck.copy(style = deck.style.copy(image = image, backdrop = DeckBackdrop.IMAGE)))
            else editor.button(index) { it.copy(iconToken = image) }
        }
    }
    fun chooseImage(background: Boolean) {
        pickingBackground = background
        artwork.launch(arrayOf("image/png", "image/svg+xml"))
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Studio") },
                navigationIcon = {
                    val back = stringResource(R.string.settings_back)
                    IconButton(modifier = Modifier.semantics { contentDescription = back }, onClick = touchClick { leave() }) {
                        Text("‹", fontSize = 30.sp)
                    }
                },
                actions = {
                    val undo = stringResource(R.string.deck_action_undo)
                    val redo = stringResource(R.string.deck_action_redo)
                    IconButton(onClick = touchClick(editor::undo),
                        modifier = Modifier.semantics { contentDescription = undo }, enabled = editor.canUndo && !busy) { Text("↶", fontSize = 24.sp) }
                    IconButton(onClick = touchClick(editor::redo),
                        modifier = Modifier.semantics { contentDescription = redo }, enabled = editor.canRedo && !busy) { Text("↷", fontSize = 24.sp) }
                    Button(enabled = !busy && deck != editor.original, onClick = touchClick {
                        runTask {
                            repository.saveStudioDeck(editor.original, deck, restore = true)
                            onBack()
                        }
                    }) { Text(stringResource(R.string.settings_lan_apply)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(messages) },
    ) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()
                .verticalScroll(panelScroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.studio_edit, R.string.studio_style, R.string.studio_profiles, R.string.studio_hosts).forEachIndexed { i, label ->
                    FilterChip(tab == i, touchClick { tab = i; if (i < 2) preview = false }, label = { Text(stringResource(label)) })
                }
            }
            if (tab == 3) {
                StudioHostsPanel(repository.studio, profiles.keys, deck,
                    onShowHosts = { scope.launch { panelScroll.scrollTo(0) } },
                    onProfile = { candidate = it },
                )
            }
            if (tab < 2) {
                Text(stringResource(if (preview) R.string.studio_preview_hint else R.string.studio_edit_hint),
                    style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    deck.pages.pages.forEachIndexed { i, grid ->
                        FilterChip(deck.pages.activePageIndex == i, touchClick {
                            selected = 0
                            editor.edit(deck.copy(pages = deck.pages.copy(activePageIndex = i)))
                        }, label = { Text(grid.name ?: stringResource(R.string.deck_page_number, i + 1)) })
                    }
                    if (preview) Button(onClick = touchClick { preview = false; tab = 0 }) {
                        Text(stringResource(R.string.studio_edit))
                    } else StudioButton(R.string.studio_preview) { preview = true }
                    if (!preview && tab == 0) {
                        Button(enabled = !busy, onClick = touchClick {
                            val added = editor.addButton { context.getString(R.string.studio_button_number, it) }
                            if (added == null) {
                                scope.launch { messages.showSnackbar(context.getString(R.string.studio_button_limit)) }
                            } else {
                                selected = added
                                newButton = editor.draft.value.pages.activePage.buttons[added].id
                            }
                        }) { Text(stringResource(R.string.studio_add_button)) }
                    }
                }
                if (preview) {
                    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    val slots = remember(page, state.deliveryPlatform, resources) {
                        mirrorPadSlotsFromButtons(DeckGridDisplay.applyResolvedShortcuts(
                            DeckGridMacroMapper.toMacroButtons(page), state.deliveryPlatform, resources,
                        ))
                    }
                    Box(Modifier.fillMaxWidth().height(if (landscape) 360.dp else 620.dp)
                        .background(studioBase(deck.style.theme))) {
                        if (deck.style.backdrop == DeckBackdrop.GRID) DashboardHexBackground(Modifier.fillMaxSize())
                        else StudioBackdrop(deck.style, Modifier.fillMaxSize())
                        HardwareMirrorPanel(
                            calibration = null, highlight = null, diagSummary = null,
                            knobMirrorRotation = state.knobMirrorRotation, deckKnobs = deck.knobs, padSlots = slots,
                            hostPlatform = state.deliveryPlatform, style = deck.style, grid = page, maxContentWidth = null,
                            layoutDensity = if (landscape) MirrorLayoutDensity.DashboardLandscape else MirrorLayoutDensity.DashboardPortrait,
                            chrome = MirrorPanelChrome.Dashboard, showKnobRoleHints = false, status = state.studioConnection.status,
                        )
                    }
                } else EditGrid(page, deck.style, index, { selected = it }) { from, to ->
                    editor.grid { it.swapButtons(from, to) }
                    selected = to
                }
            }
            if (!preview && tab == 0) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = touchClick { editor.copy(index); copied = true }) { Text(stringResource(R.string.deck_action_copy)) }
                    OutlinedButton(enabled = copied, onClick = touchClick { runTask { editor.paste(index) } }) { Text(stringResource(R.string.deck_action_paste)) }
                    OutlinedButton(onClick = touchClick { chooseImage(false) }) { Text(stringResource(R.string.studio_icon)) }
                    StudioButton(R.string.studio_pack) { pack.launch(arrayOf("application/zip", "application/x-zip-compressed")) }
                }
                if (icons.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    icons.forEach { (name, icon) ->
                        IconButton(onClick = touchClick { editor.button(index) { it.copy(iconToken = icon) } },
                            modifier = Modifier.semantics { contentDescription = name }) {
                            StudioIcon(icon, Modifier.size(36.dp))
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().bringIntoViewRequester(editTarget)) {
                    if (cell.id == newButton && cell.kind == DeckGridActionKind.NOOP && cell.gestures.isEmpty() && cell.folderPageId == null) {
                        Text(stringResource(R.string.studio_added_button, index + 1),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        LaunchedEffect(cell.id) { editTarget.bringIntoView() }
                    }
                    OutlinedTextField(cell.label, { value -> editor.button(index) { it.copy(label = value.take(100)) } },
                        label = { Text(stringResource(R.string.grid_edit_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                StudioBindings(cell, deck.pages, state.studioConnection,
                    deck.pages.pages == editor.original.pages.pages && deck.style == editor.original.style &&
                        deck.profileName == editor.original.profileName && deck.knobs == editor.original.knobs,
                    repository.studio::authorize) { changed ->
                    editor.button(index) { changed }
                }
            }
            if (!preview && tab == 1) {
                StudioStyleControls(editor, deck, index) { chooseImage(true) }
            }
            if (tab == 2) {
                OutlinedTextField(deck.profileName, { editor.edit(deck.copy(profileName = it.take(64))) },
                    label = { Text(stringResource(R.string.studio_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.studio_privacy), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioButton(if (deck.profileName in profiles) R.string.studio_version else R.string.studio_duplicate) {
                        runTask {
                            val bytes = checkedExport()
                            profiles = withContext(Dispatchers.IO) {
                                store.saveProfile(deck.profileName, bytes.toString(Charsets.UTF_8))
                                store.profileLibrary()
                            }
                        }
                    }
                    StudioButton(R.string.studio_export) { exportFile.launch("Profile.deckbridge") }
                    StudioButton(R.string.studio_share) {
                        runTask {
                            val bytes = checkedExport()
                            val file = withContext(Dispatchers.IO) {
                                val folder = File(context.cacheDir, "shared-profiles")
                                check(folder.isDirectory || folder.mkdir())
                                folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
                                    ?.forEach { it.delete() }
                                File(folder, "${UUID.randomUUID()}.deckbridge").also { it.writeBytes(bytes) }
                            }
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.profiles", file)
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "application/octet-stream"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }, null))
                        }
                    }
                    StudioButton(R.string.studio_import) { importFile.launch(arrayOf("*/*")) }
                    StudioButton(R.string.studio_recover) {
                        runTask {
                            candidate = withContext(Dispatchers.IO) {
                                requireNotNull(DeckGridLayoutJson.decodeMultiPage(requireNotNull(store.readPreviousDeck()), resources))
                            }
                        }
                    }
                }
                if (history.isNotEmpty()) {
                    Text(stringResource(R.string.studio_history, deck.profileName))
                    history.forEachIndexed { i, json ->
                        OutlinedButton(onClick = touchClick {
                            runTask { candidate = withContext(Dispatchers.Default) { DeckPackage.decodeForAndroid(json.toByteArray()) } }
                        }) { Text(stringResource(R.string.studio_revision, i + 1)) }
                    }
                }
                if (profiles.isNotEmpty()) Text(stringResource(R.string.studio_library_layouts))
                profiles.forEach { (name, json) ->
                    OutlinedButton(onClick = touchClick {
                        runTask { candidate = withContext(Dispatchers.Default) { DeckPackage.decodeForAndroid(json.toByteArray()) } }
                    }) { Text(name) }
                }
                Text(stringResource(R.string.studio_templates), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.studio_focus), style = MaterialTheme.typography.bodySmall)
                val catalog = state.studioConnection.status?.takeIf { "obs_hotkey" in it.capabilities }?.obs.orEmpty()
                if (catalog.isEmpty()) Text(stringResource(R.string.studio_obs_required), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    studioTemplates.keys.forEach { name ->
                        OutlinedButton(enabled = name != "OBS" || catalog.isNotEmpty(), onClick = touchClick {
                            candidate = deck.template(name, catalog) { id ->
                                studioActions.firstOrNull { it.intentId == id }?.let { context.getString(it.labelRes) }.orEmpty()
                            }
                        }) { Text(name) }
                    }
                }
            }
        }
    }
    if (discard || candidate != null) {
        AlertDialog(
            onDismissRequest = { candidate = null; discard = false },
            title = { Text(if (discard) stringResource(R.string.studio_discard) else candidate?.profileName.orEmpty()) },
            text = {
                candidate?.let {
                    val count = it.pages.pages.size
                    Text(pluralStringResource(R.plurals.studio_confirm, count, count))
                }
            },
            confirmButton = {
                ModalButtonTouches {
                    TextButton(onClick = touchClick {
                        if (discard) onBack() else {
                            editor.edit(requireNotNull(candidate))
                            candidate = null
                            selected = 0
                            preview = true
                            tab = 0
                        }
                    }) { Text(stringResource(if (discard) R.string.studio_discard_action else R.string.studio_preview)) }
                }
            },
            dismissButton = {
                ModalButtonTouches {
                    TextButton(onClick = touchClick { discard = false; candidate = null }) { Text(stringResource(R.string.grid_edit_cancel)) }
                }
            },
        )
    }
}

@Composable
internal fun StudioButton(label: Int, action: () -> Unit) {
    OutlinedButton(onClick = touchClick(action)) { Text(stringResource(label)) }
}

@Composable
private fun EditGrid(page: DeckGridLayoutPersisted, style: DeckStyle, selected: Int,
    select: (Int) -> Unit, drop: (Int, Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().background(studioBase(style.theme)), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        // The 3 dp inset on every side is part of the draggable cell's stride.
        val stride = with(density) {
            squarePadSide(constraints.maxWidth, constraints.maxHeight, page.columns, page.rows, 0,
                maxOf(54.dp.roundToPx(), 40.dp.roundToPx() + (style.textSize + 2).sp.roundToPx()), 120.dp.roundToPx())
        }
        val side = with(density) { stride.toDp() }
        val scroll = if (stride * page.columns > constraints.maxWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier
        StudioBackdrop(style, Modifier.matchParentSize())
        Column(scroll) {
            repeat(page.rows) { row ->
                Row {
                    repeat(page.columns) { column ->
                        val index = row * page.columns + column
                        val cell = page.buttons[index]
                        var offset by remember(cell.id, stride) { mutableStateOf(Offset.Zero) }
                        val position = stringResource(R.string.studio_position, row + 1, column + 1)
                        val swap = stringResource(R.string.studio_swap, selected + 1)
                        val drag = Modifier.pointerInput(page, index, stride) {
                            detectDragGesturesAfterLongPress(
                                onDragCancel = { offset = Offset.Zero },
                                onDragEnd = {
                                    val target = padDropIndex(index, page.columns, page.rows, stride, offset.x, offset.y)
                                    offset = Offset.Zero
                                    if (target != null && target != index) drop(index, target)
                                },
                            ) { change, delta -> change.consume(); offset += delta }
                        }
                        Column(
                            Modifier.size(side).zIndex(if (offset == Offset.Zero) 0f else 1f)
                                .semantics {
                                    role = Role.Button
                                    this.selected = index == selected
                                    contentDescription = "$position, ${cell.label}"
                                    if (index != selected) customActions = listOf(CustomAccessibilityAction(swap) {
                                        drop(selected, index)
                                        true
                                    })
                                }
                                .graphicsLayer { translationX = offset.x; translationY = offset.y }
                                .then(drag).clickable(onClick = touchClick { select(index) })
                                .padding(3.dp).background(studioTile(style.theme, cell.color), RoundedCornerShape(12.dp))
                                .border(2.dp, if (index == selected) Color.Cyan else Color.Transparent, RoundedCornerShape(12.dp)),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            StudioIcon(DeckGridMacroMapper.iconFor(cell.intentId, cell.iconToken), Modifier.size(minOf(side / 3, 32.dp)))
                            Text(cell.label.ifBlank { "${index + 1}" }, color = Color.White, fontSize = style.textSize.sp,
                                lineHeight = (style.textSize + 2).sp, textAlign = TextAlign.Center,
                                maxLines = if (side < 76.dp) 1 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
