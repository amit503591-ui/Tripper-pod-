package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.BleConnectionState
import com.example.domain.model.BleConnectionStatus
import com.example.domain.model.ClockTheme
import com.example.domain.model.DevicePermissionState
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.ScannedPodDevice
import com.example.domain.model.TripperPreferences
import com.example.ui.components.AppUpdateSection
import com.example.ui.components.BleDiagnosticsSection
import com.example.ui.components.PermissionChecklistCard
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PodBleScreen(
    bleState: BleConnectionState,
    permissionState: DevicePermissionState,
    blePermanentlyDenied: Boolean,
    locationPermanentlyDenied: Boolean,
    appUpdateState: AppUpdateState,
    preferences: TripperPreferences,
    onRequestAllCorePermissions: () -> Unit,
    onRequestBlePermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onRequestLocationPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String, String) -> Unit,
    onPairAndConnectDevice: (String, String) -> Unit,
    onSubmitPodPin: (String) -> Unit,
    onRequestShowPin: () -> Unit,
    onDismissPodPinPrompt: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onCopyBleDiagnostics: () -> Unit,
    onSelectGattCharacteristic: (String, String) -> Unit,
    onReconnectSavedPod: () -> Unit,
    onArmAutoReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForgetSavedPod: () -> Unit,
    onSyncClock: () -> Unit,
    onSendTestPulse: () -> Unit,
    onSetImperialUnits: (Boolean) -> Unit,
    onSetDialTheme: (PodDialTheme) -> Unit,
    onSetClockTheme: (ClockTheme) -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onSetNightMode: (NightDisplayMode) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetAutoRecordOnPodConnect: (Boolean) -> Unit,
    onSetVoicePromptsEnabled: (Boolean) -> Unit,
    onSetShowSpeedLimit: (Boolean) -> Unit,
    onSetSpeedAlertEnabled: (Boolean) -> Unit,
    onSetSpeedAlertToleranceKph: (Int) -> Unit,
    onSetAutoReroute: (Boolean) -> Unit,
    onSetSyncClockIdle: (Boolean) -> Unit,
    onSetUse24HourClock: (Boolean) -> Unit,
    onSetLowBatteryThresholdPct: (Int) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetShowAllBle: (Boolean) -> Unit,
    onSaveCustomUuids: (String, String) -> Unit,
    onSaveGithubUpdateRepo: (String) -> Unit,
    onResetGithubUpdateRepo: () -> Unit,
    onSetAutoCheckUpdatesOnLaunch: (Boolean) -> Unit,
    onSetIncludePrereleaseUpdates: (Boolean) -> Unit,
    onCheckForUpdates: (String) -> Unit,
    onOpenGitHubUrl: (String) -> Unit
) {
    var showUuidDialog by remember { mutableStateOf(false) }
    var showManualPinDialog by remember { mutableStateOf(false) }
    var showPermissionsSection by remember {
        mutableStateOf(!permissionState.allCoreRidePermissionsGranted || !permissionState.isBluetoothEnabled)
    }
    var showDisplaySection by remember { mutableStateOf(false) }
    var showUpdatesSection by remember {
        mutableStateOf(appUpdateState.status is AppUpdateStatus.UpdateAvailable)
    }
    var showAdvancedSection by remember(bleState.status == BleConnectionStatus.ERROR) {
        mutableStateOf(bleState.status == BleConnectionStatus.ERROR)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tripper Pod",
                    style = MaterialTheme.typography.headlineMedium
                )
            }

            // 1. Unified Hero Pod Connection & Scan Card
            item {
                PodHeroCard(
                    bleState = bleState,
                    preferences = preferences,
                    onStartScan = onStartScan,
                    onStopScan = onStopScan,
                    onReconnectSaved = onReconnectSavedPod,
                    onRetryTarget = { addr, name -> onConnectDevice(addr, name) },
                    onPairTarget = { addr, name -> onPairAndConnectDevice(addr, name) },
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onCopyDiagnostics = onCopyBleDiagnostics,
                    onArmAutoReconnect = onArmAutoReconnect,
                    onDisconnect = onDisconnect,
                    onForgetSaved = onForgetSavedPod,
                    onSyncClock = onSyncClock,
                    onSendTestPulse = onSendTestPulse,
                    onRequestShowPin = {
                        onRequestShowPin()
                        showManualPinDialog = true
                    },
                    onOpenPinDialog = { showManualPinDialog = true }
                )
            }

            // 2. Paired & Discovered Pods List (shown cleanly right below Hero Card)
            val relevantBonded = bleState.bondedDevices.filter {
                preferences.showAllBleDevices || it.isLikelyTripper || it.isSystemConnected
            }
            if (relevantBonded.isNotEmpty()) {
                item {
                    SectionLabel("PAIRED DEVICES", PodMint)
                }
                items(relevantBonded, key = { "bonded_${it.address}" }) { device ->
                    ScannedDeviceRow(
                        device = device,
                        isCurrentlyConnected = bleState.isConnected && bleState.connectedDeviceAddress == device.address,
                        isCurrentlyConnecting = bleState.isConnectingOrSyncing && bleState.connectedDeviceAddress == device.address,
                        onConnect = { onConnectDevice(device.address, device.name) },
                        onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                    )
                }
            }

            if (bleState.discoveredDevices.isNotEmpty()) {
                item {
                    SectionLabel("NEARBY PODS", CopperAmber)
                }
                items(bleState.discoveredDevices, key = { it.address }) { device ->
                    ScannedDeviceRow(
                        device = device,
                        isCurrentlyConnected = bleState.isConnected && bleState.connectedDeviceAddress == device.address,
                        isCurrentlyConnecting = bleState.isConnectingOrSyncing && bleState.connectedDeviceAddress == device.address,
                        onConnect = { onConnectDevice(device.address, device.name) },
                        onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                    )
                }
            }

            // 3. Essential Everyday Ride Settings (just 4 clear switches)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Essentials", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingSwitchRow(
                            title = "Auto-connect on ignition",
                            subtitle = "Links automatically when your bike turns on",
                            checked = preferences.autoReconnectOnIgnition,
                            onCheckedChange = onSetAutoReconnect
                        )
                        SettingSwitchRow(
                            title = "Auto-record trips on Pod link",
                            subtitle = "Starts & saves ride logs with ignition",
                            checked = preferences.autoRecordTripOnPodConnect,
                            onCheckedChange = onSetAutoRecordOnPodConnect
                        )
                        SettingSwitchRow(
                            title = "Helmet voice prompts",
                            subtitle = "Spoken turns over Bluetooth intercom or headset",
                            checked = preferences.voicePromptsEnabled,
                            onCheckedChange = onSetVoicePromptsEnabled
                        )
                        SettingSwitchRow(
                            title = "Speed limit alerts",
                            subtitle = "Show posted road limits and overspeed warning",
                            checked = preferences.speedAlertEnabled,
                            onCheckedChange = {
                                onSetShowSpeedLimit(it)
                                onSetSpeedAlertEnabled(it)
                            }
                        )
                        SettingSwitchRow(
                            title = "Use miles & mph",
                            subtitle = "Off for km & km/h",
                            checked = preferences.useImperialUnits,
                            onCheckedChange = onSetImperialUnits
                        )
                    }
                }
            }

            // 4. Collapsible: Permissions
            item {
                CollapsibleSettingsGroup(
                    title = "Permissions",
                    subtitle = if (permissionState.allCoreRidePermissionsGranted) {
                        "All ready"
                    } else {
                        "Bluetooth & GPS setup needed"
                    },
                    icon = Icons.Filled.Security,
                    accentColor = if (permissionState.allCoreRidePermissionsGranted) PodMint else CopperAmber,
                    expanded = showPermissionsSection,
                    onToggle = { showPermissionsSection = !showPermissionsSection }
                ) {
                    PermissionChecklistCard(
                        permissionState = permissionState,
                        blePermanentlyDenied = blePermanentlyDenied,
                        locationPermanentlyDenied = locationPermanentlyDenied,
                        onRequestAllCore = onRequestAllCorePermissions,
                        onRequestBluetooth = onRequestBlePermissions,
                        onEnableBluetooth = onRequestEnableBluetooth,
                        onRequestLocation = onRequestLocationPermissions,
                        onOpenLocationSettings = onOpenLocationSettings,
                        onRequestNotifications = onRequestNotificationPermission,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }

            // 5. Collapsible: Display & Themes
            item {
                CollapsibleSettingsGroup(
                    title = "Display & Themes",
                    subtitle = "${preferences.dialTheme.displayName} · ${preferences.nightDisplayMode.displayName}",
                    icon = Icons.Filled.Palette,
                    accentColor = CopperAmber,
                    expanded = showDisplaySection,
                    onToggle = { showDisplaySection = !showDisplaySection }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChipGroupSection(
                            label = "DISPLAY MODE",
                            entries = NightDisplayMode.entries,
                            selected = preferences.nightDisplayMode,
                            titleOf = { it.displayName },
                            onSelect = onSetNightMode
                        )
                        ChipGroupSection(
                            label = "ETA FORMAT",
                            entries = EtaDisplayMode.entries,
                            selected = preferences.etaDisplayMode,
                            titleOf = { it.displayName },
                            onSelect = onSetEtaMode
                        )
                        ChipGroupSection(
                            label = "CLOCK FACE",
                            entries = ClockTheme.entries,
                            selected = preferences.clockTheme,
                            titleOf = { it.displayName },
                            onSelect = onSetClockTheme
                        )
                        ChipGroupSection(
                            label = "POD BEZEL",
                            entries = PodDialTheme.entries,
                            selected = preferences.dialTheme,
                            titleOf = { it.displayName },
                            swatchColorOf = { Color(it.previewHex) },
                            onSelect = onSetDialTheme
                        )
                        if (preferences.showSpeedLimit && preferences.speedAlertEnabled) {
                            ChipGroupSection(
                                label = "SPEED ALERT BUFFER",
                                entries = listOf(0, 3, 5, 10),
                                selected = preferences.speedAlertToleranceKph,
                                titleOf = { if (it == 0) "Exact" else "+$it km/h" },
                                onSelect = onSetSpeedAlertToleranceKph
                            )
                        }
                        ChipGroupSection(
                            label = "CLOCK FORMAT",
                            entries = listOf(true, false),
                            selected = preferences.use24HourClock,
                            titleOf = { if (it) "24-Hour" else "12-Hour" },
                            onSelect = onSetUse24HourClock
                        )
                        ChipGroupSection(
                            label = "PHONE LOW-BATTERY ALERT",
                            entries = listOf(0, 15, 20, 30),
                            selected = preferences.lowBatteryAlertThresholdPct,
                            titleOf = { if (it == 0) "Off" else "$it%" },
                            onSelect = onSetLowBatteryThresholdPct
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingSwitchRow(
                            title = "Auto-reroute when off course",
                            subtitle = "Recalculates route automatically",
                            checked = preferences.autoReroute,
                            onCheckedChange = onSetAutoReroute
                        )
                        SettingSwitchRow(
                            title = "Keep Pod clock synced",
                            subtitle = "Updates idle clock time automatically",
                            checked = preferences.syncClockWhenIdle,
                            onCheckedChange = onSetSyncClockIdle
                        )
                        SettingSwitchRow(
                            title = "Keep screen awake",
                            subtitle = "Prevents dimming while mounted",
                            checked = preferences.keepScreenOn,
                            onCheckedChange = onSetKeepScreenOn
                        )
                    }
                }
            }

            // 6. Collapsible: App Updates
            item {
                val hasUpdate = appUpdateState.status is AppUpdateStatus.UpdateAvailable
                CollapsibleSettingsGroup(
                    title = "App Updates",
                    subtitle = if (hasUpdate) "New signed release available" else "Version ${appUpdateState.currentVersionName}",
                    icon = Icons.Filled.SystemUpdate,
                    accentColor = if (hasUpdate) PodMint else MaterialTheme.colorScheme.onSurfaceVariant,
                    expanded = showUpdatesSection,
                    onToggle = { showUpdatesSection = !showUpdatesSection }
                ) {
                    AppUpdateSection(
                        updateState = appUpdateState,
                        onSaveRepository = onSaveGithubUpdateRepo,
                        onResetToBuildRepo = onResetGithubUpdateRepo,
                        onSetAutoCheckOnLaunch = onSetAutoCheckUpdatesOnLaunch,
                        onSetIncludePrereleases = onSetIncludePrereleaseUpdates,
                        onCheckForUpdates = onCheckForUpdates,
                        onOpenGitHubUrl = onOpenGitHubUrl
                    )
                }
            }

            // 7. Collapsible: Advanced & Connection Troubleshooter
            item {
                CollapsibleSettingsGroup(
                    title = "Troubleshooter & Advanced BLE",
                    subtitle = if (bleState.status == BleConnectionStatus.ERROR) {
                        "Tap for GATT logs & Bluetooth fix"
                    } else {
                        "GATT inspector, custom UUIDs & packet log"
                    },
                    icon = Icons.Filled.Build,
                    accentColor = if (bleState.status == BleConnectionStatus.ERROR) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    expanded = showAdvancedSection,
                    onToggle = { showAdvancedSection = !showAdvancedSection }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BleDiagnosticsSection(
                            bleState = bleState,
                            onOpenBluetoothSettings = onOpenBluetoothSettings,
                            onCopyDiagnostics = onCopyBleDiagnostics,
                            onSelectCharacteristic = onSelectGattCharacteristic
                        )

                        SettingSwitchRow(
                            title = "Show all Bluetooth devices",
                            subtitle = "Include unnamed or DIY ESP32/nRF52 receivers",
                            checked = preferences.showAllBleDevices,
                            onCheckedChange = onSetShowAllBle
                        )

                        OutlinedButton(
                            onClick = { showUuidDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ble_uuid_config_button")
                        ) {
                            Icon(Icons.Filled.SettingsEthernet, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Custom GATT UUIDs")
                        }

                        if (bleState.packetHistory.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                text = "RECENT BLE PACKETS (${bleState.packetHistory.size})",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                            bleState.packetHistory.take(5).forEach { pkt ->
                                Column(modifier = Modifier.padding(vertical = 2.dp)) {
                                    Text(
                                        text = "${fmt.format(Date(pkt.timestampMs))} · ${pkt.label} (${pkt.byteCount}B)",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = if (pkt.deliveredOverBle) PodMint else CopperAmber
                                    )
                                    Text(
                                        text = pkt.hexPayload,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    if (showUuidDialog) {
        CustomUuidDialog(
            initialService = preferences.customServiceUuid,
            initialTx = preferences.customTxCharacteristicUuid,
            onDismiss = { showUuidDialog = false },
            onSave = { svc, tx ->
                onSaveCustomUuids(svc, tx)
                showUuidDialog = false
            }
        )
    }

    if (bleState.awaitingPodPin || showManualPinDialog) {
        TripperPodPinDialog(
            podName = bleState.connectedDeviceName ?: "Tripper Pod",
            onRequestShowPin = onRequestShowPin,
            onDismiss = {
                showManualPinDialog = false
                onDismissPodPinPrompt()
            },
            onSubmit = { pin ->
                showManualPinDialog = false
                onSubmitPodPin(pin)
            }
        )
    }
}

@Composable
private fun PodHeroCard(
    bleState: BleConnectionState,
    preferences: TripperPreferences,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onReconnectSaved: () -> Unit,
    onRetryTarget: (String, String) -> Unit,
    onPairTarget: (String, String) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onArmAutoReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForgetSaved: () -> Unit,
    onSyncClock: () -> Unit,
    onSendTestPulse: () -> Unit,
    onRequestShowPin: () -> Unit,
    onOpenPinDialog: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when {
                    bleState.isConnected -> PodMint.copy(alpha = 0.6f)
                    bleState.status == BleConnectionStatus.ERROR -> SignalCrimson.copy(alpha = 0.6f)
                    bleState.isConnectingOrSyncing -> CopperAmber.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
                shape = RoundedCornerShape(22.dp)
            )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                if (bleState.isConnected) PodMint.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.primaryContainer
                            )
                    ) {
                        Icon(
                            imageVector = if (bleState.isConnected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
                            contentDescription = "Tripper Pod Status",
                            tint = if (bleState.isConnected) PodMint else CopperAmber
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = bleState.connectedDeviceName
                                ?: preferences.savedPodName.ifBlank { "No Pod Connected" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (bleState.isConnected) {
                                val bat = bleState.podBatteryPercent?.let { " · Battery $it%" } ?: ""
                                val fw = bleState.podFirmwareRevision?.let { " · FW $it" } ?: ""
                                "Connected$bat$fw"
                            } else {
                                bleState.statusMessage
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                bleState.isConnected -> PodMint
                                bleState.status == BleConnectionStatus.ERROR -> SignalCrimson
                                bleState.isConnectingOrSyncing -> CopperAmber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (bleState.isConnected && bleState.isReDispProtocol) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "RE_DISP 20B",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PodMint,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(PodMint.copy(alpha = 0.14f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                                bleState.lastPodAckHex?.takeIf { it.isNotBlank() }?.let { ack ->
                                    Text(
                                        text = "RX: $ack",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                if (bleState.isScanning || bleState.isConnectingOrSyncing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = CopperAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (bleState.status == BleConnectionStatus.BONDING) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Enter the 6-digit PIN shown on your Tripper Pod display when Android prompts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CopperAmber
                )
            } else if (bleState.status == BleConnectionStatus.ERROR) {
                val targetAddr = bleState.connectedDeviceAddress?.takeIf { it.isNotBlank() }
                    ?: preferences.savedPodAddress.takeIf { it.isNotBlank() }
                val targetName = bleState.connectedDeviceName?.takeIf { it.isNotBlank() }
                    ?: preferences.savedPodName.ifBlank { "Tripper Pod" }
                val isBonded = bleState.bondStateLabel.contains("Paired", ignoreCase = true)
                val hint = com.example.data.ble.BleConnectionSupport.buildNoResponseHint(
                    lastGattErrorCode = bleState.lastGattErrorCode,
                    isBonded = isBonded
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = CopperAmber
                )
                if (targetAddr != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onPairTarget(targetAddr, targetName) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("hero_pair_pin_button")
                        ) { Text("Pair PIN", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { onRetryTarget(targetAddr, targetName) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("hero_retry_connect_button")
                        ) { Text("Retry", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = onOpenBluetoothSettings,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("hero_bt_settings_button")
                        ) { Text("BT", fontSize = 12.sp) }
                    }
                }
            }

            // Always-visible live connection trace while linking or on error
            if ((bleState.isConnectingOrSyncing || bleState.status == BleConnectionStatus.ERROR) &&
                bleState.diagnosticLogs.isNotEmpty()
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "LIVE CONNECTION TRACE",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    letterSpacing = 0.8.sp,
                                    color = if (bleState.status == BleConnectionStatus.ERROR) SignalCrimson else CopperAmber
                                )
                                bleState.lastGattErrorCode?.let { code ->
                                    Text(
                                        text = "GATT $code",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SignalCrimson
                                    )
                                }
                            }
                            TextButton(
                                onClick = onCopyDiagnostics,
                                modifier = Modifier.testTag("hero_copy_ble_log_button")
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy BLE Diagnostic Log",
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Log", fontSize = 11.sp)
                            }
                        }
                        val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                        bleState.diagnosticLogs.take(4).forEach { log ->
                            Text(
                                text = "${fmt.format(Date(log.timestampMs))} ${log.message}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = if (log.isError) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (bleState.isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSyncClock,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sync_clock_button")
                    ) { Text("Sync Clock") }
                    OutlinedButton(
                        onClick = onSendTestPulse,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("send_turn_pulse_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Turn")
                    }
                }
                if (bleState.isReDispProtocol) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRequestShowPin,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("redisp_show_pin_button")
                        ) { Text("Show PIN") }
                        OutlinedButton(
                            onClick = onOpenPinDialog,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("redisp_enter_pin_button")
                        ) { Text("Enter PIN") }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = GaugeIvory),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("disconnect_pod_button")
                ) {
                    Text("Disconnect")
                }
            } else if (bleState.isConnectingOrSyncing) {
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_connect_button")
                ) {
                    Text("Cancel Connection")
                }
            } else {
                Button(
                    onClick = { if (bleState.isScanning) onStopScan() else onStartScan() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("ble_scan_toggle_button")
                ) {
                    Icon(
                        if (bleState.isScanning) Icons.AutoMirrored.Filled.BluetoothSearching else Icons.Filled.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (bleState.isScanning) "Stop Searching" else "Find Tripper Pod")
                }

                if (preferences.savedPodAddress.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReconnectSaved,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("reconnect_saved_pod_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reconnect")
                        }
                        OutlinedButton(
                            onClick = onArmAutoReconnect,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp).testTag("arm_ignition_wait_button")
                        ) { Text("Auto-Wait") }
                        OutlinedButton(
                            onClick = onForgetSaved,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp).testTag("forget_saved_pod_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Forget Saved Pod", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleSettingsGroup(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(14.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text = text,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 10.sp,
        letterSpacing = 1.1.sp,
        color = color,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ScannedDeviceRow(
    device: ScannedPodDevice,
    isCurrentlyConnected: Boolean,
    isCurrentlyConnecting: Boolean,
    onConnect: () -> Unit,
    onPairAndConnect: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (device.isLikelyTripper) CopperAmber.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(16.dp)
            )
            .testTag("scanned_device_row")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isLikelyTripper) {
                        Text(
                            text = "TRIPPER",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = CopperAmber,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    if (device.isBonded) {
                        Text(
                            text = if (device.isSystemConnected) "LINKED" else "PAIRED",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = PodMint,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(PodMint.copy(alpha = 0.14f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${device.address} · ${device.deviceTypeLabel}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (device.rssi != 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, tint = PodMint, modifier = Modifier.size(13.dp))
                        Text(
                            text = "${device.rssi} dBm",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = PodMint
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!device.isBonded && !isCurrentlyConnected && !isCurrentlyConnecting) {
                    OutlinedButton(
                        onClick = onPairAndConnect,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) { Text(if (device.isLikelyTripper) "Pair PIN" else "Pair", fontSize = 12.sp) }
                }
                Button(
                    onClick = onConnect,
                    enabled = !isCurrentlyConnected && !isCurrentlyConnecting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = when {
                            isCurrentlyConnected -> "Synced"
                            isCurrentlyConnecting -> "Linking…"
                            else -> "Connect"
                        },
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ChipGroupSection(
    label: String,
    entries: List<T>,
    selected: T,
    titleOf: (T) -> String,
    swatchColorOf: ((T) -> Color)? = null,
    onSelect: (T) -> Unit
) {
    Column {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            entries.forEach { entry ->
                val swatch = swatchColorOf?.invoke(entry)
                FilterChip(
                    selected = entry == selected,
                    onClick = { onSelect(entry) },
                    leadingIcon = if (swatch != null) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                        }
                    } else null,
                    label = { Text(titleOf(entry), style = MaterialTheme.typography.labelMedium) }
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CustomUuidDialog(
    initialService: String,
    initialTx: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var serviceUuid by remember { mutableStateOf(initialService) }
    var txUuid by remember { mutableStateOf(initialTx) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom GATT UUIDs") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Leave blank for automatic Tripper Pod detection.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = serviceUuid,
                    onValueChange = { serviceUuid = it },
                    label = { Text("Service UUID") },
                    placeholder = { Text("0000ffe0-0000-1000-8000-00805f9b34fb") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = txUuid,
                    onValueChange = { txUuid = it },
                    label = { Text("TX Characteristic UUID") },
                    placeholder = { Text("0000ffe1-0000-1000-8000-00805f9b34fb") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(serviceUuid, txUuid) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TripperPodPinDialog(
    podName: String,
    onRequestShowPin: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var pinText by remember { mutableStateOf("") }
    val isValidPin = pinText.length in 4..6

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter Pod PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the 6-digit pairing PIN displayed on $podName. This sends command 0x20 over 01FF0101.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinText,
                    onValueChange = { raw ->
                        pinText = raw.filter { it.isDigit() }.take(6)
                    },
                    label = { Text("6-digit PIN") },
                    placeholder = { Text("123456") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    supportingText = {
                        Text(
                            text = "${pinText.length}/6 digits",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("redisp_pin_input")
                )
                OutlinedButton(
                    onClick = onRequestShowPin,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("redisp_resend_show_pin_button")
                ) {
                    Text("Re-send Show PIN (21 01)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(pinText) },
                enabled = isValidPin,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("redisp_submit_pin_button")
            ) {
                Text("Send PIN")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("redisp_cancel_pin_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
