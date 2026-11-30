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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.GpsFix
import com.example.domain.model.PlaceResult
import com.example.domain.model.RouteStep
import com.example.domain.model.SavedDestination
import com.example.ui.NavigationPlannerState
import com.example.ui.components.ManeuverArrowCanvas
import com.example.ui.components.RouteMapCanvas
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import java.util.Locale

@Composable
fun NavigateScreen(
    planner: NavigationPlannerState,
    gpsFix: GpsFix,
    useImperialUnits: Boolean,
    isOnline: Boolean,
    recentDestinations: List<SavedDestination>,
    onSearchQueryChange: (String) -> Unit,
    onPerformSearch: () -> Unit,
    onOriginQueryChange: (String) -> Unit,
    onPerformOriginSearch: () -> Unit,
    onSelectOrigin: (PlaceResult) -> Unit,
    onUseGpsOrigin: () -> Unit,
    onSelectDestination: (PlaceResult) -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onStartRide: () -> Unit,
    onLoadOfflineRoute: () -> Unit,
    onLaunchExternalApp: (ExternalNavSource) -> Unit,
    onClearPlannedRoute: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    var editingOrigin by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 800.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Plan Ride & Turn-by-Turn Sync",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Navigate built-in (online & cached offline) or mirror Google Maps, Mappls, and Waze directly to your Tripper Pod.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Offline Banner + Instant Cached Route Launcher
            if (!isOnline || planner.hasOfflineCachedRoute) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (!isOnline) CopperAmber else PodMint.copy(alpha = 0.45f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (!isOnline) Icons.Filled.WifiOff else Icons.Filled.DownloadDone,
                                    contentDescription = "Offline Cache Status",
                                    tint = if (!isOnline) CopperAmber else PodMint,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (!isOnline) "Offline Mode Active" else "Offline Route Cached",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = planner.offlineCachedRouteTitle.ifBlank {
                                            "Google Maps / Mappls offline notifications still sync automatically"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (planner.hasOfflineCachedRoute) {
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = onLoadOfflineRoute,
                                    modifier = Modifier.height(48.dp).testTag("resume_offline_route_button")
                                ) {
                                    Text("Ride Offline")
                                }
                            }
                        }
                    }
                }
            }

            // Origin Selector Strip (Live GPS vs Custom Starting Point)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    Icons.Filled.MyLocation,
                                    contentDescription = "Start Point",
                                    tint = if (planner.useGpsOrigin && gpsFix.hasFix) PodMint else CopperAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (planner.useGpsOrigin) "START · CURRENT GPS" else "START · ${planner.customOrigin?.shortName?.uppercase() ?: "CUSTOM"}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val sub = if (planner.useGpsOrigin) {
                                        gpsFix.point?.let {
                                            String.format(Locale.US, "%.4f, %.4f", it.latitude, it.longitude)
                                        } ?: "Acquiring GPS lock…"
                                    } else {
                                        planner.customOrigin?.displayName ?: "Choose start town"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (!gpsFix.hasFix && planner.useGpsOrigin) {
                                    IconButton(onClick = onRequestLocationPermission) {
                                        Icon(Icons.Filled.GpsFixed, contentDescription = "Request GPS Permission", tint = CopperAmber)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { editingOrigin = !editingOrigin },
                                    modifier = Modifier.height(48.dp).testTag("toggle_origin_editor_button")
                                ) {
                                    Text(if (editingOrigin) "Done" else "Change")
                                }
                            }
                        }

                        if (editingOrigin) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = planner.originSearchQuery,
                                    onValueChange = onOriginQueryChange,
                                    placeholder = { Text("Search start city or address…") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { onPerformOriginSearch() }),
                                    modifier = Modifier.weight(1f).testTag("origin_search_input")
                                )
                                Button(
                                    onClick = onPerformOriginSearch,
                                    modifier = Modifier.height(52.dp).testTag("origin_search_button")
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = "Search Start")
                                }
                            }
                            if (!planner.useGpsOrigin) {
                                Spacer(modifier = Modifier.height(6.dp))
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onUseGpsOrigin()
                                        editingOrigin = false
                                    },
                                    label = { Text("Reset to Live GPS") },
                                    leadingIcon = { Icon(Icons.Filled.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                            }
                            planner.originResults.take(4).forEach { place ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectOrigin(place)
                                            editingOrigin = false
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = CopperAmber, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(place.shortName, style = MaterialTheme.typography.titleSmall)
                                        Text(place.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }

            // Destination Search Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = planner.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search destination, pass, or city…") },
                        singleLine = true,
                        trailingIcon = {
                            if (planner.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear Search")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onPerformSearch() }),
                        modifier = Modifier.weight(1f).testTag("destination_search_input")
                    )
                    Button(
                        onClick = onPerformSearch,
                        enabled = !planner.isSearching,
                        modifier = Modifier.height(54.dp).testTag("destination_search_button")
                    ) {
                        if (planner.isSearching) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(Icons.Filled.Search, contentDescription = "Search Destination")
                        }
                    }
                }
            }

            // Recent Destinations Quick Chips
            if (recentDestinations.isNotEmpty() && planner.plannedRoute == null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentDestinations.forEach { dest ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectRecent(dest) },
                                label = { Text(dest.name, maxLines = 1) },
                                leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                    }
                }
            }

            // Search / Route Error Message
            val errMsg = planner.searchError ?: planner.routeError
            if (errMsg != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Calculating Route Spinner
            if (planner.isCalculatingRoute) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Calculating turn-by-turn route…", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            // Place Search Results
            if (planner.searchResults.isNotEmpty()) {
                items(planner.searchResults) { place ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectDestination(place) }
                            .testTag("search_result_item")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = CopperAmber, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(place.shortName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Planned Route Preview + External Navigation App Launchers (Google Maps / Mappls / Waze)
            val planned = planner.plannedRoute
            if (planned != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = planned.destinationName,
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val distStr = NavigationRepository.formatTotalDistance(planned.totalDistanceMeters, useImperialUnits)
                                    val durStr = NavigationRepository.formatDurationMinutes(planned.totalDurationSeconds)
                                    Text(
                                        text = "$distStr · $durStr · ${planned.steps.size} turns (Saved Offline)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PodMint
                                    )
                                }
                                IconButton(onClick = onClearPlannedRoute) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear Planned Route")
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            RouteMapCanvas(
                                route = planned,
                                currentGps = gpsFix.point,
                                modifier = Modifier.fillMaxWidth().height(170.dp)
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = onStartRide,
                                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("start_ride_sync_button")
                            ) {
                                Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start Built-In Ride & Sync to Pod", style = MaterialTheme.typography.labelLarge)
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "OR LAUNCH & MIRROR EXTERNAL MAPS (ONLINE & OFFLINE)",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                letterSpacing = 0.9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExternalAppChip(
                                    label = "Google Maps",
                                    onClick = { onLaunchExternalApp(ExternalNavSource.GOOGLE_MAPS) },
                                    modifier = Modifier.weight(1f).testTag("launch_gmaps_button")
                                )
                                ExternalAppChip(
                                    label = "Mappls",
                                    onClick = { onLaunchExternalApp(ExternalNavSource.MAPPLS) },
                                    modifier = Modifier.weight(1f).testTag("launch_mappls_button")
                                )
                                ExternalAppChip(
                                    label = "Waze",
                                    onClick = { onLaunchExternalApp(ExternalNavSource.WAZE) },
                                    modifier = Modifier.weight(1f).testTag("launch_waze_button")
                                )
                            }
                        }
                    }
                }

                // Scrollable Turn-by-Turn Itinerary
                item {
                    Text(
                        text = "TURN-BY-TURN ITINERARY",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                items(planned.steps) { step ->
                    RouteStepRow(step = step, useImperialUnits = useImperialUnits)
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ExternalAppChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.height(48.dp)
    ) {
        Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RouteStepRow(step: RouteStep, useImperialUnits: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                ManeuverArrowCanvas(
                    maneuver = step.maneuver,
                    roundaboutExit = step.roundaboutExit,
                    tint = CopperAmber,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.instruction,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = step.roadName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = NavigationRepository.formatTotalDistance(step.distanceMeters, useImperialUnits),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
