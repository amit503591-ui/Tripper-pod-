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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Palette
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ActiveRoute
import com.example.domain.model.ActiveTripRecorderState
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.BleConnectionState
import com.example.domain.model.ClockTheme
import com.example.domain.model.DevicePermissionState
import com.example.domain.model.GpsFix
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.NowPlayingHud
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.domain.model.SavedDestination
import com.example.domain.model.SavedPlace
import com.example.domain.model.SavedPlaceSlot
import com.example.domain.model.TripperPreferences
import com.example.ui.components.PermissionSetupBanner
import com.example.ui.components.RouteMapCanvas
import com.example.ui.components.SavedPlacesShortcutRow
import com.example.ui.components.TripperPodDial
import com.example.ui.components.formatCustomEtaText
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SteelDim
import com.example.ui.theme.SteelMuted
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Minimalist Rider Home Screen ("Ride").
 * Keeps the Tripper Pod Dial front and center with generous breathing room,
 * showing contextual banners (calls, speed alerts, active music, permissions) only when relevant.
 */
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
    isOnline: Boolean,
    phoneBatteryPercent: Int? = null,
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
    onOpenUpdateDialog: () -> Unit,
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
    onRequestLocationPermission: () -> Unit,
    onOpenGloveMode: () -> Unit,
    onStartVoiceSearch: () -> Unit,
    onToggleVoicePrompts: () -> Unit,
    onSelectSavedPlace: (SavedPlace) -> Unit,
    onSaveCurrentGpsForSlot: (SavedPlaceSlot) -> Unit,
    onSearchFuelNearby: () -> Unit,
    onDeleteSavedPlace: (String) -> Unit
) {
    val scrollState = rememberScrollState()
    var showStylePicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth()) {
            // 1. Minimal Status Bar (Pod link + Battery %, GPS dot, Glove Mode, Day/Night)
            MinimalStatusHeader(
                bleState = bleState,
                gpsFix = gpsFix,
                nightMode = preferences.nightDisplayMode,
                onTapBle = { if (bleState.isConnected && bleState.podBatteryPercent != null) onRefreshBattery() else onOpenPodBle() },
                onTapGps = onRequestLocationPermission,
                onOpenGloveMode = onOpenGloveMode,
                onCycleNightMode = onCycleNightMode
            )

            // 2. Single Contextual Alert (only when genuinely needed)
            val showSpeedAlert = preferences.showSpeedLimit &&
                preferences.speedAlertEnabled &&
                !isSpeedAlertDismissed &&
                podDisplay.isExceedingSpeedLimit(preferences.speedAlertToleranceKph)

            AnimatedVisibility(
                visible = showSpeedAlert,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    SpeedLimitAlertBanner(
                        podDisplay = podDisplay,
                        useImperialUnits = preferences.useImperialUnits,
                        toleranceKph = preferences.speedAlertToleranceKph,
                        onDismiss = onDismissSpeedAlert
                    )
                }
            }

            AnimatedVisibility(
                visible = preferences.showCallOverlay && incomingCall != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                incomingCall?.let { call ->
                    Column {
                        Spacer(modifier = Modifier.height(12.dp))
                        IncomingCallHudCard(
                            call = call,
                            onAnswer = onAnswerCall,
                            onDecline = onDeclineCall
                        )
                    }
                }
            }

            if (!permissionState.allCoreRidePermissionsGranted || !permissionState.isBluetoothEnabled) {
                Spacer(modifier = Modifier.height(12.dp))
                PermissionSetupBanner(
                    permissionState = permissionState,
                    onOpenPermissionSheet = onOpenPermissionSheet
                )
            } else if (appUpdateState.status is AppUpdateStatus.UpdateAvailable) {
                val tag = (appUpdateState.status as AppUpdateStatus.UpdateAvailable).release.tagName
                Spacer(modifier = Modifier.height(12.dp))
                MinimalUpdatePill(tagName = tag, onClick = onOpenUpdateDialog)
            }

            val showLowPhoneBattery = preferences.lowBatteryAlertThresholdPct > 0 &&
                phoneBatteryPercent != null &&
                phoneBatteryPercent <= preferences.lowBatteryAlertThresholdPct
            if (showLowPhoneBattery || !isOnline) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (showLowPhoneBattery) {
                        Surface(
                            color = CopperAmber.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.border(
                                1.dp,
                                CopperAmber.copy(alpha = 0.5f),
                                RoundedCornerShape(14.dp)
                            )
                        ) {
                            Text(
                                text = "Phone Battery $phoneBatteryPercent%",
                                style = MaterialTheme.typography.labelMedium,
                                color = CopperAmber,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    if (!isOnline) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(14.dp)
                            )
                        ) {
                            Text(
                                text = "Offline · Cached maps ready",
                                style = MaterialTheme.typography.labelMedium,
                                color = SteelMuted,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = activeTripRecorder.isRecording,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    ActiveTripPillBar(
                        recorder = activeTripRecorder,
                        useImperialUnits = preferences.useImperialUnits,
                        onClick = onOpenTrips
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 3. Clean Mode Switcher: Clock | Compass | Nav
            PodModeSwitcher(
                currentMode = podDisplay.podMode,
                hasActiveNav = activeRoute != null || podDisplay.isNavigating,
                onSelectMode = onSelectMode
            )

            Spacer(modifier = Modifier.height(22.dp))

            // 4. Hero Pod Dial & Primary Action Area
            if (isExpandedScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        PodDialCenterpiece(
                            podDisplay = podDisplay,
                            bleState = bleState,
                            preferences = preferences,
                            dialSizeDp = 300,
                            showStylePicker = showStylePicker,
                            onToggleStylePicker = { showStylePicker = !showStylePicker },
                            onSelectClockTheme = onSelectClockTheme,
                            onSelectDialTheme = onSelectDialTheme
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        MinimalActionDeck(
                            podDisplay = podDisplay,
                            activeRoute = activeRoute,
                            gpsFix = gpsFix,
                            preferences = preferences,
                            hasOfflineRoute = hasOfflineRoute,
                            offlineRouteTitle = offlineRouteTitle,
                            isOnline = isOnline,
                            onCycleEtaMode = onCycleEtaMode,
                            onOpenNavigate = onOpenNavigate,
                            onStartVoiceSearch = onStartVoiceSearch,
                            onToggleVoicePrompts = onToggleVoicePrompts,
                            onSelectSavedPlace = onSelectSavedPlace,
                            onSaveCurrentGpsForSlot = onSaveCurrentGpsForSlot,
                            onSearchFuelNearby = onSearchFuelNearby,
                            onDeleteSavedPlace = onDeleteSavedPlace,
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
                PodDialCenterpiece(
                    podDisplay = podDisplay,
                    bleState = bleState,
                    preferences = preferences,
                    dialSizeDp = 284,
                    showStylePicker = showStylePicker,
                    onToggleStylePicker = { showStylePicker = !showStylePicker },
                    onSelectClockTheme = onSelectClockTheme,
                    onSelectDialTheme = onSelectDialTheme
                )

                Spacer(modifier = Modifier.height(22.dp))

                MinimalActionDeck(
                    podDisplay = podDisplay,
                    activeRoute = activeRoute,
                    gpsFix = gpsFix,
                    preferences = preferences,
                    hasOfflineRoute = hasOfflineRoute,
                    offlineRouteTitle = offlineRouteTitle,
                    isOnline = isOnline,
                    onCycleEtaMode = onCycleEtaMode,
                    onOpenNavigate = onOpenNavigate,
                    onStartVoiceSearch = onStartVoiceSearch,
                    onToggleVoicePrompts = onToggleVoicePrompts,
                    onSelectSavedPlace = onSelectSavedPlace,
                    onSaveCurrentGpsForSlot = onSaveCurrentGpsForSlot,
                    onSearchFuelNearby = onSearchFuelNearby,
                    onDeleteSavedPlace = onDeleteSavedPlace,
                    onResumeOfflineRoute = onResumeOfflineRoute,
                    onSelectRecent = onSelectRecent,
                    onStopNavigation = onStopNavigation,
                    onReroute = onReroute,
                    onPrevStep = onPrevStep,
                    onNextStep = onNextStep
                )
            }

            // 5. Music Bar — ONLY visible when music is actually playing/active
            AnimatedVisibility(
                visible = preferences.showMusicControls && nowPlaying.hasActiveSession,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    MusicControlBar(
                        nowPlaying = nowPlaying,
                        onPrevious = onMediaPrev,
                        onPlayPause = onMediaPlayPause,
                        onNext = onMediaNext
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PodDialCenterpiece(
    podDisplay: PodDisplayState,
    bleState: BleConnectionState,
    preferences: TripperPreferences,
    dialSizeDp: Int,
    showStylePicker: Boolean,
    onToggleStylePicker: () -> Unit,
    onSelectClockTheme: (ClockTheme) -> Unit,
    onSelectDialTheme: (PodDialTheme) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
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
            modifier = Modifier.size(dialSizeDp.dp)
        )

        if (podDisplay.podMode == PodMode.CLOCK) {
            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                onClick = onToggleStylePicker,
                modifier = Modifier.testTag("toggle_dial_style_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = "Customize Dial Style",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (showStylePicker) "Done" else "Customize Dial",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            AnimatedVisibility(
                visible = showStylePicker,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClockThemeSelectorRow(
                        selected = preferences.clockTheme,
                        onSelect = onSelectClockTheme
                    )
                    PodBezelThemeSelectorRow(
                        selected = preferences.dialTheme,
                        onSelect = onSelectDialTheme
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalStatusHeader(
    bleState: BleConnectionState,
    gpsFix: GpsFix,
    nightMode: NightDisplayMode,
    onTapBle: () -> Unit,
    onTapGps: () -> Unit,
    onOpenGloveMode: () -> Unit,
    onCycleNightMode: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val bleColor = when {
            bleState.isConnected -> PodMint
            bleState.isWaitingForBike || bleState.isScanning || bleState.isConnectingOrSyncing -> CopperAmber
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        val bleIcon = when {
            bleState.isConnected -> Icons.Filled.BluetoothConnected
            bleState.isWaitingForBike || bleState.isScanning || bleState.isConnectingOrSyncing ->
                Icons.AutoMirrored.Filled.BluetoothSearching
            else -> Icons.Filled.BluetoothDisabled
        }
        val bleLabel = when {
            bleState.isConnected -> {
                val bat = bleState.podBatteryPercent?.let { " · $it%" } ?: ""
                "Pod$bat"
            }
            bleState.isConnectingOrSyncing -> "Connecting…"
            bleState.isWaitingForBike -> "Waiting…"
            bleState.isScanning -> "Searching…"
            else -> "Connect Pod"
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .border(1.dp, bleColor.copy(alpha = 0.4f), RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onTapBle)
                .minimumInteractiveComponentSize()
                .testTag("header_ble_status_pill")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(bleIcon, contentDescription = "Tripper Pod Status", tint = bleColor, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = bleLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = bleColor
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val gpsColor = if (gpsFix.hasFix) PodMint else SteelMuted
            IconButton(
                onClick = onTapGps,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .testTag("header_gps_pill")
            ) {
                Icon(
                    imageVector = if (gpsFix.hasFix) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                    contentDescription = if (gpsFix.hasFix) "GPS Active" else "GPS Off",
                    tint = gpsColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onOpenGloveMode,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .testTag("header_glove_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Fullscreen,
                    contentDescription = "Glove-Friendly Riding Mode",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp)
                )
            }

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
                    contentDescription = "Switch Display Brightness Mode",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun MinimalUpdatePill(tagName: String, onClick: () -> Unit) {
    Surface(
        color = PodMint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("cockpit_update_available_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = PodMint, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Update $tagName available",
                    style = MaterialTheme.typography.titleSmall,
                    color = PodMint
                )
            }
            Text(
                text = "View",
                style = MaterialTheme.typography.labelLarge,
                color = PodMint
            )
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
            Triple(PodMode.NAVIGATION, "Nav", Icons.Filled.Navigation)
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable(enabled = enabled) { onSelectMode(mode) }
                    .testTag("mode_tab_${mode.name.lowercase()}")
            ) {
                Icon(icon, contentDescription = label, tint = contentTint, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = label, style = MaterialTheme.typography.labelLarge, color = contentTint)
            }
        }
    }
}

@Composable
private fun MinimalActionDeck(
    podDisplay: PodDisplayState,
    activeRoute: ActiveRoute?,
    gpsFix: GpsFix,
    preferences: TripperPreferences,
    hasOfflineRoute: Boolean,
    offlineRouteTitle: String,
    isOnline: Boolean,
    onCycleEtaMode: () -> Unit,
    onOpenNavigate: () -> Unit,
    onStartVoiceSearch: () -> Unit,
    onToggleVoicePrompts: () -> Unit,
    onSelectSavedPlace: (SavedPlace) -> Unit,
    onSaveCurrentGpsForSlot: (SavedPlaceSlot) -> Unit,
    onSearchFuelNearby: () -> Unit,
    onDeleteSavedPlace: (String) -> Unit,
    onResumeOfflineRoute: () -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit
) {
    when {
        podDisplay.podMode == PodMode.NAVIGATION && podDisplay.isNavigating -> {
            ActiveNavigationMinimalCard(
                podDisplay = podDisplay,
                activeRoute = activeRoute,
                gpsFix = gpsFix,
                preferences = preferences,
                onCycleEtaMode = onCycleEtaMode,
                onToggleVoicePrompts = onToggleVoicePrompts,
                onStopNavigation = onStopNavigation,
                onReroute = onReroute,
                onPrevStep = onPrevStep,
                onNextStep = onNextStep
            )
        }

        podDisplay.podMode == PodMode.COMPASS -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "${podDisplay.compassAzimuthDegrees.toInt()}° ${podDisplay.compassCardinal}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Live heading synced to your Tripper Pod.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onOpenNavigate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("compass_plan_route_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Where to?")
                    }
                }
            }
        }

        else -> {
            // Ultra-clean Idle Action: "Where are you riding?" + Voice Mic + One-Tap Saved Places
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onOpenNavigate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .testTag("cockpit_plan_ride_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search Destination", modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Where are you riding?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onStartVoiceSearch,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .testTag("cockpit_voice_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Voice Destination Search",
                            tint = CopperAmber,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // One-Tap Saved Places (Home, Work, Fuel + Favorites)
                SavedPlacesShortcutRow(
                    savedPlaces = preferences.savedPlaces,
                    hasGpsFix = gpsFix.hasFix,
                    onSelectSavedPlace = onSelectSavedPlace,
                    onSaveCurrentGpsForSlot = onSaveCurrentGpsForSlot,
                    onOpenNavigateToSetSlot = onOpenNavigate,
                    onSearchFuelNearby = onSearchFuelNearby,
                    onDeleteSavedPlace = onDeleteSavedPlace
                )

                if (hasOfflineRoute) {
                    OutlinedButton(
                        onClick = onResumeOfflineRoute,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cockpit_offline_resume_button")
                    ) {
                        Text(
                            text = if (!isOnline) "Ride Saved Offline Route" else "Resume: ${offlineRouteTitle.ifBlank { "Last Route" }}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (preferences.recentDestinations.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        preferences.recentDestinations.take(5).forEach { dest ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectRecent(dest) },
                                label = { Text(dest.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveNavigationMinimalCard(
    podDisplay: PodDisplayState,
    activeRoute: ActiveRoute?,
    gpsFix: GpsFix,
    preferences: TripperPreferences,
    onCycleEtaMode: () -> Unit,
    onToggleVoicePrompts: () -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit
) {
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

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = podDisplay.instruction,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onToggleVoicePrompts,
                    modifier = Modifier.size(48.dp).testTag("nav_voice_prompts_toggle")
                ) {
                    Icon(
                        imageVector = if (preferences.voicePromptsEnabled) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = if (preferences.voicePromptsEnabled) "Mute Voice Prompts" else "Unmute Voice Prompts",
                        tint = if (preferences.voicePromptsEnabled) PodMint else SteelMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onCycleEtaMode)
                        .testTag("cycle_eta_mode_chip")
                ) {
                    Text(
                        text = etaText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                Text(
                    text = "$spdVal $spdUnit",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (podDisplay.isExceedingSpeedLimit()) SignalCrimson else MaterialTheme.colorScheme.onSurface
                )
            }

            if (activeRoute != null) {
                Spacer(modifier = Modifier.height(12.dp))
                RouteMapCanvas(
                    route = activeRoute,
                    currentGps = gpsFix.point,
                    activeStepIndex = podDisplay.currentStepIndex,
                    modifier = Modifier.fillMaxWidth().height(132.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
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
                        text = "Turn ${podDisplay.currentStepIndex + 1} of ${podDisplay.totalSteps}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center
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

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeRoute != null) {
                    OutlinedButton(
                        onClick = onReroute,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("reroute_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reroute", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reroute")
                    }
                }
                Button(
                    onClick = onStopNavigation,
                    shape = RoundedCornerShape(14.dp),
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
            FilterChip(
                selected = theme == selected,
                onClick = { onSelect(theme) },
                label = { Text(theme.displayName, style = MaterialTheme.typography.labelMedium) },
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
            FilterChip(
                selected = theme == selected,
                onClick = { onSelect(theme) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(theme.previewHex))
                    )
                },
                label = { Text(theme.displayName, style = MaterialTheme.typography.labelMedium) },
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
        color = SignalCrimson.copy(alpha = 0.2f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, SignalCrimson.copy(alpha = borderAlpha), RoundedCornerShape(16.dp))
            .testTag("speed_limit_alert_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.WarningAmber, contentDescription = "Speed Limit", tint = SignalCrimson, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Slow down · $speedStr $speedUnit",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = SignalCrimson
                    )
                    Text(
                        text = "Road limit $limitDisplay $speedUnit",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("dismiss_speed_alert_button")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss Speed Alert")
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
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag("cockpit_active_trip_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FiberManualRecord, contentDescription = "Recording", tint = SignalCrimson, modifier = Modifier.size(11.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Recording · $distText · $timeText",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = PodMint
                )
            }
            Text("Trips →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, PodMint.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .testTag("incoming_call_hud")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.callerName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = call.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PodMint
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (call.canDecline) {
                    IconButton(
                        onClick = onDecline,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(SignalCrimson).testTag("call_decline_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "Decline Call", tint = GaugeIvory)
                    }
                }
                if (call.canAnswer) {
                    IconButton(
                        onClick = onAnswer,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(PodMint).testTag("call_answer_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "Answer Call", tint = Color(0xFF052118))
                    }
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
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().testTag("music_control_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.MusicNote, contentDescription = "Music", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = nowPlaying.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (nowPlaying.artist.isNotBlank()) {
                    Text(
                        text = nowPlaying.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp).testTag("media_prev_button")) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous Track")
            }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(48.dp).testTag("media_play_pause_button")) {
                Icon(
                    if (nowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (nowPlaying.isPlaying) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(48.dp).testTag("media_next_button")) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next Track")
            }
        }
    }
}
