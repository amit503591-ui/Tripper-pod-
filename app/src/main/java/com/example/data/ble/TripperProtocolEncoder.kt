package com.example.data.ble

import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDisplayState
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Encodes real-time BLE frames for Royal Enfield Tripper Pod & compatible GATT displays:
 *  - 0x10: Turn-by-Turn Navigation + Speed Limit + Customizable ETA Mode
 *  - 0x20: Standby Clock + Clock Theme
 *  - 0x25: Direction-Only Compass Mode (Heading + Cardinal + Target Bearing)
 *  - 0x26: Display Night / Theme Config
 *  - 0x28: Non-Interrupting Incoming Caller Banner
 *  - 0x30: Clear / Standby
 */
object TripperProtocolEncoder {

    val RE_TRIPPER_SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
    val RE_TRIPPER_TX_CHAR_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")

    val ALT_SERIAL_SERVICE_UUID: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
    val ALT_SERIAL_TX_CHAR_UUID: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")

    val ISSC_UART_SERVICE_UUID: UUID = UUID.fromString("49535343-fe7d-4ae5-8fa9-9fafd205e455")
    val ISSC_UART_TX_CHAR_UUID: UUID = UUID.fromString("49535343-8841-43f4-a8d4-ecbe34729bb3")

    val NORDIC_UART_SERVICE_UUID: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    val NORDIC_UART_RX_CHAR_UUID: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    val NORDIC_UART_TX_NOTIFY_UUID: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")

    // Standard Bluetooth SIG infrastructure services (skipped when auto-selecting vendor TX)
    val GENERIC_ACCESS_SERVICE_UUID: UUID = UUID.fromString("00001800-0000-1000-8000-00805f9b34fb")
    val GENERIC_ATTRIBUTE_SERVICE_UUID: UUID = UUID.fromString("00001801-0000-1000-8000-00805f9b34fb")
    val DEVICE_INFO_SERVICE_UUID: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    val MANUFACTURER_NAME_CHAR_UUID: UUID = UUID.fromString("00002a29-0000-1000-8000-00805f9b34fb")
    val MODEL_NUMBER_CHAR_UUID: UUID = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb")
    val FIRMWARE_REVISION_CHAR_UUID: UUID = UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb")

    // Standard Bluetooth SIG Battery Service (BAS) & Client Characteristic Configuration Descriptor
    val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val BATTERY_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val STANDARD_INFRASTRUCTURE_SERVICES: Set<UUID> = setOf(
        GENERIC_ACCESS_SERVICE_UUID,
        GENERIC_ATTRIBUTE_SERVICE_UUID,
        DEVICE_INFO_SERVICE_UUID,
        BATTERY_SERVICE_UUID
    )

    fun isStandardBluetoothSigInfrastructureService(uuid: UUID): Boolean =
        uuid in STANDARD_INFRASTRUCTURE_SERVICES

    fun describeGattStatus(status: Int): String = when (status) {
        0 -> "Success"
        5 -> "Authentication / 6-digit PIN pairing required (GATT 5)"
        8 -> "Connection timeout — ensure bike ignition is ON and close official Royal Enfield app (GATT 8)"
        15 -> "Encrypted bond required — tap Pair to enter Pod PIN (GATT 15)"
        19 -> "Pod terminated link — force-close official Royal Enfield app or unpair stale bond (GATT 19)"
        22 -> "Phone terminated link — retry or toggle Bluetooth (GATT 22)"
        62 -> "Failed to establish BLE link — move closer to Pod and retry (GATT 62)"
        133 -> "Android BLE stack busy or stale pairing (GATT 133) — unpair old Pod in Bluetooth Settings or close RE app"
        257 -> "Generic GATT failure (GATT 257) — toggle Bluetooth and retry"
        else -> "BLE GATT error code $status"
    }

    private const val HEADER_MAGIC_0: Int = 0x52 // 'R'
    private const val HEADER_MAGIC_1: Int = 0x45 // 'E'
    private const val PROTOCOL_VERSION: Int = 0x02

    private const val FRAME_TYPE_NAV: Int = 0x10
    private const val FRAME_TYPE_CLOCK: Int = 0x20
    private const val FRAME_TYPE_COMPASS: Int = 0x25
    private const val FRAME_TYPE_THEME: Int = 0x26
    private const val FRAME_TYPE_CALL_ALERT: Int = 0x28
    private const val FRAME_TYPE_CLEAR: Int = 0x30
    private const val FRAME_TYPE_BATTERY_TELEMETRY: Int = 0x40

    private const val MAX_TEXT_BYTES = 28

    data class PodBatteryReading(
        val percent: Int,
        val isCharging: Boolean = false,
        val voltageMv: Int? = null,
        val sourceLabel: String = "BLE BAS"
    )

    fun encodeNavigationFrame(
        state: PodDisplayState,
        useImperial: Boolean,
        etaMode: EtaDisplayMode,
        nightMode: NightDisplayMode,
        maxPayloadBytes: Int = 64,
        isPhoneLowBattery: Boolean = false,
        use24HourClock: Boolean = true
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(HEADER_MAGIC_0)
        out.write(HEADER_MAGIC_1)
        out.write(PROTOCOL_VERSION)
        out.write(FRAME_TYPE_NAV)

        out.write(state.primaryManeuver.bleOpcode.toInt() and 0xFF)
        out.write((state.nextManeuver?.bleOpcode?.toInt() ?: 0x00) and 0xFF)
        out.write(state.roundaboutExit.coerceIn(0, 12))

        // Distance to turn (uint32 big-endian, meters)
        val distMeters = state.distanceToTurnMeters.toLong().coerceIn(0L, 0x7FFFFFFFL)
        out.write(((distMeters shr 24) and 0xFF).toInt())
        out.write(((distMeters shr 16) and 0xFF).toInt())
        out.write(((distMeters shr 8) and 0xFF).toInt())
        out.write((distMeters and 0xFF).toInt())

        // Remaining ETA (uint16 big-endian, minutes)
        val eta = state.etaMinutes.coerceIn(0, 65535)
        out.write((eta shr 8) and 0xFF)
        out.write(eta and 0xFF)

        // Remaining distance in tenths of km (uint16 big-endian)
        val remTenthsKm = (state.remainingDistanceMeters / 100.0).toInt().coerceIn(0, 65535)
        out.write((remTenthsKm shr 8) and 0xFF)
        out.write(remTenthsKm and 0xFF)

        // Speed limit in km/h (0 = unavailable) + ETA mode + Night mode
        out.write((state.speedLimitKph ?: 0).coerceIn(0, 255))
        out.write(etaMode.bleModeId.toInt() and 0xFF)
        out.write(nightMode.bleModeId.toInt() and 0xFF)

        var flags = 0
        if (useImperial) flags = flags or 0x01
        if (state.isOffRoute || state.isRerouting) flags = flags or 0x02
        if (state.isArrived) flags = flags or 0x04
        if (state.isOfflineMode) flags = flags or 0x08
        if (state.isExceedingSpeedLimit()) flags = flags or 0x10
        if (isPhoneLowBattery) flags = flags or 0x20
        if (!use24HourClock) flags = flags or 0x40
        out.write(flags)

        val labelSource = state.roadName.ifBlank { state.instruction }
        val allowedTextBytes = (maxPayloadBytes - 21).coerceIn(0, MAX_TEXT_BYTES)
        val textBytes = truncateUtf8(labelSource, allowedTextBytes)
        out.write(textBytes.size and 0xFF)
        if (textBytes.isNotEmpty()) out.write(textBytes)

        val body = out.toByteArray()
        return body + computeCrc8(body, body.size)
    }

    fun encodeCompassFrame(
        azimuthDegrees: Float,
        targetBearingDegrees: Float?,
        speedLimitKph: Int?,
        nightMode: NightDisplayMode
    ): ByteArray {
        val heading = ((azimuthDegrees.roundToInt() % 360) + 360) % 360
        val target = targetBearingDegrees?.let { ((it.roundToInt() % 360) + 360) % 360 } ?: 0xFFFF
        val body = byteArrayOf(
            HEADER_MAGIC_0.toByte(),
            HEADER_MAGIC_1.toByte(),
            PROTOCOL_VERSION.toByte(),
            FRAME_TYPE_COMPASS.toByte(),
            ((heading shr 8) and 0xFF).toByte(),
            (heading and 0xFF).toByte(),
            ((target shr 8) and 0xFF).toByte(),
            (target and 0xFF).toByte(),
            (speedLimitKph ?: 0).coerceIn(0, 255).toByte(),
            nightMode.bleModeId
        )
        return body + computeCrc8(body, body.size)
    }

    fun encodeClockFrame(
        hour24: Int,
        minute: Int,
        second: Int,
        clockTheme: ClockTheme,
        nightMode: NightDisplayMode
    ): ByteArray {
        val body = byteArrayOf(
            HEADER_MAGIC_0.toByte(),
            HEADER_MAGIC_1.toByte(),
            PROTOCOL_VERSION.toByte(),
            FRAME_TYPE_CLOCK.toByte(),
            hour24.coerceIn(0, 23).toByte(),
            minute.coerceIn(0, 59).toByte(),
            second.coerceIn(0, 59).toByte(),
            clockTheme.bleThemeId,
            nightMode.bleModeId
        )
        return body + computeCrc8(body, body.size)
    }

    fun encodeThemeConfigFrame(
        clockTheme: ClockTheme,
        nightMode: NightDisplayMode,
        etaMode: EtaDisplayMode
    ): ByteArray {
        val body = byteArrayOf(
            HEADER_MAGIC_0.toByte(),
            HEADER_MAGIC_1.toByte(),
            PROTOCOL_VERSION.toByte(),
            FRAME_TYPE_THEME.toByte(),
            clockTheme.bleThemeId,
            nightMode.bleModeId,
            etaMode.bleModeId
        )
        return body + computeCrc8(body, body.size)
    }

    fun encodeCallAlertFrame(callerName: String, isActive: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(HEADER_MAGIC_0)
        out.write(HEADER_MAGIC_1)
        out.write(PROTOCOL_VERSION)
        out.write(FRAME_TYPE_CALL_ALERT)
        out.write(if (isActive) 0x01 else 0x00)
        val nameBytes = truncateUtf8(callerName, 24)
        out.write(nameBytes.size and 0xFF)
        if (nameBytes.isNotEmpty()) out.write(nameBytes)
        val body = out.toByteArray()
        return body + computeCrc8(body, body.size)
    }

    fun encodeClearFrame(): ByteArray {
        val body = byteArrayOf(
            HEADER_MAGIC_0.toByte(),
            HEADER_MAGIC_1.toByte(),
            PROTOCOL_VERSION.toByte(),
            FRAME_TYPE_CLEAR.toByte()
        )
        return body + computeCrc8(body, body.size)
    }

    fun computeCrc8(data: ByteArray, length: Int): Byte {
        var crc = 0x00
        for (i in 0 until length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (bit in 0 until 8) {
                crc = if ((crc and 0x80) != 0) {
                    ((crc shl 1) xor 0x07) and 0xFF
                } else {
                    (crc shl 1) and 0xFF
                }
            }
        }
        return crc.toByte()
    }

    fun toHexString(bytes: ByteArray): String =
        bytes.joinToString(" ") { b -> "%02X".format(b.toInt() and 0xFF) }

    fun parseBatteryServiceValue(bytes: ByteArray): PodBatteryReading? {
        if (bytes.isEmpty()) return null
        val pct = (bytes[0].toInt() and 0xFF).coerceIn(0, 100)
        return PodBatteryReading(percent = pct, sourceLabel = "BLE BAS")
    }

    /**
     * Parses custom Tripper Pod battery telemetry notification frames:
     * [0x52, 0x45, ver, 0x40, percent(0..100), charging(0/1), voltMvHi, voltMvLo, crc8]
     */
    fun parseCustomBatteryTelemetry(bytes: ByteArray): PodBatteryReading? {
        if (bytes.size < 9) return null
        if ((bytes[0].toInt() and 0xFF) != HEADER_MAGIC_0 ||
            (bytes[1].toInt() and 0xFF) != HEADER_MAGIC_1 ||
            (bytes[3].toInt() and 0xFF) != FRAME_TYPE_BATTERY_TELEMETRY
        ) {
            return null
        }
        val expectedCrc = computeCrc8(bytes, bytes.size - 1)
        if (bytes.last() != expectedCrc) return null
        val pct = (bytes[4].toInt() and 0xFF).coerceIn(0, 100)
        val charging = (bytes[5].toInt() and 0x01) != 0
        val voltageMv = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)
        return PodBatteryReading(
            percent = pct,
            isCharging = charging,
            voltageMv = voltageMv.takeIf { it in 2500..18000 },
            sourceLabel = "Pod Telemetry"
        )
    }

    fun encodeBatteryTelemetryFrame(percent: Int, isCharging: Boolean, voltageMv: Int = 0): ByteArray {
        val body = byteArrayOf(
            HEADER_MAGIC_0.toByte(),
            HEADER_MAGIC_1.toByte(),
            PROTOCOL_VERSION.toByte(),
            FRAME_TYPE_BATTERY_TELEMETRY.toByte(),
            percent.coerceIn(0, 100).toByte(),
            if (isCharging) 0x01 else 0x00,
            ((voltageMv shr 8) and 0xFF).toByte(),
            (voltageMv and 0xFF).toByte()
        )
        return body + computeCrc8(body, body.size)
    }

    fun parseUuidOrNull(raw: String): UUID? = try {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) null else UUID.fromString(trimmed)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        if (maxBytes <= 0 || text.isEmpty()) return ByteArray(0)
        val raw = text.toByteArray(StandardCharsets.UTF_8)
        if (raw.size <= maxBytes) return raw
        var end = text.length
        while (end > 0) {
            val candidate = text.substring(0, end).toByteArray(StandardCharsets.UTF_8)
            if (candidate.size <= maxBytes) return candidate
            end--
        }
        return ByteArray(0)
    }
}
