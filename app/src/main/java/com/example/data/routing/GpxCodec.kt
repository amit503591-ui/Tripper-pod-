package com.example.data.routing

import com.example.domain.model.ActiveRoute
import com.example.domain.model.GeoPoint
import com.example.domain.model.ManeuverType
import com.example.domain.model.RouteStep
import com.example.domain.model.TripHistoryRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin, XXE-immune GPX 1.1 importer & exporter for offline motorcycle routes and ride logs.
 * Works identically on Android (with zero storage permissions via SAF) and JVM unit tests.
 */
object GpxCodec {

    private val POINT_TAG_REGEX = Regex(
        pattern = "<(?:trkpt|rtept|wpt)\\b([^>]*)/?>",
        option = RegexOption.IGNORE_CASE
    )
    private val LAT_ATTR_REGEX = Regex(
        pattern = "\\blat\\s*=\\s*[\"']([+-]?\\d+(?:\\.\\d+)?)[\"']",
        option = RegexOption.IGNORE_CASE
    )
    private val LON_ATTR_REGEX = Regex(
        pattern = "\\blon\\s*=\\s*[\"']([+-]?\\d+(?:\\.\\d+)?)[\"']",
        option = RegexOption.IGNORE_CASE
    )
    private val NAME_TAG_REGEX = Regex(
        pattern = "<name>\\s*(?:<!\\[CDATA\\[)?([^<\\]]{1,120})(?:\\]\\]>)?\\s*</name>",
        option = RegexOption.IGNORE_CASE
    )

    private const val DEFAULT_TOURING_SPEED_MPS = 12.5 // ~45 km/h conservative touring pace
    private const val MIN_POINT_SPACING_M = 12.0
    private const val MAX_STORED_POLYLINE_POINTS = 600

    /**
     * Parses a GPX 1.1/1.0 XML string into a playable [ActiveRoute] with generated turn-by-turn steps.
     * Strictly ignores DTDs/external entities (immune to XXE).
     */
    fun parseGpxToRoute(xmlContent: String, fallbackName: String = "GPX Tour"): Result<ActiveRoute> {
        if (xmlContent.isBlank()) {
            return Result.failure(IllegalArgumentException("GPX file is empty"))
        }

        val routeName = NAME_TAG_REGEX.find(xmlContent)
            ?.groupValues
            ?.getOrNull(1)
            ?.let(::unescapeXml)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: fallbackName.removeSuffix(".gpx").removeSuffix(".GPX").ifBlank { "GPX Tour" }

        val rawPoints = mutableListOf<GeoPoint>()
        POINT_TAG_REGEX.findAll(xmlContent).forEach { match ->
            val attrs = match.groupValues[1]
            val lat = LAT_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val lon = LON_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                val pt = GeoPoint(lat, lon)
                val prev = rawPoints.lastOrNull()
                if (prev == null || NavigationRepository.haversineMeters(prev, pt) >= MIN_POINT_SPACING_M) {
                    rawPoints.add(pt)
                }
            }
        }

        if (rawPoints.size < 2) {
            return Result.failure(IllegalArgumentException("GPX file needs at least 2 valid GPS points"))
        }

        val polyline = downsample(rawPoints, MAX_STORED_POLYLINE_POINTS)
        val steps = buildTurnStepsFromPolyline(polyline, routeName)
        val totalDistance = steps.sumOf { it.distanceMeters }.coerceAtLeast(1.0)
        val totalDuration = (totalDistance / DEFAULT_TOURING_SPEED_MPS).coerceAtLeast(60.0)

        return Result.success(
            ActiveRoute(
                destinationName = routeName,
                originName = "GPX Start",
                originPoint = polyline.first(),
                destinationPoint = polyline.last(),
                totalDistanceMeters = totalDistance,
                totalDurationSeconds = totalDuration,
                steps = steps,
                polyline = polyline,
                isOfflineCached = true
            )
        )
    }

    /**
     * Generates a standards-compliant GPX 1.1 XML string from a [TripHistoryRecord].
     */
    fun exportTripToGpx(record: TripHistoryRecord): String {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startIso = isoFmt.format(Date(record.startedAtMs))
        val safeTitle = escapeXml(record.title.ifBlank { "Tripper Sync Ride" })
        val distKm = String.format(Locale.US, "%.2f", record.distanceMeters / 1000.0)
        val avgKph = String.format(Locale.US, "%.1f", record.avgSpeedKph)
        val maxKph = String.format(Locale.US, "%.1f", record.maxSpeedKph)
        val safeDesc = escapeXml(
            "${record.originName} to ${record.destinationName} | $distKm km | Avg $avgKph km/h | Max $maxKph km/h"
        )

        val sb = StringBuilder(2048)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Tripper Sync\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <metadata>\n")
        sb.append("    <name>").append(safeTitle).append("</name>\n")
        sb.append("    <desc>").append(safeDesc).append("</desc>\n")
        sb.append("    <time>").append(startIso).append("</time>\n")
        sb.append("  </metadata>\n")
        sb.append("  <trk>\n")
        sb.append("    <name>").append(safeTitle).append("</name>\n")
        sb.append("    <type>Motorcycling</type>\n")
        sb.append("    <trkseg>\n")

        val pts = record.trackPoints
        if (pts.isNotEmpty()) {
            val totalSpanMs = (record.endedAtMs - record.startedAtMs).coerceAtLeast(1000L)
            val denom = (pts.size - 1).coerceAtLeast(1)
            pts.forEachIndexed { index, pt ->
                val pointTimeMs = record.startedAtMs + (totalSpanMs * index) / denom
                sb.append("      <trkpt lat=\"")
                    .append(String.format(Locale.US, "%.6f", pt.latitude))
                    .append("\" lon=\"")
                    .append(String.format(Locale.US, "%.6f", pt.longitude))
                    .append("\"><time>")
                    .append(isoFmt.format(Date(pointTimeMs)))
                    .append("</time></trkpt>\n")
            }
        }

        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    /**
     * Generates a clean, filesystem-safe `.gpx` filename for a [TripHistoryRecord].
     */
    fun suggestedExportFileName(record: TripHistoryRecord): String {
        val dateTag = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(record.startedAtMs))
        val slug = record.title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(28)
            .ifBlank { "ride" }
        return "tripper-$slug-$dateTag.gpx"
    }

    private fun buildTurnStepsFromPolyline(points: List<GeoPoint>, routeName: String): List<RouteStep> {
        val turnIndices = mutableListOf(0)
        var accumulatedSinceTurn = 0.0

        for (i in 1 until points.lastIndex) {
            val prev = points[i - 1]
            val curr = points[i]
            val next = points[i + 1]
            accumulatedSinceTurn += NavigationRepository.haversineMeters(prev, curr)

            val b1 = bearingDeg(prev, curr)
            val b2 = bearingDeg(curr, next)
            val delta = signedBearingDelta(b1, b2)

            if (abs(delta) >= 32.0 && accumulatedSinceTurn >= 65.0) {
                turnIndices.add(i)
                accumulatedSinceTurn = 0.0
            }
        }
        if (turnIndices.last() != points.lastIndex) {
            turnIndices.add(points.lastIndex)
        }

        val steps = mutableListOf<RouteStep>()
        for (k in turnIndices.indices) {
            val idx = turnIndices[k]
            val nextIdx = turnIndices.getOrNull(k + 1)
            val segDist = if (nextIdx != null) {
                segmentDistanceMeters(points, idx, nextIdx)
            } else {
                0.0
            }
            val segDur = (segDist / DEFAULT_TOURING_SPEED_MPS).coerceAtLeast(if (nextIdx == null) 0.0 else 5.0)

            val maneuver: ManeuverType = when {
                k == 0 -> ManeuverType.DEPART
                k == turnIndices.lastIndex -> ManeuverType.ARRIVE
                else -> {
                    val prevPt = points[(idx - 1).coerceAtLeast(0)]
                    val currPt = points[idx]
                    val nextPt = points[(idx + 1).coerceAtMost(points.lastIndex)]
                    classifyTurnManeuver(signedBearingDelta(bearingDeg(prevPt, currPt), bearingDeg(currPt, nextPt)))
                }
            }

            val instruction = when (maneuver) {
                ManeuverType.DEPART -> "Follow GPX route toward $routeName"
                ManeuverType.ARRIVE -> "Arrive at $routeName"
                else -> maneuver.shortLabel
            }

            steps.add(
                RouteStep(
                    index = k,
                    instruction = instruction,
                    roadName = routeName,
                    maneuver = maneuver,
                    roundaboutExit = 0,
                    distanceMeters = segDist,
                    durationSeconds = segDur,
                    maneuverPoint = points[idx]
                )
            )
        }
        return steps
    }

    private fun classifyTurnManeuver(signedDeltaDeg: Double): ManeuverType = when {
        signedDeltaDeg >= 145.0 -> ManeuverType.U_TURN_RIGHT
        signedDeltaDeg >= 105.0 -> ManeuverType.SHARP_RIGHT
        signedDeltaDeg >= 45.0 -> ManeuverType.RIGHT
        signedDeltaDeg >= 20.0 -> ManeuverType.SLIGHT_RIGHT
        signedDeltaDeg <= -145.0 -> ManeuverType.U_TURN_LEFT
        signedDeltaDeg <= -105.0 -> ManeuverType.SHARP_LEFT
        signedDeltaDeg <= -45.0 -> ManeuverType.LEFT
        signedDeltaDeg <= -20.0 -> ManeuverType.SLIGHT_LEFT
        else -> ManeuverType.STRAIGHT
    }

    private fun segmentDistanceMeters(points: List<GeoPoint>, fromIdx: Int, toIdx: Int): Double {
        var total = 0.0
        for (i in fromIdx until toIdx) {
            total += NavigationRepository.haversineMeters(points[i], points[i + 1])
        }
        return total
    }

    private fun bearingDeg(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    private fun signedBearingDelta(fromDeg: Double, toDeg: Double): Double {
        var diff = (toDeg - fromDeg) % 360.0
        if (diff > 180.0) diff -= 360.0
        if (diff < -180.0) diff += 360.0
        return diff
    }

    fun downsample(points: List<GeoPoint>, maxPoints: Int): List<GeoPoint> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val result = ArrayList<GeoPoint>(maxPoints)
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            result.add(points[idx])
        }
        result[result.lastIndex] = points.last()
        return result
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun unescapeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
}
