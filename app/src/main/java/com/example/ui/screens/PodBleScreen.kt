package com.example.ui.screens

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.SignalCellularAlt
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AppUpdateState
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
    isNotificationAccessGranted: Boolean,
    isBridgeConnected: Boolean,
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
    onOpenBluetoothSettings: () -> Unit,
    onSelectGattCharacteristic: (String, String) -> Unit,
    onReconnectSavedPod: () -> Unit,
    onArmAutoReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForgetSavedPod: () -> Unit,
    onSyncClock: () -> Unit,
    onSendTestPulse: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetImperialUnits: (Boolean) -> Unit,
    onSetDialTheme: (PodDialTheme) -> Unit,
    onSetClockTheme: (ClockTheme) -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onSetNightMode: (NightDisplayMode) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetShowSpeedLimit: (Boolean) -> Unit,
    onSetSpeedAlertEnabled: (Boolean) -> Unit,
    onSetSpeedAlertToleranceKph: (Int) -> Unit,
    onSetShowCallOverlay: (Boolean) -> Unit,
    onSetShowMusicControls: (Boolean) -> Unit,
    onSetExternalBridge: (Boolean) -> Unit,
    onSetAutoReroute: (Boolean) -> Unit,
    onSetSyncClockIdle: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetShowAllBle: (Boolean) -> Unit,
    onSaveCustomUuids: (String, String) -> Unit,
    onSaveGithubUpdateRepo: (String) -> Unit,
    onCheckForUpdates: (String) -> Unit,
    onOpenGitHubUrl: (String) -> Unit
) {
    var showUuidDialog by remember { mutableStateOf(false) }
    var showPacketLog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tripper Pod BLE & Ride Settings",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Scan & pair your Royal Enfield Tripper Pod, configure ignition auto-reconnect, external map bridges, and pod themes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Dedicated Bluetooth & Location Permission Handling Checklist
            item {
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

            // Active Connected Pod / Ignition Auto-Reconnect Status Card
            item {
                ConnectedPodCard(
                    bleState = bleState,
                    preferences = preferences,
                    onReconnectSaved = onReconnectSavedPod,
                    onArmAutoReconnect = onArmAutoReconnect,
                    onDisconnect = onDisconnect,
                    onForgetSaved = onForgetSavedPod,
                    onSyncClock = onSyncClock,
                    onSendTestPulse = onSendTestPulse
                )
            }

            // Live BLE Scanner Card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "BLE Pod Scanner",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = bleState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (bleState.isScanning || bleState.isConnectingOrSyncing) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.5.dp,
                                    color = CopperAmber,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        if (bleState.status == BleConnectionStatus.ERROR || bleState.status == BleConnectionStatus.BONDING) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = if (bleState.status == BleConnectionStatus.ERROR) {
                                    SignalCrimson.copy(alpha = 0.14f)
                                } else {
                                    CopperAmber.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (bleState.status == BleConnectionStatus.BONDING) {
                                        "Check your Tripper Pod display for a 6-digit pairing PIN and confirm Android's Bluetooth pairing prompt."
                                    } else {
                                        bleState.statusMessage
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (bleState.status == BleConnectionStatus.ERROR) SignalCrimson else CopperAmber,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { if (bleState.isScanning) onStopScan() else onStartScan() },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("ble_scan_toggle_button")
                            ) {
                                Icon(
                                    if (bleState.isScanning) Icons.AutoMirrored.Filled.BluetoothSearching else Icons.Filled.Bluetooth,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (bleState.isScanning) "Stop Scan" else "Scan for Tripper Pod")
                            }
                            OutlinedButton(
                                onClick = { showUuidDialog = true },
                                modifier = Modifier.height(48.dp).testTag("ble_uuid_config_button")
                            ) {
                                Icon(Icons.Filled.SettingsEthernet, contentDescription = "Custom GATT UUIDs", modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        SettingSwitchRow(
                            title = "Show all BLE devices",
                            subtitle = "Include unnamed or DIY ESP32/nRF52 Tripper receivers",
                            checked = preferences.showAllBleDevices,
                            onCheckedChange = onSetShowAllBle
                        )
                    }
                }
            }

            // Already-Paired / Bonded Bluetooth Devices (essential when RE_DISP is already paired or stopped advertising)
            val relevantBonded = bleState.bondedDevices.filter {
                preferences.showAllBleDevices || it.isLikelyTripper || it.isSystemConnected
            }
            if (relevantBonded.isNotEmpty()) {
                item {
                    Text(
                        text = "ALREADY PAIRED IN ANDROID BLUETOOTH (${relevantBonded.size})",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.1.sp,
                        color = PodMint,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(relevantBonded, key = { "bonded_${it.address}" }) { device ->
                    ScannedDeviceRow(
                        device = device,
                        isCurrentlyConnected = bleState.isConnected && bleState.connectedDeviceAddress == device.address,
                        onConnect = { onConnectDevice(device.address, device.name) },
                        onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                    )
                }
            }

            // Discovered BLE Peripherals List
            if (bleState.discoveredDevices.isNotEmpty()) {
                item {
                    Text(
                        text = "NEARBY BLE PODS FOUND (${bleState.discoveredDevices.size})",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.1.sp,
                        color = CopperAmber,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(bleState.discoveredDevices, key = { it.address }) { device ->
                    ScannedDeviceRow(
                        device = device,
                        isCurrentlyConnected = bleState.isConnected && bleState.connectedDeviceAddress == device.address,
                        onConnect = { onConnectDevice(device.address, device.name) },
                        onPairAndConnect = { onPairAndConnectDevice(device.address, device.name) }
                    )
                }
            }

            // Tripper Connection Troubleshooter, Handshake Log & GATT Characteristic Picker
            item {
                BleDiagnosticsSection(
                    bleState = bleState,
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onSelectCharacteristic = onSelectGattCharacteristic
                )
            }

            // External Map Bridge (Google Maps / Mappls / Waze) & Background Call / Music HUD Card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isNotificationAccessGranted) PodMint.copy(alpha = 0.5f) else CopperAmber.copy(alpha = 0.5f),
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    if (isNotificationAccessGranted) Icons.Filled.CheckCircle else Icons.Filled.NotificationsActive,
                                    contentDescription = "Bridge Status",
                                    tint = if (isNotificationAccessGranted) PodMint else CopperAmber,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Maps, Call & Music Ride Bridge",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (isNotificationAccessGranted) {
                                            if (isBridgeConnected) "Active · Listening for Google Maps, Mappls, Waze, Calls & Media"
                                            else "Granted · Ready when maps or calls start"
                                        } else {
                                            "Grant Notification Access to mirror Google Maps/Mappls/Waze (online & offline) and show Caller Name + Answer HUD. On Android 13+ sideloaded APKs, enable App Info → ⋮ → Allow restricted settings first."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_notification_access_button")
                        ) {
                            Text(
                                if (isNotificationAccessGranted) "Manage Notification Access"
                                else "Enable Notification Bridge"
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        SettingSwitchRow(
                            title = "Mirror Google Maps / Mappls / Waze",
                            subtitle = "Works in both Online & Offline downloaded map modes",
                            checked = preferences.externalBridgeEnabled,
                            onCheckedChange = onSetExternalBridge
                        )
                        SettingSwitchRow(
                            title = "Caller Name & Answer HUD",
                            subtitle = "Show caller name & Answer/Decline without interrupting nav",
                            checked = preferences.showCallOverlay,
                            onCheckedChange = onSetShowCallOverlay
                        )
                        SettingSwitchRow(
                            title = "Background Music Controls",
                            subtitle = "Show non-intrusive track & play/pause bar on Cockpit",
                            checked = preferences.showMusicControls,
                            onCheckedChange = onSetShowMusicControls
                        )
                    }
                }
            }

            // Customization: Night Mode, ETA Mode, Clock Themes, Bezel Finish & Speed Limit
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Pod Display & Ride Customization", style = MaterialTheme.typography.titleLarge)

                        // Night Mode
                        ChipGroupSection(
                            label = "NIGHT & DISPLAY MODE",
                            entries = NightDisplayMode.entries,
                            selected = preferences.nightDisplayMode,
                            titleOf = { it.displayName },
                            onSelect = onSetNightMode
                        )

                        // Customizable ETA Mode
                        ChipGroupSection(
                            label = "ETA MODE (TIME & DISTANCE)",
                            entries = EtaDisplayMode.entries,
                            selected = preferences.etaDisplayMode,
                            titleOf = { it.displayName },
                            onSelect = onSetEtaMode
                        )

                        // Standby Clock Themes
                        ChipGroupSection(
                            label = "DEFAULT CLOCK THEME (WHEN IDLE)",
                            entries = ClockTheme.entries,
                            selected = preferences.clockTheme,
                            titleOf = { it.displayName },
                            onSelect = onSetClockTheme
                        )

                        // Pod Bezel Finish (8 Custom Themes with Color Swatches)
                        ChipGroupSection(
                            label = "TRIPPER POD CUSTOM BEZEL THEMES (${PodDialTheme.entries.size})",
                            entries = PodDialTheme.entries,
                            selected = preferences.dialTheme,
                            titleOf = { it.displayName },
                            swatchColorOf = { Color(it.previewHex) },
                            onSelect = onSetDialTheme
                        )

                        // Speed Limit Overspeed Tolerance Buffer
                        if (preferences.showSpeedLimit && preferences.speedAlertEnabled) {
                            ChipGroupSection(
                                label = "SPEED ALERT BUFFER TOLERANCE",
                                entries = listOf(0, 3, 5, 10),
                                selected = preferences.speedAlertToleranceKph,
                                titleOf = { if (it == 0) "Exact Limit" else "+$it km/h" },
                                onSelect = onSetSpeedAlertToleranceKph
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        SettingSwitchRow(
                            title = "Auto-Reconnect on Bike Ignition",
                            subtitle = "Automatically links when your Royal Enfield turns ON",
                            checked = preferences.autoReconnectOnIgnition,
                            onCheckedChange = onSetAutoReconnect
                        )
                        SettingSwitchRow(
                            title = "Show Road Speed Limit",
                            subtitle = "Live OSM posted speed limit badge on the Pod rim",
                            checked = preferences.showSpeedLimit,
                            onCheckedChange = onSetShowSpeedLimit
                        )
                        SettingSwitchRow(
                            title = "Visual Overspeed Alert & Notification",
                            subtitle = "Pulsing Pod halo, Cockpit warning banner & heads-up alert when exceeding GPS speed limit",
                            checked = preferences.speedAlertEnabled,
                            onCheckedChange = onSetSpeedAlertEnabled
                        )
                        SettingSwitchRow(
                            title = "Imperial Units (mi / mph)",
                            subtitle = "Switch between km/h and mph on Pod & Cockpit",
                            checked = preferences.useImperialUnits,
                            onCheckedChange = onSetImperialUnits
                        )
                        SettingSwitchRow(
                            title = "Auto-Reroute When Off-Course",
                            subtitle = "Recalculates via OSRM when online",
                            checked = preferences.autoReroute,
                            onCheckedChange = onSetAutoReroute
                        )
                        SettingSwitchRow(
                            title = "Sync Clock When Idle",
                            subtitle = "Keeps Pod clock accurate when not navigating",
                            checked = preferences.syncClockWhenIdle,
                            onCheckedChange = onSetSyncClockIdle
                        )
                        SettingSwitchRow(
                            title = "Keep Screen Awake on Cockpit",
                            subtitle = "Prevents screen timeout while mounted on handlebars",
                            checked = preferences.keepScreenOn,
                            onCheckedChange = onSetKeepScreenOn
                        )
                    }
                }
            }

            // Live BLE Protocol Packet Inspector
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showPacketLog = !showPacketLog }
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Code, contentDescription = null, tint = CopperAmber, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Live BLE Packet Telemetry (${bleState.packetHistory.size})", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = if (showPacketLog) "HIDE" else "INSPECT",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (showPacketLog) {
                            Spacer(modifier = Modifier.height(10.dp))
                            if (bleState.packetHistory.isEmpty()) {
                                Text(
                                    text = "No frames encoded yet. Tap 'Send Turn Pulse' or start navigation to inspect raw BLE GATT hex packets.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                                bleState.packetHistory.take(8).forEach { pkt ->
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${fmt.format(Date(pkt.timestampMs))} · ${pkt.label}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = if (pkt.deliveredOverBle) PodMint else CopperAmber
                                            )
                                            Text(
                                                text = if (pkt.deliveredOverBle) "TX ${pkt.byteCount}B" else "LOCAL ${pkt.byteCount}B",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = pkt.hexPayload,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Play-Protect-compliant GitHub Releases App Update Checker
            item {
                AppUpdateSection(
                    updateState = appUpdateState,
                    onSaveRepository = onSaveGithubUpdateRepo,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenGitHubUrl = onOpenGitHubUrl
                )
            }

            item {
                Text(
                    text = "Independent BLE navigation companion for Royal Enfield Tripper Pod & compatible UART displays.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 20.dp)
                )
            }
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
}

@Composable
private fun ConnectedPodCard(
    bleState: BleConnectionState,
    preferences: TripperPreferences,
    onReconnectSaved: () -> Unit,
    onArmAutoReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onForgetSaved: () -> Unit,
    onSyncClock: () -> Unit,
    onSendTestPulse: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (bleState.isConnected) PodMint.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                RoundedCornerShape(20.dp)
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (bleState.isConnected) PodMint.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.primaryContainer
                            )
                    ) {
                        Icon(
                            if (bleState.isConnected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
                            contentDescription = "Pod Connection",
                            tint = if (bleState.isConnected) PodMint else CopperAmber
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = bleState.connectedDeviceName
                                ?: preferences.savedPodName.ifBlank { "No Pod Paired Yet" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val addr = bleState.connectedDeviceAddress ?: preferences.savedPodAddress
                        val meta = if (bleState.isConnected) {
                            val batText = bleState.podBatteryPercent?.let { " · Bat $it%" } ?: ""
                            "MTU ${bleState.negotiatedMtu} · TX ${bleState.packetsTransmitted} pkts" +
                                (bleState.rssiDbm?.let { " · ${it}dBm" } ?: "") + batText
                        } else if (bleState.isWaitingForBike) {
                            "Armed · Waiting for bike ignition ON"
                        } else if (addr.isNotBlank()) {
                            "Saved MAC: $addr"
                        } else {
                            "Turn bike ignition ON and tap Scan below"
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (bleState.isConnected) PodMint else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSyncClock,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("sync_clock_button")
                ) {
                    Text("Sync Clock", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = onSendTestPulse,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("send_turn_pulse_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Turn Pulse", fontSize = 13.sp)
                }
            }

            if (bleState.isConnected) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onDisconnect,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = GaugeIvory),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("disconnect_pod_button")
                ) {
                    Text("Disconnect Tripper Pod")
                }
            } else if (preferences.savedPodAddress.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onReconnectSaved,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("reconnect_saved_pod_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reconnect")
                    }
                    OutlinedButton(
                        onClick = onArmAutoReconnect,
                        modifier = Modifier.height(48.dp).testTag("arm_ignition_wait_button")
                    ) {
                        Text("Auto-Wait")
                    }
                    OutlinedButton(
                        onClick = onForgetSaved,
                        modifier = Modifier.height(48.dp).testTag("forget_saved_pod_button")
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Forget Saved Pod", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedDeviceRow(
    device: ScannedPodDevice,
    isCurrentlyConnected: Boolean,
    onConnect: () -> Unit,
    onPairAndConnect: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (device.isLikelyTripper) CopperAmber.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(14.dp)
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
                            text = if (device.isSystemConnected) "OS LINKED" else "PAIRED",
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
                        text = device.address,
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
                if (!device.isBonded && !isCurrentlyConnected) {
                    OutlinedButton(
                        onClick = onPairAndConnect,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Pair", fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onConnect,
                    enabled = !isCurrentlyConnected,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isCurrentlyConnected) "Synced" else "Connect", fontSize = 12.sp)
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
            letterSpacing = 1.1.sp,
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
            .padding(vertical = 4.dp),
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
        title = { Text("Custom Tripper GATT UUIDs") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Leave blank to auto-detect Royal Enfield FFE0/FFE1 or Nordic UART Service.",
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
