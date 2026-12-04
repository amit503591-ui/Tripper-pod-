package com.example.domain.model

data class GeoPoint(
    val latitude: Double,
    val longitude: Double
)

enum class PodMode(val label: String) {
    NAVIGATION("Navigation"),
    COMPASS("Compass"),
    CLOCK("Clock")
}

enum class ExternalNavSource(val displayName: String, val packageNames: List<String>) {
    BUILT_IN("Built-In GPS", emptyList()),
    GOOGLE_MAPS("Google Maps", listOf("com.google.android.apps.maps")),
    MAPPLS("Mappls", listOf("com.mmi.maps", "com.mapmyindia.mmi")),
    WAZE("Waze", listOf("com.waze"))
}

enum class ManeuverType(val bleOpcode: Byte, val shortLabel: String) {
    IDLE_CLOCK(0x00, "Standby"),
    STRAIGHT(0x01, "Continue Straight"),
    SLIGHT_RIGHT(0x02, "Keep Right"),
    RIGHT(0x03, "Turn Right"),
    SHARP_RIGHT(0x04, "Sharp Right"),
    U_TURN_RIGHT(0x05, "U-Turn Right"),
    U_TURN_LEFT(0x06, "U-Turn Left"),
    SHARP_LEFT(0x07, "Sharp Left"),
    LEFT(0x08, "Turn Left"),
    SLIGHT_LEFT(0x09, "Keep Left"),
    ROUNDABOUT(0x0A, "Roundabout"),
    FORK_RIGHT(0x0B, "Fork Right"),
    FORK_LEFT(0x0C, "Fork Left"),
    MERGE(0x0D, "Merge"),
    DEPART(0x0E, "Depart"),
    ARRIVE(0x0F, "Arrive"),
    REROUTING(0x10, "Rerouting")
}

data class RouteStep(
    val index: Int,
    val instruction: String,
    val roadName: String,
    val maneuver: ManeuverType,
    val roundaboutExit: Int = 0,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val maneuverPoint: GeoPoint
)

data class ActiveRoute(
    val destinationName: String,
    val originName: String,
    val originPoint: GeoPoint,
    val destinationPoint: GeoPoint,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val steps: List<RouteStep>,
    val polyline: List<GeoPoint>,
    val isOfflineCached: Boolean = false
)

data class PlaceResult(
    val shortName: String,
    val displayName: String,
    val category: String,
    val point: GeoPoint
)

data class GpsFix(
    val point: GeoPoint? = null,
    val speedMps: Float = 0f,
    val bearingDegrees: Float = 0f,
    val accuracyMeters: Float = 0f,
    val timestampMs: Long = 0L,
    val provider: String = ""
) {
    val hasFix: Boolean get() = point != null
}

data class CompassTelemetry(
    val azimuthDegrees: Float = 0f,
    val cardinal: String = "N",
    val accuracy: Int = 0,
    val isSensorAvailable: Boolean = false,
    val targetBearingDegrees: Float? = null,
    val targetDistanceMeters: Double? = null,
    val targetLabel: String? = null
)

data class SpeedLimitInfo(
    val limitKph: Int? = null,
    val roadName: String = "",
    val sourceLabel: String = "",
    val lastUpdatedMs: Long = 0L
)

data class IncomingCallHud(
    val callerName: String,
    val subtitle: String = "Incoming Call",
    val isOngoing: Boolean = false,
    val canAnswer: Boolean = false,
    val canDecline: Boolean = false,
    val notificationKey: String = ""
)

data class NowPlayingHud(
    val title: String = "",
    val artist: String = "",
    val appName: String = "",
    val isPlaying: Boolean = false,
    val hasActiveSession: Boolean = false
)

data class ExternalNavUpdate(
    val source: ExternalNavSource,
    val maneuver: ManeuverType,
    val distanceMeters: Double,
    val distanceText: String,
    val roadName: String,
    val instruction: String,
    val etaText: String,
    val etaMinutes: Int,
    val remainingDistanceMeters: Double,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PodDisplayState(
    val podMode: PodMode = PodMode.CLOCK,
    val navSource: ExternalNavSource = ExternalNavSource.BUILT_IN,
    val isNavigating: Boolean = false,
    val isOfflineMode: Boolean = false,
    val isArrived: Boolean = false,
    val isOffRoute: Boolean = false,
    val isRerouting: Boolean = false,
    val primaryManeuver: ManeuverType = ManeuverType.IDLE_CLOCK,
    val nextManeuver: ManeuverType? = null,
    val roundaboutExit: Int = 0,
    val distanceToTurnMeters: Double = 0.0,
    val distanceLabelOverride: String? = null,
    val stepTotalDistanceMeters: Double = 0.0,
    val roadName: String = "",
    val instruction: String = "Ready to Ride",
    val destinationName: String = "",
    val remainingDistanceMeters: Double = 0.0,
    val etaMinutes: Int = 0,
    val arrivalTimeText: String = "--:--",
    val speedMps: Float = 0f,
    val speedLimitKph: Int? = null,
    val speedLimitRoadName: String = "",
    val bearingDegrees: Float = 0f,
    val compassAzimuthDegrees: Float = 0f,
    val compassCardinal: String = "N",
    val clockTimeText: String = "--:--",
    val clockHour: Int = 10,
    val clockMinute: Int = 10,
    val clockSecond: Int = 0,
    val dateLabel: String = "",
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val liveTripDistanceMeters: Double = 0.0,
    val liveTripDurationSeconds: Long = 0L
) {
    val turnApproachProgress: Float
        get() {
            if (!isNavigating || stepTotalDistanceMeters <= 1.0) return 0f
            val covered = (stepTotalDistanceMeters - distanceToTurnMeters).coerceIn(0.0, stepTotalDistanceMeters)
            return (covered / stepTotalDistanceMeters).toFloat()
        }

    fun isExceedingSpeedLimit(toleranceKph: Int = 3): Boolean {
        val limit = speedLimitKph ?: return false
        val currentKph = speedMps * 3.6f
        return currentKph > (limit + toleranceKph.coerceAtLeast(0))
    }

    fun speedOverLimitKph(toleranceKph: Int = 3): Int {
        val limit = speedLimitKph ?: return 0
        val currentKph = speedMps * 3.6f
        return if (currentKph > limit + toleranceKph.coerceAtLeast(0)) {
            (currentKph - limit).toInt().coerceAtLeast(1)
        } else {
            0
        }
    }
}

data class TripHistoryRecord(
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
    val trackPoints: List<GeoPoint> = emptyList()
)

data class ActiveTripRecorderState(
    val isRecording: Boolean = false,
    val isManualFreeRide: Boolean = false,
    val isPodAutoTrip: Boolean = false,
    val title: String = "",
    val originName: String = "Current GPS",
    val destinationName: String = "Free Ride",
    val sourceLabel: String = "Free Ride",
    val startedAtMs: Long = 0L,
    val elapsedSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val maxSpeedKph: Float = 0f,
    val overspeedAlerts: Int = 0,
    val trackPoints: List<GeoPoint> = emptyList()
) {
    val avgSpeedKph: Float
        get() = if (elapsedSeconds > 0L) {
            ((distanceMeters / 1000.0) / (elapsedSeconds / 3600.0)).toFloat().coerceIn(0f, 300f)
        } else {
            0f
        }
}
