package com.example.data.ble

import android.bluetooth.BluetoothDevice
import android.os.Build
import com.example.domain.model.BleConnectionState
import com.example.domain.model.NightDisplayMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Pure, unit-testable BLE & Classic SPP connection strategy, bonding escalation,
 * and diagnostic report helpers for Royal Enfield Tripper Pod (RE_DISP) and
 * compatible motorcycle navigation displays.
 */
data class BleConnectStrategy(
    val attemptNumber: Int,
    val autoConnect: Boolean,
    val transport: Int,
    val transportLabel: String,
    val modeLabel: String,
    val settleDelayMs: Long,
    val timeoutMs: Long
)

object BleConnectionSupport {

    const val MAX_CONNECT_ATTEMPTS = 3
    const val SILENT_BOND_FALLBACK_MS = 6_000L

    /** Standard Bluetooth Classic Serial Port Profile (SPP / RFCOMM) UUID. */
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    private val RETRYABLE_GATT_ERRORS = setOf(
        8,    // GATT_CONN_TIMEOUT
        19,   // GATT_CONN_TERMINATE_PEER_USER
        22,   // GATT_CONN_TERMINATE_LOCAL_HOST
        34,   // GATT_CONN_LMP_TIMEOUT
        62,   // GATT_CONN_FAIL_ESTABLISH
        133,  // GATT_ERROR (Android Bluedroid/Fluoride generic busy/cache error)
        147,  // GATT_CONNECTION_CONGESTED / stack busy on some OEMs
        257   // GATT_FAILURE
    )

    private val BONDING_REQUIRED_GATT_ERRORS = setOf(
        5,    // GATT_INSUFFICIENT_AUTHENTICATION
        15,   // GATT_INSUFFICIENT_ENCRYPTION
        137   // GATT_AUTH_FAIL
    )

    /**
     * Error codes an unbonded Royal Enfield Tripper Pod (RE_DISP) commonly returns
     * when a phone attempts a raw GATT link before completing the 6-digit PIN SMP bond.
     */
    private val UNBONDED_TRIPPER_BOND_HINT_ERRORS = setOf(
        19,   // Pod terminated peer link awaiting PIN pairing
        22,   // Local host terminated during unbonded handshake
        133   // Generic stack error on unbonded SMP-gated peripheral
    )

    private val TRIPPER_NAME_HINTS = listOf(
        "re_disp", "tripper", "royal", "enfield", "re_", "re-", "re ",
        "meteor", "himalayan", "classic", "hunter", "interceptor",
        "super meteor", "scram", "shotgun", "guerrilla", "bullet",
        "continental", "gt650", "disp", "pod", "nav", "uart", "bt_tripper"
    )

    fun isLikelyTripperName(name: String): Boolean {
        val lower = name.trim().lowercase()
        if (lower.isEmpty()) return false
        return TRIPPER_NAME_HINTS.any { lower.contains(it) }
    }

    /**
     * Identifies native Royal Enfield `RE_DISP` Tripper Pods that use application-layer
     * GATT pairing (`0x21 0x01` Show-PIN → `0x20` ASCII PIN) instead of pre-discovery
     * OS SMP `createBond()`.
     */
    fun isReDispName(name: String): Boolean {
        val lower = name.trim().lowercase()
        return lower.contains("re_disp") || lower.contains("re-disp") || lower == "redisp"
    }

    fun shouldUseAppLayerPinPairing(name: String, isKnownReDispService: Boolean): Boolean =
        isKnownReDispService || isReDispName(name)

    fun isRetryableGattError(status: Int): Boolean = status in RETRYABLE_GATT_ERRORS

    fun isBondingRequiredError(status: Int): Boolean = status in BONDING_REQUIRED_GATT_ERRORS

    /**
     * Determines whether the manager should automatically invoke Android OS PIN pairing
     * (`createBond()`) after a GATT rejection.
     */
    fun shouldAutoTriggerBond(
        status: Int,
        isBonded: Boolean,
        isLikelyTripper: Boolean,
        alreadyTriedBond: Boolean
    ): Boolean {
        if (alreadyTriedBond) return false
        if (isBondingRequiredError(status)) return true
        return !isBonded && isLikelyTripper && status in UNBONDED_TRIPPER_BOND_HINT_ERRORS
    }

    /**
     * Detects when raw `createBond()` over an active LE link produced zero response from the Pod
     * (neither `BOND_BONDING` nor `ACTION_PAIRING_REQUEST`). When true, we stop blocking and
     * fall back to `discoverServices()` + safe read/CCCD auth probe so the Pod can trigger
     * its own SMP Security Request / 6-digit PIN display.
     */
    fun shouldFallbackFromSilentBond(
        bondState: Int,
        elapsedMs: Long,
        pairingRequestReceived: Boolean
    ): Boolean {
        if (pairingRequestReceived) return false
        if (bondState == BluetoothDevice.BOND_BONDING || bondState == BluetoothDevice.BOND_BONDED) return false
        return elapsedMs >= SILENT_BOND_FALLBACK_MS
    }

    /**
     * Determines whether a Classic Bluetooth RFCOMM/SPP fallback socket should be attempted
     * (strictly using public Android SDK `createRfcommSocketToServiceRecord` — zero reflection).
     */
    fun shouldTryClassicSppFallback(
        deviceType: Int,
        isBonded: Boolean,
        isLikelyTripper: Boolean,
        hasSppUuid: Boolean
    ): Boolean {
        if (hasSppUuid) return true
        if (deviceType == BluetoothDevice.DEVICE_TYPE_CLASSIC) return true
        return isBonded && isLikelyTripper && (
            deviceType == BluetoothDevice.DEVICE_TYPE_DUAL ||
                deviceType == BluetoothDevice.DEVICE_TYPE_UNKNOWN
            )
    }

    fun formatBondState(bondState: Int): String = when (bondState) {
        BluetoothDevice.BOND_BONDED -> "Paired (Bonded)"
        BluetoothDevice.BOND_BONDING -> "Pairing (PIN)…"
        else -> "Not Paired"
    }

    fun formatDeviceType(deviceType: Int): String = when (deviceType) {
        BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
        else -> "Unknown"
    }

    fun formatScanMetadata(
        name: String,
        address: String,
        rssi: Int,
        deviceType: Int,
        isBonded: Boolean,
        serviceUuids: List<String>,
        manufacturerSummary: String = ""
    ): String {
        val svcPart = if (serviceUuids.isEmpty()) "none" else serviceUuids.joinToString(",") { it.take(8) }
        val mfgPart = if (manufacturerSummary.isBlank()) "" else " mfg=$manufacturerSummary"
        return "Found $name ($address) rssi=${rssi}dBm type=${formatDeviceType(deviceType)} " +
            "bonded=$isBonded svc=[$svcPart]$mfgPart"
    }

    /**
     * Escalating 3-attempt Android BLE GATT connection strategy:
     *  - Ignition auto-wait: autoConnect=true with TRANSPORT_LE
     *  - Attempt 1 (manual): Direct connect (autoConnect=false, TRANSPORT_LE) — explicitly forces
     *    LE transport even on Dual-Mode Bluetooth 4.2 pods so Android never misroutes GATT over BR/EDR.
     *  - Attempt 2 (manual): Controller-synced connect (autoConnect=true, TRANSPORT_LE) —
     *    lets Android wait for the Pod's next advertising packet and bypasses GATT 133/62/8.
     *  - Attempt 3 (manual): Fallback direct connect with TRANSPORT_AUTO for OEM stacks that
     *    require stack-selected transport negotiation.
     */
    fun chooseConnectStrategy(
        attemptNumber: Int,
        deviceType: Int,
        autoConnectOnIgnition: Boolean
    ): BleConnectStrategy {
        if (autoConnectOnIgnition) {
            return BleConnectStrategy(
                attemptNumber = 1,
                autoConnect = true,
                transport = BluetoothDevice.TRANSPORT_LE,
                transportLabel = "LE",
                modeLabel = "Auto-Wait",
                settleDelayMs = 450L,
                timeoutMs = 0L
            )
        }

        return when (attemptNumber) {
            1 -> BleConnectStrategy(
                attemptNumber = 1,
                autoConnect = false,
                transport = BluetoothDevice.TRANSPORT_LE,
                transportLabel = "LE",
                modeLabel = "Direct",
                settleDelayMs = 450L,
                timeoutMs = 12_000L
            )
            2 -> BleConnectStrategy(
                attemptNumber = 2,
                autoConnect = true,
                transport = BluetoothDevice.TRANSPORT_LE,
                transportLabel = "LE",
                modeLabel = "Auto-Sync",
                settleDelayMs = 700L,
                timeoutMs = 15_000L
            )
            else -> BleConnectStrategy(
                attemptNumber = attemptNumber.coerceAtLeast(3),
                autoConnect = false,
                transport = BluetoothDevice.TRANSPORT_AUTO,
                transportLabel = "AUTO",
                modeLabel = "Dual-Fallback",
                settleDelayMs = 850L,
                timeoutMs = 14_000L
            )
        }
    }

    fun formatPairingVariant(variant: Int): String = when (variant) {
        0 -> "PIN entry"
        1 -> "Passkey entry"
        2 -> "Passkey confirmation"
        3 -> "Pairing consent"
        4 -> "Display passkey"
        5 -> "Display PIN"
        else -> "variant=$variant"
    }

    /**
     * Returns a concise, single-sentence recovery step based on the last GATT failure code.
     */
    fun buildNoResponseHint(lastGattErrorCode: Int?, isBonded: Boolean): String = when (lastGattErrorCode) {
        8, 62 -> "No reply from Pod: turn the physical ignition key OFF for 10s then ON (kill switch won't reset BLE), stay within 1m, and force-close the official Royal Enfield app."
        5, 15, 137 -> "Pod requires encrypted PIN pairing: turn ignition ON and tap Pair PIN within 2 minutes to trigger the 6-digit code on the Pod screen."
        19, 22 -> if (isBonded) {
            "Pod dropped the old bond (common after v12.10 update): open BT Settings, Forget/Unpair RE_DISP, toggle Bluetooth OFF/ON, and tap Pair PIN."
        } else {
            "Pod closed the link: force-close the official Royal Enfield app (it holds the single BLE slot) and tap Pair PIN within 2 minutes of key ON."
        }
        133 -> "Android BLE stack error 133: toggle Bluetooth OFF→ON, unpair stale RE_DISP in BT Settings, and retry within 2 minutes of turning the key ON."
        else -> "No response from Pod: turn physical key OFF 10s→ON, force-close the official Royal Enfield app, and tap Pair PIN within 2 minutes."
    }

    /**
     * Formats a concise, privacy-safe plain-text diagnostic report for copying to clipboard.
     */
    fun buildDiagnosticReport(bleState: BleConnectionState): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return buildString {
            appendLine("=== Tripper Sync BLE Diagnostic Report ===")
            appendLine("Android API: ${Build.VERSION.SDK_INT} (${Build.MANUFACTURER} ${Build.MODEL})")
            appendLine("Status: ${bleState.status} | Attempt: ${bleState.connectionAttempt}")
            appendLine("Target: ${bleState.connectedDeviceName ?: "None"} (${bleState.connectedDeviceAddress ?: "-"})")
            appendLine("Bond: ${bleState.bondStateLabel} | MTU: ${bleState.negotiatedMtu} | Last GATT Error: ${bleState.lastGattErrorCode ?: "None"}")
            if (!bleState.podFirmwareRevision.isNullOrBlank() || !bleState.podModelNumber.isNullOrBlank() || !bleState.podManufacturer.isNullOrBlank()) {
                appendLine("Device Info: mfg=${bleState.podManufacturer ?: "-"} model=${bleState.podModelNumber ?: "-"} fw=${bleState.podFirmwareRevision ?: "-"}")
            }
            appendLine("Active TX: svc=${bleState.activeServiceUuid ?: "-"} char=${bleState.activeCharacteristicUuid ?: "-"}")
            appendLine("Message: ${bleState.statusMessage}")
            if (bleState.discoveredCharacteristics.isNotEmpty()) {
                appendLine("--- GATT Table (${bleState.discoveredCharacteristics.size}) ---")
                bleState.discoveredCharacteristics.forEach { ch ->
                    val flags = buildList {
                        if (ch.canRead) add("R")
                        if (ch.canWrite) add("W")
                        if (ch.canWriteNoResponse) add("WNR")
                        if (ch.canNotify) add("N")
                    }.joinToString("/")
                    val tag = if (ch.isStandardSigService) "SIG" else "VENDOR"
                    appendLine("[$tag] svc=${ch.serviceUuid} char=${ch.characteristicUuid} [$flags]")
                }
            }
            appendLine("--- Handshake Log (${bleState.diagnosticLogs.size}) ---")
            bleState.diagnosticLogs.asReversed().forEach { ev ->
                val tag = if (ev.isError) "ERR" else "INF"
                appendLine("${fmt.format(Date(ev.timestampMs))} [$tag] ${ev.message}")
            }
        }
    }

    /**
     * Splits a BLE GATT payload into ordered slices matching the negotiated ATT payload ceiling
     * (`(mtu - 3).coerceAtLeast(20)`) so writes never silently truncate when a Pod stays at MTU 23.
     */
    fun chunkPayloadForMtu(payload: ByteArray, maxChunkBytes: Int): List<ByteArray> {
        if (payload.isEmpty()) return emptyList()
        val safeChunk = maxChunkBytes.coerceAtLeast(20)
        if (payload.size <= safeChunk) return listOf(payload)
        val chunks = ArrayList<ByteArray>((payload.size + safeChunk - 1) / safeChunk)
        var offset = 0
        while (offset < payload.size) {
            val end = (offset + safeChunk).coerceAtMost(payload.size)
            chunks.add(payload.copyOfRange(offset, end))
            offset = end
        }
        return chunks
    }

    /**
     * Resolves `NightDisplayMode.AUTO_DUSK` dynamically by local hour so Pod & Cockpit
     * automatically shift between daylight visibility (06:00–18:59) and night riding (19:00–05:59).
     */
    fun resolveEffectiveNightMode(mode: NightDisplayMode, hour24: Int): NightDisplayMode {
        if (mode != NightDisplayMode.AUTO_DUSK) return mode
        val normalized = ((hour24 % 24) + 24) % 24
        return if (normalized in 6..18) NightDisplayMode.DAYLIGHT else NightDisplayMode.STEALTH_NIGHT
    }

    /**
     * Formats clock time in either 24-hour (`14:05`) or 12-hour (`2:05 PM`) display format.
     */
    fun formatClockText(hour24: Int, minute: Int, use24Hour: Boolean): String {
        val h = ((hour24 % 24) + 24) % 24
        val m = minute.coerceIn(0, 59)
        return if (use24Hour) {
            String.format(Locale.US, "%02d:%02d", h, m)
        } else {
            val period = if (h < 12) "AM" else "PM"
            val h12 = when {
                h == 0 -> 12
                h > 12 -> h - 12
                else -> h
            }
            String.format(Locale.US, "%d:%02d %s", h12, m, period)
        }
    }

    /**
     * Safely decodes standard Bluetooth SIG Device Information Service (0x180A) ASCII strings,
     * stripping null terminators and non-printable control bytes.
     */
    fun decodeDeviceInfoAscii(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val cleaned = buildString(bytes.size) {
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c == 0) break
                if (c in 0x20..0x7E) append(c.toChar())
            }
        }.trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }
}
