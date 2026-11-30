package com.example.data.routing

import com.example.domain.model.ActiveRoute
import com.example.domain.model.GeoPoint
import com.example.domain.model.ManeuverType
import com.example.domain.model.PlaceResult
import com.example.domain.model.RouteStep
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class NavigationRepository {

    private val moshi: Moshi = Moshi.Builder().build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", "TripperSyncAndroid/1.0 (Royal Enfield BLE Companion)")
                .header("Accept", "application/json")
                .build()
            chain.proceed(request)
        }
        .build()

    private val nominatimApi: NominatimApi = Retrofit.Builder()
        .baseUrl("https://nominatim.openstreetmap.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(NominatimApi::class.java)

    private val osrmApi: OsrmRoutingApi = Retrofit.Builder()
        .baseUrl("https://router.project-osrm.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(OsrmRoutingApi::class.java)

    suspend fun searchPlaces(query: String): Result<List<PlaceResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.length < 2) return@runCatching emptyList()
            val results = nominatimApi.searchPlaces(trimmed)
            results.mapNotNull { dto ->
                val lat = dto.lat.toDoubleOrNull() ?: return@mapNotNull null
                val lon = dto.lon.toDoubleOrNull() ?: return@mapNotNull null
                val short = dto.name?.takeIf { it.isNotBlank() }
                    ?: dto.displayName.substringBefore(",").trim()
                PlaceResult(
                    shortName = short,
                    displayName = dto.displayName,
                    category = dto.type?.replace('_', ' ')
                        ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
                        ?: "Destination",
                    point = GeoPoint(lat, lon)
                )
            }
        }
    }

    suspend fun calculateRoute(
        origin: GeoPoint,
        originName: String,
        destination: GeoPoint,
        destinationName: String
    ): Result<ActiveRoute> = withContext(Dispatchers.IO) {
        runCatching {
            val coords = String.format(
                Locale.US,
                "%.6f,%.6f;%.6f,%.6f",
                origin.longitude,
                origin.latitude,
                destination.longitude,
                destination.latitude
            )
            val response = osrmApi.fetchRoute(coords)
            if (!response.code.equals("Ok", ignoreCase = true) || response.routes.isEmpty()) {
                throw IllegalStateException("No drivable route found between selected points.")
            }

            val route = response.routes.first()
            val rawSteps = route.legs.flatMap { it.steps }
            val mappedSteps = rawSteps.mapIndexed { idx, step ->
                val loc = step.maneuver.location
                val pt = if (loc.size >= 2) GeoPoint(loc[1], loc[0]) else destination
                val maneuverType = mapOsrmManeuver(step.maneuver.type, step.maneuver.modifier)
                val road = buildRoadLabel(step.name, step.ref)
                val exitNum = step.maneuver.exit ?: 0
                RouteStep(
                    index = idx,
                    instruction = buildRiderInstruction(maneuverType, road, exitNum, destinationName),
                    roadName = road.ifBlank { destinationName },
                    maneuver = maneuverType,
                    roundaboutExit = exitNum,
                    distanceMeters = step.distance,
                    durationSeconds = step.duration,
                    maneuverPoint = pt
                )
            }

            val polyline = route.geometry?.coordinates
                ?.mapNotNull { coord ->
                    if (coord.size >= 2) GeoPoint(coord[1], coord[0]) else null
                }
                ?.takeIf { it.size >= 2 }
                ?: listOf(origin, destination)

            ActiveRoute(
                destinationName = destinationName,
                originName = originName,
                originPoint = origin,
                destinationPoint = destination,
                totalDistanceMeters = route.distance,
                totalDurationSeconds = route.duration,
                steps = mappedSteps,
                polyline = polyline
            )
        }
    }

    private fun buildRoadLabel(name: String?, ref: String?): String {
        val cleanName = name?.trim().orEmpty()
        val cleanRef = ref?.trim().orEmpty()
        return when {
            cleanName.isNotEmpty() && cleanRef.isNotEmpty() && !cleanName.contains(cleanRef) ->
                "$cleanRef · $cleanName"
            cleanName.isNotEmpty() -> cleanName
            cleanRef.isNotEmpty() -> cleanRef
            else -> ""
        }
    }

    private fun mapOsrmManeuver(type: String, modifier: String?): ManeuverType {
        val t = type.lowercase(Locale.US)
        val m = modifier?.lowercase(Locale.US).orEmpty()
        return when (t) {
            "arrive" -> ManeuverType.ARRIVE
            "depart" -> ManeuverType.DEPART
            "roundabout", "rotary", "roundabout turn" -> ManeuverType.ROUNDABOUT
            "merge" -> ManeuverType.MERGE
            "fork" -> if (m.contains("left")) ManeuverType.FORK_LEFT else ManeuverType.FORK_RIGHT
            "off ramp", "on ramp" -> when {
                m.contains("left") -> ManeuverType.SLIGHT_LEFT
                m.contains("right") -> ManeuverType.SLIGHT_RIGHT
                else -> ManeuverType.STRAIGHT
            }
            else -> when (m) {
                "uturn" -> ManeuverType.U_TURN_LEFT
                "sharp right" -> ManeuverType.SHARP_RIGHT
                "right" -> ManeuverType.RIGHT
                "slight right" -> ManeuverType.SLIGHT_RIGHT
                "sharp left" -> ManeuverType.SHARP_LEFT
                "left" -> ManeuverType.LEFT
                "slight left" -> ManeuverType.SLIGHT_LEFT
                else -> ManeuverType.STRAIGHT
            }
        }
    }

    private fun buildRiderInstruction(
        maneuver: ManeuverType,
        road: String,
        roundaboutExit: Int,
        destinationName: String
    ): String {
        val onto = if (road.isNotBlank()) " onto $road" else ""
        return when (maneuver) {
            ManeuverType.DEPART -> if (road.isNotBlank()) "Head out on $road" else "Start ride"
            ManeuverType.ARRIVE -> "Arrive at $destinationName"
            ManeuverType.ROUNDABOUT -> {
                val ordinal = when (roundaboutExit) {
                    1 -> "1st"
                    2 -> "2nd"
                    3 -> "3rd"
                    else -> if (roundaboutExit > 0) "${roundaboutExit}th" else "next"
                }
                "Take $ordinal exit$onto"
            }
            ManeuverType.U_TURN_LEFT, ManeuverType.U_TURN_RIGHT -> "Make a U-turn$onto"
            ManeuverType.STRAIGHT -> if (road.isNotBlank()) "Continue on $road" else "Continue straight"
            else -> "${maneuver.shortLabel}$onto"
        }
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_000.0

        fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val lat1 = Math.toRadians(a.latitude)
            val lat2 = Math.toRadians(b.latitude)
            val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
            return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }

        fun minDistanceToPolylineMeters(point: GeoPoint, polyline: List<GeoPoint>): Double {
            if (polyline.isEmpty()) return 0.0
            var best = Double.MAX_VALUE
            val step = if (polyline.size > 400) polyline.size / 200 else 1
            var i = 0
            while (i < polyline.size) {
                val d = haversineMeters(point, polyline[i])
                if (d < best) best = d
                i += step
            }
            val lastDist = haversineMeters(point, polyline.last())
            return minOf(best, lastDist)
        }

        fun formatTurnDistance(meters: Double, useImperial: Boolean): Pair<String, String> {
            val safe = meters.coerceAtLeast(0.0)
            return if (useImperial) {
                val feet = safe * 3.28084
                if (feet < 1000.0) {
                    val rounded = ((feet / 10.0).roundToInt() * 10).coerceAtLeast(0)
                    rounded.toString() to "ft"
                } else {
                    val miles = safe / 1609.344
                    if (miles < 10.0) String.format(Locale.US, "%.1f", miles) to "mi"
                    else miles.roundToInt().toString() to "mi"
                }
            } else {
                if (safe < 1000.0) {
                    val rounded = if (safe < 50.0) safe.roundToInt() else ((safe / 10.0).roundToInt() * 10)
                    rounded.toString() to "m"
                } else {
                    val km = safe / 1000.0
                    if (km < 10.0) String.format(Locale.US, "%.1f", km) to "km"
                    else km.roundToInt().toString() to "km"
                }
            }
        }

        fun formatTotalDistance(meters: Double, useImperial: Boolean): String {
            val (value, unit) = formatTurnDistance(meters, useImperial)
            return "$value $unit"
        }

        fun formatDurationMinutes(seconds: Double): String {
            val totalMin = (seconds / 60.0).roundToInt().coerceAtLeast(1)
            val hrs = totalMin / 60
            val mins = totalMin % 60
            return if (hrs > 0) "${hrs}h ${mins}m" else "$mins min"
        }

        fun formatSpeed(speedMps: Float, useImperial: Boolean): Pair<String, String> {
            val safe = speedMps.coerceAtLeast(0f)
            return if (useImperial) {
                (safe * 2.23694f).roundToInt().toString() to "mph"
            } else {
                (safe * 3.6f).roundToInt().toString() to "km/h"
            }
        }
    }
}
