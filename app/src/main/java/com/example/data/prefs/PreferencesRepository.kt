package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.routing.GpxCodec
import com.example.domain.model.ActiveRoute
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.GeoPoint
import com.example.domain.model.MaintenanceTask
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.RouteStep
import com.example.domain.model.SavedDestination
import com.example.domain.model.SavedPlace
import com.example.domain.model.SavedPlaceSlot
import com.example.domain.model.TripHistoryRecord
import com.example.domain.model.TripperPreferences
import com.example.domain.model.defaultMaintenanceTasks
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tripperDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tripper_sync_prefs"
)

@JsonClass(generateAdapter = true)
data class CachedRoutePayload(
    val destinationName: String,
    val originName: String,
    val originLat: Double,
    val originLon: Double,
    val destLat: Double,
    val destLon: Double,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val steps: List<CachedStepPayload>,
    val polylineLat: List<Double>,
    val polylineLon: List<Double>
)

@JsonClass(generateAdapter = true)
data class CachedStepPayload(
    val index: Int,
    val instruction: String,
    val roadName: String,
    val maneuverName: String,
    val roundaboutExit: Int,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val lat: Double,
    val lon: Double
)

@JsonClass(generateAdapter = true)
data class TripHistoryItemPayload(
    val id: String,
    val title: String,
    val originName: String,
    val destinationName: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKph: Float,
    val maxSpeedKph: Float,
    val overspeedAlerts: Int = 0,
    val sourceLabel: String = "Built-In GPS",
    val trackLat: List<Double> = emptyList(),
    val trackLon: List<Double> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TripHistoryListPayload(
    val trips: List<TripHistoryItemPayload> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SavedPlacePayload(
    val id: String,
    val label: String,
    val slotName: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double
)

@JsonClass(generateAdapter = true)
data class SavedPlaceListPayload(
    val places: List<SavedPlacePayload> = emptyList()
)

@JsonClass(generateAdapter = true)
data class MaintenanceTaskPayload(
    val id: String,
    val name: String,
    val intervalKm: Int,
    val lastServicedOdometerKm: Double,
    val notes: String = ""
)

@JsonClass(generateAdapter = true)
data class MaintenanceTaskListPayload(
    val tasks: List<MaintenanceTaskPayload> = emptyList()
)

class PreferencesRepository(private val appContext: Context) {

    private val moshi = Moshi.Builder().build()
    private val cachedRouteAdapter = moshi.adapter(CachedRoutePayload::class.java)
    private val tripHistoryAdapter = moshi.adapter(TripHistoryListPayload::class.java)
    private val savedPlacesAdapter = moshi.adapter(SavedPlaceListPayload::class.java)
    private val maintenanceAdapter = moshi.adapter(MaintenanceTaskListPayload::class.java)

    private object Keys {
        val USE_IMPERIAL = booleanPreferencesKey("use_imperial_units")
        val DIAL_THEME = stringPreferencesKey("pod_dial_theme")
        val CLOCK_THEME = stringPreferencesKey("clock_theme")
        val ETA_DISPLAY_MODE = stringPreferencesKey("eta_display_mode")
        val NIGHT_DISPLAY_MODE = stringPreferencesKey("night_display_mode")
        val AUTO_RECONNECT_IGNITION = booleanPreferencesKey("auto_reconnect_ignition")
        val AUTO_RECORD_ON_POD_CONNECT = booleanPreferencesKey("auto_record_on_pod_connect")
        val VOICE_PROMPTS_ENABLED = booleanPreferencesKey("voice_prompts_enabled")
        val SHOW_SPEED_LIMIT = booleanPreferencesKey("show_speed_limit")
        val SPEED_ALERT_ENABLED = booleanPreferencesKey("speed_alert_enabled")
        val SPEED_ALERT_TOLERANCE_KPH = intPreferencesKey("speed_alert_tolerance_kph")
        val SHOW_CALL_OVERLAY = booleanPreferencesKey("show_call_overlay")
        val SHOW_MUSIC_CONTROLS = booleanPreferencesKey("show_music_controls")
        val EXTERNAL_BRIDGE_ENABLED = booleanPreferencesKey("external_bridge_enabled")
        val SAVED_POD_ADDRESS = stringPreferencesKey("saved_pod_address")
        val SAVED_POD_NAME = stringPreferencesKey("saved_pod_name")
        val CUSTOM_SERVICE_UUID = stringPreferencesKey("custom_service_uuid")
        val CUSTOM_TX_CHAR_UUID = stringPreferencesKey("custom_tx_char_uuid")
        val AUTO_REROUTE = booleanPreferencesKey("auto_reroute")
        val SYNC_CLOCK_IDLE = booleanPreferencesKey("sync_clock_idle")
        val USE_24_HOUR_CLOCK = booleanPreferencesKey("use_24_hour_clock")
        val LOW_BATTERY_ALERT_THRESHOLD = intPreferencesKey("low_battery_alert_threshold_pct")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val SHOW_ALL_BLE = booleanPreferencesKey("show_all_ble_devices")
        val RECENT_DESTINATIONS = stringPreferencesKey("recent_destinations")
        val OFFLINE_CACHED_ROUTE = stringPreferencesKey("offline_cached_route")
        val TRIP_HISTORY_JSON = stringPreferencesKey("trip_history_json")
        val GITHUB_UPDATE_REPO = stringPreferencesKey("github_update_repo")
        val AUTO_CHECK_UPDATES_ON_LAUNCH = booleanPreferencesKey("auto_check_updates_on_launch")
        val INCLUDE_PRERELEASE_UPDATES = booleanPreferencesKey("include_prerelease_updates")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val BIKE_BASE_ODOMETER_KM = doublePreferencesKey("bike_base_odometer_km")
        val SAVED_PLACES_JSON = stringPreferencesKey("saved_places_json")
        val MAINTENANCE_TASKS_JSON = stringPreferencesKey("maintenance_tasks_json")
    }

    val preferencesFlow: Flow<TripperPreferences> = appContext.tripperDataStore.data.map { prefs ->
        val dialTheme = PodDialTheme.entries.firstOrNull { it.name == prefs[Keys.DIAL_THEME] }
            ?: PodDialTheme.HERITAGE_BRASS
        val clockTheme = ClockTheme.entries.firstOrNull { it.name == prefs[Keys.CLOCK_THEME] }
            ?: ClockTheme.HERITAGE_ANALOG
        val etaMode = EtaDisplayMode.entries.firstOrNull { it.name == prefs[Keys.ETA_DISPLAY_MODE] }
            ?: EtaDisplayMode.TIME_AND_DISTANCE
        val nightMode = NightDisplayMode.entries.firstOrNull { it.name == prefs[Keys.NIGHT_DISPLAY_MODE] }
            ?: NightDisplayMode.COCKPIT_DARK

        TripperPreferences(
            useImperialUnits = prefs[Keys.USE_IMPERIAL] ?: false,
            dialTheme = dialTheme,
            clockTheme = clockTheme,
            etaDisplayMode = etaMode,
            nightDisplayMode = nightMode,
            autoReconnectOnIgnition = prefs[Keys.AUTO_RECONNECT_IGNITION] ?: true,
            autoRecordTripOnPodConnect = prefs[Keys.AUTO_RECORD_ON_POD_CONNECT] ?: true,
            voicePromptsEnabled = prefs[Keys.VOICE_PROMPTS_ENABLED] ?: true,
            showSpeedLimit = prefs[Keys.SHOW_SPEED_LIMIT] ?: true,
            speedAlertEnabled = prefs[Keys.SPEED_ALERT_ENABLED] ?: true,
            speedAlertToleranceKph = (prefs[Keys.SPEED_ALERT_TOLERANCE_KPH] ?: 3).coerceIn(0, 20),
            showCallOverlay = prefs[Keys.SHOW_CALL_OVERLAY] ?: true,
            showMusicControls = prefs[Keys.SHOW_MUSIC_CONTROLS] ?: true,
            externalBridgeEnabled = prefs[Keys.EXTERNAL_BRIDGE_ENABLED] ?: true,
            savedPodAddress = prefs[Keys.SAVED_POD_ADDRESS] ?: "",
            savedPodName = prefs[Keys.SAVED_POD_NAME] ?: "",
            customServiceUuid = prefs[Keys.CUSTOM_SERVICE_UUID] ?: "",
            customTxCharacteristicUuid = prefs[Keys.CUSTOM_TX_CHAR_UUID] ?: "",
            autoReroute = prefs[Keys.AUTO_REROUTE] ?: true,
            syncClockWhenIdle = prefs[Keys.SYNC_CLOCK_IDLE] ?: true,
            use24HourClock = prefs[Keys.USE_24_HOUR_CLOCK] ?: true,
            lowBatteryAlertThresholdPct = (prefs[Keys.LOW_BATTERY_ALERT_THRESHOLD] ?: 20).coerceIn(0, 50),
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            showAllBleDevices = prefs[Keys.SHOW_ALL_BLE] ?: false,
            githubUpdateRepo = prefs[Keys.GITHUB_UPDATE_REPO] ?: "",
            autoCheckUpdatesOnLaunch = prefs[Keys.AUTO_CHECK_UPDATES_ON_LAUNCH] ?: true,
            includePrereleaseUpdates = prefs[Keys.INCLUDE_PRERELEASE_UPDATES] ?: false,
            skippedUpdateTag = prefs[Keys.SKIPPED_UPDATE_TAG] ?: "",
            bikeBaseOdometerKm = (prefs[Keys.BIKE_BASE_ODOMETER_KM] ?: 0.0).coerceAtLeast(0.0),
            savedPlaces = decodeSavedPlaces(prefs[Keys.SAVED_PLACES_JSON].orEmpty()),
            maintenanceTasks = decodeMaintenanceTasks(prefs[Keys.MAINTENANCE_TASKS_JSON]),
            recentDestinations = decodeRecentDestinations(prefs[Keys.RECENT_DESTINATIONS].orEmpty())
        )
    }

    val tripHistoryFlow: Flow<List<TripHistoryRecord>> = appContext.tripperDataStore.data.map { prefs ->
        decodeTripHistory(prefs[Keys.TRIP_HISTORY_JSON].orEmpty())
    }

    suspend fun setImperialUnits(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.USE_IMPERIAL] = enabled }
    }

    suspend fun setDialTheme(theme: PodDialTheme) {
        appContext.tripperDataStore.edit { it[Keys.DIAL_THEME] = theme.name }
    }

    suspend fun setClockTheme(theme: ClockTheme) {
        appContext.tripperDataStore.edit { it[Keys.CLOCK_THEME] = theme.name }
    }

    suspend fun setEtaDisplayMode(mode: EtaDisplayMode) {
        appContext.tripperDataStore.edit { it[Keys.ETA_DISPLAY_MODE] = mode.name }
    }

    suspend fun setNightDisplayMode(mode: NightDisplayMode) {
        appContext.tripperDataStore.edit { it[Keys.NIGHT_DISPLAY_MODE] = mode.name }
    }

    suspend fun setAutoReconnectOnIgnition(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.AUTO_RECONNECT_IGNITION] = enabled }
    }

    suspend fun setAutoRecordTripOnPodConnect(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.AUTO_RECORD_ON_POD_CONNECT] = enabled }
    }

    suspend fun setVoicePromptsEnabled(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.VOICE_PROMPTS_ENABLED] = enabled }
    }

    suspend fun setBikeBaseOdometerKm(odometerKm: Double) {
        appContext.tripperDataStore.edit { it[Keys.BIKE_BASE_ODOMETER_KM] = odometerKm.coerceAtLeast(0.0) }
    }

    suspend fun upsertSavedPlace(place: SavedPlace) {
        appContext.tripperDataStore.edit { prefs ->
            val current = decodeSavedPlaces(prefs[Keys.SAVED_PLACES_JSON].orEmpty())
            val filtered = current.filterNot { existing ->
                existing.id == place.id ||
                    (place.slot != SavedPlaceSlot.FAVORITE && existing.slot == place.slot)
            }
            val updated = (listOf(place) + filtered).take(12)
            prefs[Keys.SAVED_PLACES_JSON] = encodeSavedPlaces(updated)
        }
    }

    suspend fun deleteSavedPlace(id: String) {
        appContext.tripperDataStore.edit { prefs ->
            val current = decodeSavedPlaces(prefs[Keys.SAVED_PLACES_JSON].orEmpty())
            prefs[Keys.SAVED_PLACES_JSON] = encodeSavedPlaces(current.filterNot { it.id == id })
        }
    }

    suspend fun saveMaintenanceTasks(tasks: List<MaintenanceTask>) {
        appContext.tripperDataStore.edit { prefs ->
            prefs[Keys.MAINTENANCE_TASKS_JSON] = encodeMaintenanceTasks(tasks)
        }
    }

    suspend fun setShowSpeedLimit(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_SPEED_LIMIT] = enabled }
    }

    suspend fun setSpeedAlertEnabled(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SPEED_ALERT_ENABLED] = enabled }
    }

    suspend fun setSpeedAlertToleranceKph(toleranceKph: Int) {
        appContext.tripperDataStore.edit { it[Keys.SPEED_ALERT_TOLERANCE_KPH] = toleranceKph.coerceIn(0, 20) }
    }

    suspend fun setShowCallOverlay(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_CALL_OVERLAY] = enabled }
    }

    suspend fun setShowMusicControls(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_MUSIC_CONTROLS] = enabled }
    }

    suspend fun setExternalBridgeEnabled(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.EXTERNAL_BRIDGE_ENABLED] = enabled }
    }

    suspend fun savePairedPod(name: String, address: String) {
        appContext.tripperDataStore.edit {
            it[Keys.SAVED_POD_NAME] = name
            it[Keys.SAVED_POD_ADDRESS] = address
        }
    }

    suspend fun clearSavedPod() {
        appContext.tripperDataStore.edit {
            it[Keys.SAVED_POD_NAME] = ""
            it[Keys.SAVED_POD_ADDRESS] = ""
        }
    }

    suspend fun setCustomUuids(serviceUuid: String, txCharUuid: String) {
        appContext.tripperDataStore.edit {
            it[Keys.CUSTOM_SERVICE_UUID] = serviceUuid.trim()
            it[Keys.CUSTOM_TX_CHAR_UUID] = txCharUuid.trim()
        }
    }

    suspend fun setAutoReroute(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.AUTO_REROUTE] = enabled }
    }

    suspend fun setSyncClockWhenIdle(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SYNC_CLOCK_IDLE] = enabled }
    }

    suspend fun setUse24HourClock(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.USE_24_HOUR_CLOCK] = enabled }
    }

    suspend fun setLowBatteryAlertThresholdPct(thresholdPct: Int) {
        appContext.tripperDataStore.edit {
            it[Keys.LOW_BATTERY_ALERT_THRESHOLD] = thresholdPct.coerceIn(0, 50)
        }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setShowAllBleDevices(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_ALL_BLE] = enabled }
    }

    suspend fun setGithubUpdateRepo(repoSlug: String) {
        appContext.tripperDataStore.edit { it[Keys.GITHUB_UPDATE_REPO] = repoSlug.trim() }
    }

    suspend fun setAutoCheckUpdatesOnLaunch(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.AUTO_CHECK_UPDATES_ON_LAUNCH] = enabled }
    }

    suspend fun setIncludePrereleaseUpdates(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.INCLUDE_PRERELEASE_UPDATES] = enabled }
    }

    suspend fun setSkippedUpdateTag(tag: String) {
        appContext.tripperDataStore.edit { it[Keys.SKIPPED_UPDATE_TAG] = tag.trim() }
    }

    suspend fun saveOfflineRoute(route: ActiveRoute) {
        val payload = CachedRoutePayload(
            destinationName = route.destinationName,
            originName = route.originName,
            originLat = route.originPoint.latitude,
            originLon = route.originPoint.longitude,
            destLat = route.destinationPoint.latitude,
            destLon = route.destinationPoint.longitude,
            totalDistanceMeters = route.totalDistanceMeters,
            totalDurationSeconds = route.totalDurationSeconds,
            steps = route.steps.map { s ->
                CachedStepPayload(
                    index = s.index,
                    instruction = s.instruction,
                    roadName = s.roadName,
                    maneuverName = s.maneuver.name,
                    roundaboutExit = s.roundaboutExit,
                    distanceMeters = s.distanceMeters,
                    durationSeconds = s.durationSeconds,
                    lat = s.maneuverPoint.latitude,
                    lon = s.maneuverPoint.longitude
                )
            },
            polylineLat = route.polyline.map { it.latitude },
            polylineLon = route.polyline.map { it.longitude }
        )
        val json = cachedRouteAdapter.toJson(payload)
        appContext.tripperDataStore.edit { it[Keys.OFFLINE_CACHED_ROUTE] = json }
    }

    suspend fun loadOfflineRoute(): ActiveRoute? {
        val json = appContext.tripperDataStore.data.first()[Keys.OFFLINE_CACHED_ROUTE] ?: return null
        return runCatching {
            val payload = cachedRouteAdapter.fromJson(json) ?: return null
            val polyline = payload.polylineLat.zip(payload.polylineLon) { lat, lon -> GeoPoint(lat, lon) }
            ActiveRoute(
                destinationName = payload.destinationName,
                originName = payload.originName,
                originPoint = GeoPoint(payload.originLat, payload.originLon),
                destinationPoint = GeoPoint(payload.destLat, payload.destLon),
                totalDistanceMeters = payload.totalDistanceMeters,
                totalDurationSeconds = payload.totalDurationSeconds,
                steps = payload.steps.map { s ->
                    RouteStep(
                        index = s.index,
                        instruction = s.instruction,
                        roadName = s.roadName,
                        maneuver = ManeuverType.entries.firstOrNull { it.name == s.maneuverName }
                            ?: ManeuverType.STRAIGHT,
                        roundaboutExit = s.roundaboutExit,
                        distanceMeters = s.distanceMeters,
                        durationSeconds = s.durationSeconds,
                        maneuverPoint = GeoPoint(s.lat, s.lon)
                    )
                },
                polyline = polyline,
                isOfflineCached = true
            )
        }.getOrNull()
    }

    suspend fun addRecentDestination(dest: SavedDestination) {
        appContext.tripperDataStore.edit { prefs ->
            val current = decodeRecentDestinations(prefs[Keys.RECENT_DESTINATIONS].orEmpty())
            val updated = (listOf(dest) + current.filterNot {
                it.name.equals(dest.name, ignoreCase = true)
            }).take(6)
            prefs[Keys.RECENT_DESTINATIONS] = encodeRecentDestinations(updated)
        }
    }

    suspend fun addTripHistoryRecord(record: TripHistoryRecord) {
        appContext.tripperDataStore.edit { prefs ->
            val current = decodeTripHistory(prefs[Keys.TRIP_HISTORY_JSON].orEmpty())
            val updated = (listOf(record) + current.filterNot { it.id == record.id }).take(100)
            prefs[Keys.TRIP_HISTORY_JSON] = encodeTripHistory(updated)
        }
    }

    suspend fun deleteTripHistoryRecord(id: String) {
        appContext.tripperDataStore.edit { prefs ->
            val current = decodeTripHistory(prefs[Keys.TRIP_HISTORY_JSON].orEmpty())
            val updated = current.filterNot { it.id == id }
            prefs[Keys.TRIP_HISTORY_JSON] = encodeTripHistory(updated)
        }
    }

    suspend fun clearTripHistory() {
        appContext.tripperDataStore.edit { prefs ->
            prefs[Keys.TRIP_HISTORY_JSON] = ""
        }
    }

    private fun encodeTripHistory(records: List<TripHistoryRecord>): String {
        val payload = TripHistoryListPayload(
            trips = records.map { r ->
                val compactTrack = GpxCodec.downsample(r.trackPoints, 250)
                TripHistoryItemPayload(
                    id = r.id,
                    title = r.title,
                    originName = r.originName,
                    destinationName = r.destinationName,
                    startedAtMs = r.startedAtMs,
                    endedAtMs = r.endedAtMs,
                    durationSeconds = r.durationSeconds,
                    distanceMeters = r.distanceMeters,
                    avgSpeedKph = r.avgSpeedKph,
                    maxSpeedKph = r.maxSpeedKph,
                    overspeedAlerts = r.overspeedAlerts,
                    sourceLabel = r.sourceLabel,
                    trackLat = compactTrack.map { it.latitude },
                    trackLon = compactTrack.map { it.longitude }
                )
            }
        )
        return tripHistoryAdapter.toJson(payload)
    }

    private fun decodeTripHistory(raw: String): List<TripHistoryRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            tripHistoryAdapter.fromJson(raw)?.trips.orEmpty().map { item ->
                val pts = item.trackLat.zip(item.trackLon) { lat, lon -> GeoPoint(lat, lon) }
                TripHistoryRecord(
                    id = item.id,
                    title = item.title,
                    originName = item.originName,
                    destinationName = item.destinationName,
                    startedAtMs = item.startedAtMs,
                    endedAtMs = item.endedAtMs,
                    durationSeconds = item.durationSeconds,
                    distanceMeters = item.distanceMeters,
                    avgSpeedKph = item.avgSpeedKph,
                    maxSpeedKph = item.maxSpeedKph,
                    overspeedAlerts = item.overspeedAlerts,
                    sourceLabel = item.sourceLabel,
                    trackPoints = pts
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeSavedPlaces(places: List<SavedPlace>): String =
        savedPlacesAdapter.toJson(
            SavedPlaceListPayload(
                places = places.map {
                    SavedPlacePayload(
                        id = it.id,
                        label = it.label,
                        slotName = it.slot.name,
                        subtitle = it.subtitle,
                        latitude = it.latitude,
                        longitude = it.longitude
                    )
                }
            )
        )

    private fun decodeSavedPlaces(raw: String): List<SavedPlace> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            savedPlacesAdapter.fromJson(raw)?.places.orEmpty().map { p ->
                SavedPlace(
                    id = p.id,
                    label = p.label,
                    slot = SavedPlaceSlot.entries.firstOrNull { it.name == p.slotName } ?: SavedPlaceSlot.FAVORITE,
                    subtitle = p.subtitle,
                    latitude = p.latitude,
                    longitude = p.longitude
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeMaintenanceTasks(tasks: List<MaintenanceTask>): String =
        maintenanceAdapter.toJson(
            MaintenanceTaskListPayload(
                tasks = tasks.map {
                    MaintenanceTaskPayload(
                        id = it.id,
                        name = it.name,
                        intervalKm = it.intervalKm,
                        lastServicedOdometerKm = it.lastServicedOdometerKm,
                        notes = it.notes
                    )
                }
            )
        )

    private fun decodeMaintenanceTasks(raw: String?): List<MaintenanceTask> {
        if (raw == null) return defaultMaintenanceTasks()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            maintenanceAdapter.fromJson(raw)?.tasks.orEmpty().map { t ->
                MaintenanceTask(
                    id = t.id,
                    name = t.name,
                    intervalKm = t.intervalKm.coerceAtLeast(100),
                    lastServicedOdometerKm = t.lastServicedOdometerKm.coerceAtLeast(0.0),
                    notes = t.notes
                )
            }
        }.getOrDefault(defaultMaintenanceTasks())
    }

    private fun encodeRecentDestinations(items: List<SavedDestination>): String =
        items.joinToString("\n") { item ->
            val safeName = item.name.replace("|", " ").replace("\n", " ")
            val safeSub = item.subtitle.replace("|", " ").replace("\n", " ")
            "$safeName|$safeSub|${item.latitude}|${item.longitude}"
        }

    private fun decodeRecentDestinations(raw: String): List<SavedDestination> {
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 4) return@mapNotNull null
            val lat = parts[2].toDoubleOrNull() ?: return@mapNotNull null
            val lon = parts[3].toDoubleOrNull() ?: return@mapNotNull null
            SavedDestination(
                name = parts[0],
                subtitle = parts[1],
                latitude = lat,
                longitude = lon
            )
        }
    }
}
