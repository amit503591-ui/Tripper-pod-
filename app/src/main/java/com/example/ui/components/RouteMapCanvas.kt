package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.ActiveRoute
import com.example.domain.model.GeoPoint
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MachinedBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SteelDim
import kotlin.math.max

/**
 * Dark topographic telemetry route canvas plotting the real OSRM GeoJSON route polyline,
 * maneuver waypoints, start/destination pins, and the rider's live GPS fix.
 */
@Composable
fun RouteMapCanvas(
    route: ActiveRoute,
    currentGps: GeoPoint?,
    activeStepIndex: Int = -1,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0B0E13))
            .border(1.dp, MachinedBorder.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .semantics {
                contentDescription = "Route map preview from ${route.originName} to ${route.destinationName}"
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = 22.dp.toPx()

            // Subtle radar/topographic grid lines
            val gridColor = SteelDim.copy(alpha = 0.14f)
            val cols = 6
            val rows = 4
            for (c in 1 until cols) {
                val x = w * c / cols
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
            for (r in 1 until rows) {
                val y = h * r / rows
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }

            val allPoints = buildList {
                addAll(route.polyline)
                if (currentGps != null) add(currentGps)
            }
            if (allPoints.size < 2) return@Canvas

            var minLat = Double.MAX_VALUE
            var maxLat = -Double.MAX_VALUE
            var minLon = Double.MAX_VALUE
            var maxLon = -Double.MAX_VALUE
            for (pt in allPoints) {
                if (pt.latitude < minLat) minLat = pt.latitude
                if (pt.latitude > maxLat) maxLat = pt.latitude
                if (pt.longitude < minLon) minLon = pt.longitude
                if (pt.longitude > maxLon) maxLon = pt.longitude
            }

            val latSpan = max(maxLat - minLat, 0.0008)
            val lonSpan = max(maxLon - minLon, 0.0008)
            val availW = (w - pad * 2f).coerceAtLeast(1f)
            val availH = (h - pad * 2f).coerceAtLeast(1f)
            val scale = minOf(availW / lonSpan, availH / latSpan)
            val drawnW = (lonSpan * scale).toFloat()
            val drawnH = (latSpan * scale).toFloat()
            val offsetX = (w - drawnW) / 2f
            val offsetY = (h - drawnH) / 2f

            fun project(pt: GeoPoint): Offset {
                val x = offsetX + ((pt.longitude - minLon) * scale).toFloat()
                val y = offsetY + ((maxLat - pt.latitude) * scale).toFloat()
                return Offset(x, y)
            }

            // Build route path
            val path = Path()
            route.polyline.forEachIndexed { idx, pt ->
                val p = project(pt)
                if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }

            // Soft amber outer glow on route polyline
            drawPath(
                path = path,
                color = CopperAmber.copy(alpha = 0.24f),
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Crisp core polyline
            drawPath(
                path = path,
                color = CopperAmber,
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Maneuver waypoint dots
            route.steps.forEachIndexed { idx, step ->
                val p = project(step.maneuverPoint)
                val isCurrent = idx == activeStepIndex || idx == activeStepIndex + 1
                drawCircle(
                    color = if (isCurrent) PodMint else GaugeIvory.copy(alpha = 0.5f),
                    radius = if (isCurrent) 4.5.dp.toPx() else 2.2.dp.toPx(),
                    center = p
                )
            }

            // Origin pin (Mint)
            val originOffset = project(route.originPoint)
            drawCircle(color = ObsidianBg, radius = 6.dp.toPx(), center = originOffset)
            drawCircle(color = PodMint, radius = 4.dp.toPx(), center = originOffset)

            // Destination pin (Signal Crimson)
            val destOffset = project(route.destinationPoint)
            drawCircle(color = SignalCrimson.copy(alpha = 0.3f), radius = 10.dp.toPx(), center = destOffset)
            drawCircle(color = SignalCrimson, radius = 5.dp.toPx(), center = destOffset)
            drawCircle(color = GaugeIvory, radius = 2.dp.toPx(), center = destOffset)

            // Live Rider GPS Position Marker
            if (currentGps != null) {
                val gpsOffset = project(currentGps)
                drawCircle(color = PodMint.copy(alpha = 0.28f), radius = 12.dp.toPx(), center = gpsOffset)
                drawCircle(color = GaugeIvory, radius = 5.5.dp.toPx(), center = gpsOffset)
                drawCircle(color = PodMint, radius = 3.8.dp.toPx(), center = gpsOffset)
            }
        }

        // Top-left Telemetry Tag
        Text(
            text = "LIVE ROUTE TELEMETRY · ${route.steps.size} TURNS",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = SteelDim,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
