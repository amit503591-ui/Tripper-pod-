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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ble.BleConnectionSupport
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.BleConnectionState
import com.example.domain.model.BleConnectionStatus
import com.example.domain.model.DevicePermissionState
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ScannedPodDevice
import com.example.domain.model.TripperPreferences
import com.example.ui.components.BleDiagnosticsSection
import com.example.ui.components.PermissionSetupBanner
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Simple Light-Mode Tripper Pod Screen.
 * - When disconnected: acts as the clean entry screen; connecting opens Home automatically.
 * - When connected: shows Pod status, RE_DISP PIN controls, essential toggles, and Disconnect.
 */
@Composable
fun PodBleScreen(
    bleState: BleConnectionState,
    permissionState: DevicePermissionState,
    preferences: TripperPreferences,
    appUpdateState: AppUpdateState,
    isConnectGateMode: Boolean,
    onOpenPermissionSheet: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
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
    onDisconnect: () -> Unit,
    onForgetSavedPod: () -> Unit,
    onSendTestPulse: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onSetImperialUnits: (Boolean) -> Unit,
    onSetUse24HourClock: (Boolean) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onSetShowCallerName: (Boolean) -> Unit,
    onSendTestCaller: () -> Unit,
    isNotificationAccessEnabled: Boolean,
    onOpenNotificationAccessSettings: () -> Unit,
    onSetShowAllBle: (Boolean) -> Unit
) {
    var showManualPinDialog by remember { mutableStateOf(false) }
    var showTroubleshooter by remember(bleState.status == BleConnectionStatus.ERROR) {
        mutableStateOf(bleState.status == BleConnectionStatus.ERROR)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(if (isConnectGateMode) 28.dp else 10.dp))
                Text(
                    text = if (isConnectGateMode) "Tripper Sync" else "Tripper Pod",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (isConnectGateMode) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Connect your Royal Enfield Tripper Pod to open Home.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Show permissions banner only when needed
            if (!permissionState.allCoreRidePermissionsGranted || !permissionState.isBluetoothEnabled) {
                item {
                    PermissionSetupBanner(
                        permissionState = permissionState,
                        onOpenPermissionSheet = if (!permissionState.isBluetoothEnabled && permissionState.allCoreRidePermissionsGranted) {
                            onRequestEnableBluetooth
                        } else {
                            onOpenPermissionSheet
                        }
                    )
                }
            }

            // Main Pod Connect / Status Card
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
                    onDisconnect = onDisconnect,
                    onForgetSaved = onForgetSavedPod,
                    onSendTestPulse = onSendTestPulse,
                    onRequestShowPin = {
                        onRequestShowPin()
                        showManualPinDialog = true
                    },
                    onOpenPinDialog = { showManualPinDialog = true }
                )
            }

            // Button-only App Updates card (never shows any repository link or slug)
            item {
                AppUpdateButtonCard(
                    appUpdateState = appUpdateState,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenUpdateDialog = onOpenUpdateDialog
                )
            }

            // Paired & Nearby Pod lists when connecting
            if (!bleState.isConnected) {
                val relevantBonded = bleState.bondedDevices.filter {
                    preferences.showAllBleDevices || it.isLikelyTripper || it.isSystemConnected
                }
                if (relevantBonded.isNotEmpty()) {
                    item { SectionLabel("PAIRED DEVICES", PodMint) }
                    items(relevantBonded, key = { "bonded_${it.address}" }) { device ->
                        ScannedDeviceRow(
                            device = device,
                            isCurrentlyConnecting = bleState.isConnectingOrSyncing && bleState.connectedDeviceAddress == device.address,
                            onConnect = { onConnectDevice(device.address, device.name) },
                            onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                        )
                    }
                }

                if (bleState.discoveredDevices.isNotEmpty()) {
                    item { SectionLabel("NEARBY PODS", CopperAmber) }
                    items(bleState.discoveredDevices, key = { it.address }) { device ->
                        ScannedDeviceRow(
                            device = device,
                            isCurrentlyConnecting = bleState.isConnectingOrSyncing && bleState.connectedDeviceAddress == device.address,
                            onConnect = { onConnectDevice(device.address, device.name) },
                            onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                        )
                    }
                }
            }

            // Turn-by-Turn, Caller Name & Connection Settings (no custom dials / themes)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Settings", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingSwitchRow(
                            title = "Auto-connect on ignition",
                            subtitle = "Reconnect when your bike turns on",
                            checked = preferences.autoReconnectOnIgnition,
                            onCheckedChange = onSetAutoReconnect
                        )
                        SettingSwitchRow(
                            title = "Use miles & mph",
                            subtitle = "Off for km & km/h",
                            checked = preferences.useImperialUnits,
                            onCheckedChange = onSetImperialUnits
                        )
                        SettingSwitchRow(
                            title = "24-hour clock",
                            subtitle = "Off for 12-hour AM/PM format",
                            checked = preferences.use24HourClock,
                            onCheckedChange = onSetUse24HourClock
                        )
                        SettingSwitchRow(
                            title = "Show caller name on Pod",
                            subtitle = "Sends call icon (0x40 0x05) to Pod via Notification Access.",
                            checked = preferences.showCallOverlay,
                            onCheckedChange = onSetShowCallerName
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Notification Access", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (isNotificationAccessEnabled) {
                                        "Enabled — mirrors caller names and Google Maps / Mappls / Waze turns."
                                    } else {
                                        "Required for auto caller names & map mirroring. On Android 13+ sideloaded APKs, allow restricted settings in App Info first (may trigger Play Protect warnings)."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isNotificationAccessEnabled) PodMint else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenNotificationAccessSettings,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("notification_access_button")
                            ) {
                                Text(if (isNotificationAccessEnabled) "Manage" else "Enable", fontSize = 12.sp)
                            }
                        }
                        if (bleState.isConnected && preferences.showCallOverlay) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onSendTestCaller,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("test_caller_alert_button")
                            ) {
                                Icon(
                                    Icons.Filled.Call,
                                    contentDescription = "Test Caller Alert",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test Caller Alert")
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "ETA DISPLAY",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EtaDisplayMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.etaDisplayMode == mode,
                                    onClick = { onSetEtaMode(mode) },
                                    label = {
                                        Text(
                                            text = mode.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pod_eta_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Compact Troubleshooting Group
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable { showTroubleshooter = !showTroubleshooter },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Filled.Build,
                                    contentDescription = null,
                                    tint = if (bleState.status == BleConnectionStatus.ERROR) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text("Troubleshooting", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Pairing tips, Bluetooth logs & device filter",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showTroubleshooter) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (showTroubleshooter) "Collapse" else "Expand",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = showTroubleshooter) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(4.dp))
                                BleDiagnosticsSection(
                                    bleState = bleState,
                                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                                    onCopyDiagnostics = onCopyBleDiagnostics,
                                    onSelectCharacteristic = onSelectGattCharacteristic
                                )
                                SettingSwitchRow(
                                    title = "Show all Bluetooth devices",
                                    subtitle = "Include unnamed devices during scan",
                                    checked = preferences.showAllBleDevices,
                                    onCheckedChange = onSetShowAllBle
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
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
    onDisconnect: () -> Unit,
    onForgetSaved: () -> Unit,
    onSendTestPulse: () -> Unit,
    onRequestShowPin: () -> Unit,
    onOpenPinDialog: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when {
                    bleState.isConnected -> PodMint.copy(alpha = 0.55f)
                    bleState.status == BleConnectionStatus.ERROR -> SignalCrimson.copy(alpha = 0.55f)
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
                                if (bleState.isConnected) MaterialTheme.colorScheme.secondaryContainer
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
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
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
                val hint = BleConnectionSupport.buildNoResponseHint(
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

            if ((bleState.isConnectingOrSyncing || bleState.status == BleConnectionStatus.ERROR) &&
                bleState.diagnosticLogs.isNotEmpty()
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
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
                                    text = "LIVE TRACE",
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
                OutlinedButton(
                    onClick = onSendTestPulse,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("send_turn_pulse_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Turn Arrow")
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
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = Color.White),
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
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("ble_scan_toggle_button")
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
private fun AppUpdateButtonCard(
    appUpdateState: AppUpdateState,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    val status = appUpdateState.status
    val isChecking = status is AppUpdateStatus.Checking
    val hasUpdate = status is AppUpdateStatus.UpdateAvailable
    val statusText = when (status) {
        AppUpdateStatus.Idle -> "Version ${appUpdateState.currentVersionName}"
        AppUpdateStatus.Checking -> "Checking for updates…"
        is AppUpdateStatus.UpToDate -> "Up to date (${status.latestTag})"
        is AppUpdateStatus.UpdateAvailable -> "Update available: ${status.release.tagName}"
        is AppUpdateStatus.Error -> status.message
    }
    val statusColor = when (status) {
        is AppUpdateStatus.UpdateAvailable -> PodMint
        is AppUpdateStatus.UpToDate -> PodMint
        is AppUpdateStatus.Error -> SignalCrimson
        AppUpdateStatus.Checking -> CopperAmber
        AppUpdateStatus.Idle -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (hasUpdate) PodMint.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasUpdate) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = "App Updates",
                        tint = if (hasUpdate) PodMint else CopperAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("App Updates", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isChecking) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = CopperAmber,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Button(
                    onClick = if (hasUpdate) onOpenUpdateDialog else onCheckForUpdates,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("check_updates_button")
                ) {
                    Text(if (hasUpdate) "View Update" else "Check for Updates", fontSize = 12.sp)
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
    isCurrentlyConnecting: Boolean,
    onConnect: () -> Unit,
    onPairAndConnect: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (device.isLikelyTripper) CopperAmber.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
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
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${device.address} · ${device.deviceTypeLabel}" +
                        if (device.rssi != 0) " · ${device.rssi} dBm" else "",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!device.isBonded && !isCurrentlyConnecting) {
                    OutlinedButton(
                        onClick = onPairAndConnect,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp)
                    ) { Text(if (device.isLikelyTripper) "Pair PIN" else "Pair", fontSize = 12.sp) }
                }
                Button(
                    onClick = onConnect,
                    enabled = !isCurrentlyConnecting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isCurrentlyConnecting) "Linking…" else "Connect", fontSize = 12.sp)
                }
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
