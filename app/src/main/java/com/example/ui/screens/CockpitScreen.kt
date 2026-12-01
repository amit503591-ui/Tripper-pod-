package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BatteryUnknown
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.Battery4Bar
import androidx.compose.material.icons.filled.Battery6Bar
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ActiveRoute
import com.example.domain.model.ActiveTripRecorderState
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.BleConnectionState
import com.example.domain.model.ClockTheme
import com.example.domain.model.DevicePermissionState
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.GpsFix
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.NowPlayingHud
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.domain.model.SavedDestination
import com.example.domain.model.TripperPreferences
import com.example.ui.components.PermissionSetupBanner
import com.example.ui.components.RouteMapCanvas
import com.example.ui.components.TripperPodDial
import com.example.ui.components.formatCustomEtaText
import com.example.ui.theme.BarlowCondensedFamily
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SteelDim
import com.example.ui.theme.SteelMuted
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CockpitScreen(
    podDisplay: PodDisplayState,
    bleState: BleConnectionState,
    permissionState: DevicePermissionState,
    appUpdateState: AppUpdateState,
    gpsFix: GpsFix,
    activeRoute: ActiveRoute?,
    activeTripRecorder: ActiveTripRecorderState,
    preferences: TripperPreferences,
    incomingCall: IncomingCallHud?,
    nowPlaying: NowPlayingHud,
    isSpeedAlertDismissed: Boolean,
    isBridgeGranted: Boolean,
    isOnline: Boolean,
    hasOfflineRoute: Boolean,
    offlineRouteTitle: String,
    isExpandedScreen: Boolean,
    onSelectMode: (PodMode) -> Unit,
    onSelectClockTheme: (ClockTheme) -> Unit,
    onSelectDialTheme: (PodDialTheme) -> Unit,
    onCycleNightMode: () -> Unit,
    onCycleEtaMode: () -> Unit,
    onOpenNavigate: () -> Unit,
    onOpenTrips: () -> Unit,
    onOpenPodBle: () -> Unit,
    onOpenPermissionSheet: () -> Unit,
    onResumeOfflineRoute: () -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onAnswerCall: () -> Unit,
    onDeclineCall: () -> Unit,
    onDismissSpeedAlert: () -> Unit,
    onMediaPrev: () -> Unit,
    onMediaPlayPause: () -> Unit,
    onMediaNext: () -> Unit,
    onRefreshBattery: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth()) {
            // Top Instrument Status Strip
            CockpitStatusHeader(
                bleState = bleState,
                gpsFix = gpsFix,
                isOnline = isOnline,
                nightMode = preferences.nightDisplayMode,
                onTapBle = onOpenPodBle,
                onTapGps = onRequestLocationPermission,
                onCycleNightMode = onCycleNightMode
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Dedicated Tripper Pod Battery Status Monitor on the Main Dashboard
            PodBatteryMonitorStrip(
                bleState = bleState,
                onRefreshBattery = onRefreshBattery,
                onOpenPodBle = onOpenPodBle
            )

            // Dedicated Bluetooth & Location Permission Handling Banner
            if (!permissionState.allCoreRidePermissionsGranted || !permissionState.isBluetoothEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                PermissionSetupBanner(
                    permissionState = permissionState,
                    onOpenPermissionSheet = onOpenPermissionSheet
                )
            }

            // One-tap GitHub Update Ready/Available Banner
            val updateBannerTag = when (val st = appUpdateState.status) {
                is AppUpdateStatus.UpdateAvailable -> "New GitHub Release ${st.release.tagName} available"
                is AppUpdateStatus.ReadyToInstall -> "Release ${st.release.tagName} ready to install"
                else -> null
            }
            if (updateBannerTag != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = PodMint.copy(alpha = 0.13f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PodMint.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenPodBle)
                        .testTag("cockpit_update_available_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = "App Update Available",
                                tint = PodMint,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = updateBannerTag,
                                style = MaterialTheme.typography.titleSmall,
                                color = PodMint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "UPDATE →",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PodMint
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // High-Visibility Visual Overspeed Notification Banner (GPS speed > road speed limit)
            val showSpeedAlertBanner = preferences.showSpeedLimit &&
                preferences.speedAlertEnabled &&
                !isSpeedAlertDismissed &&
                podDisplay.isExceedingSpeedLimit(preferences.speedAlertToleranceKph)
            AnimatedVisibility(
                visible = showSpeedAlertBanner,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                SpeedLimitAlertBanner(
                    podDisplay = podDisplay,
                    useImperialUnits = preferences.useImperialUnits,
                    toleranceKph = preferences.speedAlertToleranceKph,
                    onDismiss = onDismissSpeedAlert
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Live Trip Recording Pill (tapping jumps to Trip History & Logbook)
            AnimatedVisibility(
                visible = activeTripRecorder.isRecording,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                ActiveTripPillBar(
                    recorder = activeTripRecorder,
                    useImperialUnits = preferences.useImperialUnits,
                    onClick = onOpenTrips
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Non-interrupting Incoming Caller Overlay (never covers the Pod Turn Dial!)
            AnimatedVisibility(
                visible = preferences.showCallOverlay && incomingCall != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                incomingCall?.let { call ->
                    IncomingCallHudCard(
                        call = call,
                        onAnswer = onAnswerCall,
                        onDecline = onDeclineCall
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            // Pod Mode Selector: Clock | Compass (Direction Only) | Nav
            PodModeSwitcher(
                currentMode = podDisplay.podMode,
                hasActiveNav = activeRoute != null || podDisplay.isNavigating,
                onSelectMode = onSelectMode
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (isExpandedScreen) {
                // Canonical Tablet/Foldable Two-Pane Cockpit Layout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        TripperPodDial(
                            displayState = podDisplay,
                            isBleConnected = bleState.isConnected,
                            useImperialUnits = preferences.useImperialUnits,
                            dialTheme = preferences.dialTheme,
                            clockTheme = preferences.clockTheme,
                            etaDisplayMode = preferences.etaDisplayMode,
                            nightMode = preferences.nightDisplayMode,
                            showSpeedLimit = preferences.showSpeedLimit,
                            speedAlertEnabled = preferences.speedAlertEnabled,
                            speedAlertToleranceKph = preferences.speedAlertToleranceKph,
                            modifier = Modifier.size(310.dp)
                        )
                        if (podDisplay.podMode == PodMode.CLOCK) {
                            Spacer(modifier = Modifier.height(12.dp))
                            ClockThemeSelectorRow(
                                selected = preferences.clockTheme,
                                onSelect = onSelectClockTheme
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            PodBezelThemeSelectorRow(
                                selected = preferences.dialTheme,
                                onSelect = onSelectDialTheme
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1.1f)) {
                        CockpitTelemetryDeck(
                            podDisplay = podDisplay,
                            activeRoute = activeRoute,
                            gpsFix = gpsFix,
                            preferences = preferences,
                            isBridgeGranted = isBridgeGranted,
                            hasOfflineRoute = hasOfflineRoute,
                            offlineRouteTitle = offlineRouteTitle,
                            onCycleEtaMode = onCycleEtaMode,
                            onOpenNavigate = onOpenNavigate,
                            onOpenPodBle = onOpenPodBle,
                            onResumeOfflineRoute = onResumeOfflineRoute,
                            onSelectRecent = onSelectRecent,
                            onStopNavigation = onStopNavigation,
                            onReroute = onReroute,
                            onPrevStep = onPrevStep,
                            onNextStep = onNextStep
                        )
                    }
                }
            } else {
                // Compact Handheld Layout
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TripperPodDial(
                        displayState = podDisplay,
                        isBleConnected = bleState.isConnected,
                        useImperialUnits = preferences.useImperialUnits,
                        dialTheme = preferences.dialTheme,
                        clockTheme = preferences.clockTheme,
                        etaDisplayMode = preferences.etaDisplayMode,
                        nightMode = preferences.nightDisplayMode,
                        showSpeedLimit = preferences.showSpeedLimit,
                        speedAlertEnabled = preferences.speedAlertEnabled,
                        speedAlertToleranceKph = preferences.speedAlertToleranceKph,
                        modifier = Modifier.size(286.dp)
                    )
                }

                if (podDisplay.podMode == PodMode.CLOCK) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ClockThemeSelectorRow(
                        selected = preferences.clockTheme,
                        onSelect = onSelectClockTheme
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    PodBezelThemeSelectorRow(
                        selected = preferences.dialTheme,
                        onSelect = onSelectDialTheme
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                CockpitTelemetryDeck(
                    podDisplay = podDisplay,
                    activeRoute = activeRoute,
                    gpsFix = gpsFix,
                    preferences = preferences,
                    isBridgeGranted = isBridgeGranted,
                    hasOfflineRoute = hasOfflineRoute,
                    offlineRouteTitle = offlineRouteTitle,
                    onCycleEtaMode = onCycleEtaMode,
                    onOpenNavigate = onOpenNavigate,
                    onOpenPodBle = onOpenPodBle,
                    onResumeOfflineRoute = onResumeOfflineRoute,
                    onSelectRecent = onSelectRecent,
                    onStopNavigation = onStopNavigation,
                    onReroute = onReroute,
                    onPrevStep = onPrevStep,
                    onNextStep = onNextStep
                )
            }

            // Background Music Control Strip (Never interrupts navigation!)
            if (preferences.showMusicControls) {
                Spacer(modifier = Modifier.height(12.dp))
                MusicControlBar(
                    nowPlaying = nowPlaying,
                    onPrevious = onMediaPrev,
                    onPlayPause = onMediaPlayPause,
                    onNext = onMediaNext
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CockpitStatusHeader(
    bleState: BleConnectionState,
    gpsFix: GpsFix,
    isOnline: Boolean,
    nightMode: NightDisplayMode,
    onTapBle: () -> Unit,
    onTapGps: () -> Unit,
    onCycleNightMode: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // BLE Pod Status Chip
        val bleColor = when {
            bleState.isConnected -> PodMint
            bleState.isWaitingForBike || bleState.isScanning -> CopperAmber
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        val bleIcon = when {
            bleState.isConnected -> Icons.Filled.BluetoothConnected
            bleState.isWaitingForBike || bleState.isScanning -> Icons.AutoMirrored.Filled.BluetoothSearching
            else -> Icons.Filled.BluetoothDisabled
        }
        val bleLabel = when {
            bleState.isConnected -> {
                val bat = bleState.podBatteryPercent?.let { " · $it%" } ?: ""
                "POD SYNCED$bat"
            }
            bleState.isWaitingForBike -> "IGNITION WAIT"
            bleState.isScanning -> "SCANNING…"
            else -> "PAIR POD"
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .border(1.dp, bleColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onTapBle)
                .minimumInteractiveComponentSize()
                .testTag("header_ble_status_pill")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(bleIcon, contentDescription = "Bluetooth Pod Status", tint = bleColor, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = bleLabel,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = bleColor
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Offline Badge if cellular is off
            if (!isOnline) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.WifiOff, contentDescription = "Offline Mode", tint = CopperAmber, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("OFFLINE", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = CopperAmber)
                    }
                }
            }

            // GPS Fix Pill
            val gpsColor = if (gpsFix.hasFix) PodMint else SteelMuted
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onTapGps)
                    .minimumInteractiveComponentSize()
                    .testTag("header_gps_pill")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        if (gpsFix.hasFix) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                        contentDescription = "GPS Fix Status",
                        tint = gpsColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (gpsFix.hasFix) "GPS" else "NO GPS",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = gpsColor
                    )
                }
            }

            // Quick Night Mode Cycle Button
            IconButton(
                onClick = onCycleNightMode,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .testTag("header_night_mode_button")
            ) {
                Icon(
                    imageVector = if (nightMode == NightDisplayMode.DAYLIGHT) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    contentDescription = "Switch Night Display Mode (${nightMode.displayName})",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PodBatteryMonitorStrip(
    bleState: BleConnectionState,
    onRefreshBattery: () -> Unit,
    onOpenPodBle: () -> Unit
) {
    val pct = bleState.podBatteryPercent
    val batteryColor = when {
        !bleState.isConnected || pct == null -> MaterialTheme.colorScheme.onSurfaceVariant
        pct <= 20 -> SignalCrimson
        pct <= 45 -> CopperAmber
        else -> PodMint
    }
    val batteryIcon = when {
        !bleState.isConnected || pct == null -> Icons.AutoMirrored.Filled.BatteryUnknown
        bleState.isPodBatteryCharging -> Icons.Filled.BatteryChargingFull
        pct <= 20 -> Icons.Filled.BatteryAlert
        pct <= 45 -> Icons.Filled.Battery2Bar
        pct <= 70 -> Icons.Filled.Battery4Bar
        pct <= 90 -> Icons.Filled.Battery6Bar
        else -> Icons.Filled.BatteryFull
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (bleState.isLowBattery) SignalCrimson.copy(alpha = 0.7f)
                else batteryColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable { if (!bleState.isConnected) onOpenPodBle() else onRefreshBattery() }
            .testTag("pod_battery_monitor_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(batteryColor.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = batteryIcon,
                        contentDescription = "Tripper Pod Battery Level",
                        tint = batteryColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "TRIPPER POD BATTERY",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (bleState.isLowBattery) {
                            Text(
                                text = "LOW",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = GaugeIvory,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SignalCrimson)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Segmented 10-cell battery bar
                    val filledCells = if (bleState.isConnected && pct != null) ((pct + 5) / 10).coerceIn(0, 10) else 0
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.fillMaxWidth(0.88f)
                    ) {
                        for (cell in 1..10) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (cell <= filledCells) batteryColor
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))
                    val detailText = when {
                        !bleState.isConnected -> "Pod offline · Tap to pair via BLE"
                        pct != null -> buildString {
                            append(bleState.batterySourceLabel.ifBlank { "BLE BAS" })
                            if (bleState.isPodBatteryCharging) append(" · Charging")
                            bleState.podVoltageMv?.let { mv ->
                                append(String.format(Locale.US, " · %.1fV", mv / 1000.0))
                            }
                            bleState.rssiDbm?.let { append(" · ${it}dBm") }
                        }
                        bleState.isBatteryServiceSupported -> "Reading BLE Battery Service…"
                        else -> "Connected · Pod has no BLE Battery Service"
                    }
                    Text(
                        text = detailText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (bleState.isConnected && pct != null) "$pct%" else "--%",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = batteryColor,
                    modifier = Modifier.testTag("pod_battery_percentage_text")
                )
                if (bleState.isConnected) {
                    IconButton(
                        onClick = onRefreshBattery,
                        modifier = Modifier.size(48.dp).testTag("refresh_pod_battery_button")
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Refresh Tripper Pod Battery",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PodModeSwitcher(
    currentMode: PodMode,
    hasActiveNav: Boolean,
    onSelectMode: (PodMode) -> Unit
) {
    val items = remember {
        listOf(
            Triple(PodMode.CLOCK, "Clock", Icons.Filled.Schedule),
            Triple(PodMode.COMPASS, "Compass", Icons.Filled.Explore),
            Triple(PodMode.NAVIGATION, "Turn Nav", Icons.Filled.Navigation)
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (mode, label, icon) ->
            val selected = currentMode == mode
            val enabled = mode != PodMode.NAVIGATION || hasActiveNav
            val pillBg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = tween(durationMillis = 200),
                label = "mode_pill_bg"
            )
            val contentTint by animateColorAsState(
                targetValue = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    enabled -> MaterialTheme.colorScheme.onSurface
                    else -> SteelDim.copy(alpha = 0.45f)
                },
                animationSpec = tween(durationMillis = 200),
                label = "mode_pill_tint"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(pillBg)
                    .clickable(enabled = enabled) { onSelectMode(mode) }
                    .testTag("mode_tab_${mode.name.lowercase()}")
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp,
                    color = contentTint
                )
            }
        }
    }
}

@Composable
private fun ClockThemeSelectorRow(
    selected: ClockTheme,
    onSelect: (ClockTheme) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClockTheme.entries.forEach { theme ->
            val isSelected = theme == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(theme) },
                label = {
                    Text(
                        text = theme.displayName,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("clock_theme_${theme.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun PodBezelThemeSelectorRow(
    selected: PodDialTheme,
    onSelect: (PodDialTheme) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PodDialTheme.entries.forEach { theme ->
            val isSelected = theme == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(theme) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(theme.previewHex))
                    )
                },
                label = {
                    Text(
                        text = theme.displayName,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("dial_theme_${theme.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun SpeedLimitAlertBanner(
    podDisplay: PodDisplayState,
    useImperialUnits: Boolean,
    toleranceKph: Int,
    onDismiss: () -> Unit
) {
    val limitKph = podDisplay.speedLimitKph ?: return
    val (speedStr, speedUnit) = NavigationRepository.formatSpeed(podDisplay.speedMps, useImperialUnits)
    val limitDisplay = if (useImperialUnits) (limitKph * 0.621371).roundToInt() else limitKph
    val overKph = podDisplay.speedOverLimitKph(toleranceKph)
    val overDisplay = if (useImperialUnits) (overKph * 0.621371).roundToInt().coerceAtLeast(1) else overKph

    val pulse = rememberInfiniteTransition(label = "speed_banner_pulse")
    val borderAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speed_banner_alpha"
    )

    Surface(
        color = SignalCrimson.copy(alpha = 0.22f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, SignalCrimson.copy(alpha = borderAlpha), RoundedCornerShape(16.dp))
            .testTag("speed_limit_alert_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SignalCrimson)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = "Speed Limit Exceeded",
                        tint = GaugeIvory,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "SLOW DOWN · +$overDisplay $speedUnit OVER",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SignalCrimson
                    )
                    Text(
                        text = "GPS $speedStr $speedUnit  (Limit $limitDisplay $speedUnit)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val road = podDisplay.speedLimitRoadName.ifBlank { podDisplay.roadName }
                    if (road.isNotBlank()) {
                        Text(
                            text = road,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("dismiss_speed_alert_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss Speed Alert",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ActiveTripPillBar(
    recorder: ActiveTripRecorderState,
    useImperialUnits: Boolean,
    onClick: () -> Unit
) {
    val distText = NavigationRepository.formatTotalDistance(recorder.distanceMeters, useImperialUnits)
    val mins = recorder.elapsedSeconds / 60
    val secs = recorder.elapsedSeconds % 60
    val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, PodMint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag("cockpit_active_trip_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.FiberManualRecord,
                    contentDescription = "Recording Trip",
                    tint = SignalCrimson,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "TRIP REC · $distText · $timeText",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = PodMint
                )
            }
            Text(
                text = "LOGBOOK →",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun IncomingCallHudCard(
    call: IncomingCallHud,
    onAnswer: () -> Unit,
    onDecline: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, PodMint.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .testTag("incoming_call_hud")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(PodMint.copy(alpha = 0.18f))
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Incoming Call", tint = PodMint, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = call.callerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${call.subtitle} · Nav unaffected",
                        style = MaterialTheme.typography.bodySmall,
                        color = PodMint
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (call.canDecline) {
                    IconButton(
                        onClick = onDecline,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(SignalCrimson)
                            .testTag("call_decline_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "Decline Call", tint = GaugeIvory)
                    }
                }
                if (call.canAnswer) {
                    IconButton(
                        onClick = onAnswer,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(PodMint)
                            .testTag("call_answer_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "Answer Call", tint = Color(0xFF052118))
                    }
                }
            }
        }
    }
}

@Composable
private fun CockpitTelemetryDeck(
    podDisplay: PodDisplayState,
    activeRoute: ActiveRoute?,
    gpsFix: GpsFix,
    preferences: TripperPreferences,
    isBridgeGranted: Boolean,
    hasOfflineRoute: Boolean,
    offlineRouteTitle: String,
    onCycleEtaMode: () -> Unit,
    onOpenNavigate: () -> Unit,
    onOpenPodBle: () -> Unit,
    onResumeOfflineRoute: () -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit
) {
    if (podDisplay.podMode == PodMode.NAVIGATION && podDisplay.isNavigating) {
        // Active Turn-by-Turn Telemetry Card
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = podDisplay.instruction,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))

                // Customizable ETA & Speed Readout Row (Tap ETA chip to cycle mode!)
                val remDist = NavigationRepository.formatTotalDistance(
                    podDisplay.remainingDistanceMeters,
                    preferences.useImperialUnits
                )
                val etaText = formatCustomEtaText(
                    preferences.etaDisplayMode,
                    podDisplay.etaMinutes,
                    podDisplay.arrivalTimeText,
                    remDist
                )
                val (spdVal, spdUnit) = NavigationRepository.formatSpeed(
                    podDisplay.speedMps,
                    preferences.useImperialUnits
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCycleEtaMode)
                            .testTag("cycle_eta_mode_chip")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(
                                text = "ETA · ${preferences.etaDisplayMode.displayName.uppercase()}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                            Text(
                                text = etaText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "$spdVal $spdUnit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (podDisplay.isExceedingSpeedLimit()) SignalCrimson else MaterialTheme.colorScheme.onSurface
                        )
                        val limitText = podDisplay.speedLimitKph?.let { kph ->
                            val disp = if (preferences.useImperialUnits) (kph * 0.621371).toInt() else kph
                            "Limit $disp"
                        } ?: "Tap ETA to customize"
                        Text(
                            text = limitText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (podDisplay.isExceedingSpeedLimit()) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (activeRoute != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    RouteMapCanvas(
                        route = activeRoute,
                        currentGps = gpsFix.point,
                        activeStepIndex = podDisplay.currentStepIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(146.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Step Preview & Pod Sync Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onPrevStep,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).testTag("prev_turn_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Turn")
                        }
                        Text(
                            text = "TURN ${podDisplay.currentStepIndex + 1} / ${podDisplay.totalSteps}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        OutlinedButton(
                            onClick = onNextStep,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).testTag("next_turn_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Turn")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeRoute != null) {
                        OutlinedButton(
                            onClick = onReroute,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("reroute_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reroute", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reroute")
                        }
                    }
                    Button(
                        onClick = onStopNavigation,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalCrimson,
                            contentColor = GaugeIvory
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("end_ride_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "End Ride", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("End Ride")
                    }
                }
            }
        }
    } else if (podDisplay.podMode == PodMode.COMPASS) {
        // Compass Mode Info Card
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Direction-Only Compass Sync",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Streams live magnetic bearing (${podDisplay.compassAzimuthDegrees.toInt()}° ${podDisplay.compassCardinal}) straight to your Tripper Pod — ideal for trail riding and off-grid passes without maps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onOpenNavigate,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("compass_plan_route_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = "Plan Route", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Set Destination / Switch to Turn Nav")
                }
            }
        }
    } else {
        // Idle Cockpit Hero Card (with our custom generated motorcycle cockpit photo!)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(168.dp)) {
                Image(
                    painter = painterResource(id = R.drawable.img_motorcycle_cockpit_hero),
                    contentDescription = "Classic motorcycle handlebar with glowing Tripper navigation pod at dusk",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0x330C0E12), Color(0xE80C0E12))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "READY FOR THE OPEN ROAD",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        color = CopperAmber
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Sync turns from Built-In GPS, Google Maps, Mappls, or Waze.",
                        style = MaterialTheme.typography.titleMedium,
                        color = GaugeIvory
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenNavigate,
                            modifier = Modifier.height(48.dp).testTag("cockpit_plan_ride_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search Destination", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Plan Ride")
                        }
                        if (hasOfflineRoute) {
                            OutlinedButton(
                                onClick = onResumeOfflineRoute,
                                modifier = Modifier.height(48.dp).testTag("cockpit_offline_resume_button")
                            ) {
                                Text("Offline Cache", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // External Nav Bridge prompt if Notification Access not enabled yet
        if (!isBridgeGranted) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPodBle)
                    .border(1.dp, CopperAmber.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Maps / Mappls / Waze & Call Bridge",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Enable Notification Access in Pod BLE to mirror external maps (online/offline) & show callers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open Pod BLE Setup",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Recent Destinations Quick Launch Chips
        if (preferences.recentDestinations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "RECENT RIDES",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                letterSpacing = 1.4.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                preferences.recentDestinations.forEach { dest ->
                    FilterChip(
                        selected = false,
                        onClick = { onSelectRecent(dest) },
                        label = { Text(dest.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = {
                            Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicControlBar(
    nowPlaying: NowPlayingHud,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .testTag("music_control_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    Icons.Filled.MusicNote,
                    contentDescription = "Music Playback",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (nowPlaying.hasActiveSession) nowPlaying.title else "Background Audio Control",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (nowPlaying.hasActiveSession) {
                        listOf(nowPlaying.artist, nowPlaying.appName).filter { it.isNotBlank() }.joinToString(" · ")
                    } else {
                        "Control music without leaving navigation"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp).testTag("media_prev_button")) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous Track", tint = MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(48.dp).testTag("media_play_pause_button")) {
                Icon(
                    if (nowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (nowPlaying.isPlaying) "Pause Music" else "Play Music",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(48.dp).testTag("media_next_button")) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next Track", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
