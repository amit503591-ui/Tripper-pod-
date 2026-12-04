package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.MaintenanceTask
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Minimalist collapsible Bike Maintenance & Service Reminder card for the Trips tab.
 * Tracks cumulative bike odometer (base odometer + logged rides) and highlights due items calmly.
 */
@Composable
fun BikeMaintenanceCard(
    tasks: List<MaintenanceTask>,
    currentOdometerKm: Double,
    bikeBaseOdometerKm: Double,
    useImperialUnits: Boolean,
    onMarkDone: (String) -> Unit,
    onAddTask: (name: String, intervalKm: Int, notes: String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onUpdateBaseOdometerKm: (Double) -> Unit
) {
    val dueCount = remember(tasks, currentOdometerKm) {
        tasks.count { it.isOverdue(currentOdometerKm) || it.isDueSoon(currentOdometerKm) }
    }
    val hasOverdue = remember(tasks, currentOdometerKm) {
        tasks.any { it.isOverdue(currentOdometerKm) }
    }
    var expanded by remember(hasOverdue) { mutableStateOf(hasOverdue) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showOdometerDialog by remember { mutableStateOf(false) }

    val unitLabel = if (useImperialUnits) "mi" else "km"
    val odoDisplay = if (useImperialUnits) {
        (currentOdometerKm * 0.621371).roundToInt()
    } else {
        currentOdometerKm.roundToInt()
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().testTag("bike_maintenance_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("toggle_maintenance_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Build,
                        contentDescription = "Bike Maintenance",
                        tint = when {
                            hasOverdue -> SignalCrimson
                            dueCount > 0 -> CopperAmber
                            else -> PodMint
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Bike Service Reminders", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = when {
                                hasOverdue -> "$dueCount service overdue · Odo $odoDisplay $unitLabel"
                                dueCount > 0 -> "$dueCount service due soon · Odo $odoDisplay $unitLabel"
                                else -> "All up to date · Odo $odoDisplay $unitLabel"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                hasOverdue -> SignalCrimson
                                dueCount > 0 -> CopperAmber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse Service Reminders" else "Expand Service Reminders",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    tasks.forEach { task ->
                        MaintenanceTaskRow(
                            task = task,
                            currentOdometerKm = currentOdometerKm,
                            useImperialUnits = useImperialUnits,
                            onMarkDone = { onMarkDone(task.id) },
                            onDelete = { onDeleteTask(task.id) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showOdometerDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("edit_odometer_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Odometer", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("add_maintenance_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Task", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddMaintenanceDialog(
            useImperialUnits = useImperialUnits,
            onDismiss = { showAddDialog = false },
            onAdd = { name, intervalKm, notes ->
                onAddTask(name, intervalKm, notes)
                showAddDialog = false
            }
        )
    }

    if (showOdometerDialog) {
        EditOdometerDialog(
            initialBaseKm = bikeBaseOdometerKm,
            useImperialUnits = useImperialUnits,
            onDismiss = { showOdometerDialog = false },
            onSave = { newBaseKm ->
                onUpdateBaseOdometerKm(newBaseKm)
                showOdometerDialog = false
            }
        )
    }
}

@Composable
private fun MaintenanceTaskRow(
    task: MaintenanceTask,
    currentOdometerKm: Double,
    useImperialUnits: Boolean,
    onMarkDone: () -> Unit,
    onDelete: () -> Unit
) {
    val progress = task.progressFraction(currentOdometerKm)
    val remainingKm = task.remainingKm(currentOdometerKm)
    val overdue = task.isOverdue(currentOdometerKm)
    val dueSoon = task.isDueSoon(currentOdometerKm)

    val unit = if (useImperialUnits) "mi" else "km"
    val remVal = if (useImperialUnits) (abs(remainingKm) * 0.621371).roundToInt() else abs(remainingKm).roundToInt()
    val statusText = if (overdue) {
        "Overdue by $remVal $unit"
    } else {
        "$remVal $unit left"
    }
    val barColor = when {
        overdue -> SignalCrimson
        dueSoon -> CopperAmber
        else -> PodMint
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(task.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = statusText,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = barColor
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onMarkDone,
                    modifier = Modifier.testTag("mark_done_${task.id}")
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PodMint, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Done", color = PodMint)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Delete ${task.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
        )
    }
}

@Composable
private fun AddMaintenanceDialog(
    useImperialUnits: Boolean,
    onDismiss: () -> Unit,
    onAdd: (name: String, intervalKm: Int, notes: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var intervalText by remember { mutableStateOf(if (useImperialUnits) "3000" else "5000") }
    var notes by remember { mutableStateOf("") }
    val unit = if (useImperialUnits) "miles" else "km"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Service Reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Service Name") },
                    placeholder = { Text("e.g. Spark Plugs, Coolant") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Repeat Every ($unit)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val raw = intervalText.toIntOrNull() ?: 5000
                    val km = if (useImperialUnits) (raw * 1.60934).roundToInt() else raw
                    if (name.isNotBlank()) onAdd(name, km, notes)
                }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditOdometerDialog(
    initialBaseKm: Double,
    useImperialUnits: Boolean,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val unit = if (useImperialUnits) "mi" else "km"
    val initialDisplay = if (useImperialUnits) {
        (initialBaseKm * 0.621371).roundToInt()
    } else {
        initialBaseKm.roundToInt()
    }
    var valueText by remember { mutableStateOf(if (initialDisplay > 0) initialDisplay.toString() else "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Starting Bike Odometer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your bike's dashboard odometer before Tripper Sync trips. Logged rides are added automatically.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Base Odometer ($unit)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entered = valueText.toDoubleOrNull() ?: 0.0
                    val km = if (useImperialUnits) entered * 1.60934 else entered
                    onSave(km)
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
