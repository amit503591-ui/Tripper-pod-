package com.example.ui

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.routing.GpxCodec
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.TripHistoryRecord
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.GloveModeOverlay
import com.example.ui.components.PermissionSetupModalSheet
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.NavigateScreen
import com.example.ui.screens.PodBleScreen
import com.example.ui.screens.TripHistoryScreen
import com.example.ui.theme.PodMint
import com.example.ui.theme.TripperSyncTheme

private const val ROUTE_COCKPIT = "cockpit"
private const val ROUTE_NAVIGATE = "navigate"
private const val ROUTE_TRIPS = "trips"
private const val ROUTE_POD = "pod"

private data class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TOP_DESTINATIONS = listOf(
    TopDestination(ROUTE_COCKPIT, "Ride", Icons.Filled.Speed, Icons.Outlined.Speed),
    TopDestination(ROUTE_NAVIGATE, "Navigate", Icons.Filled.Navigation, Icons.Outlined.Navigation),
    TopDestination(ROUTE_TRIPS, "Trips", Icons.Filled.History, Icons.Outlined.History),
    TopDestination(ROUTE_POD, "Pod", Icons.Filled.Bluetooth, Icons.Outlined.Bluetooth)
)

@Composable
fun TripperSyncApp(
    onKeepScreenOnChanged: (Boolean) -> Unit,
    viewModel: TripperViewModel = viewModel()
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val gpsFix by viewModel.gpsFix.collectAsStateWithLifecycle()
    val podDisplay by viewModel.podDisplay.collectAsStateWithLifecycle()
    val activeRoute by viewModel.activeRoute.collectAsStateWithLifecycle()
    val activeTripRecorder by viewModel.activeTripRecorder.collectAsStateWithLifecycle()
    val tripHistory by viewModel.tripHistory.collectAsStateWithLifecycle()
    val isSpeedAlertDismissed by viewModel.isSpeedAlertDismissed.collectAsStateWithLifecycle()
    val planner by viewModel.planner.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val isBridgeGranted by viewModel.isNotificationAccessGranted.collectAsStateWithLifecycle()
    val isBridgeConnected by viewModel.isBridgeConnected.collectAsStateWithLifecycle()
    val isOnline by viewModel.isDeviceOnline.collectAsStateWithLifecycle()
    val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()
    val isGloveModeActive by viewModel.isGloveModeActive.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_COCKPIT

    var showPermissionSheet by rememberSaveable { mutableStateOf(false) }
    var blePromptedOnce by rememberSaveable { mutableStateOf(false) }
    var locationPromptedOnce by rememberSaveable { mutableStateOf(false) }
    var pendingScanAfterPermissions by rememberSaveable { mutableStateOf(false) }

    val blePermanentlyDenied = blePromptedOnce && !permissionState.hasBluetoothPermissions &&
        activity != null && !shouldShowBleRationale(activity)
    val locationPermanentlyDenied = locationPromptedOnce && !permissionState.hasAnyLocationPermission &&
        activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_FINE_LOCATION
        )

    LaunchedEffect(preferences.keepScreenOn) {
        onKeepScreenOnChanged(preferences.keepScreenOn)
    }

    LaunchedEffect(uiNotice) {
        uiNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    // Refresh Bluetooth, GPS, Install Sources, and Notification Bridge status when returning from Settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allCorePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        blePromptedOnce = true
        locationPromptedOnce = true
        viewModel.onPermissionsUpdated()
        if (pendingScanAfterPermissions && viewModel.hasBlePermissions()) {
            pendingScanAfterPermissions = false
            showPermissionSheet = false
            viewModel.startPodScan()
        } else if (viewModel.permissionState.value.allCoreRidePermissionsGranted) {
            showPermissionSheet = false
        }
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        blePromptedOnce = true
        viewModel.onPermissionsUpdated()
        if (pendingScanAfterPermissions && viewModel.hasBlePermissions()) {
            pendingScanAfterPermissions = false
            showPermissionSheet = false
            viewModel.startPodScan()
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationPromptedOnce = true
        viewModel.onPermissionsUpdated()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemStatus()
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    var pendingExportTrip by remember { mutableStateOf<TripHistoryRecord?>(null) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.setGloveMode(false)
                viewModel.onVoiceSearchResult(spoken)
                navigateToTab(ROUTE_NAVIGATE)
            }
        }
    }

    val importGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importGpxFromUri(uri)
        }
    }

    val exportGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val trip = pendingExportTrip
        pendingExportTrip = null
        if (uri != null && trip != null) {
            viewModel.exportTripToUri(trip, uri)
        }
    }

    fun launchVoiceDestinationSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak destination to ride to")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.postInfoMessage("Voice input unavailable on this device — type destination in Navigate")
            navigateToTab(ROUTE_NAVIGATE)
        }
    }

    fun launchImportGpx() {
        try {
            importGpxLauncher.launch(
                arrayOf("application/gpx+xml", "application/xml", "text/xml", "application/octet-stream", "*/*")
            )
        } catch (_: Exception) {
            viewModel.postInfoMessage("No file picker available to select GPX file")
        }
    }

    fun launchExportTripGpx(trip: TripHistoryRecord) {
        pendingExportTrip = trip
        try {
            exportGpxLauncher.launch(GpxCodec.suggestedExportFileName(trip))
        } catch (_: Exception) {
            pendingExportTrip = null
            viewModel.postInfoMessage("Unable to open save dialog for GPX export")
        }
    }

    fun requestAllCorePermissions() {
        val perms = buildSet {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        allCorePermissionLauncher.launch(perms.toTypedArray())
    }

    fun requestBlePermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                // Android 8.0 - 11 (API 26-30) BLE scan runtime permissions
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        blePermissionLauncher.launch(perms.toTypedArray())
    }

    fun requestLocationPermissions() {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        locationPermissionLauncher.launch(perms.toTypedArray())
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun requestEnableBluetooth() {
        try {
            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: Exception) {
            viewModel.openAppDetailsSettings()
        }
    }

    val hasUpdateBadge = appUpdateState.status is AppUpdateStatus.UpdateAvailable
    val needsPermissionBadge = !permissionState.allCoreRidePermissionsGranted

    TripperSyncTheme(nightMode = preferences.nightDisplayMode) {
        val bgColor = MaterialTheme.colorScheme.background
        val ambientGlowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(color = bgColor)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ambientGlowColor, Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.14f),
                            radius = size.maxDimension * 0.62f
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.14f),
                        radius = size.maxDimension * 0.62f
                    )
                }
        ) {
            val isExpandedScreen = maxWidth >= 680.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!isExpandedScreen) {
                        androidx.compose.foundation.layout.Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                TOP_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    val showPodDot = dest.route == ROUTE_POD && (hasUpdateBadge || needsPermissionBadge)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(dest.route) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        icon = {
                                            BadgedBox(
                                                badge = {
                                                    if (showPodDot) {
                                                        Badge(
                                                            containerColor = if (hasUpdateBadge) PodMint else MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            }
                                        },
                                        label = { Text(dest.label) },
                                        modifier = Modifier.testTag("nav_tab_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpandedScreen) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            TOP_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val showPodDot = dest.route == ROUTE_POD && (hasUpdateBadge || needsPermissionBadge)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (showPodDot) {
                                                    Badge(
                                                        containerColor = if (hasUpdateBadge) PodMint else MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(
                                                if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        }
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("rail_tab_${dest.route}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_COCKPIT
                        ) {
                            composable(ROUTE_COCKPIT) {
                                CockpitScreen(
                                    podDisplay = podDisplay,
                                    bleState = bleState,
                                    permissionState = permissionState,
                                    appUpdateState = appUpdateState,
                                    gpsFix = gpsFix,
                                    activeRoute = activeRoute,
                                    activeTripRecorder = activeTripRecorder,
                                    preferences = preferences,
                                    incomingCall = incomingCall,
                                    nowPlaying = nowPlaying,
                                    isSpeedAlertDismissed = isSpeedAlertDismissed,
                                    isBridgeGranted = isBridgeGranted,
                                    isOnline = isOnline,
                                    hasOfflineRoute = planner.hasOfflineCachedRoute,
                                    offlineRouteTitle = planner.offlineCachedRouteTitle,
                                    isExpandedScreen = isExpandedScreen,
                                    onSelectMode = viewModel::setPodMode,
                                    onSelectClockTheme = viewModel::setClockTheme,
                                    onSelectDialTheme = viewModel::setDialTheme,
                                    onCycleNightMode = {
                                        val all = NightDisplayMode.entries
                                        val next = all[(all.indexOf(preferences.nightDisplayMode) + 1) % all.size]
                                        viewModel.setNightDisplayMode(next)
                                    },
                                    onCycleEtaMode = {
                                        val all = EtaDisplayMode.entries
                                        val next = all[(all.indexOf(preferences.etaDisplayMode) + 1) % all.size]
                                        viewModel.setEtaDisplayMode(next)
                                    },
                                    onOpenNavigate = { navigateToTab(ROUTE_NAVIGATE) },
                                    onOpenTrips = { navigateToTab(ROUTE_TRIPS) },
                                    onOpenPodBle = { navigateToTab(ROUTE_POD) },
                                    onOpenUpdateDialog = viewModel::openUpdateDialog,
                                    onOpenPermissionSheet = { showPermissionSheet = true },
                                    onResumeOfflineRoute = { viewModel.loadOfflineCachedRouteAndStart() },
                                    onSelectRecent = { dest ->
                                        viewModel.selectRecentDestination(dest)
                                        navigateToTab(ROUTE_NAVIGATE)
                                    },
                                    onStopNavigation = viewModel::stopRideNavigation,
                                    onReroute = viewModel::triggerManualReroute,
                                    onPrevStep = viewModel::inspectPreviousStep,
                                    onNextStep = viewModel::inspectNextStep,
                                    onAnswerCall = viewModel::answerIncomingCall,
                                    onDeclineCall = viewModel::declineIncomingCall,
                                    onDismissSpeedAlert = viewModel::dismissCurrentSpeedAlert,
                                    onMediaPrev = viewModel::mediaPrevious,
                                    onMediaPlayPause = viewModel::mediaPlayPause,
                                    onMediaNext = viewModel::mediaNext,
                                    onRefreshBattery = viewModel::refreshPodBattery,
                                    onRequestLocationPermission = {
                                        if (permissionState.hasAnyLocationPermission) {
                                            viewModel.refreshSystemStatus()
                                        } else {
                                            showPermissionSheet = true
                                        }
                                    },
                                    onOpenGloveMode = { viewModel.setGloveMode(true) },
                                    onStartVoiceSearch = { launchVoiceDestinationSearch() },
                                    onToggleVoicePrompts = {
                                        viewModel.setVoicePromptsEnabled(!preferences.voicePromptsEnabled)
                                    },
                                    onSelectSavedPlace = { place ->
                                        viewModel.selectSavedPlace(place)
                                        navigateToTab(ROUTE_NAVIGATE)
                                    },
                                    onSaveCurrentGpsForSlot = { slot ->
                                        viewModel.saveCurrentGpsAsPlace(slot)
                                    },
                                    onSearchFuelNearby = {
                                        viewModel.searchFuelNearby()
                                        navigateToTab(ROUTE_NAVIGATE)
                                    },
                                    onDeleteSavedPlace = viewModel::deleteSavedPlace
                                )
                            }

                            composable(ROUTE_NAVIGATE) {
                                NavigateScreen(
                                    planner = planner,
                                    gpsFix = gpsFix,
                                    useImperialUnits = preferences.useImperialUnits,
                                    isOnline = isOnline,
                                    savedPlaces = preferences.savedPlaces,
                                    recentDestinations = preferences.recentDestinations,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onPerformSearch = viewModel::performDestinationSearch,
                                    onStartVoiceSearch = { launchVoiceDestinationSearch() },
                                    onImportGpxClick = { launchImportGpx() },
                                    onOriginQueryChange = viewModel::updateOriginSearchQuery,
                                    onPerformOriginSearch = viewModel::performOriginSearch,
                                    onSelectOrigin = viewModel::selectCustomOrigin,
                                    onUseGpsOrigin = viewModel::useGpsAsOrigin,
                                    onSelectDestination = viewModel::calculateRouteTo,
                                    onSelectSavedPlace = viewModel::selectSavedPlace,
                                    onSaveCurrentGpsForSlot = { slot -> viewModel.saveCurrentGpsAsPlace(slot) },
                                    onSavePlannedDestinationForSlot = { slot ->
                                        viewModel.savePlannedDestinationAsPlace(slot)
                                    },
                                    onSearchFuelNearby = viewModel::searchFuelNearby,
                                    onDeleteSavedPlace = viewModel::deleteSavedPlace,
                                    onSelectRecent = viewModel::selectRecentDestination,
                                    onStartRide = {
                                        if (viewModel.startRideFromPlannedRoute()) {
                                            navigateToTab(ROUTE_COCKPIT)
                                        }
                                    },
                                    onLoadOfflineRoute = {
                                        viewModel.loadOfflineCachedRouteAndStart()
                                        navigateToTab(ROUTE_COCKPIT)
                                    },
                                    onLaunchExternalApp = viewModel::launchInExternalNavApp,
                                    onClearPlannedRoute = viewModel::clearPlannedRoute,
                                    onRequestLocationPermission = { showPermissionSheet = true }
                                )
                            }

                            composable(ROUTE_TRIPS) {
                                TripHistoryScreen(
                                    tripHistory = tripHistory,
                                    activeRecorder = activeTripRecorder,
                                    maintenanceTasks = preferences.maintenanceTasks,
                                    bikeBaseOdometerKm = preferences.bikeBaseOdometerKm,
                                    useImperialUnits = preferences.useImperialUnits,
                                    hasLocationPermission = permissionState.hasAnyLocationPermission,
                                    onStartFreeRide = viewModel::startManualTripRecording,
                                    onStopAndSaveTrip = viewModel::stopAndSaveActiveTrip,
                                    onExportTripGpx = { trip -> launchExportTripGpx(trip) },
                                    onDeleteTrip = viewModel::deleteTripRecord,
                                    onClearAllTrips = viewModel::clearAllTripHistory,
                                    onMarkMaintenanceDone = viewModel::markMaintenanceDone,
                                    onAddMaintenanceTask = viewModel::addMaintenanceTask,
                                    onDeleteMaintenanceTask = viewModel::deleteMaintenanceTask,
                                    onUpdateBaseOdometerKm = viewModel::setBikeBaseOdometerKm,
                                    onRequestLocationPermission = { showPermissionSheet = true }
                                )
                            }

                            composable(ROUTE_POD) {
                                PodBleScreen(
                                    bleState = bleState,
                                    permissionState = permissionState,
                                    blePermanentlyDenied = blePermanentlyDenied,
                                    locationPermanentlyDenied = locationPermanentlyDenied,
                                    appUpdateState = appUpdateState,
                                    preferences = preferences,
                                    isNotificationAccessGranted = isBridgeGranted,
                                    isBridgeConnected = isBridgeConnected,
                                    onRequestAllCorePermissions = { requestAllCorePermissions() },
                                    onRequestBlePermissions = { requestBlePermissions() },
                                    onRequestEnableBluetooth = { requestEnableBluetooth() },
                                    onRequestLocationPermissions = { requestLocationPermissions() },
                                    onOpenLocationSettings = viewModel::openLocationSettings,
                                    onRequestNotificationPermission = { requestNotificationPermission() },
                                    onOpenAppSettings = viewModel::openAppDetailsSettings,
                                    onStartScan = {
                                        if (viewModel.hasBlePermissions() && viewModel.isBluetoothEnabled()) {
                                            viewModel.startPodScan()
                                        } else {
                                            pendingScanAfterPermissions = true
                                            showPermissionSheet = true
                                        }
                                    },
                                    onStopScan = viewModel::stopPodScan,
                                    onConnectDevice = { address, name ->
                                        if (viewModel.hasBlePermissions() && viewModel.isBluetoothEnabled()) {
                                            viewModel.connectToPod(address, name)
                                        } else {
                                            showPermissionSheet = true
                                        }
                                    },
                                    onPairAndConnectDevice = { address, name ->
                                        if (viewModel.hasBlePermissions() && viewModel.isBluetoothEnabled()) {
                                            viewModel.pairAndConnectPod(address, name)
                                        } else {
                                            showPermissionSheet = true
                                        }
                                    },
                                    onOpenBluetoothSettings = viewModel::openBluetoothSettings,
                                    onCopyBleDiagnostics = viewModel::copyBleDiagnosticsToClipboard,
                                    onSelectGattCharacteristic = viewModel::selectDiscoveredGattCharacteristic,
                                    onReconnectSavedPod = {
                                        if (viewModel.hasBlePermissions() && viewModel.isBluetoothEnabled()) {
                                            viewModel.reconnectSavedPod()
                                        } else {
                                            showPermissionSheet = true
                                        }
                                    },
                                    onArmAutoReconnect = viewModel::armAutoReconnectNow,
                                    onDisconnect = viewModel::disconnectPod,
                                    onForgetSavedPod = viewModel::forgetSavedPod,
                                    onSyncClock = { viewModel.syncClockNow(silent = false) },
                                    onSendTestPulse = viewModel::sendCurrentOrTestTurnPulse,
                                    onOpenNotificationSettings = viewModel::openNotificationBridgeSettings,
                                    onSetImperialUnits = viewModel::setImperialUnits,
                                    onSetDialTheme = viewModel::setDialTheme,
                                    onSetClockTheme = viewModel::setClockTheme,
                                    onSetEtaMode = viewModel::setEtaDisplayMode,
                                    onSetNightMode = viewModel::setNightDisplayMode,
                                    onSetAutoReconnect = viewModel::setAutoReconnectOnIgnition,
                                    onSetAutoRecordOnPodConnect = viewModel::setAutoRecordTripOnPodConnect,
                                    onSetVoicePromptsEnabled = viewModel::setVoicePromptsEnabled,
                                    onSetShowSpeedLimit = viewModel::setShowSpeedLimit,
                                    onSetSpeedAlertEnabled = viewModel::setSpeedAlertEnabled,
                                    onSetSpeedAlertToleranceKph = viewModel::setSpeedAlertToleranceKph,
                                    onSetShowCallOverlay = viewModel::setShowCallOverlay,
                                    onSetShowMusicControls = viewModel::setShowMusicControls,
                                    onSetExternalBridge = viewModel::setExternalBridgeEnabled,
                                    onSetAutoReroute = viewModel::setAutoReroute,
                                    onSetSyncClockIdle = viewModel::setSyncClockWhenIdle,
                                    onSetKeepScreenOn = viewModel::setKeepScreenOn,
                                    onSetShowAllBle = viewModel::setShowAllBleDevices,
                                    onSaveCustomUuids = viewModel::saveCustomUuids,
                                    onSaveGithubUpdateRepo = viewModel::saveGithubUpdateRepo,
                                    onResetGithubUpdateRepo = viewModel::resetGithubRepoToBuildDefault,
                                    onSetAutoCheckUpdatesOnLaunch = viewModel::setAutoCheckUpdatesOnLaunch,
                                    onSetIncludePrereleaseUpdates = viewModel::setIncludePrereleaseUpdates,
                                    onCheckForUpdates = { repo -> viewModel.checkForGitHubUpdates(repo, silent = false) },
                                    onOpenGitHubUrl = viewModel::openGitHubReleaseUrl
                                )
                            }
                        }
                    }
                }
            }

            // Full-Screen Glove-Friendly Riding Mode Overlay
            if (isGloveModeActive) {
                GloveModeOverlay(
                    podDisplay = podDisplay,
                    bleState = bleState,
                    activeRoute = activeRoute,
                    preferences = preferences,
                    onToggleVoicePrompts = {
                        viewModel.setVoicePromptsEnabled(!preferences.voicePromptsEnabled)
                    },
                    onVoiceSearch = { launchVoiceDestinationSearch() },
                    onPrevStep = viewModel::inspectPreviousStep,
                    onNextStep = viewModel::inspectNextStep,
                    onStopNavigation = viewModel::stopRideNavigation,
                    onExitGloveMode = { viewModel.setGloveMode(false) }
                )
            }

            // Dedicated Permission Handling Modal Bottom Sheet Layer
            if (showPermissionSheet) {
                PermissionSetupModalSheet(
                    permissionState = permissionState,
                    blePermanentlyDenied = blePermanentlyDenied,
                    locationPermanentlyDenied = locationPermanentlyDenied,
                    onDismiss = {
                        pendingScanAfterPermissions = false
                        showPermissionSheet = false
                    },
                    onRequestAllCore = { requestAllCorePermissions() },
                    onRequestBluetooth = { requestBlePermissions() },
                    onEnableBluetooth = { requestEnableBluetooth() },
                    onRequestLocation = { requestLocationPermissions() },
                    onOpenLocationSettings = viewModel::openLocationSettings,
                    onRequestNotifications = { requestNotificationPermission() },
                    onOpenAppSettings = viewModel::openAppDetailsSettings
                )
            }

            // In-App GitHub Release Self-Update Prompt
            val availableRelease = (appUpdateState.status as? AppUpdateStatus.UpdateAvailable)?.release
            if (appUpdateState.showUpdateDialog && availableRelease != null && !isGloveModeActive) {
                AppUpdateDialog(
                    currentVersionName = appUpdateState.currentVersionName,
                    release = availableRelease,
                    onDownloadUpdate = viewModel::openGitHubReleaseUrl,
                    onOpenReleaseNotes = viewModel::openGitHubReleaseUrl,
                    onSkipVersion = viewModel::skipAvailableUpdateVersion,
                    onDismiss = viewModel::dismissUpdateDialog
                )
            }
        }
    }
}

private fun shouldShowBleRationale(activity: Activity): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.BLUETOOTH_SCAN) ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
