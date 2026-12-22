package com.example.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, public-SDK phone-side Bluetooth GATT Server (zero extra permissions beyond
 * `BLUETOOTH_CONNECT` — no `BLUETOOTH_ADVERTISE` required because connected BLE links are
 * bidirectional at the GATT layer).
 *
 * Serves standard Bluetooth SIG **Current Time Service (0x1805)** so Royal Enfield Tripper
 * Pods (RE_DISP, including firmware v12.10) can query live clock & timezone info back from
 * the phone over the active LE connection. Also logs every reverse GATT request sent by the
 * Pod so pairing/handshake diagnostics expose exact hardware behavior.
 */
class TripperGattServerManager(
    private val appContext: Context,
    private val bluetoothManager: BluetoothManager?,
    private val hasConnectPermission: () -> Boolean,
    private val onLog: (message: String, isError: Boolean) -> Unit
) {

    @Volatile
    private var gattServer: BluetoothGattServer? = null

    @Volatile
    private var isStarted: Boolean = false

    private val subscribedCurrentTimeDevices = ConcurrentHashMap.newKeySet<BluetoothDevice>()

    companion object {
        val CURRENT_TIME_SERVICE_UUID: UUID = UUID.fromString("00001805-0000-1000-8000-00805f9b34fb")
        val CURRENT_TIME_CHAR_UUID: UUID = UUID.fromString("00002a2b-0000-1000-8000-00805f9b34fb")
        val LOCAL_TIME_INFO_CHAR_UUID: UUID = UUID.fromString("00002a0f-0000-1000-8000-00805f9b34fb")

        /**
         * Encodes a 10-byte Bluetooth SIG Current Time (0x2A2B) characteristic value:
         * [YearLo, YearHi, Month(1..12), Day(1..31), Hour(0..23), Min, Sec, DayOfWeek(1=Mon..7=Sun), Fractions256, AdjustReason]
         */
        fun encodeCurrentTimeBytes(calendar: Calendar): ByteArray {
            val year = calendar.get(Calendar.YEAR)
            val month = calendar.get(Calendar.MONTH) + 1
            val day = calendar.get(Calendar.DAY_OF_MONTH)
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val minute = calendar.get(Calendar.MINUTE)
            val second = calendar.get(Calendar.SECOND)
            val dayOfWeek = when (calendar.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                Calendar.SUNDAY -> 7
                else -> 0
            }
            val fractions256 = ((calendar.get(Calendar.MILLISECOND) * 256) / 1000).coerceIn(0, 255)
            return byteArrayOf(
                (year and 0xFF).toByte(),
                ((year shr 8) and 0xFF).toByte(),
                month.coerceIn(1, 12).toByte(),
                day.coerceIn(1, 31).toByte(),
                hour.coerceIn(0, 23).toByte(),
                minute.coerceIn(0, 59).toByte(),
                second.coerceIn(0, 59).toByte(),
                dayOfWeek.toByte(),
                fractions256.toByte(),
                0x00 // Adjust Reason: unknown/manual sync
            )
        }

        /**
         * Encodes a 2-byte Bluetooth SIG Local Time Information (0x2A0F) value:
         * [TimeZone (sint8, 15-min increments from UTC), DstOffset (uint8, 15-min increments)]
         */
        fun encodeLocalTimeInfoBytes(timeZone: TimeZone, nowMs: Long = System.currentTimeMillis()): ByteArray {
            val rawOffsetMinutes = timeZone.rawOffset / 60_000
            val tzQuarterHours = (rawOffsetMinutes / 15).coerceIn(-48, 56)
            val dstMinutes = if (timeZone.inDaylightTime(java.util.Date(nowMs))) {
                timeZone.dstSavings / 60_000
            } else {
                0
            }
            val dstCode = when (dstMinutes) {
                0 -> 0 // Standard Time
                30 -> 2 // Half An Hour Daylight Time
                60 -> 4 // Daylight Time (+1h)
                120 -> 8 // Double Daylight Time (+2h)
                else -> 255 // Unknown
            }
            return byteArrayOf(tzQuarterHours.toByte(), dstCode.toByte())
        }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val addr = device.address ?: "unknown"
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onLog("GATT Server: Pod linked ($addr, status=$status)", false)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                subscribedCurrentTimeDevices.remove(device)
                onLog("GATT Server: Pod unlinked ($addr, status=$status)", false)
            }
        }

        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            val ok = status == BluetoothGatt.GATT_SUCCESS
            onLog(
                if (ok) "GATT Server ready: CTS ${shortUuid(service.uuid)}"
                else "GATT Server failed to add ${shortUuid(service.uuid)} (status=$status)",
                !ok
            )
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            val server = gattServer ?: return
            val payload = when (characteristic.uuid) {
                CURRENT_TIME_CHAR_UUID -> encodeCurrentTimeBytes(Calendar.getInstance())
                LOCAL_TIME_INFO_CHAR_UUID -> encodeLocalTimeInfoBytes(TimeZone.getDefault())
                else -> {
                    onLog("GATT Server: Read req unknown ${shortUuid(characteristic.uuid)} from ${device.address}", false)
                    runCatching {
                        server.sendResponse(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, 0, null)
                    }
                    return
                }
            }
            val safeOffset = offset.coerceIn(0, payload.size)
            val slice = payload.copyOfRange(safeOffset, payload.size)
            onLog("GATT Server: Served ${shortUuid(characteristic.uuid)} to ${device.address} (${slice.size}B)", false)
            runCatching {
                server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, safeOffset, slice)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            val hex = value?.take(24)?.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }.orEmpty()
            onLog("GATT Server: Write req ${shortUuid(characteristic.uuid)} from ${device.address} [$hex]", false)
            if (responseNeeded) {
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            descriptor: BluetoothGattDescriptor
        ) {
            val server = gattServer ?: return
            val value = if (descriptor.uuid == TripperProtocolEncoder.CCCD_UUID) {
                if (device in subscribedCurrentTimeDevices) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                }
            } else {
                ByteArray(0)
            }
            runCatching {
                server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (descriptor.uuid == TripperProtocolEncoder.CCCD_UUID &&
                descriptor.characteristic?.uuid == CURRENT_TIME_CHAR_UUID
            ) {
                val enable = value?.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == true
                if (enable) subscribedCurrentTimeDevices.add(device) else subscribedCurrentTimeDevices.remove(device)
                onLog("GATT Server: Pod ${if (enable) "subscribed" else "unsubscribed"} CTS notify", false)
            }
            if (responseNeeded) {
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            onLog("GATT Server: Pod negotiated server MTU=$mtu (${device.address})", false)
        }
    }

    @SuppressLint("MissingPermission")
    fun ensureStarted() {
        if (isStarted && gattServer != null) return
        val manager = bluetoothManager ?: return
        if (!hasConnectPermission()) return
        try {
            val server = manager.openGattServer(appContext, serverCallback)
            if (server == null) {
                onLog("GATT Server unavailable on this Bluetooth stack (non-fatal)", false)
                return
            }

            val currentTimeChar = BluetoothGattCharacteristic(
                CURRENT_TIME_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            ).apply {
                addDescriptor(
                    BluetoothGattDescriptor(
                        TripperProtocolEncoder.CCCD_UUID,
                        BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
                    )
                )
            }

            val localTimeInfoChar = BluetoothGattCharacteristic(
                LOCAL_TIME_INFO_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )

            val ctsService = BluetoothGattService(
                CURRENT_TIME_SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            ).apply {
                addCharacteristic(currentTimeChar)
                addCharacteristic(localTimeInfoChar)
            }

            val added = server.addService(ctsService)
            gattServer = server
            isStarted = added
            if (!added) {
                onLog("GATT Server addService(CTS) returned false (non-fatal)", false)
            }
        } catch (e: Exception) {
            onLog("GATT Server init skipped: ${e.localizedMessage ?: "error"}", false)
        }
    }

    @SuppressLint("MissingPermission")
    fun notifyCurrentTime(targetAddress: String? = null) {
        val server = gattServer ?: return
        if (!hasConnectPermission()) return
        val char = server.getService(CURRENT_TIME_SERVICE_UUID)?.getCharacteristic(CURRENT_TIME_CHAR_UUID)
            ?: return
        val payload = encodeCurrentTimeBytes(Calendar.getInstance())
        val targets = subscribedCurrentTimeDevices.filter { dev ->
            targetAddress.isNullOrBlank() || dev.address.equals(targetAddress, ignoreCase = true)
        }
        targets.forEach { device ->
            runCatching {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    server.notifyCharacteristicChanged(device, char, false, payload)
                } else {
                    @Suppress("DEPRECATION")
                    char.value = payload
                    @Suppress("DEPRECATION")
                    server.notifyCharacteristicChanged(device, char, false)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        subscribedCurrentTimeDevices.clear()
        val server = gattServer
        gattServer = null
        isStarted = false
        if (server != null && hasConnectPermission()) {
            runCatching { server.clearServices() }
            runCatching { server.close() }
        }
    }

    private fun shortUuid(uuid: UUID): String {
        val str = uuid.toString()
        return if (str.startsWith("0000") && str.endsWith("-0000-1000-8000-00805f9b34fb")) {
            "0x${str.substring(4, 8).uppercase()}"
        } else {
            str.take(8)
        }
    }
}
