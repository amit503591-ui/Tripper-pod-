package com.example.data.ble

import android.bluetooth.BluetoothDevice

/**
 * Pure, unit-testable BLE connection strategy & classification helpers for
 * Royal Enfield Tripper Pod (RE_DISP) and compatible BLE navigation pods.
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

    fun isRetryableGattError(status: Int): Boolean = status in RETRYABLE_GATT_ERRORS

    fun isBondingRequiredError(status: Int): Boolean = status in BONDING_REQUIRED_GATT_ERRORS

    fun formatBondState(bondState: Int): String = when (bondState) {
        BluetoothDevice.BOND_BONDED -> "Paired (Bonded)"
        BluetoothDevice.BOND_BONDING -> "Pairing (PIN)…"
        else -> "Not Paired"
    }

    fun formatDeviceType(deviceType: Int): String = when (deviceType) {
        BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
        else -> "BLE"
    }

    /**
     * Escalating 3-attempt Android BLE GATT connection strategy:
     *  - Ignition auto-wait: autoConnect=true with TRANSPORT_LE (or AUTO for Dual-mode)
     *  - Attempt 1 (manual): Direct connect (autoConnect=false) with LE/AUTO transport
     *  - Attempt 2 (manual): Controller-synced connect (autoConnect=true, TRANSPORT_LE) —
     *    lets Android wait for the Pod's next advertising window and bypasses GATT 133/62/8
     *  - Attempt 3 (manual): Fallback direct connect with TRANSPORT_AUTO for Dual-mode stacks
     */
    fun chooseConnectStrategy(
        attemptNumber: Int,
        deviceType: Int,
        autoConnectOnIgnition: Boolean
    ): BleConnectStrategy {
        val preferAutoTransport = deviceType == BluetoothDevice.DEVICE_TYPE_DUAL ||
            deviceType == BluetoothDevice.DEVICE_TYPE_CLASSIC

        if (autoConnectOnIgnition) {
            val transport = if (preferAutoTransport) {
                BluetoothDevice.TRANSPORT_AUTO
            } else {
                BluetoothDevice.TRANSPORT_LE
            }
            return BleConnectStrategy(
                attemptNumber = 1,
                autoConnect = true,
                transport = transport,
                transportLabel = if (transport == BluetoothDevice.TRANSPORT_LE) "LE" else "AUTO",
                modeLabel = "Auto-Wait",
                settleDelayMs = 450L,
                timeoutMs = 0L
            )
        }

        return when (attemptNumber) {
            1 -> {
                val transport = if (preferAutoTransport) {
                    BluetoothDevice.TRANSPORT_AUTO
                } else {
                    BluetoothDevice.TRANSPORT_LE
                }
                BleConnectStrategy(
                    attemptNumber = 1,
                    autoConnect = false,
                    transport = transport,
                    transportLabel = if (transport == BluetoothDevice.TRANSPORT_LE) "LE" else "AUTO",
                    modeLabel = "Direct",
                    settleDelayMs = 500L,
                    timeoutMs = 12_000L
                )
            }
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
                settleDelayMs = 900L,
                timeoutMs = 14_000L
            )
        }
    }
}
