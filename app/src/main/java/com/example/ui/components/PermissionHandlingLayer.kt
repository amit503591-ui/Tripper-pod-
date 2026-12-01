package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.DevicePermissionState
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson

/**
 * Compact action banner displayed on the Cockpit when required Bluetooth or Location permissions
 * are missing so riders can grant them in one tap before scanning or starting a ride.
 */
@Composable
fun PermissionSetupBanner(
    permissionState: DevicePermissionState,
    onOpenPermissionSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (permissionState.allCoreRidePermissionsGranted && permissionState.isBluetoothEnabled) return

    val headline = when {
        !permissionState.hasBluetoothPermissions && !permissionState.hasAnyLocationPermission ->
            "Bluetooth & Location Permissions Needed"
        !permissionState.hasBluetoothPermissions ->
            "Bluetooth Permission Required for Tripper Pod"
        !permissionState.hasAnyLocationPermission ->
            "GPS Location Permission Needed for Rides"
        else ->
            "Bluetooth Radio is Turned Off"
    }

    val subtitle = when {
        !permissionState.allCoreRidePermissionsGranted ->
            "Tap Setup to allow Android BLE device scanning, pairing, and live GPS navigation."
        else ->
            "Enable Bluetooth so Tripper Sync can discover and connect to your pod."
    }

    Surface(
        color = CopperAmber.copy(alpha = 0.14f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, CopperAmber.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .testTag("permission_setup_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CopperAmber.copy(alpha = 0.2f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = "Permissions Required",
                        tint = CopperAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onOpenPermissionSheet,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("open_permission_sheet_button")
            ) {
                Text("Setup")
            }
        }
    }
}

/**
 * Interactive checklist card showing live status and individual actions for Bluetooth,
 * Location, and Notification permissions (handling Android 8–11 vs Android 12+ rules).
 */
@Composable
fun PermissionChecklistCard(
    permissionState: DevicePermissionState,
    blePermanentlyDenied: Boolean,
    locationPermanentlyDenied: Boolean,
    onRequestAllCore: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (permissionState.allCoreRidePermissionsGranted && permissionState.isBluetoothEnabled) {
                    PodMint.copy(alpha = 0.45f)
                } else {
                    CopperAmber.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("permission_checklist_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = "Permissions Checklist",
                        tint = if (permissionState.allCoreRidePermissionsGranted) PodMint else CopperAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Bluetooth & Location Permissions",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isAndroid12Plus) {
                                "Android 12+ Nearby Devices + GPS access"
                            } else {
                                "Android 8–11 BLE scanning requires Location access"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                PermissionBadge(
                    label = if (permissionState.allCoreRidePermissionsGranted && permissionState.isBluetoothEnabled) {
                        "READY"
                    } else {
                        "ACTION"
                    },
                    isOk = permissionState.allCoreRidePermissionsGranted && permissionState.isBluetoothEnabled
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))

            // 1. Bluetooth Scanning & Connecting
            val btOk = permissionState.hasBluetoothPermissions && permissionState.isBluetoothEnabled
            val btStatusText = when {
                !permissionState.hasBluetoothPermissions && blePermanentlyDenied -> "BLOCKED"
                !permissionState.hasBluetoothPermissions -> "REQUIRED"
                !permissionState.isBluetoothEnabled -> "BT OFF"
                else -> "GRANTED"
            }
            val btButtonText = when {
                !permissionState.hasBluetoothPermissions && blePermanentlyDenied -> "Settings"
                !permissionState.hasBluetoothPermissions -> "Allow"
                !permissionState.isBluetoothEnabled -> "Turn On"
                else -> null
            }
            PermissionRowItem(
                icon = Icons.Filled.Bluetooth,
                title = if (isAndroid12Plus) "Nearby Bluetooth Devices" else "Bluetooth & BLE Radio",
                rationale = "Scans for Royal Enfield Tripper Pods, pairs over GATT, and streams live turn frames.",
                statusLabel = btStatusText,
                isGranted = btOk,
                actionLabel = btButtonText,
                actionTestTag = "perm_action_bluetooth",
                onAction = {
                    when {
                        !permissionState.hasBluetoothPermissions && blePermanentlyDenied -> onOpenAppSettings()
                        !permissionState.hasBluetoothPermissions -> onRequestBluetooth()
                        !permissionState.isBluetoothEnabled -> onEnableBluetooth()
                    }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Precise Location
            val locOk = permissionState.hasFineLocation && permissionState.isLocationServicesEnabled
            val locStatusText = when {
                !permissionState.hasAnyLocationPermission && locationPermanentlyDenied -> "BLOCKED"
                !permissionState.hasAnyLocationPermission -> "REQUIRED"
                !permissionState.hasFineLocation -> "APPROX"
                !permissionState.isLocationServicesEnabled -> "GPS OFF"
                else -> "GRANTED"
            }
            val locButtonText = when {
                !permissionState.hasAnyLocationPermission && locationPermanentlyDenied -> "Settings"
                !permissionState.hasFineLocation -> "Allow"
                !permissionState.isLocationServicesEnabled -> "Enable GPS"
                else -> null
            }
            PermissionRowItem(
                icon = Icons.Filled.LocationOn,
                title = "Precise GPS Location",
                rationale = if (isAndroid12Plus) {
                    "Powers live turn-by-turn routing, GPS speed-limit warnings, and trip distance logging."
                } else {
                    "Required by Android 8–11 to discover Bluetooth LE devices, plus GPS routing and trip logging."
                },
                statusLabel = locStatusText,
                isGranted = locOk,
                actionLabel = locButtonText,
                actionTestTag = "perm_action_location",
                onAction = {
                    when {
                        !permissionState.hasAnyLocationPermission && locationPermanentlyDenied -> onOpenAppSettings()
                        !permissionState.hasFineLocation -> onRequestLocation()
                        !permissionState.isLocationServicesEnabled -> onOpenLocationSettings()
                    }
                }
            )

            // 3. Notifications (Android 13+)
            if (isAndroid13Plus) {
                Spacer(modifier = Modifier.height(10.dp))
                PermissionRowItem(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Speed Alert & Sync Notifications",
                    rationale = "Shows visual speed-limit warnings and keeps BLE navigation active when the screen is off.",
                    statusLabel = if (permissionState.hasNotificationPermission) "GRANTED" else "OPTIONAL",
                    isGranted = permissionState.hasNotificationPermission,
                    actionLabel = if (permissionState.hasNotificationPermission) null else "Allow",
                    actionTestTag = "perm_action_notifications",
                    onAction = onRequestNotifications
                )
            }

            if (!permissionState.allCoreRidePermissionsGranted) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRequestAllCore,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("grant_all_permissions_button")
                    ) {
                        Text(stringResource(R.string.permissions_grant_all))
                    }
                    if (blePermanentlyDenied || locationPermanentlyDenied) {
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("open_app_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Open App Settings",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Modal bottom sheet presenting the full Bluetooth & Location permission onboarding/recovery flow
 * whenever the rider attempts to scan/connect without required permissions or taps the setup banner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionSetupModalSheet(
    permissionState: DevicePermissionState,
    blePermanentlyDenied: Boolean,
    locationPermanentlyDenied: Boolean,
    onDismiss: () -> Unit,
    onRequestAllCore: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("permission_setup_modal")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = stringResource(R.string.permissions_sheet_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.permissions_sheet_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            PermissionChecklistCard(
                permissionState = permissionState,
                blePermanentlyDenied = blePermanentlyDenied,
                locationPermanentlyDenied = locationPermanentlyDenied,
                onRequestAllCore = onRequestAllCore,
                onRequestBluetooth = onRequestBluetooth,
                onEnableBluetooth = onEnableBluetooth,
                onRequestLocation = onRequestLocation,
                onOpenLocationSettings = onOpenLocationSettings,
                onRequestNotifications = onRequestNotifications,
                onOpenAppSettings = onOpenAppSettings
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onOpenAppSettings,
                    modifier = Modifier.height(48.dp).testTag("modal_open_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.permissions_open_settings))
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp).testTag("modal_dismiss_permissions_button")
                ) {
                    Text(
                        if (permissionState.allCoreRidePermissionsGranted) "Done" else "Not Now"
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    rationale: String,
    statusLabel: String,
    isGranted: Boolean,
    actionLabel: String?,
    actionTestTag: String,
    onAction: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background((if (isGranted) PodMint else CopperAmber).copy(alpha = 0.16f))
        ) {
            Icon(
                imageVector = if (isGranted) Icons.Filled.CheckCircle else icon,
                contentDescription = title,
                tint = if (isGranted) PodMint else CopperAmber,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f, fill = false)
                )
                PermissionBadge(label = statusLabel, isOk = isGranted)
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = rationale,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(actionTestTag)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun PermissionBadge(label: String, isOk: Boolean) {
    val badgeColor: Color = when {
        isOk -> PodMint
        label == "BLOCKED" || label == "REQUIRED" -> SignalCrimson
        else -> CopperAmber
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(badgeColor.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        if (!isOk) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(11.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
        }
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = badgeColor
        )
    }
}
