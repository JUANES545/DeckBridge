package com.example.deckbridge.ui.settings

import android.accessibilityservice.AccessibilityServiceInfo
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.deckbridge.DeckBridgeApplication
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.deckbridge.ui.touchClick
import com.example.deckbridge.ui.home.UpdateBanner
import com.example.deckbridge.update.UpdateState
import com.example.deckbridge.update.infoOrNull
import com.example.deckbridge.BuildConfig
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.deckbridge.R
import com.example.deckbridge.domain.hardware.HardwareCalibrationConfig
import com.example.deckbridge.domain.hardware.RawChannel
import com.example.deckbridge.domain.hardware.RawDiagnosticLine
import com.example.deckbridge.domain.model.AnimatedBackgroundMode
import com.example.deckbridge.domain.model.AnimatedBackgroundTheme
import com.example.deckbridge.domain.model.AppState
import com.example.deckbridge.domain.model.ButtonTriggerSource
import com.example.deckbridge.domain.model.DeckActivationLogEntry
import com.example.deckbridge.domain.model.HostDeliveryChannel
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.HostPlatformSource
import com.example.deckbridge.domain.model.PhysicalKeyboardConnectionState
import com.example.deckbridge.domain.model.PlatformSlotState
import com.example.deckbridge.domain.model.LanLinkStatus
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: AppState,
    updateState: UpdateState,
    onCheckUpdates: () -> Unit,
    onUpdate: () -> Unit,
    onPermission: () -> Unit,
    onInstall: (android.net.Uri) -> Unit,
    onDismissUpdate: (UpdateState) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenAddAnotherHost: () -> Unit,
    onRefreshKeyboards: () -> Unit,
    onHostAutoDetectChanged: (Boolean) -> Unit,
    onButtonFeedbackChanged: (Boolean) -> Unit,
    onStudio: () -> Unit,
    onStudioHosts: () -> Unit,
    onGuide: () -> Unit,
    modifier: Modifier = Modifier,
    onApplyWindowsEndpoint: (String, Int) -> Unit = { _, _ -> },
    onTestWindowsHealth: () -> Unit = {},
    onForgetWindowsLink: () -> Unit = {},
    onApplyMacEndpoint: (String, Int) -> Unit = { _, _ -> },
    onTestMacHealth: () -> Unit = {},
    onForgetMacLink: () -> Unit = {},
    onSetMacSlotChannel: (HostDeliveryChannel) -> Unit = {},
    onOpenHardwareCalibration: () -> Unit = {},
    onAnimatedBackgroundModeChanged: (AnimatedBackgroundMode) -> Unit = {},
    onAnimatedBackgroundThemeChanged: (AnimatedBackgroundTheme) -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
    onKeepKeyboardAwakeChanged: (Boolean) -> Unit = {},
) {
    LaunchedEffect(Unit) {
        onRefreshKeyboards()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                actions = {
                    androidx.compose.material3.TextButton(onClick = touchClick(onStudio)) {
                        Text("Studio")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = touchClick(onNavigateBack)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .fillMaxSize(),
        ) {
            val fontScale = LocalDensity.current.fontScale
            val layout = remember(maxWidth, fontScale) { SettingsLayout(maxWidth.value, fontScale) }
            val items = listOf(
                settingsItem { AddAnotherHostSettingsCard(layout, onStudioHosts) },
                settingsItem {
                    if (layout.columns == 2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SetupActions(onOpenAddAnotherHost, onGuide, Modifier.weight(1f).heightIn(min = layout.minHeight.dp))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(layout.gap.dp)) {
                            SetupActions(onOpenAddAnotherHost, onGuide, Modifier.fillMaxWidth().heightIn(min = 48.dp))
                        }
                    }
                },
                settingsItem {
                    SettingsSwitch(
                        stringResource(R.string.settings_button_feedback), state.buttonFeedback,
                        onButtonFeedbackChanged, hint = stringResource(R.string.settings_button_feedback_hint),
                        previewFeedback = !state.buttonFeedback,
                        modifier = Modifier.heightIn(min = layout.minHeight.dp),
                        inset = true,
                    )
                },
                settingsItem {
                    val summary = when (updateState) {
                        UpdateState.Checking -> stringResource(R.string.update_checking)
                        UpdateState.CheckFailed -> stringResource(R.string.update_check_failed)
                        UpdateState.Current -> stringResource(R.string.update_current)
                        else -> "DeckBridge ${BuildConfig.VERSION_NAME}"
                    }
                    SettingsSection(layout, stringResource(R.string.update_section), summary) {
                        if (updateState.infoOrNull != null) {
                            UpdateBanner(updateState, onUpdate, onPermission, onInstall, onDismissUpdate)
                        } else {
                            OutlinedButton(
                                onClick = touchClick(onCheckUpdates),
                                enabled = updateState != UpdateState.Checking,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.update_check)) }
                        }
                    }
                },
                settingsItem {
                    SettingsSection(layout, stringResource(R.string.settings_section_windows_pc), slotSummary(state.windowsSlot)) {
                        SlotCard(state.windowsSlot, false, onApplyWindowsEndpoint, onTestWindowsHealth, onForgetWindowsLink, {})
                    }
                },
                settingsItem {
                    SettingsSection(layout, stringResource(R.string.settings_section_mac), slotSummary(state.macSlot)) {
                        SlotCard(state.macSlot, true, onApplyMacEndpoint, onTestMacHealth, onForgetMacLink, onSetMacSlotChannel)
                    }
                },
                settingsItem {
                    SettingsSection(
                        layout,
                        stringResource(R.string.settings_section_keyboard_host),
                        keyboardStatusLabel(state.physicalKeyboard.state),
                    ) {
                        KeyboardHostCompactCard(state)
                        FunctionKeyboardSettings()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val context = LocalContext.current
                            val permission = Manifest.permission.BLUETOOTH_CONNECT
                            var granted by remember { mutableStateOf(false) }
                            val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                                granted = it
                                if (it) onRefreshKeyboards()
                            }
                            LifecycleResumeEffect(context) {
                                granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
                                onPauseOrDispose { }
                            }
                            if (!granted) OutlinedButton(onClick = touchClick { request.launch(permission) }) {
                                Text(stringResource(R.string.keyboard_allow_bluetooth))
                            }
                        }
                        OutlinedButton(onClick = touchClick(onOpenHardwareCalibration), modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_calibration_wizard_button))
                        }
                        KeepKeyboardAwakeCard(state.keepKeyboardAwake, onKeepKeyboardAwakeChanged)
                        HostAutoDetectCard(state, onHostAutoDetectChanged)
                    }
                },
                settingsItem {
                    val context = LocalContext.current
                    var active by remember { mutableStateOf(false) }
                    LifecycleResumeEffect(context) {
                        active = isAccessibilityServiceEnabled(context)
                        onPauseOrDispose { }
                    }
                    SettingsSection(
                        layout,
                        stringResource(R.string.settings_accessibility_title),
                        stringResource(if (active) R.string.settings_accessibility_status_on else R.string.settings_accessibility_status_off),
                    ) {
                        AccessibilityServiceCard(onOpenAccessibilitySettings)
                    }
                },
                settingsItem {
                    SettingsSection(layout, stringResource(R.string.settings_section_animated_background), backgroundLabel(state.animatedBackgroundMode)) {
                        AnimatedBackgroundPreferenceCard(
                            state.animatedBackgroundMode, state.animatedBackgroundTheme,
                            onAnimatedBackgroundModeChanged, onAnimatedBackgroundThemeChanged,
                        )
                    }
                },
                settingsItem {
                    SettingsSection(layout, stringResource(R.string.settings_diagnostics)) {
                        SectionLabel(stringResource(R.string.settings_calibration_map))
                        CalibrationMapCard(state.hardwareCalibration)
                        SectionLabel(stringResource(R.string.settings_activations_recent))
                        DeckActivationsCompactCard(state.recentDeckActivations.take(SETTINGS_ACTIVATIONS_VISIBLE))
                        RawTailCard(state.rawInputDiagnostics)
                    }
                },
            )
            Row(
                modifier = Modifier.widthIn(max = 1120.dp).fillMaxSize().align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(layout.columns) { column ->
                    key(layout.columns, column) {
                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                                .padding(vertical = layout.gap.dp),
                            verticalArrangement = Arrangement.spacedBy(layout.gap.dp),
                        ) {
                            for (index in column until items.size step layout.columns) items[index]()
                        }
                    }
                }
            }
        }
    }
}

internal class SettingsLayout(widthDp: Float, fontScale: Float) {
    val columns = if (widthDp.coerceAtMost(1120f) >= 44f + 2 * 320f * fontScale.coerceAtLeast(1f)) 2 else 1
    val minHeight = if (columns == 2) 52 else 72
    val gap = if (columns == 2) 4 else 12
}

@Composable
private fun SetupActions(onClassic: () -> Unit, onGuide: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = touchClick(onClassic), modifier = modifier) {
        Text(stringResource(R.string.onboarding_p3_add_computer))
    }
    OutlinedButton(onClick = touchClick(onGuide), modifier = modifier) {
        Text(stringResource(R.string.onboarding_repeat))
    }
}

// Move the actual section between columns so rotation retains expansion, focus and unsaved fields.
@Composable
private fun settingsItem(content: @Composable () -> Unit): @Composable () -> Unit {
    val current by rememberUpdatedState(content)
    return remember { movableContentOf { current() } }
}

@Composable
private fun SettingsSection(layout: SettingsLayout, title: String, summary: String? = null, content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val description = stringResource(if (expanded) R.string.settings_expanded else R.string.settings_collapsed)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = layout.minHeight.dp)
                .semantics { heading(); stateDescription = description }
                .clickable(role = Role.Button, onClick = touchClick { expanded = !expanded })
                .padding(horizontal = 16.dp, vertical = layout.gap.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (summary != null) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (expanded) {
            HorizontalDivider()
            holder.SaveableStateProvider("content", content = content)
        }
    }
}

@Composable
private fun AddAnotherHostSettingsCard(layout: SettingsLayout, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = touchClick(onClick)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = layout.minHeight.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Computer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_studio),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun AnimatedBackgroundPreferenceCard(
    selectedMode: AnimatedBackgroundMode,
    selectedTheme: AnimatedBackgroundTheme,
    onSelectMode: (AnimatedBackgroundMode) -> Unit,
    onSelectTheme: (AnimatedBackgroundTheme) -> Unit,
) {
    ElevatedInfoCard {
        AnimatedBackgroundMode.entries.forEach { mode ->
            ChoiceRow(backgroundLabel(mode), selectedMode == mode) { onSelectMode(mode) }
        }

        // — Theme picker (only shown when animation is enabled) —
        if (selectedMode != AnimatedBackgroundMode.OFF) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.settings_animated_bg_theme_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            AnimatedBackgroundThemeChips(
                selected = selectedTheme,
                onSelect = onSelectTheme,
            )
        }
    }
}

@Composable
private fun backgroundLabel(mode: AnimatedBackgroundMode) = stringResource(
    when (mode) {
        AnimatedBackgroundMode.ALWAYS -> R.string.settings_animated_bg_always
        AnimatedBackgroundMode.WHEN_CHARGING -> R.string.settings_animated_bg_charging
        AnimatedBackgroundMode.OFF -> R.string.settings_animated_bg_off
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimatedBackgroundThemeChips(
    selected: AnimatedBackgroundTheme,
    onSelect: (AnimatedBackgroundTheme) -> Unit,
) {
    val themes = listOf(
        AnimatedBackgroundTheme.GRID_PULSE to stringResource(R.string.settings_animated_bg_theme_pulse),
        AnimatedBackgroundTheme.PARTICLES  to stringResource(R.string.settings_animated_bg_theme_particles),
        AnimatedBackgroundTheme.AURORA     to stringResource(R.string.settings_animated_bg_theme_aurora),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        themes.forEach { (theme, label) ->
            val isSelected = selected == theme
            FilterChip(
                selected = isSelected,
                onClick = touchClick { onSelect(theme) },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    chosen: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(chosen, role = Role.RadioButton, onClick = touchClick(onClick)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = chosen,
            onClick = null,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun CalibrationMapCard(calibration: HardwareCalibrationConfig?) {
    ElevatedInfoCard {
        if (calibration == null) {
            Text(
                text = stringResource(R.string.hardware_calibrated_no),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@ElevatedInfoCard
        }
        val desc = calibration.deviceDescriptor
        Text(
            text = if (desc.isNullOrBlank()) {
                stringResource(R.string.settings_calibration_device_unknown)
            } else {
                stringResource(R.string.settings_calibration_device, desc)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (calibration.deviceVendorId == null || calibration.deviceProductId == null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_calibration_bt_identity_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_calibration_pads, calibration.padKeyCodes.size),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        calibration.knobs.sortedBy { it.index }.forEach { k ->
            if (k.index > 0) Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.settings_knob_binding_line,
                    knobTitle(k.index),
                    k.rotateCcwKeyCodes.size,
                    k.rotateCwKeyCodes.size,
                    k.motionFingerprints.size,
                    if (k.pressKeyCode != null) {
                        stringResource(R.string.settings_bind_yes)
                    } else {
                        stringResource(R.string.settings_bind_no)
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun knobTitle(index: Int): String = when (index) {
    0 -> stringResource(R.string.knob_top)
    1 -> stringResource(R.string.knob_middle)
    2 -> stringResource(R.string.knob_bottom)
    else -> stringResource(R.string.knob_generic, index + 1)
}

@Composable
private fun slotSummary(slot: PlatformSlotState): String = stringResource(
    when {
        slot.channel == HostDeliveryChannel.MAC_BRIDGE && slot.macBridgeClientAlive -> R.string.dash_mac_bridge_connected
        slot.channel == HostDeliveryChannel.MAC_BRIDGE && slot.macBridgeServerRunning -> R.string.dash_mac_bridge_server_ready
        slot.channel == HostDeliveryChannel.MAC_BRIDGE -> R.string.dash_mac_bridge_inactive
        slot.host.isBlank() -> R.string.settings_slot_not_configured
        slot.healthOk == null -> R.string.settings_lan_health_unknown
        slot.healthOk -> R.string.settings_slot_healthy
        slot.healthRetrying -> R.string.settings_slot_retrying
        else -> R.string.settings_slot_offline
    },
)

internal fun validPort(text: String) = text.takeIf { it.all(Char::isDigit) }?.toIntOrNull()?.takeIf { it in 1..65535 }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotCard(
    slot: PlatformSlotState,
    showChannelSelector: Boolean,
    onApply: (String, Int) -> Unit,
    onTest: () -> Unit,
    onForget: () -> Unit,
    onSetChannel: (HostDeliveryChannel) -> Unit,
) {
    var hostDraft by rememberSaveable(slot.host) { mutableStateOf(slot.host) }
    var portDraft by rememberSaveable(slot.port) { mutableStateOf(slot.port.toString()) }
    val bridgeServerLocalIp = slot.macBridgeServerLocalIp

    ElevatedInfoCard {
        if (showChannelSelector) {
            ChoiceRow(stringResource(R.string.settings_mac_channel_lan), slot.channel == HostDeliveryChannel.LAN) {
                onSetChannel(HostDeliveryChannel.LAN)
            }
            ChoiceRow(stringResource(R.string.settings_mac_channel_bridge), slot.channel == HostDeliveryChannel.MAC_BRIDGE) {
                onSetChannel(HostDeliveryChannel.MAC_BRIDGE)
            }
            Spacer(Modifier.height(12.dp))
        }
        val isBridgeChannel = slot.channel == HostDeliveryChannel.MAC_BRIDGE
        if (isBridgeChannel && bridgeServerLocalIp != null) {
            Text(
                text = stringResource(R.string.settings_mac_bridge_android_ip_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = bridgeServerLocalIp,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
        }
        if (!isBridgeChannel) {
            val port = validPort(portDraft)
            val changed = hostDraft.trim() != slot.host || port != slot.port
            OutlinedTextField(
                value = hostDraft,
                onValueChange = { hostDraft = it },
                label = { Text(stringResource(R.string.settings_lan_host_label)) },
                placeholder = { Text(stringResource(R.string.settings_lan_host_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = portDraft,
                onValueChange = { portDraft = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = port == null,
                label = { Text(stringResource(R.string.settings_lan_port_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (port == null) {
                Text(stringResource(R.string.settings_invalid_port), color = MaterialTheme.colorScheme.error)
            }
            if (changed && slot.pairActive) {
                Text(stringResource(R.string.settings_change_endpoint_warning), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = touchClick { if (port != null) onApply(hostDraft.trim(), port) },
                    enabled = changed && port != null,
                ) {
                    Text(stringResource(R.string.settings_lan_apply))
                }
                OutlinedButton(
                    onClick = touchClick(onTest),
                    enabled = slot.host.isNotBlank() && !changed,
                ) {
                    Text(stringResource(R.string.settings_lan_test_health))
                }
            }
        }
        if (!isBridgeChannel) {
            Spacer(Modifier.height(6.dp))
            val link = slot.lanLinkStatus
            Text(
                text = stringResource(
                    when (link) {
                        LanLinkStatus.EXPIRED -> R.string.settings_slot_trust_lost
                        LanLinkStatus.UNPAIRED -> R.string.settings_lan_unpaired
                        LanLinkStatus.UNVERIFIED -> R.string.settings_lan_unverified
                        LanLinkStatus.VERIFIED -> R.string.settings_lan_trust_ok
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (link == LanLinkStatus.EXPIRED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (slot.pairActive) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = touchClick(onForget),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.settings_lan_forget_link))
            }
        }
        if (!isBridgeChannel && slot.healthOk == false && !slot.healthDetail.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = slot.healthDetail,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (!isBridgeChannel) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.settings_lan_security_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FunctionKeyboardSettings() {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < 28) {
        Text(stringResource(R.string.hid_unsupported))
        return
    }
    val keyboard = (context.applicationContext as DeckBridgeApplication).functionKeyboard
    val state by keyboard.state.collectAsStateWithLifecycle()
    fun launchBluetooth(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.hid_manual_pair, Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, R.string.hid_permission, Toast.LENGTH_LONG).show()
        }
    }
    fun pair() {
        launchBluetooth(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
    }
    val advertise = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && keyboard.state.value.enabled) pair()
        else if (!granted) Toast.makeText(context, R.string.hid_manual_pair, Toast.LENGTH_LONG).show()
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) keyboard.refresh()
    }
    SettingsSwitch(
        stringResource(R.string.hid_title), state.enabled, { enabled ->
            keyboard.enable(enabled)
            if (enabled && Build.VERSION.SDK_INT >= 31 &&
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) request.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }, hint = stringResource(R.string.hid_hint),
    )
    if (!state.enabled && state.message != R.string.hid_storage) return
    val host = state.selected?.let { state.hosts[it] }
    Text(
        listOfNotNull(stringResource(state.message), host).joinToString(" · "),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (!state.enabled) return
    if (state.selected != null || state.message == R.string.hid_registering) {
        OutlinedButton(onClick = touchClick { keyboard.disconnect() }) { Text(stringResource(R.string.hid_disconnect)) }
    } else {
        if (state.message == R.string.hid_choose || state.message == R.string.hid_empty) {
            OutlinedButton(onClick = touchClick {
                if (Build.VERSION.SDK_INT >= 31 &&
                    context.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
                ) advertise.launch(Manifest.permission.BLUETOOTH_ADVERTISE) else pair()
            }) { Text(stringResource(R.string.hid_discover)) }
        }
        OutlinedButton(onClick = touchClick { launchBluetooth(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) {
            Text(stringResource(R.string.hid_pair))
        }
        OutlinedButton(onClick = touchClick { keyboard.refresh() }) { Text(stringResource(R.string.hid_refresh)) }
        state.hosts.forEach { (address, label) ->
            OutlinedButton(onClick = touchClick { keyboard.select(address) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.hid_connect, label))
            }
        }
    }
}

@Composable
private fun SettingsSwitch(
    title: String,
    checked: Boolean,
    onChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    previewFeedback: Boolean? = null,
    inset: Boolean = false,
) {
    val toggle = touchClick(previewFeedback) { onChanged(!checked) }
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { toggle() })
            .padding(horizontal = if (inset) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun HostAutoDetectCard(
    state: AppState,
    onHostAutoDetectChanged: (Boolean) -> Unit,
) {
    ElevatedInfoCard {
        SettingsSwitch(
            stringResource(R.string.settings_host_auto_detect),
            state.hostPlatformSource == HostPlatformSource.AUTOMATIC,
            onHostAutoDetectChanged,
            hint = stringResource(R.string.settings_host_auto_detect_hint),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = state.hostDetectionDetail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KeyboardHostCompactCard(state: AppState) {
    ElevatedInfoCard {
        StatusRow(
            label = stringResource(R.string.label_connection_state),
            value = keyboardStatusLabel(state.physicalKeyboard.state),
            positive = state.physicalKeyboard.state == PhysicalKeyboardConnectionState.CONNECTED,
        )
        state.physicalKeyboard.deviceName?.let { name ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.label_device_name, name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        StatusRow(
            label = stringResource(R.string.label_host_platform),
            value = platformLabel(state.hostPlatform),
            positive = state.hostPlatform != HostPlatform.UNKNOWN,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.diag_external_list_title, state.inputDiagnostics.detectedExternalKeyboards.size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KeepKeyboardAwakeCard(
    keepAwake: Boolean,
    onChanged: (Boolean) -> Unit,
) {
    ElevatedInfoCard {
        SettingsSwitch(
            stringResource(R.string.settings_keep_keyboard_awake_title), keepAwake, onChanged,
            hint = stringResource(R.string.settings_keep_keyboard_awake_desc),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_keep_keyboard_awake_experimental),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RawTailCard(lines: List<RawDiagnosticLine>) {
    ElevatedInfoCard {
        Text(
            text = stringResource(R.string.settings_raw_tail_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (lines.isEmpty()) {
            Text(
                text = stringResource(R.string.raw_diagnostics_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            lines.take(RAW_TAIL_LINES).forEachIndexed { index, line ->
                if (index > 0) Spacer(Modifier.height(5.dp))
                val ch = when (line.channel) {
                    RawChannel.KEY -> "KEY"
                    RawChannel.MOTION -> "MOTION"
                }
                Text(
                    text = stringResource(R.string.raw_diagnostics_line, ch, line.summary),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeckActivationsCompactCard(entries: List<DeckActivationLogEntry>) {
    val locale = Locale.getDefault()
    val timeFormat = remember(locale) { DateFormat.getTimeInstance(DateFormat.SHORT, locale) }
    ElevatedInfoCard {
        if (entries.isEmpty()) {
            Text(
                text = stringResource(R.string.deck_activations_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            entries.forEachIndexed { index, entry ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.deck_activation_line,
                        entry.buttonLabel,
                        entry.resolvedShortcut,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = activationSourceLabel(entry.source),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = timeFormat.format(Date(entry.occurredAtEpochMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ElevatedInfoCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    positive: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            color = if (positive) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun keyboardStatusLabel(status: PhysicalKeyboardConnectionState): String = when (status) {
    PhysicalKeyboardConnectionState.DISCONNECTED -> stringResource(R.string.kb_state_disconnected)
    PhysicalKeyboardConnectionState.CONNECTING -> stringResource(R.string.kb_state_connecting)
    PhysicalKeyboardConnectionState.CONNECTED -> stringResource(R.string.kb_state_connected)
    PhysicalKeyboardConnectionState.ERROR -> stringResource(R.string.kb_state_error)
}

@Composable
private fun platformLabel(platform: HostPlatform): String = when (platform) {
    HostPlatform.WINDOWS -> stringResource(R.string.platform_windows)
    HostPlatform.MAC -> stringResource(R.string.platform_mac)
    HostPlatform.UNKNOWN -> stringResource(R.string.platform_unknown)
}

@Composable
private fun activationSourceLabel(source: ButtonTriggerSource): String = when (source) {
    ButtonTriggerSource.TOUCH -> stringResource(R.string.trigger_touch)
    ButtonTriggerSource.HARDWARE_KEY -> stringResource(R.string.trigger_hardware_key)
    ButtonTriggerSource.HARDWARE_KNOB -> stringResource(R.string.trigger_hardware_knob)
    ButtonTriggerSource.TOUCH_MIRROR_KNOB -> stringResource(R.string.trigger_touch_mirror_knob)
    ButtonTriggerSource.SIMULATED -> stringResource(R.string.trigger_simulated_activation)
}

@Composable
private fun AccessibilityServiceCard(onOpenAccessibilitySettings: () -> Unit) {
    ElevatedInfoCard {
        Text(
            text = stringResource(R.string.settings_accessibility_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = touchClick(onOpenAccessibilitySettings),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings_accessibility_open))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_accessibility_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun isAccessibilityServiceEnabled(context: android.content.Context): Boolean {
    val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        ?: return false
    val componentName = ComponentName(context, "com.example.deckbridge.accessibility.DeckBridgeAccessibilityService")
    return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.let { si -> si.packageName == componentName.packageName && si.name == componentName.className } }
}

private const val SETTINGS_ACTIVATIONS_VISIBLE = 8
private const val RAW_TAIL_LINES = 8
