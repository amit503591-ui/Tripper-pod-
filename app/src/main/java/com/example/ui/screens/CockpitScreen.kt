package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.example.domain.model.BleConnectionState
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.GpsFix
import com.example.domain.model.ManeuverType
import com.example.domain.model.PodDisplayState
import com.example.domain.model.SavedDestination
import com.example.domain.model.TripperPreferences
import com.example.ui.components.ManeuverArrowCanvas
import com.example.ui.components.RouteMapCanvas
import com.example.ui.components.formatCustomEtaText
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson

/**
 * Clean Light-Mode Turn-by-Turn Navigation Home Screen.
 * Opens automatically once connected to the Royal Enfield Tripper Pod.
 * Custom dials are removed because RE_DISP hardware only supports turn-by-turn navigation.
 */
@Composable
fun CockpitScreen(
    podDisplay: PodDisplayState,
    bleState: BleConnectionState,
    gpsFix: GpsFix,
    activeRoute: ActiveRoute?,
    preferences: TripperPreferences,
    isExpandedScreen: Boolean,
    onOpenNavigate: () -> Unit,
    onOpenPod: () -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onCycleEtaMode: () -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onRefreshBattery: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
            // 1. Clean Status Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .border(1.dp, PodMint.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            if (bleState.podBatteryPercent != null) onRefreshBattery() else onOpenPod()
                        }
                        .minimumInteractiveComponentSize()
                        .testTag("header_ble_status_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BluetoothConnected,
                            contentDescription = "Pod Connected",
                            tint = PodMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val bat = bleState.podBatteryPercent?.let { " · $it%" } ?: ""
                        val name = bleState.connectedDeviceName?.take(14) ?: "Pod"
                        Text(
                            text = "$name$bat",
                            style = MaterialTheme.typography.labelLarge,
                            color = PodMint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bleState.isReDispProtocol) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "RE_DISP",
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
                }

                IconButton(
                    onClick = onRequestLocationPermission,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .testTag("header_gps_pill")
                ) {
                    Icon(
                        imageVector = if (gpsFix.hasFix) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                        contentDescription = if (gpsFix.hasFix) "GPS Active" else "Enable GPS",
                        tint = if (gpsFix.hasFix) PodMint else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (podDisplay.isNavigating) {
                ActiveTurnByTurnDeck(
                    podDisplay = podDisplay,
                    activeRoute = activeRoute,
                    gpsFix = gpsFix,
                    preferences = preferences,
                    isExpandedScreen = isExpandedScreen,
                    onCycleEtaMode = onCycleEtaMode,
                    onSetEtaMode = onSetEtaMode,
                    onStopNavigation = onStopNavigation,
                    onReroute = onReroute,
                    onPrevStep = onPrevStep,
                    onNextStep = onNextStep
                )
            } else {
                IdleTurnByTurnDeck(
                    preferences = preferences,
                    onOpenNavigate = onOpenNavigate,
                    onSetEtaMode = onSetEtaMode,
                    onSelectRecent = onSelectRecent
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun IdleTurnByTurnDeck(
    preferences: TripperPreferences,
    onOpenNavigate: () -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onSelectRecent: (SavedDestination) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Ready for Turn-by-Turn Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.5.dp, CopperAmber.copy(alpha = 0.45f), CircleShape)
                ) {
                    ManeuverArrowCanvas(
                        maneuver = ManeuverType.STRAIGHT,
                        roundaboutExit = 0,
                        tint = CopperAmber,
                        modifier = Modifier.size(48.dp),
                        strokeScale = 1.15f
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Turn-by-Turn Ready",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick a destination to send live turn arrows, distance, and ETA straight to your Tripper Pod.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onOpenNavigate,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("cockpit_plan_ride_button")
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search Destination",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Where are you riding?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // ETA Display Format Picker
        EtaModeSelectorCard(
            selectedMode = preferences.etaDisplayMode,
            onSelectMode = onSetEtaMode
        )

        // Recent Destinations
        if (preferences.recentDestinations.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "RECENT DESTINATIONS",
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
                        preferences.recentDestinations.take(6).forEach { dest ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectRecent(dest) },
                                label = {
                                    Text(
                                        dest.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Navigation,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTurnByTurnDeck(
    podDisplay: PodDisplayState,
    activeRoute: ActiveRoute?,
    gpsFix: GpsFix,
    preferences: TripperPreferences,
    isExpandedScreen: Boolean,
    onCycleEtaMode: () -> Unit,
    onSetEtaMode: (EtaDisplayMode) -> Unit,
    onStopNavigation: () -> Unit,
    onReroute: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit
) {
    val useImperial = preferences.useImperialUnits
    val (turnDistVal, turnDistUnit) = NavigationRepository.formatTurnDistance(
        podDisplay.distanceToTurnMeters,
        useImperial
    )
    val remDist = NavigationRepository.formatTotalDistance(
        podDisplay.remainingDistanceMeters,
        useImperial
    )
    val (spdVal, spdUnit) = NavigationRepository.formatSpeed(
        podDisplay.speedMps,
        useImperial
    )
    val etaDurationText = if (podDisplay.etaMinutes >= 60) {
        "${podDisplay.etaMinutes / 60}h ${podDisplay.etaMinutes % 60}m"
    } else {
        "${podDisplay.etaMinutes} min"
    }
    val formattedEta = formatCustomEtaText(
        mode = preferences.etaDisplayMode,
        etaMinutes = podDisplay.etaMinutes,
        arrivalTimeText = podDisplay.arrivalTimeText,
        remainingDistText = remDist
    )

    val maneuverCard: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, CopperAmber.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        ManeuverArrowCanvas(
                            maneuver = podDisplay.primaryManeuver,
                            roundaboutExit = podDisplay.roundaboutExit,
                            tint = CopperAmber,
                            modifier = Modifier.size(64.dp),
                            strokeScale = 1.2f
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = podDisplay.distanceLabelOverride ?: turnDistVal,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (podDisplay.distanceLabelOverride == null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = turnDistUnit,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CopperAmber,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = podDisplay.instruction,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (podDisplay.roadName.isNotBlank()) {
                            Text(
                                text = podDisplay.roadName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (podDisplay.nextManeuver != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "THEN",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ManeuverArrowCanvas(
                                maneuver = podDisplay.nextManeuver,
                                roundaboutExit = podDisplay.roundaboutExit,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = podDisplay.nextManeuver.shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    val etaStatsCard: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onCycleEtaMode)
                .testTag("cockpit_eta_stats_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "POD ETA · ${preferences.etaDisplayMode.displayName.uppercase()}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = CopperAmber
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formattedEta,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.TouchApp,
                            contentDescription = "Tap to switch ETA format",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Tap",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(label = "ARRIVAL", value = podDisplay.arrivalTimeText, modifier = Modifier.weight(1f))
                    StatTile(label = "TIME LEFT", value = etaDurationText, modifier = Modifier.weight(1f))
                    StatTile(label = "DISTANCE", value = remDist, modifier = Modifier.weight(1f))
                    StatTile(label = "SPEED", value = "$spdVal $spdUnit", modifier = Modifier.weight(1f))
                }
            }
        }
    }

    val mapAndControlsCard: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (activeRoute != null) {
                    RouteMapCanvas(
                        route = activeRoute,
                        currentGps = gpsFix.point,
                        activeStepIndex = podDisplay.currentStepIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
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
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("prev_turn_button")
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
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("next_turn_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Turn")
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeRoute != null) {
                        OutlinedButton(
                            onClick = onReroute,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reroute_button")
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
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("end_ride_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "End Ride", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("End Ride")
                    }
                }
            }
        }
    }

    if (isExpandedScreen) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                maneuverCard()
                etaStatsCard()
                EtaModeSelectorCard(
                    selectedMode = preferences.etaDisplayMode,
                    onSelectMode = onSetEtaMode
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                mapAndControlsCard()
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            maneuverCard()
            etaStatsCard()
            mapAndControlsCard()
            EtaModeSelectorCard(
                selectedMode = preferences.etaDisplayMode,
                onSelectMode = onSetEtaMode
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EtaModeSelectorCard(
    selectedMode: EtaDisplayMode,
    onSelectMode: (EtaDisplayMode) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "ETA DISPLAY FORMAT",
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
                        selected = mode == selectedMode,
                        onClick = { onSelectMode(mode) },
                        label = {
                            Text(
                                text = mode.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("eta_mode_chip_${mode.name.lowercase()}")
                    )
                }
            }
        }
    }
}
