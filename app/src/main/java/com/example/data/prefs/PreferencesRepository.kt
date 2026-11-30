package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.ActiveRoute
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.GeoPoint
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.RouteStep
import com.example.domain.model.SavedDestination
import com.example.domain.model.TripperPreferences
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

class PreferencesRepository(private val appContext: Context) {

    private val moshi = Moshi.Builder().build()
    private val cachedRouteAdapter = moshi.adapter(CachedRoutePayload::class.java)

    private object Keys {
        val USE_IMPERIAL = booleanPreferencesKey("use_imperial_units")
        val DIAL_THEME = stringPreferencesKey("pod_dial_theme")
        val CLOCK_THEME = stringPreferencesKey("clock_theme")
        val ETA_DISPLAY_MODE = stringPreferencesKey("eta_display_mode")
        val NIGHT_DISPLAY_MODE = stringPreferencesKey("night_display_mode")
        val AUTO_RECONNECT_IGNITION = booleanPreferencesKey("auto_reconnect_ignition")
        val SHOW_SPEED_LIMIT = booleanPreferencesKey("show_speed_limit")
        val SHOW_CALL_OVERLAY = booleanPreferencesKey("show_call_overlay")
        val SHOW_MUSIC_CONTROLS = booleanPreferencesKey("show_music_controls")
        val EXTERNAL_BRIDGE_ENABLED = booleanPreferencesKey("external_bridge_enabled")
        val SAVED_POD_ADDRESS = stringPreferencesKey("saved_pod_address")
        val SAVED_POD_NAME = stringPreferencesKey("saved_pod_name")
        val CUSTOM_SERVICE_UUID = stringPreferencesKey("custom_service_uuid")
        val CUSTOM_TX_CHAR_UUID = stringPreferencesKey("custom_tx_char_uuid")
        val AUTO_REROUTE = booleanPreferencesKey("auto_reroute")
        val SYNC_CLOCK_IDLE = booleanPreferencesKey("sync_clock_idle")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val SHOW_ALL_BLE = booleanPreferencesKey("show_all_ble_devices")
        val RECENT_DESTINATIONS = stringPreferencesKey("recent_destinations")
        val OFFLINE_CACHED_ROUTE = stringPreferencesKey("offline_cached_route")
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
            showSpeedLimit = prefs[Keys.SHOW_SPEED_LIMIT] ?: true,
            showCallOverlay = prefs[Keys.SHOW_CALL_OVERLAY] ?: true,
            showMusicControls = prefs[Keys.SHOW_MUSIC_CONTROLS] ?: true,
            externalBridgeEnabled = prefs[Keys.EXTERNAL_BRIDGE_ENABLED] ?: true,
            savedPodAddress = prefs[Keys.SAVED_POD_ADDRESS] ?: "",
            savedPodName = prefs[Keys.SAVED_POD_NAME] ?: "",
            customServiceUuid = prefs[Keys.CUSTOM_SERVICE_UUID] ?: "",
            customTxCharacteristicUuid = prefs[Keys.CUSTOM_TX_CHAR_UUID] ?: "",
            autoReroute = prefs[Keys.AUTO_REROUTE] ?: true,
            syncClockWhenIdle = prefs[Keys.SYNC_CLOCK_IDLE] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            showAllBleDevices = prefs[Keys.SHOW_ALL_BLE] ?: false,
            recentDestinations = decodeRecentDestinations(prefs[Keys.RECENT_DESTINATIONS].orEmpty())
        )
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

    suspend fun setShowSpeedLimit(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_SPEED_LIMIT] = enabled }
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

    suspend fun setKeepScreenOn(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setShowAllBleDevices(enabled: Boolean) {
        appContext.tripperDataStore.edit { it[Keys.SHOW_ALL_BLE] = enabled }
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
