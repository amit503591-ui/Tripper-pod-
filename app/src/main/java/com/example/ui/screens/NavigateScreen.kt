package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.TextButton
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
import com.example.domain.model.SavedPlace
import com.example.domain.model.SavedPlaceSlot
import com.example.ui.NavigationPlannerState
import com.example.ui.components.ManeuverArrowCanvas
import com.example.ui.components.RouteMapCanvas
import com.example.ui.components.SavePlaceSlotDialog
import com.example.ui.components.SavedPlacesShortcutRow
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint

@Composable
fun NavigateScreen(
    planner: NavigationPlannerState,
    gpsFix: GpsFix,
    useImperialUnits: Boolean,
    isOnline: Boolean,
    savedPlaces: List<SavedPlace>,
    recentDestinations: List<SavedDestination>,
    onSearchQueryChange: (String) -> Unit,
    onPerformSearch: () -> Unit,
    onStartVoiceSearch: () -> Unit,
    onImportGpxClick: () -> Unit,
    onOriginQueryChange: (String) -> Unit,
    onPerformOriginSearch: () -> Unit,
    onSelectOrigin: (PlaceResult) -> Unit,
    onUseGpsOrigin: () -> Unit,
    onSelectDestination: (PlaceResult) -> Unit,
    onSelectSavedPlace: (SavedPlace) -> Unit,
    onSaveCurrentGpsForSlot: (SavedPlaceSlot) -> Unit,
    onSavePlannedDestinationForSlot: (SavedPlaceSlot) -> Unit,
    onSearchFuelNearby: () -> Unit,
    onDeleteSavedPlace: (String) -> Unit,
    onSelectRecent: (SavedDestination) -> Unit,
    onStartRide: () -> Unit,
    onLoadOfflineRoute: () -> Unit,
    onLaunchExternalApp: (ExternalNavSource) -> Unit,
    onClearPlannedRoute: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    var editingOrigin by remember { mutableStateOf(false) }
    var showSteps by remember { mutableStateOf(false) }
    var showSavePlaceDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Navigate",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // 1. Hero Destination Search Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = planner.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search destination…") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        trailingIcon = {
                            if (planner.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear Search")
                                }
                            } else {
                                IconButton(
                                    onClick = onStartVoiceSearch,
                                    modifier = Modifier.testTag("navigate_voice_search_button")
                                ) {
                                    Icon(Icons.Filled.Mic, contentDescription = "Voice Search", tint = CopperAmber)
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
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(56.dp).testTag("destination_search_button")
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

            // 2. Compact Start-Location, Import GPX & Offline-Route Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = editingOrigin,
                            onClick = { editingOrigin = !editingOrigin },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.MyLocation,
                                    contentDescription = null,
                                    tint = if (planner.useGpsOrigin && gpsFix.hasFix) PodMint else CopperAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (planner.useGpsOrigin) {
                                        if (gpsFix.hasFix) "From: Current GPS" else "From: Waiting for GPS"
                                    } else {
                                        "From: ${planner.customOrigin?.shortName ?: "Custom"}"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("toggle_origin_editor_button")
                        )

                        FilterChip(
                            selected = false,
                            onClick = onImportGpxClick,
                            leadingIcon = {
                                Icon(Icons.Filled.FileOpen, contentDescription = null, tint = CopperAmber, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Import GPX") },
                            modifier = Modifier.testTag("import_gpx_button")
                        )

                        if (!gpsFix.hasFix && planner.useGpsOrigin) {
                            TextButton(onClick = onRequestLocationPermission) {
                                Text("Enable GPS")
                            }
                        }

                        if (planner.hasOfflineCachedRoute) {
                            FilterChip(
                                selected = !isOnline,
                                onClick = onLoadOfflineRoute,
                                leadingIcon = {
                                    Icon(Icons.Filled.DownloadDone, contentDescription = null, tint = PodMint, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Ride Offline") },
                                modifier = Modifier.testTag("resume_offline_route_button")
                            )
                        }
                    }

                    AnimatedVisibility(visible = editingOrigin) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = planner.originSearchQuery,
                                        onValueChange = onOriginQueryChange,
                                        placeholder = { Text("Custom starting place…") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { onPerformOriginSearch() }),
                                        modifier = Modifier.weight(1f).testTag("origin_search_input")
                                    )
                                    Button(
                                        onClick = onPerformOriginSearch,
                                        shape = RoundedCornerShape(14.dp),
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
                                        label = { Text("Use Live GPS") },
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
                                            Text(
                                                place.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Saved Places (Home, Work, Fuel + Favorites)
            if (planner.plannedRoute == null && planner.searchResults.isEmpty()) {
                item {
                    SavedPlacesShortcutRow(
                        savedPlaces = savedPlaces,
                        hasGpsFix = gpsFix.hasFix,
                        onSelectSavedPlace = onSelectSavedPlace,
                        onSaveCurrentGpsForSlot = onSaveCurrentGpsForSlot,
                        onOpenNavigateToSetSlot = {},
                        onSearchFuelNearby = onSearchFuelNearby,
                        onDeleteSavedPlace = onDeleteSavedPlace
                    )
                }
            }

            // Recent Destinations
            if (recentDestinations.isNotEmpty() && planner.plannedRoute == null && planner.searchResults.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Recent",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
            }

            // Error Notice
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
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // Route Calculation Spinner
            if (planner.isCalculatingRoute) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Finding route…", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            // Place Search Results
            if (planner.searchResults.isNotEmpty()) {
                items(planner.searchResults) { place ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectDestination(place) }
                            .testTag("search_result_item")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = CopperAmber, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(place.shortName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Planned Route Card
            val planned = planner.plannedRoute
            if (planned != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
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
                                        text = "$distStr · $durStr",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PodMint
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { showSavePlaceDialog = true },
                                        modifier = Modifier.testTag("save_destination_bookmark_button")
                                    ) {
                                        Icon(Icons.Filled.BookmarkAdd, contentDescription = "Save Place Shortcut", tint = CopperAmber)
                                    }
                                    IconButton(onClick = onClearPlannedRoute) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear Route")
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            RouteMapCanvas(
                                route = planned,
                                currentGps = gpsFix.point,
                                modifier = Modifier.fillMaxWidth().height(160.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))

                            Button(
                                onClick = onStartRide,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("start_ride_sync_button")
                            ) {
                                Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start Ride", style = MaterialTheme.typography.titleMedium)
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onLaunchExternalApp(ExternalNavSource.GOOGLE_MAPS) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("launch_gmaps_button")
                                ) { Text("Maps", fontSize = 12.sp, maxLines = 1) }
                                OutlinedButton(
                                    onClick = { onLaunchExternalApp(ExternalNavSource.MAPPLS) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("launch_mappls_button")
                                ) { Text("Mappls", fontSize = 12.sp, maxLines = 1) }
                                OutlinedButton(
                                    onClick = { onLaunchExternalApp(ExternalNavSource.WAZE) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("launch_waze_button")
                                ) { Text("Waze", fontSize = 12.sp, maxLines = 1) }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = { showSteps = !showSteps },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text(if (showSteps) "Hide turns" else "View ${planned.steps.size} turns")
                            }
                        }
                    }
                }

                if (showSteps) {
                    items(planned.steps) { step ->
                        RouteStepRow(step = step, useImperialUnits = useImperialUnits)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    val plannedForSave = planner.plannedRoute
    if (showSavePlaceDialog && plannedForSave != null) {
        SavePlaceSlotDialog(
            placeName = plannedForSave.destinationName,
            onDismiss = { showSavePlaceDialog = false },
            onSelectSlot = onSavePlannedDestinationForSlot
        )
    }
}

@Composable
private fun RouteStepRow(step: RouteStep, useImperialUnits: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (step.roadName.isNotBlank()) {
                    Text(
                        text = step.roadName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
