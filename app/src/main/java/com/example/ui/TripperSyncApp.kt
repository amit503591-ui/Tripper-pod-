package com.example.ui

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Navigation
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
import com.example.domain.model.AppUpdateStatus
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.PermissionSetupModalSheet
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.NavigateScreen
import com.example.ui.screens.PodBleScreen
import com.example.ui.theme.TripperSyncTheme

private const val ROUTE_HOME = "home"
private const val ROUTE_NAVIGATE = "navigate"
private const val ROUTE_POD = "pod"

private data class SimpleDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val CONNECTED_DESTINATIONS = listOf(
    SimpleDestination(ROUTE_HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    SimpleDestination(ROUTE_NAVIGATE, "Navigate", Icons.Filled.Navigation, Icons.Outlined.Navigation),
    SimpleDestination(ROUTE_POD, "Pod", Icons.Filled.Bluetooth, Icons.Outlined.Bluetooth)
)

@Composable
fun TripperSyncApp(
    onKeepScreenOnChanged: (Boolean) -> Unit,
    viewModel: TripperViewModel = viewModel()
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val gpsFix by viewModel.gpsFix.collectAsStateWithLifecycle()
    val podDisplay by viewModel.podDisplay.collectAsStateWithLifecycle()
    val activeRoute by viewModel.activeRoute.collectAsStateWithLifecycle()
    val planner by viewModel.planner.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val isNotificationAccessEnabled by viewModel.isNotificationAccessEnabled.collectAsStateWithLifecycle()
    val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME

    var showPermissionSheet by rememberSaveable { mutableStateOf(false) }
    var blePromptedOnce by rememberSaveable { mutableStateOf(false) }
    var locationPromptedOnce by rememberSaveable { mutableStateOf(false) }
    var pendingScanAfterPermissions by rememberSaveable { mutableStateOf(false) }
    var wasPodConnected by rememberSaveable { mutableStateOf(false) }

    val blePermanentlyDenied = blePromptedOnce && !permissionState.hasBluetoothPermissions &&
        activity != null && !shouldShowBleRationale(activity)
    val locationPermanentlyDenied = locationPromptedOnce && !permissionState.hasAnyLocationPermission &&
        activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_FINE_LOCATION
        )

    LaunchedEffect(preferences.keepScreenOn, bleState.isConnected) {
        onKeepScreenOnChanged(preferences.keepScreenOn && bleState.isConnected)
    }

    LaunchedEffect(uiNotice) {
        uiNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    // Automatically open the Home page right after connecting to the Tripper Pod
    LaunchedEffect(bleState.isConnected) {
        if (bleState.isConnected && !wasPodConnected) {
            navController.navigate(ROUTE_HOME) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                launchSingleTop = true
            }
        }
        wasPodConnected = bleState.isConnected
    }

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

    @Composable
    fun podScreenContent(showConnectHeader: Boolean) {
        PodBleScreen(
            bleState = bleState,
            permissionState = permissionState,
            preferences = preferences,
            appUpdateState = appUpdateState,
            isConnectGateMode = showConnectHeader,
            onOpenPermissionSheet = { showPermissionSheet = true },
            onRequestEnableBluetooth = { requestEnableBluetooth() },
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
            onSubmitPodPin = viewModel::submitPodPin,
            onRequestShowPin = viewModel::requestPodShowPin,
            onDismissPodPinPrompt = viewModel::dismissPodPinPrompt,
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
            onDisconnect = viewModel::disconnectPod,
            onForgetSavedPod = viewModel::forgetSavedPod,
            onSendTestPulse = viewModel::sendCurrentOrTestTurnPulse,
            onCheckForUpdates = { viewModel.checkForGitHubUpdates(silent = false) },
            onOpenUpdateDialog = viewModel::openUpdateDialog,
            onSetImperialUnits = viewModel::setImperialUnits,
            onSetUse24HourClock = viewModel::setUse24HourClock,
            onSetAutoReconnect = viewModel::setAutoReconnectOnIgnition,
            onSetEtaMode = viewModel::setEtaDisplayMode,
            onSetShowCallerName = viewModel::setShowCallOverlay,
            onSendTestCaller = { viewModel.sendTestCallerAlert() },
            isNotificationAccessEnabled = isNotificationAccessEnabled,
            onOpenNotificationAccessSettings = viewModel::openNotificationAccessSettings,
            onSetShowAllBle = viewModel::setShowAllBleDevices
        )
    }

    TripperSyncTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpandedScreen = maxWidth >= 680.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    // Only show tabs after connecting to the Tripper Pod
                    if (bleState.isConnected && !isExpandedScreen) {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                CONNECTED_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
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
                }
            ) { innerPadding ->
                if (!bleState.isConnected) {
                    // First screen before connecting: clean, focused Connect Tripper Pod screen
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        podScreenContent(showConnectHeader = true)
                    }
                } else {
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
                                CONNECTED_DESTINATIONS.forEach { dest ->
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
                                startDestination = ROUTE_HOME
                            ) {
                                composable(ROUTE_HOME) {
                                    CockpitScreen(
                                        podDisplay = podDisplay,
                                        bleState = bleState,
                                        gpsFix = gpsFix,
                                        activeRoute = activeRoute,
                                        preferences = preferences,
                                        isExpandedScreen = isExpandedScreen,
                                        onOpenNavigate = { navigateToTab(ROUTE_NAVIGATE) },
                                        onOpenPod = { navigateToTab(ROUTE_POD) },
                                        onSelectRecent = { dest ->
                                            viewModel.selectRecentDestination(dest)
                                            navigateToTab(ROUTE_NAVIGATE)
                                        },
                                        onCycleEtaMode = viewModel::cycleEtaDisplayMode,
                                        onSetEtaMode = viewModel::setEtaDisplayMode,
                                        onStopNavigation = viewModel::stopRideNavigation,
                                        onReroute = viewModel::triggerManualReroute,
                                        onPrevStep = viewModel::inspectPreviousStep,
                                        onNextStep = viewModel::inspectNextStep,
                                        onRefreshBattery = viewModel::refreshPodBattery,
                                        onRequestLocationPermission = {
                                            if (permissionState.hasAnyLocationPermission) {
                                                viewModel.refreshSystemStatus()
                                            } else {
                                                showPermissionSheet = true
                                            }
                                        }
                                    )
                                }

                                composable(ROUTE_NAVIGATE) {
                                    NavigateScreen(
                                        planner = planner,
                                        gpsFix = gpsFix,
                                        useImperialUnits = preferences.useImperialUnits,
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
                                                navigateToTab(ROUTE_HOME)
                                            }
                                        },
                                        onLaunchExternalApp = viewModel::launchInExternalNavApp,
                                        onClearPlannedRoute = viewModel::clearPlannedRoute,
                                        onRequestLocationPermission = { showPermissionSheet = true }
                                    )
                                }

                                composable(ROUTE_POD) {
                                    podScreenContent(showConnectHeader = false)
                                }
                            }
                        }
                    }
                }
            }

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

            val availableRelease = (appUpdateState.status as? AppUpdateStatus.UpdateAvailable)?.release
            if (appUpdateState.showUpdateDialog && availableRelease != null) {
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
