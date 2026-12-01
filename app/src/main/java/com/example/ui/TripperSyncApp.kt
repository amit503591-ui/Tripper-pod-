package com.example.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.NavigateScreen
import com.example.ui.screens.PodBleScreen
import com.example.ui.screens.TripHistoryScreen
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
    TopDestination(ROUTE_COCKPIT, "Cockpit", Icons.Filled.Speed, Icons.Outlined.Speed),
    TopDestination(ROUTE_NAVIGATE, "Navigate", Icons.Filled.Navigation, Icons.Outlined.Navigation),
    TopDestination(ROUTE_TRIPS, "Trips", Icons.Filled.History, Icons.Outlined.History),
    TopDestination(ROUTE_POD, "Pod BLE", Icons.Filled.Bluetooth, Icons.Outlined.Bluetooth)
)

@Composable
fun TripperSyncApp(
    onKeepScreenOnChanged: (Boolean) -> Unit,
    viewModel: TripperViewModel = viewModel()
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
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

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_COCKPIT

    LaunchedEffect(preferences.keepScreenOn) {
        onKeepScreenOnChanged(preferences.keepScreenOn)
    }

    LaunchedEffect(uiNotice) {
        uiNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    // Refresh Bluetooth, GPS, and Notification Bridge status whenever returning from System Settings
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

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemStatus()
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

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    TripperSyncTheme(nightMode = preferences.nightDisplayMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpandedScreen = maxWidth >= 680.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!isExpandedScreen) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            TOP_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("nav_tab_${dest.route}")
                                )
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
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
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
                                    onRequestLocationPermission = { requestLocationPermissions() }
                                )
                            }

                            composable(ROUTE_NAVIGATE) {
                                NavigateScreen(
                                    planner = planner,
                                    gpsFix = gpsFix,
                                    useImperialUnits = preferences.useImperialUnits,
                                    isOnline = isOnline,
                                    recentDestinations = preferences.recentDestinations,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onPerformSearch = viewModel::performDestinationSearch,
                                    onOriginQueryChange = viewModel::updateOriginSearchQuery,
                                    onPerformOriginSearch = viewModel::performOriginSearch,
                                    onSelectOrigin = viewModel::selectCustomOrigin,
                                    onUseGpsOrigin = viewModel::useGpsAsOrigin,
                                    onSelectDestination = viewModel::calculateRouteTo,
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
                                    onRequestLocationPermission = { requestLocationPermissions() }
                                )
                            }

                            composable(ROUTE_TRIPS) {
                                TripHistoryScreen(
                                    tripHistory = tripHistory,
                                    activeRecorder = activeTripRecorder,
                                    useImperialUnits = preferences.useImperialUnits,
                                    hasLocationPermission = viewModel.hasLocationPermission(),
                                    onStartFreeRide = viewModel::startManualTripRecording,
                                    onStopAndSaveTrip = viewModel::stopAndSaveActiveTrip,
                                    onDeleteTrip = viewModel::deleteTripRecord,
                                    onClearAllTrips = viewModel::clearAllTripHistory,
                                    onRequestLocationPermission = { requestLocationPermissions() }
                                )
                            }

                            composable(ROUTE_POD) {
                                PodBleScreen(
                                    bleState = bleState,
                                    preferences = preferences,
                                    isNotificationAccessGranted = isBridgeGranted,
                                    isBridgeConnected = isBridgeConnected,
                                    onRequestBlePermissions = { requestBlePermissions() },
                                    onRequestEnableBluetooth = {
                                        try {
                                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                        } catch (_: Exception) {
                                        }
                                    },
                                    onStartScan = {
                                        if (viewModel.hasBlePermissions()) {
                                            viewModel.startPodScan()
                                        } else {
                                            requestBlePermissions()
                                        }
                                    },
                                    onStopScan = viewModel::stopPodScan,
                                    onConnectDevice = viewModel::connectToPod,
                                    onReconnectSavedPod = viewModel::reconnectSavedPod,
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
                                    onSaveCustomUuids = viewModel::saveCustomUuids
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
