package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ActiveTripRecorderState
import com.example.domain.model.MaintenanceTask
import com.example.domain.model.TripHistoryRecord
import com.example.ui.components.BikeMaintenanceCard
import com.example.ui.theme.BarlowCondensedFamily
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SteelDim
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TripHistoryScreen(
    tripHistory: List<TripHistoryRecord>,
    activeRecorder: ActiveTripRecorderState,
    maintenanceTasks: List<MaintenanceTask>,
    bikeBaseOdometerKm: Double,
    useImperialUnits: Boolean,
    hasLocationPermission: Boolean,
    onStartFreeRide: () -> Unit,
    onStopAndSaveTrip: () -> Unit,
    onExportTripGpx: (TripHistoryRecord) -> Unit,
    onDeleteTrip: (String) -> Unit,
    onClearAllTrips: () -> Unit,
    onMarkMaintenanceDone: (String) -> Unit,
    onAddMaintenanceTask: (String, Int, String) -> Unit,
    onDeleteMaintenanceTask: (String) -> Unit,
    onUpdateBaseOdometerKm: (Double) -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    var showClearConfirm by remember { mutableStateOf(false) }

    val totalDistanceMeters = remember(tripHistory) { tripHistory.sumOf { it.distanceMeters } }
    val totalDurationSeconds = remember(tripHistory) { tripHistory.sumOf { it.durationSeconds } }
    val peakSpeedKph = remember(tripHistory) { tripHistory.maxOfOrNull { it.maxSpeedKph } ?: 0f }
    val currentOdometerKm = remember(bikeBaseOdometerKm, totalDistanceMeters) {
        bikeBaseOdometerKm + (totalDistanceMeters / 1000.0)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Clean Minimal Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Trips",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (tripHistory.isNotEmpty()) {
                        TextButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.testTag("clear_trip_history_button")
                        ) {
                            Text("Clear", color = SignalCrimson)
                        }
                    }
                }
            }

            // Lifetime Odometer Summary Card
            item {
                LifetimeSummaryCard(
                    tripCount = tripHistory.size,
                    totalDistanceMeters = totalDistanceMeters,
                    totalDurationSeconds = totalDurationSeconds,
                    peakSpeedKph = peakSpeedKph,
                    useImperialUnits = useImperialUnits
                )
            }

            // Collapsible Bike Maintenance & Service Reminders
            item {
                BikeMaintenanceCard(
                    tasks = maintenanceTasks,
                    currentOdometerKm = currentOdometerKm,
                    bikeBaseOdometerKm = bikeBaseOdometerKm,
                    useImperialUnits = useImperialUnits,
                    onMarkDone = onMarkMaintenanceDone,
                    onAddTask = onAddMaintenanceTask,
                    onDeleteTask = onDeleteMaintenanceTask,
                    onUpdateBaseOdometerKm = onUpdateBaseOdometerKm
                )
            }

            // Live Trip Recorder Card
            item {
                ActiveTripRecorderCard(
                    recorder = activeRecorder,
                    useImperialUnits = useImperialUnits,
                    hasLocationPermission = hasLocationPermission,
                    onStartFreeRide = onStartFreeRide,
                    onStopAndSave = onStopAndSaveTrip,
                    onRequestLocationPermission = onRequestLocationPermission
                )
            }

            // Recorded Rides List or Empty State
            if (tripHistory.isEmpty()) {
                item {
                    EmptyTripHistoryCard()
                }
            } else {
                item {
                    Text(
                        text = "RECENT RIDES (${tripHistory.size})",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(tripHistory, key = { it.id }) { trip ->
                    TripHistoryCard(
                        trip = trip,
                        useImperialUnits = useImperialUnits,
                        onExportGpx = { onExportTripGpx(trip) },
                        onDelete = { onDeleteTrip(trip.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Trip History?") },
            text = { Text("This will permanently remove all ${tripHistory.size} saved rides from your device logbook.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllTrips()
                        showClearConfirm = false
                    }
                ) {
                    Text("Clear All", color = SignalCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun LifetimeSummaryCard(
    tripCount: Int,
    totalDistanceMeters: Double,
    totalDurationSeconds: Long,
    peakSpeedKph: Float,
    useImperialUnits: Boolean
) {
    val distLabel = NavigationRepository.formatTotalDistance(totalDistanceMeters, useImperialUnits)
    val timeLabel = formatDurationCompact(totalDurationSeconds)
    val peakDisplay = formatSpeedFromKph(peakSpeedKph, useImperialUnits)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CopperAmber.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .testTag("trip_lifetime_summary_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "LIFETIME ODOMETER",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = CopperAmber
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SummaryStatBlock(
                    label = "DISTANCE",
                    value = distLabel,
                    accent = GaugeIvory,
                    modifier = Modifier.weight(1f)
                )
                SummaryStatBlock(
                    label = "RIDE TIME",
                    value = timeLabel,
                    accent = PodMint,
                    modifier = Modifier.weight(1f)
                )
                SummaryStatBlock(
                    label = "TRIPS",
                    value = tripCount.toString(),
                    accent = CopperAmber,
                    modifier = Modifier.weight(0.7f)
                )
                SummaryStatBlock(
                    label = "PEAK",
                    value = peakDisplay,
                    accent = GaugeIvory,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SummaryStatBlock(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = BarlowCondensedFamily,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActiveTripRecorderCard(
    recorder: ActiveTripRecorderState,
    useImperialUnits: Boolean,
    hasLocationPermission: Boolean,
    onStartFreeRide: () -> Unit,
    onStopAndSave: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (recorder.isRecording) PodMint.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = RoundedCornerShape(18.dp)
            )
            .testTag("active_trip_recorder_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (recorder.isRecording) Icons.Filled.FiberManualRecord else Icons.Filled.Route,
                        contentDescription = "Trip Recorder Status",
                        tint = if (recorder.isRecording) SignalCrimson else CopperAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (recorder.isRecording) "Recording Live Trip" else "GPS Free-Ride Recorder",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (recorder.isRecording) {
                                recorder.title.ifBlank { "${recorder.originName} → ${recorder.destinationName}" }
                            } else {
                                "Navigation rides auto-log, or record any open-road ride manually"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (recorder.isRecording) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val liveDist = NavigationRepository.formatTotalDistance(recorder.distanceMeters, useImperialUnits)
                    SummaryStatBlock("DISTANCE", liveDist, PodMint, Modifier.weight(1f))
                    SummaryStatBlock("TIME", formatStopwatch(recorder.elapsedSeconds), GaugeIvory, Modifier.weight(1f))
                    SummaryStatBlock("MAX", formatSpeedFromKph(recorder.maxSpeedKph, useImperialUnits), CopperAmber, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onStopAndSave,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = GaugeIvory),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("stop_save_trip_button")
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Finish & Save Trip")
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (!hasLocationPermission) onRequestLocationPermission()
                        onStartFreeRide()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_free_ride_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Recording Ride")
                }
            }
        }
    }
}

@Composable
private fun TripHistoryCard(
    trip: TripHistoryRecord,
    useImperialUnits: Boolean,
    onExportGpx: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("EEE, dd MMM · HH:mm", Locale.getDefault()) }
    val distLabel = NavigationRepository.formatTotalDistance(trip.distanceMeters, useImperialUnits)
    val durLabel = formatDurationCompact(trip.durationSeconds)
    val avgLabel = formatSpeedFromKph(trip.avgSpeedKph, useImperialUnits)
    val maxLabel = formatSpeedFromKph(trip.maxSpeedKph, useImperialUnits)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .testTag("trip_history_item_${trip.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = dateFmt.format(Date(trip.startedAtMs)),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = CopperAmber
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = trip.sourceLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = trip.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onExportGpx,
                        modifier = Modifier.size(48.dp).testTag("export_gpx_${trip.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.IosShare,
                            contentDescription = "Export GPX Route",
                            tint = PodMint
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp).testTag("delete_trip_${trip.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete trip",
                            tint = SteelDim
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TripMetricPill(icon = Icons.Filled.Route, label = "DIST", value = distLabel)
                TripMetricPill(icon = Icons.Filled.Schedule, label = "TIME", value = durLabel)
                TripMetricPill(icon = Icons.Filled.Speed, label = "AVG", value = avgLabel)
                TripMetricPill(icon = Icons.Filled.Flag, label = "MAX", value = maxLabel)
            }

            if (trip.overspeedAlerts > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SignalCrimson.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = "Overspeed Alerts",
                        tint = SignalCrimson,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${trip.overspeedAlerts} speed limit alert${if (trip.overspeedAlerts == 1) "" else "s"} triggered",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = SignalCrimson
                    )
                }
            }
        }
    }
}

@Composable
private fun TripMetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            fontFamily = BarlowCondensedFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun EmptyTripHistoryCard() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_trip_history_card")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Filled.Route,
                    contentDescription = "No Trips Yet",
                    tint = CopperAmber,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No Rides Logged Yet",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Start a navigation route or tap 'Start Recording Ride' above. Distance, ride duration, and speed telemetry are saved automatically when your ride finishes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatDurationCompact(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return when {
        hrs > 0 -> "${hrs}h ${mins}m"
        mins > 0 -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}

private fun formatStopwatch(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatSpeedFromKph(speedKph: Float, imperial: Boolean): String {
    val value = if (imperial) (speedKph * 0.621371f).roundToInt() else speedKph.roundToInt()
    val unit = if (imperial) "mph" else "km/h"
    return "$value $unit"
}
