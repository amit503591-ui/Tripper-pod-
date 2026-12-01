package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.ble.TripperBleManager
import com.example.data.bridge.TripperBridgeBus
import com.example.data.location.LocationTracker
import com.example.data.prefs.PreferencesRepository
import com.example.data.routing.NavigationRepository
import com.example.data.routing.SpeedLimitRepository
import com.example.data.sensors.CompassSensorManager
import com.example.data.update.GitHubUpdateRepository
import com.example.data.update.ReleaseCheckResult
import com.example.domain.model.ActiveRoute
import com.example.domain.model.ActiveTripRecorderState
import com.example.domain.model.AppUpdateState
import com.example.domain.model.AppUpdateStatus
import com.example.domain.model.BleConnectionState
import com.example.domain.model.ClockTheme
import com.example.domain.model.CompassTelemetry
import com.example.domain.model.DevicePermissionState
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.ExternalNavUpdate
import com.example.domain.model.GeoPoint
import com.example.domain.model.GitHubReleaseInfo
import com.example.domain.model.GpsFix
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.NowPlayingHud
import com.example.domain.model.PlaceResult
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.domain.model.SavedDestination
import com.example.domain.model.SpeedLimitInfo
import com.example.domain.model.TripHistoryRecord
import com.example.domain.model.TripperPreferences
import com.example.service.TripperSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class NavigationPlannerState(
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchResults: List<PlaceResult> = emptyList(),
    val searchError: String? = null,
    val originSearchQuery: String = "",
    val isSearchingOrigin: Boolean = false,
    val originResults: List<PlaceResult> = emptyList(),
    val customOrigin: PlaceResult? = null,
    val useGpsOrigin: Boolean = true,
    val isCalculatingRoute: Boolean = false,
    val routeError: String? = null,
    val plannedRoute: ActiveRoute? = null,
    val selectedDestination: PlaceResult? = null,
    val hasOfflineCachedRoute: Boolean = false,
    val offlineCachedRouteTitle: String = ""
)

class TripperViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val bleManager = TripperBleManager(appContext)
    private val locationTracker = LocationTracker(appContext)
    private val compassManager = CompassSensorManager(appContext)
    private val navigationRepo = NavigationRepository()
    private val speedLimitRepo = SpeedLimitRepository()
    private val prefsRepo = PreferencesRepository(appContext)
    private val updateRepo = GitHubUpdateRepository(appContext)

    val bleState: StateFlow<BleConnectionState> = bleManager.state
    val gpsFix: StateFlow<GpsFix> = locationTracker.gpsFix
    val compassTelemetry: StateFlow<CompassTelemetry> = compassManager.telemetry
    val isBridgeConnected: StateFlow<Boolean> = TripperBridgeBus.isBridgeConnected
    val incomingCall: StateFlow<IncomingCallHud?> = TripperBridgeBus.incomingCall
    val nowPlaying: StateFlow<NowPlayingHud> = TripperBridgeBus.nowPlaying
    val externalNav: StateFlow<ExternalNavUpdate?> = TripperBridgeBus.externalNav

    val preferences: StateFlow<TripperPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = TripperPreferences()
    )

    val tripHistory: StateFlow<List<TripHistoryRecord>> = prefsRepo.tripHistoryFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _activeRoute = MutableStateFlow<ActiveRoute?>(null)
    val activeRoute: StateFlow<ActiveRoute?> = _activeRoute.asStateFlow()

    private val _activeTripRecorder = MutableStateFlow(ActiveTripRecorderState())
    val activeTripRecorder: StateFlow<ActiveTripRecorderState> = _activeTripRecorder.asStateFlow()

    private val _isSpeedAlertDismissed = MutableStateFlow(false)
    val isSpeedAlertDismissed: StateFlow<Boolean> = _isSpeedAlertDismissed.asStateFlow()

    private val _speedLimitInfo = MutableStateFlow(SpeedLimitInfo())
    val speedLimitInfo: StateFlow<SpeedLimitInfo> = _speedLimitInfo.asStateFlow()

    private val _planner = MutableStateFlow(NavigationPlannerState())
    val planner: StateFlow<NavigationPlannerState> = _planner.asStateFlow()

    private val _isNotificationAccessGranted = MutableStateFlow(
        runCatching { TripperBridgeBus.isNotificationAccessEnabled(appContext) }.getOrDefault(false)
    )
    val isNotificationAccessGranted: StateFlow<Boolean> = _isNotificationAccessGranted.asStateFlow()

    private val _isDeviceOnline = MutableStateFlow(checkNetworkOnline())
    val isDeviceOnline: StateFlow<Boolean> = _isDeviceOnline.asStateFlow()

    private val _podDisplay = MutableStateFlow(buildIdleDisplayState(PodMode.CLOCK))
    val podDisplay: StateFlow<PodDisplayState> = _podDisplay.asStateFlow()

    private val _permissionState = MutableStateFlow(computePermissionState())
    val permissionState: StateFlow<DevicePermissionState> = _permissionState.asStateFlow()

    private val _appUpdateState = MutableStateFlow(
        AppUpdateState(
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE
        )
    )
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private var selectedIdleMode: PodMode = PodMode.CLOCK
    private var currentStepIndex: Int = 0
    private var lastRerouteTimestampMs: Long = 0L
    private var lastBleNavSyncMs: Long = 0L
    private var lastBleCompassSyncMs: Long = 0L
    private var lastCompassSyncedAzimuth: Float = -999f
    private var lastSyncedClockMinute: Int = -1
    private var lastRecordedTripPoint: GeoPoint? = null
    private var lastRecordedTripFixTimeMs: Long = 0L
    private var wasExceedingSpeedLimit: Boolean = false
    private var lastSpeedAlertNotificationMs: Long = 0L
    private var searchJob: Job? = null
    private var originSearchJob: Job? = null
    private var updateDownloadJob: Job? = null

    companion object {
        private const val STEP_ADVANCE_RADIUS_M = 30.0
        private const val OFF_ROUTE_THRESHOLD_M = 95.0
        private const val REROUTE_COOLDOWN_MS = 18_000L
        private const val BLE_SYNC_MIN_INTERVAL_MS = 1_000L
        private const val BLE_COMPASS_MIN_INTERVAL_MS = 600L
        private const val SPEED_ALERT_NOTIFY_COOLDOWN_MS = 15_000L
    }

    init {
        observePreferences()
        observeBleConnections()
        observeGpsUpdates()
        observeCompassUpdates()
        observeExternalNavBridge()
        observeIncomingCallsForBle()
        loadCachedOfflineRouteSummary()
        startClockHeartbeat()

        compassManager.start()
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = false)
        }
    }

    private fun loadCachedOfflineRouteSummary() {
        viewModelScope.launch {
            val cached = prefsRepo.loadOfflineRoute()
            if (cached != null) {
                _planner.update {
                    it.copy(
                        hasOfflineCachedRoute = true,
                        offlineCachedRouteTitle = "${cached.originName} → ${cached.destinationName}"
                    )
                }
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferences.collect { prefs ->
                bleManager.updateCustomUuids(prefs.customServiceUuid, prefs.customTxCharacteristicUuid)
                bleManager.setShowAllDevices(prefs.showAllBleDevices)
                bleManager.configureAutoReconnect(
                    enabled = prefs.autoReconnectOnIgnition,
                    podAddress = prefs.savedPodAddress,
                    podName = prefs.savedPodName
                )
                if (prefs.githubUpdateRepo.isNotBlank()) {
                    _appUpdateState.update { it.copy(repositorySlug = prefs.githubUpdateRepo) }
                }
            }
        }
    }

    private fun observeBleConnections() {
        viewModelScope.launch {
            var wasConnected = false
            bleState.collect { state ->
                if (state.isConnected && !wasConnected) {
                    val addr = state.connectedDeviceAddress
                    val name = state.connectedDeviceName
                    if (!addr.isNullOrBlank() && !name.isNullOrBlank()) {
                        prefsRepo.savePairedPod(name, addr)
                    }
                    val prefs = preferences.value
                    bleManager.sendThemeConfigFrame(prefs.clockTheme, prefs.nightDisplayMode, prefs.etaDisplayMode)
                    when (_podDisplay.value.podMode) {
                        PodMode.NAVIGATION -> pushNavigationFrameThrottled(force = true)
                        PodMode.COMPASS -> pushCompassFrameThrottled(force = true)
                        PodMode.CLOCK -> if (prefs.syncClockWhenIdle) syncClockNow(silent = true)
                    }
                }
                wasConnected = state.isConnected
            }
        }
    }

    private fun observeGpsUpdates() {
        viewModelScope.launch {
            gpsFix.collect { fix ->
                _isDeviceOnline.value = checkNetworkOnline()
                val pt = fix.point
                if (pt != null && preferences.value.showSpeedLimit && _isDeviceOnline.value) {
                    viewModelScope.launch {
                        val limitInfo = speedLimitRepo.fetchSpeedLimitIfNeeded(pt)
                        _speedLimitInfo.value = limitInfo
                        _podDisplay.update {
                            it.copy(
                                speedLimitKph = limitInfo.limitKph,
                                speedLimitRoadName = limitInfo.roadName
                            )
                        }
                        evaluateOverspeedAlert(fix.speedMps, limitInfo.limitKph, limitInfo.roadName)
                    }
                }

                // Accumulate live GPS distance & peak speed for active trip history recorder
                if (pt != null && _activeTripRecorder.value.isRecording) {
                    recordTripGpsSample(pt, fix)
                }

                val route = _activeRoute.value
                if (route == null) {
                    _podDisplay.update {
                        it.copy(
                            speedMps = fix.speedMps,
                            bearingDegrees = fix.bearingDegrees,
                            isOfflineMode = !_isDeviceOnline.value,
                            liveTripDistanceMeters = _activeTripRecorder.value.distanceMeters,
                            liveTripDurationSeconds = _activeTripRecorder.value.elapsedSeconds
                        )
                    }
                    evaluateOverspeedAlert(
                        fix.speedMps,
                        _speedLimitInfo.value.limitKph,
                        _speedLimitInfo.value.roadName
                    )
                    return@collect
                }
                if (pt != null) {
                    processLiveGpsOnRoute(route, fix)
                }
                evaluateOverspeedAlert(
                    fix.speedMps,
                    _speedLimitInfo.value.limitKph,
                    _speedLimitInfo.value.roadName
                )
            }
        }
    }

    private fun evaluateOverspeedAlert(speedMps: Float, limitKph: Int?, roadName: String) {
        val prefs = preferences.value
        if (!prefs.showSpeedLimit || !prefs.speedAlertEnabled || limitKph == null) {
            if (wasExceedingSpeedLimit) {
                wasExceedingSpeedLimit = false
                _isSpeedAlertDismissed.value = false
                TripperSyncService.clearSpeedLimitAlertNotification(appContext)
            }
            return
        }

        val currentKph = speedMps * 3.6f
        val exceeding = currentKph > (limitKph + prefs.speedAlertToleranceKph.coerceAtLeast(0))

        if (exceeding) {
            val now = System.currentTimeMillis()
            if (!wasExceedingSpeedLimit) {
                wasExceedingSpeedLimit = true
                _isSpeedAlertDismissed.value = false
                if (_activeTripRecorder.value.isRecording) {
                    _activeTripRecorder.update { it.copy(overspeedAlerts = it.overspeedAlerts + 1) }
                }
                // Immediately push updated nav frame with overspeed bit set to Tripper Pod
                if (_podDisplay.value.isNavigating) {
                    pushNavigationFrameThrottled(force = true)
                }
            }
            if (now - lastSpeedAlertNotificationMs >= SPEED_ALERT_NOTIFY_COOLDOWN_MS) {
                lastSpeedAlertNotificationMs = now
                val (speedStr, speedUnit) = NavigationRepository.formatSpeed(speedMps, prefs.useImperialUnits)
                val limitDisplay = if (prefs.useImperialUnits) {
                    "${(limitKph * 0.621371).roundToInt()} mph"
                } else {
                    "$limitKph km/h"
                }
                val roadLabel = roadName.ifBlank { _podDisplay.value.roadName }
                TripperSyncService.showSpeedLimitAlertNotification(
                    context = appContext,
                    currentSpeedText = "$speedStr $speedUnit",
                    limitText = limitDisplay,
                    roadName = roadLabel
                )
            }
        } else if (wasExceedingSpeedLimit) {
            wasExceedingSpeedLimit = false
            _isSpeedAlertDismissed.value = false
            TripperSyncService.clearSpeedLimitAlertNotification(appContext)
            if (_podDisplay.value.isNavigating) {
                pushNavigationFrameThrottled(force = true)
            }
        }
    }

    private fun recordTripGpsSample(point: GeoPoint, fix: GpsFix) {
        val prev = lastRecordedTripPoint
        val nowMs = if (fix.timestampMs > 0L) fix.timestampMs else System.currentTimeMillis()
        var addedMeters = 0.0
        if (prev != null) {
            val segMeters = NavigationRepository.haversineMeters(prev, point)
            val dtSec = ((nowMs - lastRecordedTripFixTimeMs).coerceAtLeast(500L)) / 1000.0
            val impliedMps = segMeters / dtSec
            // Reject stationary GPS jitter (< 4m) and impossible teleport spikes (> 90 m/s / 324 km/h)
            if (segMeters >= 4.0 && segMeters <= 800.0 && impliedMps <= 90.0) {
                addedMeters = segMeters
                lastRecordedTripPoint = point
                lastRecordedTripFixTimeMs = nowMs
            }
        } else {
            lastRecordedTripPoint = point
            lastRecordedTripFixTimeMs = nowMs
        }

        val currentKph = (fix.speedMps * 3.6f).coerceIn(0f, 300f)
        _activeTripRecorder.update { rec ->
            if (!rec.isRecording) rec
            else rec.copy(
                distanceMeters = rec.distanceMeters + addedMeters,
                maxSpeedKph = max(rec.maxSpeedKph, currentKph)
            )
        }
    }

    private fun observeCompassUpdates() {
        viewModelScope.launch {
            compassTelemetry.collect { compass ->
                _podDisplay.update {
                    it.copy(
                        compassAzimuthDegrees = compass.azimuthDegrees,
                        compassCardinal = compass.cardinal
                    )
                }
                if (_podDisplay.value.podMode == PodMode.COMPASS) {
                    pushCompassFrameThrottled(force = false)
                }
            }
        }
    }

    private fun observeExternalNavBridge() {
        viewModelScope.launch {
            externalNav.collect { ext ->
                if (!preferences.value.externalBridgeEnabled) return@collect
                // Only mirror external nav (Google Maps / Mappls / Waze) when built-in route isn't active
                if (_activeRoute.value != null) return@collect

                if (ext != null) {
                    if (!_activeTripRecorder.value.isRecording) {
                        beginTripRecording(
                            title = "${ext.source.displayName} Ride",
                            originName = "Current GPS",
                            destinationName = ext.roadName.ifBlank { ext.source.displayName },
                            sourceLabel = ext.source.displayName,
                            isManualFreeRide = false
                        )
                    }
                    val arrivalStr = computeArrivalClockString(ext.etaMinutes)
                    _podDisplay.update {
                        it.copy(
                            podMode = PodMode.NAVIGATION,
                            navSource = ext.source,
                            isNavigating = true,
                            isOfflineMode = !_isDeviceOnline.value,
                            isArrived = ext.maneuver == ManeuverType.ARRIVE,
                            isOffRoute = ext.maneuver == ManeuverType.REROUTING,
                            isRerouting = ext.maneuver == ManeuverType.REROUTING,
                            primaryManeuver = ext.maneuver,
                            nextManeuver = null,
                            distanceToTurnMeters = ext.distanceMeters,
                            distanceLabelOverride = ext.distanceText.ifBlank { null },
                            stepTotalDistanceMeters = ext.distanceMeters.coerceAtLeast(100.0),
                            roadName = ext.roadName,
                            instruction = ext.instruction,
                            destinationName = ext.source.displayName,
                            remainingDistanceMeters = ext.remainingDistanceMeters,
                            etaMinutes = ext.etaMinutes,
                            arrivalTimeText = arrivalStr,
                            speedLimitKph = _speedLimitInfo.value.limitKph,
                            speedLimitRoadName = _speedLimitInfo.value.roadName
                        )
                    }
                    pushNavigationFrameThrottled(force = true)
                    val podTag = if (bleState.value.isConnected) "Pod Synced" else "Mirror Ready"
                    TripperSyncService.startOrUpdate(
                        appContext,
                        title = "${ext.source.displayName} · ${ext.maneuver.shortLabel}",
                        subtitle = "${ext.roadName} · $podTag"
                    )
                } else if (_podDisplay.value.navSource != ExternalNavSource.BUILT_IN) {
                    if (_activeTripRecorder.value.isRecording && !_activeTripRecorder.value.isManualFreeRide) {
                        finishAndPersistActiveTrip(fallbackDistanceMeters = 0.0, notifyUser = false)
                    }
                    TripperSyncService.stop(appContext)
                    _podDisplay.value = buildIdleDisplayState(selectedIdleMode)
                    if (bleState.value.isConnected) {
                        bleManager.sendClearFrame()
                    }
                }
            }
        }
    }

    private fun observeIncomingCallsForBle() {
        viewModelScope.launch {
            var lastCallerSent: String? = null
            incomingCall.collect { call ->
                if (!preferences.value.showCallOverlay) return@collect
                if (call != null && call.callerName != lastCallerSent) {
                    lastCallerSent = call.callerName
                    if (bleState.value.isConnected) {
                        bleManager.sendCallAlertFrame(call.callerName, isActive = true)
                    }
                } else if (call == null && lastCallerSent != null) {
                    lastCallerSent = null
                    if (bleState.value.isConnected) {
                        bleManager.sendCallAlertFrame("", isActive = false)
                    }
                }
            }
        }
    }

    private fun startClockHeartbeat() {
        viewModelScope.launch {
            while (isActive) {
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                val minute = cal.get(Calendar.MINUTE)
                val second = cal.get(Calendar.SECOND)
                val clockText = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
                val dateLabel = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time)

                if (_activeTripRecorder.value.isRecording) {
                    val elapsed = ((System.currentTimeMillis() - _activeTripRecorder.value.startedAtMs) / 1000L)
                        .coerceAtLeast(0L)
                    _activeTripRecorder.update { it.copy(elapsedSeconds = elapsed) }
                }

                _podDisplay.update {
                    it.copy(
                        clockTimeText = clockText,
                        clockHour = hour,
                        clockMinute = minute,
                        clockSecond = second,
                        dateLabel = dateLabel,
                        arrivalTimeText = if (it.isNavigating) computeArrivalClockString(it.etaMinutes) else "--:--",
                        liveTripDistanceMeters = _activeTripRecorder.value.distanceMeters,
                        liveTripDurationSeconds = _activeTripRecorder.value.elapsedSeconds
                    )
                }

                val currentMin = hour * 60 + minute
                if (_podDisplay.value.podMode == PodMode.CLOCK &&
                    bleState.value.isConnected &&
                    preferences.value.syncClockWhenIdle &&
                    currentMin != lastSyncedClockMinute
                ) {
                    lastSyncedClockMinute = currentMin
                    val prefs = preferences.value
                    bleManager.sendClockFrame(hour, minute, second, prefs.clockTheme, prefs.nightDisplayMode)
                }
                delay(1_000L)
            }
        }
    }

    // --- Mode Switching (Clock / Compass Direction-Only / Navigation) ---

    fun setPodMode(mode: PodMode) {
        if (mode == PodMode.NAVIGATION && _activeRoute.value == null && externalNav.value == null) {
            postNotice("Plan a route or start Google Maps / Mappls / Waze to enter Navigation mode")
            return
        }
        if (mode != PodMode.NAVIGATION) {
            selectedIdleMode = mode
        }
        _podDisplay.update {
            it.copy(
                podMode = mode,
                isNavigating = mode == PodMode.NAVIGATION && (_activeRoute.value != null || externalNav.value != null),
                primaryManeuver = if (mode == PodMode.CLOCK) ManeuverType.IDLE_CLOCK else it.primaryManeuver
            )
        }
        when (mode) {
            PodMode.COMPASS -> {
                compassManager.start()
                pushCompassFrameThrottled(force = true)
            }
            PodMode.CLOCK -> {
                syncClockNow(silent = true)
            }
            PodMode.NAVIGATION -> {
                pushNavigationFrameThrottled(force = true)
            }
        }
    }

    // --- Permissions & System Status ---

    fun onPermissionsUpdated() {
        bleManager.refreshAdapterStatus()
        _isNotificationAccessGranted.value = TripperBridgeBus.isNotificationAccessEnabled(appContext)
        _isDeviceOnline.value = checkNetworkOnline()
        _permissionState.value = computePermissionState()
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = _activeRoute.value != null)
        }
    }

    fun refreshSystemStatus() {
        bleManager.refreshAdapterStatus()
        _isNotificationAccessGranted.value = TripperBridgeBus.isNotificationAccessEnabled(appContext)
        _isDeviceOnline.value = checkNetworkOnline()
        _permissionState.value = computePermissionState()
    }

    private fun computePermissionState(): DevicePermissionState {
        val hasFine = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val locEnabled = runCatching {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            when {
                lm == null -> true
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> lm.isLocationEnabled
                else -> lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }.getOrDefault(true)

        return DevicePermissionState(
            hasBluetoothPermissions = bleManager.hasBleScanPermissions(),
            isBluetoothEnabled = bleManager.isBluetoothEnabled(),
            hasFineLocation = hasFine,
            hasCoarseLocation = hasCoarse,
            isLocationServicesEnabled = locEnabled,
            hasNotificationPermission = hasNotif,
            hasInstallUnknownAppsPermission = updateRepo.canRequestPackageInstalls(),
            androidApiLevel = Build.VERSION.SDK_INT
        )
    }

    fun openAppDetailsSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", appContext.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    fun openLocationSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    fun openNotificationBridgeSettings() {
        TripperBridgeBus.openNotificationAccessSettings(appContext)
    }

    fun hasBlePermissions(): Boolean = bleManager.hasBleScanPermissions()
    fun hasLocationPermission(): Boolean = locationTracker.hasLocationPermission()

    // --- GitHub Releases Direct APK Updater ---

    fun saveGithubUpdateRepo(rawRepo: String) {
        val normalized = GitHubUpdateRepository.normalizeRepositorySlug(rawRepo) ?: rawRepo.trim()
        _appUpdateState.update { it.copy(repositorySlug = normalized) }
        viewModelScope.launch {
            prefsRepo.setGithubUpdateRepo(normalized)
        }
    }

    fun checkForGitHubUpdates(overrideRepo: String? = null) {
        val raw = (overrideRepo ?: _appUpdateState.value.repositorySlug).trim()
        val normalized = GitHubUpdateRepository.normalizeRepositorySlug(raw)
        if (normalized == null) {
            _appUpdateState.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        "Enter a valid GitHub repository as owner/repo (e.g. username/tripper-sync)."
                    )
                )
            }
            return
        }

        _appUpdateState.update {
            it.copy(
                repositorySlug = normalized,
                status = AppUpdateStatus.Checking
            )
        }

        viewModelScope.launch {
            prefsRepo.setGithubUpdateRepo(normalized)
            when (val res = updateRepo.fetchLatestRelease(normalized, BuildConfig.VERSION_NAME)) {
                is ReleaseCheckResult.UpToDate -> {
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.UpToDate(res.latestTag),
                            lastCheckedMs = System.currentTimeMillis()
                        )
                    }
                    postNotice("Tripper Sync is already up to date (${res.latestTag})")
                }
                is ReleaseCheckResult.UpdateAvailable -> {
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.UpdateAvailable(res.release),
                            lastCheckedMs = System.currentTimeMillis()
                        )
                    }
                    postNotice("Update available: ${res.release.tagName}")
                }
                is ReleaseCheckResult.Failure -> {
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.Error(res.message),
                            lastCheckedMs = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    fun downloadAndInstallGitHubUpdate(release: GitHubReleaseInfo) {
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _appUpdateState.update {
                it.copy(
                    status = AppUpdateStatus.Downloading(
                        release = release,
                        bytesDownloaded = 0L,
                        totalBytes = release.apkSizeBytes
                    )
                )
            }
            var lastUiEmitMs = 0L
            val result = updateRepo.downloadAndVerifyApk(
                release = release,
                onProgress = { downloaded, total ->
                    val now = System.currentTimeMillis()
                    if (now - lastUiEmitMs >= 120L || (total > 0L && downloaded >= total)) {
                        lastUiEmitMs = now
                        _appUpdateState.update {
                            it.copy(
                                status = AppUpdateStatus.Downloading(
                                    release = release,
                                    bytesDownloaded = downloaded,
                                    totalBytes = total
                                )
                            )
                        }
                    }
                },
                onVerifying = {
                    _appUpdateState.update { it.copy(status = AppUpdateStatus.Verifying(release)) }
                }
            )

            result.onSuccess { downloaded ->
                _permissionState.value = computePermissionState()
                _appUpdateState.update {
                    it.copy(
                        status = AppUpdateStatus.ReadyToInstall(
                            release = release,
                            localApkPath = downloaded.apkFile.absolutePath,
                            sha256Verified = downloaded.sha256Verified
                        )
                    )
                }
                if (updateRepo.canRequestPackageInstalls()) {
                    installDownloadedApk(downloaded.apkFile.absolutePath)
                } else {
                    postNotice("APK downloaded — allow app installs from Tripper Sync to finish updating")
                }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _appUpdateState.update { it.copy(status = AppUpdateStatus.UpdateAvailable(release)) }
                    postNotice("Update download canceled")
                } else {
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.Error(
                                err.message ?: "Failed to download APK from GitHub."
                            )
                        )
                    }
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    fun installDownloadedApk(localApkPath: String) {
        if (!updateRepo.canRequestPackageInstalls()) {
            openUnknownSourcesInstallSettings()
            return
        }
        val res = updateRepo.launchApkInstaller(File(localApkPath))
        res.onFailure { err ->
            postNotice(err.message ?: "Unable to launch Android package installer")
        }
    }

    fun openUnknownSourcesInstallSettings() {
        runCatching {
            appContext.startActivity(updateRepo.createUnknownSourcesSettingsIntent())
        }.onFailure {
            openAppDetailsSettings()
        }
    }

    fun openGitHubReleaseUrl(url: String) {
        if (!GitHubUpdateRepository.isTrustedGitHubUrl(url)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    // --- Background Call & Music HUD Controls (Zero Navigation Interruption) ---

    fun answerIncomingCall() {
        if (!TripperBridgeBus.triggerAnswerCall()) {
            postNotice("Enable Notification Access Bridge to answer calls from HUD")
        }
    }

    fun declineIncomingCall() {
        if (!TripperBridgeBus.triggerDeclineCall()) {
            TripperBridgeBus.dismissCallOverlay()
        }
    }

    fun dismissCallBanner() {
        TripperBridgeBus.dismissCallOverlay()
    }

    fun mediaPlayPause() = TripperBridgeBus.dispatchMediaCommand(appContext, TripperBridgeBus.MediaCommand.PLAY_PAUSE)
    fun mediaNext() = TripperBridgeBus.dispatchMediaCommand(appContext, TripperBridgeBus.MediaCommand.NEXT)
    fun mediaPrevious() = TripperBridgeBus.dispatchMediaCommand(appContext, TripperBridgeBus.MediaCommand.PREVIOUS)

    // --- Bluetooth LE Scanner & Ignition Auto-Reconnect ---

    fun startPodScan() = bleManager.startScan()
    fun stopPodScan() = bleManager.stopScan()

    fun connectToPod(address: String, name: String) {
        bleManager.connectToDevice(address, name, autoConnectOnIgnition = false)
    }

    fun reconnectSavedPod() {
        val prefs = preferences.value
        if (prefs.savedPodAddress.isNotBlank()) {
            bleManager.connectToDevice(
                prefs.savedPodAddress,
                prefs.savedPodName.ifBlank { "Tripper Pod" },
                autoConnectOnIgnition = false
            )
        }
    }

    fun armAutoReconnectNow() {
        bleManager.armAutoReconnectForIgnition()
        postNotice("Auto-reconnect armed — Pod will pair when bike ignition turns ON")
    }

    fun disconnectPod() = bleManager.disconnect()

    fun refreshPodBattery() {
        val ok = bleManager.refreshPodBattery()
        postNotice(
            if (ok) "Reading Tripper Pod battery level…"
            else if (bleState.value.isConnected) "Connected Pod does not expose BLE Battery Service"
            else "Connect your Tripper Pod to read battery level"
        )
    }

    fun forgetSavedPod() {
        viewModelScope.launch {
            bleManager.disconnect()
            prefsRepo.clearSavedPod()
            postNotice("Saved Tripper Pod forgotten")
        }
    }

    fun syncClockNow(silent: Boolean = false) {
        val cal = Calendar.getInstance()
        val prefs = preferences.value
        val ok = bleManager.sendClockFrame(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND),
            prefs.clockTheme,
            prefs.nightDisplayMode
        )
        if (!silent) {
            postNotice(if (ok) "Clock & theme synced to Tripper Pod" else "Clock frame logged — pair Pod to send over BLE")
        }
    }

    fun sendCurrentOrTestTurnPulse() {
        val prefs = preferences.value
        val state = if (_podDisplay.value.isNavigating) {
            _podDisplay.value
        } else {
            PodDisplayState(
                podMode = PodMode.NAVIGATION,
                isNavigating = true,
                primaryManeuver = ManeuverType.RIGHT,
                nextManeuver = ManeuverType.ROUNDABOUT,
                distanceToTurnMeters = 250.0,
                stepTotalDistanceMeters = 500.0,
                roadName = "TRIPPER LINK CHECK",
                instruction = "Turn Right",
                remainingDistanceMeters = 1200.0,
                etaMinutes = 3,
                speedLimitKph = _speedLimitInfo.value.limitKph ?: 60
            )
        }
        val ok = bleManager.sendNavigationFrame(
            state, prefs.useImperialUnits, prefs.etaDisplayMode, prefs.nightDisplayMode
        )
        postNotice(
            if (ok) "Turn frame transmitted over BLE GATT"
            else "Packet framed locally — pair Tripper Pod to transmit via BLE"
        )
    }

    // --- Destination / Origin Search, Route Planning & External App Launch ---

    fun updateSearchQuery(query: String) {
        _planner.update { it.copy(searchQuery = query, searchError = null) }
    }

    fun performDestinationSearch() {
        val q = _planner.value.searchQuery.trim()
        if (q.length < 2) {
            _planner.update { it.copy(searchError = "Enter at least 2 characters to search") }
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _planner.update { it.copy(isSearching = true, searchError = null) }
            navigationRepo.searchPlaces(q).onSuccess { places ->
                _planner.update {
                    it.copy(
                        isSearching = false,
                        searchResults = places,
                        searchError = if (places.isEmpty()) "No places found for \"$q\"" else null
                    )
                }
            }.onFailure { err ->
                _planner.update {
                    it.copy(
                        isSearching = false,
                        searchError = "Offline or network error: ${err.localizedMessage ?: "Use Offline Cached Route or Google Maps/Mappls offline"}"
                    )
                }
            }
        }
    }

    fun updateOriginSearchQuery(query: String) {
        _planner.update { it.copy(originSearchQuery = query) }
    }

    fun performOriginSearch() {
        val q = _planner.value.originSearchQuery.trim()
        if (q.length < 2) return
        originSearchJob?.cancel()
        originSearchJob = viewModelScope.launch {
            _planner.update { it.copy(isSearchingOrigin = true) }
            navigationRepo.searchPlaces(q).onSuccess { places ->
                _planner.update { it.copy(isSearchingOrigin = false, originResults = places) }
            }.onFailure {
                _planner.update { it.copy(isSearchingOrigin = false) }
            }
        }
    }

    fun selectCustomOrigin(place: PlaceResult) {
        _planner.update {
            it.copy(
                useGpsOrigin = false,
                customOrigin = place,
                originResults = emptyList(),
                originSearchQuery = place.shortName,
                routeError = null
            )
        }
        _planner.value.selectedDestination?.let { calculateRouteTo(it) }
    }

    fun useGpsAsOrigin() {
        _planner.update {
            it.copy(
                useGpsOrigin = true,
                customOrigin = null,
                originResults = emptyList(),
                routeError = null
            )
        }
        _planner.value.selectedDestination?.let { calculateRouteTo(it) }
    }

    fun selectRecentDestination(saved: SavedDestination) {
        calculateRouteTo(
            PlaceResult(
                shortName = saved.name,
                displayName = saved.subtitle.ifBlank { saved.name },
                category = "Recent",
                point = GeoPoint(saved.latitude, saved.longitude)
            )
        )
    }

    fun calculateRouteTo(destination: PlaceResult) {
        val originPair: Pair<GeoPoint, String>? = if (_planner.value.useGpsOrigin) {
            gpsFix.value.point?.let { it to "Current GPS" }
                ?: _planner.value.customOrigin?.let { it.point to it.shortName }
        } else {
            _planner.value.customOrigin?.let { it.point to it.shortName }
        }

        if (originPair == null) {
            _planner.update {
                it.copy(
                    selectedDestination = destination,
                    routeError = "Waiting for GPS lock. Grant location permission or set a Start Location above."
                )
            }
            return
        }

        viewModelScope.launch {
            _planner.update {
                it.copy(
                    selectedDestination = destination,
                    isCalculatingRoute = true,
                    routeError = null
                )
            }
            navigationRepo.calculateRoute(
                origin = originPair.first,
                originName = originPair.second,
                destination = destination.point,
                destinationName = destination.shortName
            ).onSuccess { route ->
                prefsRepo.saveOfflineRoute(route)
                prefsRepo.addRecentDestination(
                    SavedDestination(
                        name = destination.shortName,
                        subtitle = destination.displayName,
                        latitude = destination.point.latitude,
                        longitude = destination.point.longitude
                    )
                )
                _planner.update {
                    it.copy(
                        isCalculatingRoute = false,
                        plannedRoute = route,
                        searchResults = emptyList(),
                        routeError = null,
                        hasOfflineCachedRoute = true,
                        offlineCachedRouteTitle = "${route.originName} → ${route.destinationName}"
                    )
                }
            }.onFailure { err ->
                _planner.update {
                    it.copy(
                        isCalculatingRoute = false,
                        routeError = "Unable to compute route: ${err.localizedMessage ?: "Check connection or load offline route"}"
                    )
                }
            }
        }
    }

    fun loadOfflineCachedRouteAndStart(): Boolean {
        var started = false
        viewModelScope.launch {
            val cached = prefsRepo.loadOfflineRoute()
            if (cached != null) {
                _planner.update { it.copy(plannedRoute = cached, routeError = null) }
                _activeRoute.value = cached
                currentStepIndex = if (cached.steps.size > 1 && cached.steps[0].distanceMeters < 15.0) 1 else 0
                beginTripRecording(
                    title = "${cached.originName} → ${cached.destinationName}",
                    originName = cached.originName,
                    destinationName = cached.destinationName,
                    sourceLabel = "Offline Route",
                    isManualFreeRide = false
                )
                if (locationTracker.hasLocationPermission()) {
                    locationTracker.startTracking(highFrequency = true)
                }
                publishStepState(cached, currentStepIndex, overrideDistanceMeters = null, forceBlePush = true)
                postNotice("Offline route loaded — GPS + BLE sync active without mobile data")
                started = true
            } else {
                postNotice("No offline route cached yet — plan a route once while online to cache it")
            }
        }
        return started
    }

    fun launchInExternalNavApp(source: ExternalNavSource) {
        val route = _planner.value.plannedRoute
        val destPoint = route?.destinationPoint ?: _planner.value.selectedDestination?.point
        val destName = route?.destinationName ?: _planner.value.selectedDestination?.shortName
        if (destPoint == null || destName == null) {
            postNotice("Select a destination first")
            return
        }
        val launched = TripperBridgeBus.launchExternalNavigationApp(appContext, source, destPoint, destName)
        if (!launched) {
            postNotice("${source.displayName} is not installed on this device")
        } else if (!_isNotificationAccessGranted.value) {
            postNotice("Opened ${source.displayName} — enable Notification Bridge in Pod BLE tab to mirror turns")
        }
    }

    fun clearPlannedRoute() {
        _planner.update { it.copy(plannedRoute = null, selectedDestination = null, routeError = null) }
    }

    // --- Active Turn-by-Turn Ride Navigation & Trip History Recording ---

    fun startRideFromPlannedRoute(): Boolean {
        val route = _planner.value.plannedRoute ?: return false
        if (route.steps.isEmpty()) return false

        _activeRoute.value = route
        currentStepIndex = if (route.steps.size > 1 && route.steps[0].distanceMeters < 15.0) 1 else 0
        beginTripRecording(
            title = "${route.originName} → ${route.destinationName}",
            originName = route.originName,
            destinationName = route.destinationName,
            sourceLabel = if (route.isOfflineCached) "Offline Route" else "Built-In GPS",
            isManualFreeRide = false
        )

        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = true)
        }
        publishStepState(route, currentStepIndex, overrideDistanceMeters = null, forceBlePush = true)
        return true
    }

    fun stopRideNavigation() {
        val completedRoute = _activeRoute.value
        val coveredOnRoute = if (completedRoute != null) {
            (completedRoute.totalDistanceMeters - _podDisplay.value.remainingDistanceMeters).coerceAtLeast(0.0)
        } else {
            0.0
        }
        if (_activeTripRecorder.value.isRecording && !_activeTripRecorder.value.isManualFreeRide) {
            finishAndPersistActiveTrip(fallbackDistanceMeters = coveredOnRoute, notifyUser = true)
        }

        _activeRoute.value = null
        currentStepIndex = 0
        TripperSyncService.stop(appContext)
        TripperSyncService.clearSpeedLimitAlertNotification(appContext)
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = _activeTripRecorder.value.isRecording)
        }
        _podDisplay.value = buildIdleDisplayState(selectedIdleMode)
        if (bleState.value.isConnected) {
            bleManager.sendClearFrame()
            if (selectedIdleMode == PodMode.COMPASS) {
                pushCompassFrameThrottled(force = true)
            } else if (preferences.value.syncClockWhenIdle) {
                syncClockNow(silent = true)
            }
        }
    }

    fun startManualTripRecording() {
        if (_activeTripRecorder.value.isRecording) {
            postNotice("Trip recording is already active")
            return
        }
        val dateStamp = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())
        beginTripRecording(
            title = "Free Ride · $dateStamp",
            originName = "Current GPS",
            destinationName = "Open Road",
            sourceLabel = "Free Ride",
            isManualFreeRide = true
        )
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = true)
        }
        postNotice("Trip recorder started — tracking GPS distance & time")
    }

    fun stopAndSaveActiveTrip() {
        if (!_activeTripRecorder.value.isRecording) return
        val wasNavTrip = !_activeTripRecorder.value.isManualFreeRide
        finishAndPersistActiveTrip(fallbackDistanceMeters = 0.0, notifyUser = true)
        if (!wasNavTrip && _activeRoute.value == null && locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = false)
        }
    }

    fun deleteTripRecord(id: String) {
        viewModelScope.launch {
            prefsRepo.deleteTripHistoryRecord(id)
            postNotice("Trip removed from history")
        }
    }

    fun clearAllTripHistory() {
        viewModelScope.launch {
            prefsRepo.clearTripHistory()
            postNotice("Trip history cleared")
        }
    }

    private fun beginTripRecording(
        title: String,
        originName: String,
        destinationName: String,
        sourceLabel: String,
        isManualFreeRide: Boolean
    ) {
        val now = System.currentTimeMillis()
        lastRecordedTripPoint = gpsFix.value.point
        lastRecordedTripFixTimeMs = now
        _activeTripRecorder.value = ActiveTripRecorderState(
            isRecording = true,
            isManualFreeRide = isManualFreeRide,
            title = title,
            originName = originName,
            destinationName = destinationName,
            sourceLabel = sourceLabel,
            startedAtMs = now,
            elapsedSeconds = 0L,
            distanceMeters = 0.0,
            maxSpeedKph = (gpsFix.value.speedMps * 3.6f).coerceIn(0f, 300f),
            overspeedAlerts = 0
        )
    }

    private fun finishAndPersistActiveTrip(fallbackDistanceMeters: Double, notifyUser: Boolean) {
        val rec = _activeTripRecorder.value
        if (!rec.isRecording) return
        val endedAt = System.currentTimeMillis()
        val durationSec = ((endedAt - rec.startedAtMs) / 1000L).coerceAtLeast(1L)
        val totalDistance = max(rec.distanceMeters, fallbackDistanceMeters)
        val avgKph = if (durationSec > 0L) {
            ((totalDistance / 1000.0) / (durationSec / 3600.0)).toFloat().coerceIn(0f, 300f)
        } else {
            0f
        }

        _activeTripRecorder.value = ActiveTripRecorderState()
        lastRecordedTripPoint = null
        lastRecordedTripFixTimeMs = 0L

        // Save any trip with meaningful elapsed time or distance (or manual free rides)
        if (durationSec >= 5L || totalDistance >= 15.0 || rec.isManualFreeRide) {
            val record = TripHistoryRecord(
                id = UUID.randomUUID().toString(),
                title = rec.title.ifBlank { "${rec.originName} → ${rec.destinationName}" },
                originName = rec.originName,
                destinationName = rec.destinationName,
                startedAtMs = rec.startedAtMs,
                endedAtMs = endedAt,
                durationSeconds = durationSec,
                distanceMeters = totalDistance,
                avgSpeedKph = avgKph,
                maxSpeedKph = max(rec.maxSpeedKph, avgKph),
                overspeedAlerts = rec.overspeedAlerts,
                sourceLabel = rec.sourceLabel
            )
            viewModelScope.launch {
                prefsRepo.addTripHistoryRecord(record)
            }
            if (notifyUser) {
                val distLabel = NavigationRepository.formatTotalDistance(
                    totalDistance,
                    preferences.value.useImperialUnits
                )
                val durLabel = formatTripDuration(durationSec)
                postNotice("Trip saved · $distLabel · $durLabel")
            }
        }
    }

    private fun formatTripDuration(seconds: Long): String {
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> "${hrs}h ${mins}m"
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun inspectNextStep() {
        val route = _activeRoute.value ?: return
        if (currentStepIndex < route.steps.lastIndex) {
            currentStepIndex++
            publishStepState(route, currentStepIndex, overrideDistanceMeters = null, forceBlePush = true)
        }
    }

    fun inspectPreviousStep() {
        val route = _activeRoute.value ?: return
        if (currentStepIndex > 0) {
            currentStepIndex--
            publishStepState(route, currentStepIndex, overrideDistanceMeters = null, forceBlePush = true)
        }
    }

    fun triggerManualReroute() {
        val route = _activeRoute.value ?: return
        val currentPoint = gpsFix.value.point
        if (currentPoint == null) {
            postNotice("GPS fix required to reroute from current position")
            return
        }
        performLiveReroute(currentPoint, route.destinationPoint, route.destinationName)
    }

    private fun processLiveGpsOnRoute(route: ActiveRoute, fix: GpsFix) {
        val pos = fix.point ?: return
        val steps = route.steps
        if (steps.isEmpty()) return

        val offRouteMeters = NavigationRepository.minDistanceToPolylineMeters(pos, route.polyline)
        val isOffRoute = offRouteMeters > OFF_ROUTE_THRESHOLD_M

        if (isOffRoute && preferences.value.autoReroute && _isDeviceOnline.value) {
            val now = System.currentTimeMillis()
            if (now - lastRerouteTimestampMs > REROUTE_COOLDOWN_MS && !_podDisplay.value.isRerouting) {
                lastRerouteTimestampMs = now
                performLiveReroute(pos, route.destinationPoint, route.destinationName)
                return
            }
        }

        var idx = currentStepIndex.coerceIn(0, steps.lastIndex)
        val nextStepIdx = (idx + 1).coerceAtMost(steps.lastIndex)
        val targetWaypoint = if (idx < steps.lastIndex) steps[nextStepIdx].maneuverPoint else route.destinationPoint
        val distToTurn = NavigationRepository.haversineMeters(pos, targetWaypoint)

        if (idx < steps.lastIndex && distToTurn <= STEP_ADVANCE_RADIUS_M) {
            idx++
            currentStepIndex = idx
            publishStepState(route, idx, overrideDistanceMeters = null, isOffRoute = isOffRoute, forceBlePush = true)
            return
        }

        val distToDest = NavigationRepository.haversineMeters(pos, route.destinationPoint)
        if (idx == steps.lastIndex && distToDest <= STEP_ADVANCE_RADIUS_M) {
            if (_activeTripRecorder.value.isRecording && !_activeTripRecorder.value.isManualFreeRide) {
                finishAndPersistActiveTrip(fallbackDistanceMeters = route.totalDistanceMeters, notifyUser = true)
            }
            _podDisplay.update {
                it.copy(
                    podMode = PodMode.NAVIGATION,
                    isNavigating = true,
                    isArrived = true,
                    isOffRoute = false,
                    primaryManeuver = ManeuverType.ARRIVE,
                    nextManeuver = null,
                    distanceToTurnMeters = 0.0,
                    remainingDistanceMeters = 0.0,
                    etaMinutes = 0,
                    roadName = route.destinationName,
                    instruction = "Arrived at ${route.destinationName}",
                    speedMps = fix.speedMps,
                    bearingDegrees = fix.bearingDegrees
                )
            }
            pushNavigationFrameThrottled(force = true)
            return
        }

        publishStepState(route, idx, overrideDistanceMeters = distToTurn, isOffRoute = isOffRoute, forceBlePush = false)
    }

    private fun performLiveReroute(origin: GeoPoint, destination: GeoPoint, destinationName: String) {
        viewModelScope.launch {
            _podDisplay.update {
                it.copy(
                    isRerouting = true,
                    isOffRoute = true,
                    primaryManeuver = ManeuverType.REROUTING,
                    instruction = "Recalculating route…"
                )
            }
            pushNavigationFrameThrottled(force = true)

            navigationRepo.calculateRoute(
                origin = origin,
                originName = "Current GPS",
                destination = destination,
                destinationName = destinationName
            ).onSuccess { newRoute ->
                prefsRepo.saveOfflineRoute(newRoute)
                _activeRoute.value = newRoute
                currentStepIndex = if (newRoute.steps.size > 1 && newRoute.steps[0].distanceMeters < 15.0) 1 else 0
                publishStepState(newRoute, currentStepIndex, overrideDistanceMeters = null, isOffRoute = false, forceBlePush = true)
                postNotice("Route updated")
            }.onFailure {
                _podDisplay.update { it.copy(isRerouting = false) }
                postNotice("Offline — continuing on cached route")
            }
        }
    }

    private fun publishStepState(
        route: ActiveRoute,
        stepIdx: Int,
        overrideDistanceMeters: Double?,
        isOffRoute: Boolean = false,
        forceBlePush: Boolean
    ) {
        val steps = route.steps
        val safeIdx = stepIdx.coerceIn(0, steps.lastIndex)
        val currentStep = steps[safeIdx]
        val upcomingStep = steps.getOrNull(safeIdx + 1) ?: currentStep
        val afterNextStep = steps.getOrNull(safeIdx + 2)

        val distToNext = overrideDistanceMeters ?: currentStep.distanceMeters
        val remainingTailMeters = steps.drop(safeIdx + 1).sumOf { it.distanceMeters }
        val totalRemainingMeters = (distToNext + remainingTailMeters).coerceAtLeast(0.0)

        val remainingTailSec = steps.drop(safeIdx + 1).sumOf { it.durationSeconds }
        val currentStepSec = if (currentStep.distanceMeters > 1.0) {
            currentStep.durationSeconds * (distToNext / currentStep.distanceMeters).coerceIn(0.0, 2.0)
        } else {
            currentStep.durationSeconds
        }
        val etaMin = ((currentStepSec + remainingTailSec) / 60.0).roundToInt().coerceAtLeast(1)

        val displayManeuver = if (safeIdx == steps.lastIndex) ManeuverType.ARRIVE else upcomingStep.maneuver
        val displayInstruction = if (safeIdx == steps.lastIndex) currentStep.instruction else upcomingStep.instruction
        val displayRoad = upcomingStep.roadName.ifBlank { currentStep.roadName }
        val fix = gpsFix.value
        val compass = compassTelemetry.value
        val cal = Calendar.getInstance()

        val updated = PodDisplayState(
            podMode = PodMode.NAVIGATION,
            navSource = ExternalNavSource.BUILT_IN,
            isNavigating = true,
            isOfflineMode = route.isOfflineCached || !_isDeviceOnline.value,
            isArrived = safeIdx == steps.lastIndex && distToNext <= STEP_ADVANCE_RADIUS_M,
            isOffRoute = isOffRoute,
            isRerouting = false,
            primaryManeuver = displayManeuver,
            nextManeuver = afterNextStep?.maneuver,
            roundaboutExit = upcomingStep.roundaboutExit,
            distanceToTurnMeters = distToNext,
            distanceLabelOverride = null,
            stepTotalDistanceMeters = currentStep.distanceMeters.coerceAtLeast(distToNext).coerceAtLeast(1.0),
            roadName = displayRoad,
            instruction = displayInstruction,
            destinationName = route.destinationName,
            remainingDistanceMeters = totalRemainingMeters,
            etaMinutes = etaMin,
            arrivalTimeText = computeArrivalClockString(etaMin),
            speedMps = fix.speedMps,
            speedLimitKph = _speedLimitInfo.value.limitKph,
            speedLimitRoadName = _speedLimitInfo.value.roadName,
            bearingDegrees = fix.bearingDegrees,
            compassAzimuthDegrees = compass.azimuthDegrees,
            compassCardinal = compass.cardinal,
            clockTimeText = String.format(Locale.getDefault(), "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
            clockHour = cal.get(Calendar.HOUR_OF_DAY),
            clockMinute = cal.get(Calendar.MINUTE),
            clockSecond = cal.get(Calendar.SECOND),
            dateLabel = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time),
            currentStepIndex = safeIdx,
            totalSteps = steps.size,
            liveTripDistanceMeters = _activeTripRecorder.value.distanceMeters,
            liveTripDurationSeconds = _activeTripRecorder.value.elapsedSeconds
        )
        _podDisplay.value = updated

        val distText = NavigationRepository.formatTotalDistance(distToNext, preferences.value.useImperialUnits)
        val podTag = if (bleState.value.isConnected) "BLE Synced" else "Pod Offline"
        TripperSyncService.startOrUpdate(
            context = appContext,
            title = "$distText · ${displayManeuver.shortLabel}",
            subtitle = "$displayRoad · $podTag"
        )
        pushNavigationFrameThrottled(force = forceBlePush)
    }

    private fun pushNavigationFrameThrottled(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBleNavSyncMs < BLE_SYNC_MIN_INTERVAL_MS) return
        lastBleNavSyncMs = now
        val prefs = preferences.value
        bleManager.sendNavigationFrame(
            _podDisplay.value,
            prefs.useImperialUnits,
            prefs.etaDisplayMode,
            prefs.nightDisplayMode
        )
    }

    private fun pushCompassFrameThrottled(force: Boolean) {
        val now = System.currentTimeMillis()
        val compass = compassTelemetry.value
        val delta = abs(compass.azimuthDegrees - lastCompassSyncedAzimuth)
        if (!force && (now - lastBleCompassSyncMs < BLE_COMPASS_MIN_INTERVAL_MS || delta < 3f)) return
        lastBleCompassSyncMs = now
        lastCompassSyncedAzimuth = compass.azimuthDegrees

        val targetBearing = computeTargetBearingIfPlanned()
        bleManager.sendCompassFrame(
            azimuthDegrees = compass.azimuthDegrees,
            cardinal = compass.cardinal,
            targetBearingDegrees = targetBearing,
            speedLimitKph = _speedLimitInfo.value.limitKph,
            nightMode = preferences.value.nightDisplayMode
        )
    }

    private fun computeTargetBearingIfPlanned(): Float? {
        val myPos = gpsFix.value.point ?: return null
        val dest = _activeRoute.value?.destinationPoint
            ?: _planner.value.plannedRoute?.destinationPoint
            ?: _planner.value.selectedDestination?.point
            ?: return null
        return CompassSensorManager.bearingDegrees(myPos, dest)
    }

    private fun buildIdleDisplayState(mode: PodMode): PodDisplayState {
        val cal = Calendar.getInstance()
        val fix = gpsFix.value
        val compass = compassTelemetry.value
        return PodDisplayState(
            podMode = mode,
            isNavigating = false,
            isOfflineMode = !_isDeviceOnline.value,
            primaryManeuver = ManeuverType.IDLE_CLOCK,
            instruction = if (mode == PodMode.COMPASS) "Compass Direction Mode" else "Ready to Ride",
            speedMps = fix.speedMps,
            speedLimitKph = _speedLimitInfo.value.limitKph,
            speedLimitRoadName = _speedLimitInfo.value.roadName,
            bearingDegrees = fix.bearingDegrees,
            compassAzimuthDegrees = compass.azimuthDegrees,
            compassCardinal = compass.cardinal,
            clockTimeText = String.format(Locale.getDefault(), "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
            clockHour = cal.get(Calendar.HOUR_OF_DAY),
            clockMinute = cal.get(Calendar.MINUTE),
            clockSecond = cal.get(Calendar.SECOND),
            dateLabel = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time),
            liveTripDistanceMeters = _activeTripRecorder.value.distanceMeters,
            liveTripDurationSeconds = _activeTripRecorder.value.elapsedSeconds
        )
    }

    private fun computeArrivalClockString(etaMinutes: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.MINUTE, etaMinutes.coerceAtLeast(1))
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(cal.time)
    }

    private fun checkNetworkOnline(): Boolean = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    // --- Rider Customization Preferences ---

    fun setImperialUnits(imperial: Boolean) {
        viewModelScope.launch { prefsRepo.setImperialUnits(imperial) }
    }

    fun setDialTheme(theme: PodDialTheme) {
        viewModelScope.launch { prefsRepo.setDialTheme(theme) }
    }

    fun setClockTheme(theme: ClockTheme) {
        viewModelScope.launch {
            prefsRepo.setClockTheme(theme)
            val prefs = preferences.value
            bleManager.sendThemeConfigFrame(theme, prefs.nightDisplayMode, prefs.etaDisplayMode)
            if (_podDisplay.value.podMode == PodMode.CLOCK) {
                syncClockNow(silent = true)
            }
        }
    }

    fun setEtaDisplayMode(mode: EtaDisplayMode) {
        viewModelScope.launch {
            prefsRepo.setEtaDisplayMode(mode)
            val prefs = preferences.value
            bleManager.sendThemeConfigFrame(prefs.clockTheme, prefs.nightDisplayMode, mode)
        }
    }

    fun setNightDisplayMode(mode: NightDisplayMode) {
        viewModelScope.launch {
            prefsRepo.setNightDisplayMode(mode)
            val prefs = preferences.value
            bleManager.sendThemeConfigFrame(prefs.clockTheme, mode, prefs.etaDisplayMode)
        }
    }

    fun setAutoReconnectOnIgnition(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoReconnectOnIgnition(enabled) }
    }

    fun setShowSpeedLimit(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowSpeedLimit(enabled) }
    }

    fun setSpeedAlertEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSpeedAlertEnabled(enabled)
            if (!enabled) {
                TripperSyncService.clearSpeedLimitAlertNotification(appContext)
            }
        }
    }

    fun setSpeedAlertToleranceKph(toleranceKph: Int) {
        viewModelScope.launch { prefsRepo.setSpeedAlertToleranceKph(toleranceKph) }
    }

    fun dismissCurrentSpeedAlert() {
        _isSpeedAlertDismissed.value = true
        TripperSyncService.clearSpeedLimitAlertNotification(appContext)
    }

    fun setShowCallOverlay(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowCallOverlay(enabled) }
    }

    fun setShowMusicControls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowMusicControls(enabled) }
    }

    fun setExternalBridgeEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setExternalBridgeEnabled(enabled) }
    }

    fun setAutoReroute(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoReroute(enabled) }
    }

    fun setSyncClockWhenIdle(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSyncClockWhenIdle(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setKeepScreenOn(enabled) }
    }

    fun setShowAllBleDevices(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowAllBleDevices(enabled) }
    }

    fun saveCustomUuids(serviceUuid: String, txCharUuid: String) {
        viewModelScope.launch {
            prefsRepo.setCustomUuids(serviceUuid, txCharUuid)
            postNotice("GATT UUID profile updated")
        }
    }

    fun consumeNotice() {
        _uiNotice.value = null
    }

    private fun postNotice(msg: String) {
        _uiNotice.value = msg
    }

    override fun onCleared() {
        super.onCleared()
        compassManager.stop()
        locationTracker.stopTracking()
        bleManager.release()
    }
}
