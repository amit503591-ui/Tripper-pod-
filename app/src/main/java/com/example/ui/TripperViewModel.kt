package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.audio.VoicePromptEngine
import com.example.data.ble.BleConnectionSupport
import com.example.data.ble.TripperBleManager
import com.example.data.bridge.TripperBridgeBus
import com.example.data.location.LocationTracker
import com.example.data.prefs.PreferencesRepository
import com.example.data.routing.GpxCodec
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
import com.example.domain.model.GpsFix
import com.example.domain.model.IncomingCallHud
import com.example.domain.model.MaintenanceTask
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.NowPlayingHud
import com.example.domain.model.PlaceResult
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.domain.model.SavedDestination
import com.example.domain.model.SavedPlace
import com.example.domain.model.SavedPlaceSlot
import com.example.domain.model.SpeedLimitInfo
import com.example.domain.model.TripHistoryRecord
import com.example.domain.model.TripperPreferences
import com.example.service.TripperBridgeNotificationService
import com.example.service.TripperSyncService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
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
    private val updateRepo = GitHubUpdateRepository()
    private val voiceEngine = VoicePromptEngine(appContext)

    val bleState: StateFlow<BleConnectionState> = bleManager.state
    val gpsFix: StateFlow<GpsFix> = locationTracker.gpsFix
    val compassTelemetry: StateFlow<CompassTelemetry> = compassManager.telemetry
    val incomingCall: StateFlow<IncomingCallHud?> = TripperBridgeBus.incomingCall
    val nowPlaying: StateFlow<NowPlayingHud> = TripperBridgeBus.nowPlaying
    private val _isNotificationAccessEnabled = MutableStateFlow(
        TripperBridgeNotificationService.isNotificationAccessEnabled(appContext)
    )
    val isNotificationAccessEnabled: StateFlow<Boolean> = _isNotificationAccessEnabled.asStateFlow()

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

    private val _isDeviceOnline = MutableStateFlow(checkNetworkOnline())
    val isDeviceOnline: StateFlow<Boolean> = _isDeviceOnline.asStateFlow()

    private val _phoneBatteryPercent = MutableStateFlow(readPhoneBatteryPercent())
    val phoneBatteryPercent: StateFlow<Int?> = _phoneBatteryPercent.asStateFlow()

    private val _podDisplay = MutableStateFlow(buildIdleDisplayState(PodMode.CLOCK))
    val podDisplay: StateFlow<PodDisplayState> = _podDisplay.asStateFlow()

    private val _permissionState = MutableStateFlow(computePermissionState())
    val permissionState: StateFlow<DevicePermissionState> = _permissionState.asStateFlow()

    private val buildDefaultGithubRepo: String =
        GitHubUpdateRepository.normalizeRepositorySlug(BuildConfig.GITHUB_UPDATE_REPO).orEmpty()

    private val _appUpdateState = MutableStateFlow(
        AppUpdateState(
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            buildCommitSha = BuildConfig.BUILD_COMMIT_SHA,
            buildDefaultRepoSlug = buildDefaultGithubRepo,
            repositorySlug = buildDefaultGithubRepo
        )
    )
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private var hasRunLaunchUpdateCheck: Boolean = false

    private val _uiNotice = MutableStateFlow<String?>(null)
    val uiNotice: StateFlow<String?> = _uiNotice.asStateFlow()

    private val _isGloveModeActive = MutableStateFlow(false)
    val isGloveModeActive: StateFlow<Boolean> = _isGloveModeActive.asStateFlow()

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
        observeIncomingCalls()
        observeExternalNav()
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
                bleManager.setUse24HourClock(prefs.use24HourClock)
                bleManager.configureAutoReconnect(
                    enabled = prefs.autoReconnectOnIgnition,
                    podAddress = prefs.savedPodAddress,
                    podName = prefs.savedPodName
                )
                val effectiveRepo = prefs.githubUpdateRepo.ifBlank { buildDefaultGithubRepo }
                _appUpdateState.update {
                    it.copy(
                        repositorySlug = effectiveRepo,
                        autoCheckOnLaunch = prefs.autoCheckUpdatesOnLaunch,
                        includePrereleases = prefs.includePrereleaseUpdates,
                        skippedVersionTag = prefs.skippedUpdateTag
                    )
                }
                if (!hasRunLaunchUpdateCheck &&
                    prefs.autoCheckUpdatesOnLaunch &&
                    effectiveRepo.isNotBlank() &&
                    _isDeviceOnline.value
                ) {
                    hasRunLaunchUpdateCheck = true
                    checkForGitHubUpdates(overrideRepo = effectiveRepo, silent = true)
                }
            }
        }
    }

    private fun observeBleConnections() {
        viewModelScope.launch {
            var wasConnected = false
            bleState.collect { state ->
                val btLive = bleManager.isBluetoothEnabled()
                if (_permissionState.value.isBluetoothEnabled != btLive) {
                    _permissionState.update { it.copy(isBluetoothEnabled = btLive) }
                }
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
                    // Auto-record trip when Tripper Pod powers on & connects with ignition
                    if (prefs.autoRecordTripOnPodConnect && !_activeTripRecorder.value.isRecording) {
                        val stamp = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())
                        beginTripRecording(
                            title = "Pod Ride · $stamp",
                            originName = "Current GPS",
                            destinationName = "Ignition Ride",
                            sourceLabel = "Pod Auto",
                            isManualFreeRide = false,
                            isPodAutoTrip = true
                        )
                        if (locationTracker.hasLocationPermission()) {
                            locationTracker.startTracking(highFrequency = true)
                        }
                        postNotice("Tripper Pod connected — auto-recording ride")
                    }
                } else if (!state.isConnected && wasConnected) {
                    val rec = _activeTripRecorder.value
                    if (rec.isRecording && rec.isPodAutoTrip && _activeRoute.value == null) {
                        finishAndPersistActiveTrip(fallbackDistanceMeters = 0.0, notifyUser = true)
                        if (locationTracker.hasLocationPermission()) {
                            locationTracker.startTracking(highFrequency = false)
                        }
                    }
                }
                wasConnected = state.isConnected
            }
        }
    }

    private fun observeIncomingCalls() {
        viewModelScope.launch {
            var lastActiveCaller: String? = null
            incomingCall.collect { call ->
                if (!bleState.value.isConnected || !preferences.value.showCallOverlay) {
                    lastActiveCaller = null
                    return@collect
                }
                if (call != null && call.callerName.isNotBlank()) {
                    if (call.callerName != lastActiveCaller) {
                        lastActiveCaller = call.callerName
                        bleManager.sendCallAlertFrame(call.callerName, isActive = true)
                    }
                } else if (lastActiveCaller != null) {
                    lastActiveCaller = null
                    bleManager.sendCallAlertFrame("", isActive = false)
                    if (_podDisplay.value.isNavigating) {
                        pushNavigationFrameThrottled(force = true)
                    }
                }
            }
        }
    }

    private fun observeExternalNav() {
        viewModelScope.launch {
            var mirroringExternal = false
            TripperBridgeBus.externalNav.collect { ext ->
                if (!preferences.value.externalBridgeEnabled || _activeRoute.value != null) {
                    return@collect
                }
                if (ext != null) {
                    mirroringExternal = true
                    _podDisplay.update { cur ->
                        cur.copy(
                            podMode = PodMode.NAVIGATION,
                            navSource = ext.source,
                            isNavigating = true,
                            isArrived = ext.maneuver == ManeuverType.ARRIVE,
                            primaryManeuver = ext.maneuver,
                            distanceToTurnMeters = ext.distanceMeters,
                            distanceLabelOverride = ext.distanceText.takeIf { it.isNotBlank() },
                            roadName = ext.roadName,
                            instruction = ext.instruction,
                            remainingDistanceMeters = ext.remainingDistanceMeters,
                            etaMinutes = ext.etaMinutes
                        )
                    }
                    if (bleState.value.isConnected) {
                        pushNavigationFrameThrottled(force = true)
                    }
                } else if (mirroringExternal) {
                    mirroringExternal = false
                    _podDisplay.update { cur ->
                        cur.copy(
                            podMode = PodMode.CLOCK,
                            navSource = ExternalNavSource.BUILT_IN,
                            isNavigating = false,
                            isArrived = false,
                            distanceLabelOverride = null,
                            instruction = "Ready to Ride"
                        )
                    }
                    if (bleState.value.isConnected) {
                        bleManager.sendClearFrame()
                    }
                }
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
                voiceEngine.announceSpeedWarning(limitDisplay, prefs.voicePromptsEnabled)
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
            else {
                val updatedTrack = if (rec.trackPoints.isEmpty() || addedMeters >= 12.0) {
                    val combined = rec.trackPoints + point
                    if (combined.size > 400) GpxCodec.downsample(combined, 250) else combined
                } else {
                    rec.trackPoints
                }
                rec.copy(
                    distanceMeters = rec.distanceMeters + addedMeters,
                    maxSpeedKph = max(rec.maxSpeedKph, currentKph),
                    trackPoints = updatedTrack
                )
            }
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

    private fun startClockHeartbeat() {
        viewModelScope.launch {
            while (isActive) {
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                val minute = cal.get(Calendar.MINUTE)
                val second = cal.get(Calendar.SECOND)
                val prefs = preferences.value
                val clockText = BleConnectionSupport.formatClockText(hour, minute, prefs.use24HourClock)
                val dateLabel = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time)
                val phoneBat = readPhoneBatteryPercent()
                if (phoneBat != _phoneBatteryPercent.value) {
                    _phoneBatteryPercent.value = phoneBat
                }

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
                    prefs.syncClockWhenIdle &&
                    currentMin != lastSyncedClockMinute
                ) {
                    lastSyncedClockMinute = currentMin
                    val effectiveNight = BleConnectionSupport.resolveEffectiveNightMode(prefs.nightDisplayMode, hour)
                    bleManager.sendClockFrame(hour, minute, second, prefs.clockTheme, effectiveNight)
                }
                delay(1_000L)
            }
        }
    }

    // --- Mode Switching (Clock / Compass Direction-Only / Navigation) ---

    fun setPodMode(mode: PodMode) {
        if (mode == PodMode.NAVIGATION && _activeRoute.value == null) {
            postNotice("Plan a route in Navigate to enter Navigation mode")
            return
        }
        if (mode != PodMode.NAVIGATION) {
            selectedIdleMode = mode
        }
        _podDisplay.update {
            it.copy(
                podMode = mode,
                isNavigating = mode == PodMode.NAVIGATION && _activeRoute.value != null,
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
        _isDeviceOnline.value = checkNetworkOnline()
        _permissionState.value = computePermissionState()
        _isNotificationAccessEnabled.value =
            TripperBridgeNotificationService.isNotificationAccessEnabled(appContext)
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking(highFrequency = _activeRoute.value != null)
        }
    }

    fun refreshSystemStatus() {
        bleManager.refreshAdapterStatus()
        _isDeviceOnline.value = checkNetworkOnline()
        _permissionState.value = computePermissionState()
        _isNotificationAccessEnabled.value =
            TripperBridgeNotificationService.isNotificationAccessEnabled(appContext)
    }

    fun openNotificationAccessSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings()
        }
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

    fun hasBlePermissions(): Boolean = bleManager.hasBleScanPermissions()
    fun isBluetoothEnabled(): Boolean = bleManager.isBluetoothEnabled()
    fun hasLocationPermission(): Boolean = locationTracker.hasLocationPermission()

    fun copyBleDiagnosticsToClipboard() {
        val report = com.example.data.ble.BleConnectionSupport.buildDiagnosticReport(bleState.value)
        runCatching {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Tripper BLE Log", report))
            postNotice("BLE diagnostic log copied to clipboard")
        }.onFailure {
            postNotice("Could not copy BLE log")
        }
    }

    // --- GitHub Releases In-App Self-Updater (Play-Protect Compliant) ---

    fun saveGithubUpdateRepo(rawRepo: String) {
        val normalized = GitHubUpdateRepository.normalizeRepositorySlug(rawRepo) ?: rawRepo.trim()
        _appUpdateState.update { it.copy(repositorySlug = normalized) }
        viewModelScope.launch {
            prefsRepo.setGithubUpdateRepo(normalized)
        }
    }

    fun resetGithubRepoToBuildDefault() {
        val def = buildDefaultGithubRepo
        _appUpdateState.update { it.copy(repositorySlug = def) }
        viewModelScope.launch {
            prefsRepo.setGithubUpdateRepo(def)
        }
    }

    fun setAutoCheckUpdatesOnLaunch(enabled: Boolean) {
        _appUpdateState.update { it.copy(autoCheckOnLaunch = enabled) }
        viewModelScope.launch {
            prefsRepo.setAutoCheckUpdatesOnLaunch(enabled)
        }
    }

    fun setIncludePrereleaseUpdates(enabled: Boolean) {
        _appUpdateState.update { it.copy(includePrereleases = enabled) }
        viewModelScope.launch {
            prefsRepo.setIncludePrereleaseUpdates(enabled)
        }
    }

    fun openUpdateDialog() {
        if (_appUpdateState.value.status is AppUpdateStatus.UpdateAvailable) {
            _appUpdateState.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun dismissUpdateDialog() {
        _appUpdateState.update { it.copy(showUpdateDialog = false) }
    }

    fun skipAvailableUpdateVersion() {
        val available = _appUpdateState.value.status as? AppUpdateStatus.UpdateAvailable ?: return
        _appUpdateState.update {
            it.copy(
                skippedVersionTag = available.release.tagName,
                showUpdateDialog = false
            )
        }
        viewModelScope.launch {
            prefsRepo.setSkippedUpdateTag(available.release.tagName)
        }
        postNotice("Skipped ${available.release.tagName} — check manually anytime in Pod → App Updates")
    }

    fun checkForGitHubUpdates(overrideRepo: String? = null, silent: Boolean = false) {
        val raw = (overrideRepo ?: _appUpdateState.value.repositorySlug).trim()
        val normalized = GitHubUpdateRepository.normalizeRepositorySlug(raw)
        if (normalized == null) {
            if (!silent) {
                _appUpdateState.update {
                    it.copy(
                        status = AppUpdateStatus.Error(
                            "Update check is unavailable right now. Please try again later."
                        )
                    )
                }
            }
            return
        }

        val includePre = _appUpdateState.value.includePrereleases
        _appUpdateState.update {
            it.copy(
                repositorySlug = normalized,
                status = if (silent && it.status is AppUpdateStatus.UpdateAvailable) it.status else AppUpdateStatus.Checking
            )
        }

        viewModelScope.launch {
            if (!silent) {
                prefsRepo.setGithubUpdateRepo(normalized)
            }
            when (
                val res = updateRepo.fetchLatestRelease(
                    rawRepositorySlug = normalized,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    includePrereleases = includePre
                )
            ) {
                is ReleaseCheckResult.UpToDate -> {
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.UpToDate(res.latestTag),
                            showUpdateDialog = false,
                            lastCheckedMs = System.currentTimeMillis()
                        )
                    }
                    if (!silent) {
                        postNotice("Tripper Sync is already up to date (${res.latestTag})")
                    }
                }
                is ReleaseCheckResult.UpdateAvailable -> {
                    val skipped = _appUpdateState.value.skippedVersionTag
                    val shouldPopup = !silent || (
                        !res.release.tagName.equals(skipped, ignoreCase = true) &&
                            _activeRoute.value == null &&
                            !_isGloveModeActive.value
                        )
                    _appUpdateState.update {
                        it.copy(
                            status = AppUpdateStatus.UpdateAvailable(res.release),
                            showUpdateDialog = shouldPopup,
                            lastCheckedMs = System.currentTimeMillis()
                        )
                    }
                    if (!silent) {
                        postNotice("Update available: ${res.release.tagName}")
                    }
                }
                is ReleaseCheckResult.Failure -> {
                    if (silent) {
                        _appUpdateState.update {
                            it.copy(
                                status = if (it.status is AppUpdateStatus.Checking) AppUpdateStatus.Idle else it.status,
                                lastCheckedMs = System.currentTimeMillis()
                            )
                        }
                    } else {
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
    }

    fun openGitHubReleaseUrl(url: String) {
        if (!GitHubUpdateRepository.isTrustedGitHubUrl(url)) return
        _appUpdateState.update { it.copy(showUpdateDialog = false) }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    // --- Background Call & Music HUD Controls (Zero Navigation Interruption) ---

    fun answerIncomingCall() {
        if (!TripperBridgeBus.triggerAnswerCall()) {
            TripperBridgeBus.dismissCallOverlay()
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

    fun pairAndConnectPod(address: String, name: String) {
        bleManager.pairAndConnect(address, name)
    }

    fun submitPodPin(pin: String) {
        val ok = bleManager.submitPodPin(pin)
        postNotice(
            if (ok) "PIN sent to Tripper Pod over 01FF0101"
            else "Enter a valid 4–6 digit PIN while connected to the Pod"
        )
    }

    fun requestPodShowPin() {
        val ok = bleManager.requestShowPin()
        if (!ok) {
            postNotice("Connect to an RE_DISP Tripper Pod first to display the pairing PIN")
        }
    }

    fun dismissPodPinPrompt() {
        bleManager.dismissPodPinPrompt()
    }

    fun selectDiscoveredGattCharacteristic(serviceUuid: String, characteristicUuid: String) {
        if (bleManager.selectDiscoveredCharacteristic(serviceUuid, characteristicUuid)) {
            viewModelScope.launch {
                prefsRepo.setCustomUuids(serviceUuid, characteristicUuid)
            }
            postNotice("Saved & locked TX characteristic (${characteristicUuid.take(8)}…)")
        }
    }

    fun openBluetoothSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings()
        }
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
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val effectiveNight = BleConnectionSupport.resolveEffectiveNightMode(prefs.nightDisplayMode, hour)
        val ok = bleManager.sendClockFrame(
            hour,
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND),
            prefs.clockTheme,
            effectiveNight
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
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val effectiveNight = BleConnectionSupport.resolveEffectiveNightMode(prefs.nightDisplayMode, hour)
        val ok = bleManager.sendNavigationFrame(
            displayState = state,
            useImperial = prefs.useImperialUnits,
            etaMode = prefs.etaDisplayMode,
            nightMode = effectiveNight,
            isPhoneLowBattery = isPhoneBatteryLow(),
            use24HourClock = prefs.use24HourClock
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
        } else {
            postNotice("Opened ${source.displayName}")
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
        voiceEngine.resetDeduplication()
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
        _isGloveModeActive.value = false
        voiceEngine.stopSpeaking()
        voiceEngine.resetDeduplication()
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
        isManualFreeRide: Boolean,
        isPodAutoTrip: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val startPt = gpsFix.value.point
        lastRecordedTripPoint = startPt
        lastRecordedTripFixTimeMs = now
        _activeTripRecorder.value = ActiveTripRecorderState(
            isRecording = true,
            isManualFreeRide = isManualFreeRide,
            isPodAutoTrip = isPodAutoTrip,
            title = title,
            originName = originName,
            destinationName = destinationName,
            sourceLabel = sourceLabel,
            startedAtMs = now,
            elapsedSeconds = 0L,
            distanceMeters = 0.0,
            maxSpeedKph = (gpsFix.value.speedMps * 3.6f).coerceIn(0f, 300f),
            overspeedAlerts = 0,
            trackPoints = listOfNotNull(startPt)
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
                sourceLabel = rec.sourceLabel,
                trackPoints = rec.trackPoints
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
            clockTimeText = BleConnectionSupport.formatClockText(
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                preferences.value.use24HourClock
            ),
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
        voiceEngine.announceTurnIfNeeded(
            stepKey = "${route.destinationName}_$safeIdx",
            maneuver = displayManeuver,
            distanceMeters = distToNext,
            roadName = displayRoad,
            useImperialUnits = preferences.value.useImperialUnits,
            enabled = preferences.value.voicePromptsEnabled
        )
    }

    private fun pushNavigationFrameThrottled(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBleNavSyncMs < BLE_SYNC_MIN_INTERVAL_MS) return
        lastBleNavSyncMs = now
        val prefs = preferences.value
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val effectiveNight = BleConnectionSupport.resolveEffectiveNightMode(prefs.nightDisplayMode, hour)
        bleManager.sendNavigationFrame(
            displayState = _podDisplay.value,
            useImperial = prefs.useImperialUnits,
            etaMode = prefs.etaDisplayMode,
            nightMode = effectiveNight,
            isPhoneLowBattery = isPhoneBatteryLow(),
            use24HourClock = prefs.use24HourClock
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
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val effectiveNight = BleConnectionSupport.resolveEffectiveNightMode(preferences.value.nightDisplayMode, hour)
        bleManager.sendCompassFrame(
            azimuthDegrees = compass.azimuthDegrees,
            cardinal = compass.cardinal,
            targetBearingDegrees = targetBearing,
            speedLimitKph = _speedLimitInfo.value.limitKph,
            nightMode = effectiveNight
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
            clockTimeText = BleConnectionSupport.formatClockText(
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                preferences.value.use24HourClock
            ),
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
        return BleConnectionSupport.formatClockText(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            preferences.value.use24HourClock
        )
    }

    private fun isPhoneBatteryLow(): Boolean {
        val threshold = preferences.value.lowBatteryAlertThresholdPct
        if (threshold <= 0) return false
        val pct = _phoneBatteryPercent.value ?: return false
        return pct <= threshold
    }

    private fun readPhoneBatteryPercent(): Int? = runCatching {
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val fromProp = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (fromProp != null && fromProp in 1..100) return@runCatching fromProp
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
    }.getOrNull()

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
            if (_podDisplay.value.isNavigating) {
                pushNavigationFrameThrottled(force = true)
            }
        }
    }

    fun cycleEtaDisplayMode() {
        val all = EtaDisplayMode.entries
        val current = preferences.value.etaDisplayMode
        val next = all[(all.indexOf(current) + 1) % all.size]
        setEtaDisplayMode(next)
        postNotice("ETA format: ${next.displayName}")
    }

    fun sendTestCallerAlert(callerName: String = "Rider Call") {
        if (!preferences.value.showCallOverlay) {
            postNotice("Enable Show caller name on Pod first")
            return
        }
        val ok = bleManager.sendCallAlertFrame(callerName, isActive = true)
        postNotice(
            if (ok) "Sent call icon (0x40 0x05) to Tripper Pod for \"$callerName\""
            else "Connect your Tripper Pod to test call alerts"
        )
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

    fun setAutoReroute(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoReroute(enabled) }
    }

    fun setSyncClockWhenIdle(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSyncClockWhenIdle(enabled) }
    }

    fun setUse24HourClock(enabled: Boolean) {
        bleManager.setUse24HourClock(enabled)
        viewModelScope.launch { prefsRepo.setUse24HourClock(enabled) }
    }

    fun setLowBatteryAlertThresholdPct(thresholdPct: Int) {
        viewModelScope.launch { prefsRepo.setLowBatteryAlertThresholdPct(thresholdPct) }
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

    // --- New Rider Features: Saved Places, Voice Search, Glove Mode, GPX & Maintenance ---

    fun setAutoRecordTripOnPodConnect(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoRecordTripOnPodConnect(enabled) }
    }

    fun setVoicePromptsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setVoicePromptsEnabled(enabled)
            if (!enabled) voiceEngine.stopSpeaking()
        }
    }

    fun setGloveMode(enabled: Boolean) {
        _isGloveModeActive.value = enabled
    }

    fun onVoiceSearchResult(spokenText: String) {
        val cleaned = spokenText.trim()
        if (cleaned.isBlank()) return
        _planner.update { it.copy(searchQuery = cleaned, searchError = null) }
        performDestinationSearch()
    }

    fun selectSavedPlace(place: SavedPlace) {
        calculateRouteTo(
            PlaceResult(
                shortName = place.label,
                displayName = place.subtitle.ifBlank { place.label },
                category = place.slot.displayName,
                point = GeoPoint(place.latitude, place.longitude)
            )
        )
    }

    fun saveCurrentGpsAsPlace(slot: SavedPlaceSlot, customLabel: String? = null) {
        val pt = gpsFix.value.point
        if (pt == null) {
            postNotice("Waiting for GPS lock to save current location")
            return
        }
        val label = customLabel?.trim()?.takeIf { it.isNotBlank() } ?: slot.displayName
        val place = SavedPlace(
            id = if (slot == SavedPlaceSlot.FAVORITE) UUID.randomUUID().toString() else "slot_${slot.name.lowercase()}",
            label = label,
            slot = slot,
            subtitle = String.format(Locale.US, "%.4f, %.4f", pt.latitude, pt.longitude),
            latitude = pt.latitude,
            longitude = pt.longitude
        )
        viewModelScope.launch {
            prefsRepo.upsertSavedPlace(place)
            postNotice("Saved \"$label\" for one-tap rides")
        }
    }

    fun savePlaceResultAsSavedPlace(placeResult: PlaceResult, slot: SavedPlaceSlot, customLabel: String? = null) {
        val label = customLabel?.trim()?.takeIf { it.isNotBlank() }
            ?: if (slot == SavedPlaceSlot.FAVORITE) placeResult.shortName else slot.displayName
        val saved = SavedPlace(
            id = if (slot == SavedPlaceSlot.FAVORITE) UUID.randomUUID().toString() else "slot_${slot.name.lowercase()}",
            label = label,
            slot = slot,
            subtitle = placeResult.displayName.ifBlank { placeResult.shortName },
            latitude = placeResult.point.latitude,
            longitude = placeResult.point.longitude
        )
        viewModelScope.launch {
            prefsRepo.upsertSavedPlace(saved)
            postNotice("Saved \"$label\" to quick shortcuts")
        }
    }

    fun savePlannedDestinationAsPlace(slot: SavedPlaceSlot, customLabel: String? = null) {
        val route = _planner.value.plannedRoute
        val selected = _planner.value.selectedDestination
        val point = route?.destinationPoint ?: selected?.point ?: return
        val name = route?.destinationName ?: selected?.shortName ?: slot.displayName
        val sub = selected?.displayName ?: name
        savePlaceResultAsSavedPlace(
            PlaceResult(shortName = name, displayName = sub, category = slot.displayName, point = point),
            slot = slot,
            customLabel = customLabel
        )
    }

    fun deleteSavedPlace(id: String) {
        viewModelScope.launch {
            prefsRepo.deleteSavedPlace(id)
            postNotice("Saved place removed")
        }
    }

    fun searchFuelNearby() {
        _planner.update { it.copy(searchQuery = "petrol pump fuel station", searchError = null) }
        performDestinationSearch()
    }

    fun importGpxFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val xml = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > 4 * 1024 * 1024) {
                            throw IllegalArgumentException("GPX file is larger than 4 MB")
                        }
                        bytes.decodeToString()
                    } ?: throw IllegalArgumentException("Unable to read selected GPX file")
                    val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "GPX Tour"
                    GpxCodec.parseGpxToRoute(xml, fallbackName).getOrThrow()
                }
            }
            result.onSuccess { route ->
                prefsRepo.saveOfflineRoute(route)
                _planner.update {
                    it.copy(
                        plannedRoute = route,
                        selectedDestination = PlaceResult(
                            shortName = route.destinationName,
                            displayName = "Imported GPX (${route.steps.size} turns)",
                            category = "GPX",
                            point = route.destinationPoint
                        ),
                        searchResults = emptyList(),
                        routeError = null,
                        hasOfflineCachedRoute = true,
                        offlineCachedRouteTitle = route.destinationName
                    )
                }
                postNotice("GPX loaded: ${route.destinationName} (${route.steps.size} turns)")
            }.onFailure { err ->
                postNotice(err.message ?: "Could not import GPX file")
            }
        }
    }

    fun exportTripToUri(trip: TripHistoryRecord, uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val gpxXml = GpxCodec.exportTripToGpx(trip)
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(gpxXml.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: throw IllegalStateException("Unable to write GPX file")
                }
            }
            res.onSuccess {
                postNotice("Exported GPX: ${trip.title}")
            }.onFailure { err ->
                postNotice("GPX export failed: ${err.localizedMessage ?: "Permission denied"}")
            }
        }
    }

    fun currentBikeOdometerKm(): Double {
        val loggedKm = tripHistory.value.sumOf { it.distanceMeters } / 1000.0
        return preferences.value.bikeBaseOdometerKm + loggedKm
    }

    fun setBikeBaseOdometerKm(odometerKm: Double) {
        viewModelScope.launch {
            prefsRepo.setBikeBaseOdometerKm(odometerKm)
            postNotice("Bike odometer updated")
        }
    }

    fun markMaintenanceDone(taskId: String) {
        val odoNow = currentBikeOdometerKm()
        val updated = preferences.value.maintenanceTasks.map { task ->
            if (task.id == taskId) task.copy(lastServicedOdometerKm = odoNow) else task
        }
        viewModelScope.launch {
            prefsRepo.saveMaintenanceTasks(updated)
            postNotice("Service logged at ${odoNow.roundToInt()} km")
        }
    }

    fun addMaintenanceTask(name: String, intervalKm: Int, notes: String = "") {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val odoNow = currentBikeOdometerKm()
        val task = MaintenanceTask(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            intervalKm = intervalKm.coerceIn(100, 50_000),
            lastServicedOdometerKm = odoNow,
            notes = notes.trim()
        )
        viewModelScope.launch {
            prefsRepo.saveMaintenanceTasks(preferences.value.maintenanceTasks + task)
            postNotice("Reminder added: $cleanName")
        }
    }

    fun deleteMaintenanceTask(taskId: String) {
        viewModelScope.launch {
            prefsRepo.saveMaintenanceTasks(preferences.value.maintenanceTasks.filterNot { it.id == taskId })
            postNotice("Service reminder removed")
        }
    }

    fun postInfoMessage(msg: String) {
        postNotice(msg)
    }

    fun consumeNotice() {
        _uiNotice.value = null
    }

    private fun postNotice(msg: String) {
        _uiNotice.value = msg
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
        compassManager.stop()
        locationTracker.stopTracking()
        bleManager.release()
    }
}
