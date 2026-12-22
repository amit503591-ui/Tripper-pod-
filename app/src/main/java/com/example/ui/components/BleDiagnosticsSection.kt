package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SettingsBluetooth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.BleConnectionState
import com.example.domain.model.BleConnectionStatus
import com.example.domain.model.DiscoveredGattCharacteristic
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive BLE Connection Diagnostics, Troubleshooting & GATT Characteristic Inspector card.
 * Shown directly inside the Troubleshooter panel (no nested double-collapse) with one-tap
 * Copy Log and Android Bluetooth Settings shortcuts.
 */
@Composable
fun BleDiagnosticsSection(
    bleState: BleConnectionState,
    onOpenBluetoothSettings: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onSelectCharacteristic: (serviceUuid: String, characteristicUuid: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasError = bleState.status == BleConnectionStatus.ERROR

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (hasError) SignalCrimson.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (hasError) Icons.Filled.ErrorOutline else Icons.Filled.Build,
                        contentDescription = "BLE Diagnostics",
                        tint = if (hasError) SignalCrimson else CopperAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Tripper Connection Troubleshooter",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Bond: ${bleState.bondStateLabel} · MTU ${bleState.negotiatedMtu} · ${bleState.discoveredCharacteristics.size} GATT chars",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "ROYAL ENFIELD TRIPPER POD CHECKLIST",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                color = CopperAmber
            )
            Spacer(modifier = Modifier.height(6.dp))
            ChecklistTip("1. Turn the physical ignition key OFF for 10s, then ON (kill switch won't reset the Tripper Pod BLE module).")
            ChecklistTip("2. Force-close the official Royal Enfield app — Tripper Pods accept only 1 active phone connection.")
            ChecklistTip("3. Within 2 minutes of key ON, tap Pair PIN. If silent, the app auto-probes Pod services with a local CTS clock server.")
            ChecklistTip("4. After firmware v12.10 updates or GATT 133/19 errors: open BT Settings → Forget RE_DISP → toggle Bluetooth OFF/ON → retry.")

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenBluetoothSettings,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_bluetooth_settings_button")
                ) {
                    Icon(Icons.Filled.SettingsBluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("BT Settings", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onCopyDiagnostics,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("copy_ble_diagnostics_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Log", fontSize = 12.sp)
                }
            }

            // Discovered GATT Characteristics Inspector
            if (bleState.discoveredCharacteristics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "DISCOVERED GATT CHARACTERISTICS (${bleState.discoveredCharacteristics.size})",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = PodMint
                )
                Spacer(modifier = Modifier.height(6.dp))

                bleState.discoveredCharacteristics.forEach { item ->
                    GattCharacteristicRow(
                        item = item,
                        isActiveTx = bleState.activeCharacteristicUuid.equals(item.characteristicUuid, ignoreCase = true) &&
                            bleState.activeServiceUuid.equals(item.serviceUuid, ignoreCase = true),
                        onSelect = { onSelectCharacteristic(item.serviceUuid, item.characteristicUuid) }
                    )
                }
            }

            // Full BLE Handshake Diagnostic Log
            if (bleState.diagnosticLogs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "CONNECTION HANDSHAKE LOG (${bleState.diagnosticLogs.size})",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                bleState.diagnosticLogs.take(15).forEach { log ->
                    Text(
                        text = "${fmt.format(Date(log.timestampMs))}  ${log.message}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = if (log.isError) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistTip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@Composable
private fun GattCharacteristicRow(
    item: DiscoveredGattCharacteristic,
    isActiveTx: Boolean,
    onSelect: () -> Unit
) {
    val flags = buildList {
        if (item.canWrite) add("W")
        if (item.canWriteNoResponse) add("WNR")
        if (item.canNotify) add("N")
        if (item.canRead) add("R")
    }.joinToString("/")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isActiveTx) PodMint.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceContainer
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isActiveTx) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Active TX",
                        tint = PodMint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = item.characteristicUuid,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = if (isActiveTx) FontWeight.Bold else FontWeight.Normal,
                    color = if (isActiveTx) PodMint else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "SVC ${item.serviceUuid.take(8)}… · [$flags]" +
                    if (item.isStandardSigService) " · SIG" else " · VENDOR",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (item.isWritable && !isActiveTx) {
            TextButton(onClick = onSelect) {
                Text("Use TX", fontSize = 11.sp)
            }
        }
    }
}
